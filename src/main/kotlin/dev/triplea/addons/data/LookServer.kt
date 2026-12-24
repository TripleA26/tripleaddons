package dev.triplea.addons.data

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.triplea.addons.dungeon.PlayerStats
import dev.triplea.addons.feature.CustomCape
import dev.triplea.addons.feature.CustomName
import dev.triplea.addons.feature.NameColors
import dev.triplea.addons.feature.NameLook
import dev.triplea.addons.feature.OwnSize
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.time.Duration
import java.util.Base64
import java.util.UUID

/**
 * Talks to the server of the shared looks. Everything here waits for the
 * network, so it is never called from the client thread.
 */
object LookServer {

    /** The property is for trying the mod with a local server; empty hides the options. */
    val ADDRESS: String = System.getProperty("tripleaddons.looks") ?: "https://tripleaddons-looks.tripleaddons.workers.dev"

    /** The id of TripleA26, the maker of the mod: the only name with another text for everybody. The server checks it on its own. */
    val MAKER: String = System.getProperty("tripleaddons.maker") ?: "7b49e5f2bf85cbbfff8d8c77804ed2be"

    val available: Boolean get() = ADDRESS.isNotEmpty()

    /** [rejected]: the cape was a picture of the player and it wasn't approved. */
    class Look(val name: NameLook?, val cape: CustomCape.Shared?, val size: OwnSize.Shared?, val rejected: Boolean = false)

    /** [looks]: player id to look, as the server sends it (see [parse]). JSON null when the player stopped sharing. */
    class Changes(val reset: Boolean, val seq: Long, val more: Boolean, val looks: List<Pair<String, JsonElement>>)

    /** The certificate Mojang gives you to sign the chat. The private key only signs, it is never sent. */
    class Identity(val uuid: UUID, val expiresAt: Long, val publicKey: ByteArray, val keySignature: ByteArray, val privateKey: PrivateKey)

    class Refused(val reason: String) : Exception(reason)

    private val client by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build() }

    /** Time of the server minus the one of this computer. */
    @Volatile
    private var clockError = 0L

    private fun send(request: HttpRequest.Builder): JsonObject {
        val req = request.timeout(Duration.ofSeconds(15)).header("User-Agent", "TripleAddons").build()
        val res = client.send(req, HttpResponse.BodyHandlers.ofString())
        val body = try { JsonParser.parseString(res.body()).asJsonObject } catch (_: Exception) { throw Refused("HTTP ${res.statusCode()}") }
        body.get("now")?.let { clockError = it.asLong - System.currentTimeMillis() }
        if (res.statusCode() != 200) throw Refused(body.get("error")?.asString ?: "HTTP ${res.statusCode()}")
        return body
    }

    fun changes(since: Long): Changes {
        val body = send(HttpRequest.newBuilder(URI.create("$ADDRESS/v1/looks?since=$since")).GET())
        return Changes(
            body.get("reset")?.asBoolean == true, body.get("seq").asLong, body.get("more")?.asBoolean == true,
            body.getAsJsonArray("looks").map { it.asJsonArray }.map { it[0].asString to it[1] },
        )
    }

    /** The look of the maker of the mod, for who doesn't download the ones of everybody. */
    fun makerLook(): Look? = parse(send(HttpRequest.newBuilder(URI.create("$ADDRESS/v1/look/$MAKER")).GET()).get("look"), true)

    /** Saves your look, or deletes it with "null". False when its cape is a picture the server doesn't have. */
    fun save(who: Identity, look: String): Boolean {
        val answer = signed(who, "look", look) {
            it.addProperty("look", look)
            HttpRequest.newBuilder(URI.create("$ADDRESS/v1/look")).PUT(HttpRequest.BodyPublishers.ofString(it.toString()))
        }
        // A server from before the text of the maker throws it away without a word
        if ("\"text\":" in look && answer.get("text")?.asBoolean != true) throw Refused("old server")
        return answer.get("cape")?.isJsonNull != true
    }

    /** A cape that is a picture, the way it travels. [hash] is its name. */
    class CapePicture(val data: String) {
        val hash = hash(data)
        constructor(file: ByteArray) : this(Base64.getEncoder().encodeToString(file))
        fun file(): ByteArray = Base64.getDecoder().decode(data)
    }

    /** [replaces]: it is this cape of yours, adjusted. */
    fun saveCape(who: Identity, cape: CapePicture, replaces: String?) {
        signed(who, "cape", if (replaces == null) cape.hash else "${cape.hash} $replaces") {
            it.addProperty("hash", cape.hash)
            if (replaces != null) it.addProperty("replaces", replaces)
            HttpRequest.newBuilder(URI.create("$ADDRESS/v1/cape")).header("X-Who", it.toString()).PUT(HttpRequest.BodyPublishers.ofString(cape.data))
        }
    }

    /** The approved picture with that name. */
    fun cape(hash: String): CapePicture = picture(send(HttpRequest.newBuilder(URI.create("$ADDRESS/v1/cape/$hash")).GET()), hash)

    private fun picture(answer: JsonObject, hash: String): CapePicture {
        val data = answer.get("data")?.takeIf { !it.isJsonNull }?.asString ?: throw Refused("not found")
        return CapePicture(data).also { if (it.hash != hash) throw Refused("another picture") }
    }

    /**
     * What the author of the mod gave to a player, so the others see it. [images] and [gifs]: capes they can still send.
     * [capes]: the approved ones, which are theirs. [sent]: the last one they sent, if it isn't approved. [all]: the author.
     */
    class Access(val size: Boolean, val images: Int, val gifs: Int, val capes: Set<String>, val sent: String?, val rejected: Boolean, val all: Boolean) {
        fun canSend(moving: Boolean) = all || gifs > 0 || (images > 0 && !moving)
    }

    /** Null with a server from before there were accesses. */
    fun access(player: String): Access? {
        val o = send(HttpRequest.newBuilder(URI.create("$ADDRESS/v1/look/$player")).GET()).getAsJsonObject("access") ?: return null
        val sent = o.get("sent")?.takeIf { it.isJsonArray }?.asJsonArray
        return Access(
            o.get("size").asBoolean, o.get("images").asInt, o.get("gifs").asInt, o.getAsJsonArray("capes").map { it.asString }.toSet(),
            sent?.get(0)?.asString, sent?.get(1)?.asInt == 2, o.get("all")?.asBoolean == true,
        )
    }

    /** Somebody with access, for the author. [used]: their approved capes. */
    class Holder(val name: String, val size: Boolean, val images: Int, val gifs: Int, val used: Int)

    fun holders(who: Identity): List<Holder> = accessOrder(who, "list").getAsJsonArray("players").map { it.asJsonObject }
        .map { Holder(it.get("name").asString, it.get("size").asBoolean, it.get("images").asInt, it.get("gifs").asInt, it.get("used").asInt) }

    /** Gives or takes [what]: size, image, gif, or capes for the approved ones. */
    fun changeAccess(who: Identity, give: Boolean, player: UUID, name: String, what: String) {
        accessOrder(who, if (give) "give" else "take", "player" to player.toString(), "name" to name, "what" to what)
    }

    /** The page to give access from any browser, and the code that opens it. */
    val adminPage: String get() = "$ADDRESS/admin"
    fun adminCode(who: Identity): String = accessOrder(who, "code").get("code").asString
    fun closeAdmin(who: Identity) { accessOrder(who, "logout") }

    /** The server only listens to the author. */
    private fun accessOrder(who: Identity, what: String, vararg more: Pair<String, String>): JsonObject {
        val order = JsonObject().apply { addProperty("do", what); for ((key, value) in more) addProperty(key, value) }.toString()
        return signed(who, "access", order) {
            it.addProperty("order", order)
            HttpRequest.newBuilder(URI.create("$ADDRESS/v1/access")).POST(HttpRequest.BodyPublishers.ofString(it.toString()))
        }
    }

    /** A cape for the reviewers. [owner] is a player id. [replaces]: the cape it was before they adjusted it. */
    data class Review(val hash: String, val owner: String, val approved: Boolean, val replaces: String?)

    fun reviews(who: Identity): List<Review> = order(who, "list").getAsJsonArray("capes").map { it.asJsonArray }
        .map { Review(it[0].asString, it[1].asString, it[2].asBoolean, if (it.size() > 3 && !it[3].isJsonNull) it[3].asString else null) }.filter { isHash(it.hash) }

    fun reviewPicture(who: Identity, hash: String) = picture(order(who, "see", hash), hash)
    fun decide(who: Identity, review: Review, approve: Boolean) { order(who, if (approve) "approve" else "reject", review.hash, review.owner.takeIf { review.replaces != null }) }

    /** The server only listens to its reviewers. Here it only matters for showing the menu. */
    private fun order(who: Identity, what: String, hash: String? = null, owner: String? = null): JsonObject {
        val order = JsonObject().apply { addProperty("do", what); if (hash != null) addProperty("hash", hash); if (owner != null) addProperty("owner", owner) }.toString()
        return signed(who, "review", order) {
            it.addProperty("order", order)
            HttpRequest.newBuilder(URI.create("$ADDRESS/v1/review")).POST(HttpRequest.BodyPublishers.ofString(it.toString()))
        }
    }

    /** The dungeon data of a player, from the API of Hypixel. Null when they have none. */
    fun player(who: Identity, player: UUID): PlayerStats? {
        val answer = signed(who, "player", player.toString()) {
            it.addProperty("player", player.toString())
            HttpRequest.newBuilder(URI.create("$ADDRESS/v1/player")).POST(HttpRequest.BodyPublishers.ofString(it.toString()))
        }
        return answer.get("info")?.takeIf { it.isJsonObject }?.let { PlayerStats.read(it.asJsonObject) }
    }

    /** How many secrets each player has ever found. Without the ones Hypixel didn't answer. */
    fun secrets(who: Identity, players: Collection<UUID>): Map<UUID, Long> {
        val list = players.joinToString(",")
        val answer = signed(who, "secrets", list) {
            it.addProperty("players", list)
            HttpRequest.newBuilder(URI.create("$ADDRESS/v1/secrets")).POST(HttpRequest.BodyPublishers.ofString(it.toString()))
        }
        return answer.getAsJsonObject("secrets").entrySet().filter { !it.value.isJsonNull }.associate { (id, n) -> UUID.fromString(id) to n.asLong }
    }

    /** The account with that name. Asked to Mojang, like the game does: who joins your party may be in another lobby. */
    fun accountOf(name: String): UUID {
        val url = System.getProperty("tripleaddons.accounts") ?: "https://api.minecraftservices.com/minecraft/profile/lookup/name/"
        val req = HttpRequest.newBuilder(URI.create(url + name)).timeout(Duration.ofSeconds(8)).header("User-Agent", "TripleAddons").GET().build()
        val res = client.send(req, HttpResponse.BodyHandlers.ofString())
        if (res.statusCode() == 404 || res.statusCode() == 204) throw Refused("no account")
        if (res.statusCode() == 429) throw Refused("busy")
        if (res.statusCode() != 200) throw Refused("HTTP ${res.statusCode()}")
        return uuidOf(JsonParser.parseString(res.body()).asJsonObject.get("id").asString)
    }

    /** Mojang writes them without dashes. */
    internal fun uuidOf(plain: String): UUID = plain.replace("-", "").let { UUID(it.take(16).toULong(16).toLong(), it.drop(16).toULong(16).toLong()) }

    /** Sends [what] signed by the player. [request] gets who it is and the signature, as JSON. */
    private fun signed(who: Identity, kind: String, what: String, request: (JsonObject) -> HttpRequest.Builder): JsonObject {
        fun once(): JsonObject {
            val at = System.currentTimeMillis() + clockError
            val base64 = Base64.getEncoder()
            return send(request(JsonObject().apply {
                addProperty("uuid", who.uuid.toString())
                addProperty("at", at)
                addProperty("expiresAt", who.expiresAt)
                addProperty("publicKey", base64.encodeToString(who.publicKey))
                addProperty("keySignature", base64.encodeToString(who.keySignature))
                addProperty("signature", base64.encodeToString(sign(who.privateKey, signedText(who.uuid, at, what, kind))))
            }))
        }
        return try {
            once()
        } catch (e: Refused) {
            // The clock of this computer is wrong: now we know by how much
            if (e.reason != "clock") throw e
            once()
        }
    }

    /** The first line keeps it from being mistaken for a chat message, which is signed with the same key. */
    internal fun signedText(uuid: UUID, at: Long, what: String, kind: String = "look") = "TripleAddons $kind v1\n$uuid\n$at\n$what".toByteArray()

    private fun sign(key: PrivateKey, data: ByteArray): ByteArray =
        Signature.getInstance("SHA256withRSA").run { initSign(key); update(data); sign() }

    /** How the server calls a player: it never lists accounts. */
    fun playerId(uuid: UUID): String = hash("tripleaddons:$uuid")

    private fun hash(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(16).joinToString("") { "%02x".format(it) }

    private val HASH = Regex("[0-9a-f]{32}")
    /** The name of a picture, which is also the name of its file: never a path. */
    fun isHash(text: String) = HASH.matches(text)

    // ───────────────────────── A look as JSON ─────────────────────────

    fun write(name: NameLook?, cape: CustomCape.Shared?, size: OwnSize.Shared?): String {
        if (name == null && cape == null && size == null) return "null"
        val out = JsonObject()
        if (name != null) out.add("name", JsonObject().apply {
            val c = name.colors
            addProperty("mode", c.mode.coerceIn(0, 3))
            addProperty("color", c.solid and 0xFFFFFF)
            add("stops", JsonArray().apply { c.stops.forEach { add(it and 0xFFFFFF) } })
            addProperty("repeat", c.repeat)
            // Only when it is used, or changing class would send the same look again
            addProperty("classColor", if (c.mode == NameColors.CLASS) c.classColor and 0xFFFFFF else 0)
            addProperty("move", c.move.coerceIn(0, 3))
            addProperty("speed", c.speed.coerceIn(25, 300))
            addProperty("bold", name.bold)
            addProperty("italic", name.italic)
            addProperty("underline", name.underline)
            if (name.text != null) addProperty("text", name.text)
        })
        if (cape != null) out.add("cape", JsonObject().apply {
            addProperty("id", cape.key)
            if (cape.hash != null) addProperty("hash", cape.hash)
            addProperty("speed", cape.speed)
            addProperty("elytra", cape.elytra)
        })
        if (size != null) out.add("size", JsonObject().apply {
            addProperty("height", size.height)
            addProperty("width", size.width)
        })
        return out.toString()
    }

    /** What would break a line: control characters, § codes and the ones that turn the text around. */
    private val NOT_TEXT = Regex("[\\p{Cc}\\u2028\\u2029\\u202a-\\u202e\\u2066-\\u2069§]")

    /** Null for a deleted look. The parts this version doesn't know are left out, and the text of a name that isn't the one of the [maker]. */
    fun parse(json: JsonElement, maker: Boolean = false): Look? {
        if (!json.isJsonObject) return null
        val name = part(json, "name") { n ->
            fun int(key: String) = n.get(key).asInt
            fun on(key: String) = n.get(key)?.asBoolean == true
            val stops = n.getAsJsonArray("stops").map { it.asInt and 0xFFFFFF }.take(5)
            val mode = int("mode")
            val move = int("move")
            if (mode !in 0..3 || move !in 0..3 || stops.isEmpty()) null else NameLook(
                NameColors.Spec(mode, int("color") and 0xFFFFFF, stops, on("repeat"), int("classColor") and 0xFFFFFF, move, int("speed").coerceIn(25, 300)),
                on("bold"), on("italic"), on("underline"),
                if (maker) n.get("text")?.asString?.replace(NOT_TEXT, "")?.trim()?.take(CustomName.MAX_LENGTH)?.ifEmpty { null } else null,
            )
        }
        val cape = part(json, "cape") { c ->
            val id = c.get("id").asString
            val hash = if (id == CustomCape.OWN) c.get("hash").asString.takeIf(::isHash) else null
            if (hash == null && !CustomCape.isBuiltIn(id)) null
            else CustomCape.Shared(id, c.get("speed").asInt.coerceIn(25, 300), c.get("elytra")?.asBoolean == true, hash)
        }
        val size = part(json, "size") { s -> OwnSize.Shared(s.get("height").asInt.coerceIn(OwnSize.LIMITS), s.get("width").asInt.coerceIn(OwnSize.LIMITS)) }
        return Look(name, cape, size, part(json, "cape") { it.get("id").asString == "rejected" } == true)
    }

    private fun <T> part(json: JsonElement, key: String, read: (JsonObject) -> T?): T? =
        try { json.asJsonObject.getAsJsonObject(key)?.let(read) } catch (_: Exception) { null }
}
