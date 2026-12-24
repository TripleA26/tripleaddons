package dev.triplea.addons.feature

import com.google.gson.JsonElement
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.LookCache
import dev.triplea.addons.data.LookList
import dev.triplea.addons.data.LookServer
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.gui.ShareScreen
import dev.triplea.addons.mixin.MinecraftAccessor
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.DungeonState
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.entity.state.AvatarRenderState
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The colors of the name, the cape and the size of the players who also have the mod and share them, and yours for
 * them. Yours is only shared if you say so when the mod asks; theirs are off until you turn them on. The whole list is downloaded and
 * looked up here, so the server doesn't know who you play with.
 *
 * The name of the maker of the mod is apart: they can change what it says too, and it is seen unless you turn it off.
 */
object SharedLooks {

    private const val REFRESH_MS = 120_000L
    /** Your changes are sent once you stop making them. */
    private const val SETTLE_MS = 5_000L
    private const val MAX_WAIT_MS = 30 * 60_000L

    private val d get() = AddonsConfig.data

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "TripleAddons looks").apply { isDaemon = true } }

    private var ticks = 0

    fun init() {
        if (!LookServer.available) return
        Events.on<TickEvent> { if (++ticks % 20 == 0) second(it.mc) }
    }

    private fun second(mc: Minecraft) {
        ask(mc)
        share(mc)
        CapeReviews.second(mc)
        AccessNews.second(mc)
        if (d.sharing && mc.level != null && !mc.hasSingleplayerServer()) refreshAccess()
        if (d.seeLooks && mc.level != null && !mc.hasSingleplayerServer()) refresh()
        if (d.seeMaker && !d.seeLooks && mc.level != null && !mc.hasSingleplayerServer()) refreshMaker()
        if (d.seeLooks || d.seeMaker) learnNames(mc)
    }

    // ───────────────────────── Seeing the others ─────────────────────────

    private var looks: Map<String, LookServer.Look> = emptyMap()

    /** Only for the worker. */
    private val list by lazy {
        val file = FabricLoader.getInstance().configDir.resolve("tripleaddons").resolve("looks.json")
        LookList(LookCache(file, LookServer.ADDRESS), LookServer::changes, ::show)
    }
    private var nextRefresh = 0L
    private var failures = 0
    private var refreshing = false

    /** UUIDs already turned into the id of the server. */
    private val ids = HashMap<UUID, String>()

    /** Everyone whose name we have seen this session: the chat also has people who are in another lobby by now. */
    private val seen = HashMap<String, Seen>()

    private class Seen(val name: String, val uuid: UUID?) {
        val painted = if (uuid == null || uuidIsMaker(uuid)) PaintedName({ makerName()?.text ?: name }) { makerName() }
        else PaintedName({ name }) { lookOf(uuid)?.name }
    }

    // ───────────────────────── The maker of the mod ─────────────────────────

    private const val MAKER_REFRESH_MS = 15 * 60_000L

    /** You are the maker: what you write as your name is shared too. */
    val isMaker: Boolean by lazy { LookServer.available && uuidIsMaker(Minecraft.getInstance().user.profileId) }

    private fun uuidIsMaker(uuid: UUID) = uuid.version() == 4 && idOf(uuid) == LookServer.MAKER

    /** Known before seeing them, because they may write from another lobby. */
    private var maker = Seen("TripleA26", null)
    private var makerLook: LookServer.Look? = null
    private var nextMaker = 0L

    /** Their name now. Null = the normal one. */
    private fun makerName(): NameLook? = if (!d.seeMaker) null else (if (d.seeLooks) looks[LookServer.MAKER] else makerLook)?.name

    private fun refreshMaker() {
        val now = System.currentTimeMillis()
        if (isMaker || now < nextMaker) return
        nextMaker = now + MAKER_REFRESH_MS
        worker.execute {
            val result = runCatching { LookServer.makerLook() }
            Minecraft.getInstance().execute { result.onSuccess { makerLook = it } }
        }
    }

    private fun lookOf(uuid: UUID): LookServer.Look? {
        // Accounts have version 4; the NPCs of Hypixel don't
        if (!d.seeLooks || looks.isEmpty() || uuid.version() != 4) return null
        return looks[idOf(uuid)]
    }

    fun idOf(uuid: UUID): String {
        if (ids.size > 10_000) ids.clear()
        return ids.getOrPut(uuid) { LookServer.playerId(uuid) }
    }

    private fun learnNames(mc: Minecraft) {
        val me = mc.user.profileId
        for (info in mc.connection?.onlinePlayers ?: return) {
            val profile = info.profile
            if (profile.id() == me || maker.uuid == profile.id() || seen[profile.name()]?.uuid == profile.id()) continue
            if (uuidIsMaker(profile.id())) { maker = Seen(profile.name(), profile.id()); continue }
            if (lookOf(profile.id())?.name != null) seen[profile.name()] = Seen(profile.name(), profile.id())
        }
    }

    /** The name of another player with its colors, if it is one that shares them. */
    fun named(word: String): PaintedName? =
        if (word == maker.name) maker.painted.takeIf { !isMaker && makerName() != null }
        else if (!d.seeLooks || !d.seeLookNames) null else seen[word]?.takeIf { it.uuid?.let(::lookOf)?.name != null }?.painted

    private var failed = false

    /** Another player is about to be drawn. */
    @JvmStatic
    fun apply(entity: Entity, state: AvatarRenderState) {
        if (failed) return
        try {
            val look = lookOf(entity.uuid)
            if (d.seeLookCapes) look?.cape?.let { CustomCape.apply(state, it) }
            val tag = state.nameTag ?: return
            if (d.seeLookSizes) look?.size?.let { OwnSize.moveTag(state, it.height / 100f) }
            val name = entity.name.string
            // An NPC can have the name of a player
            if (look?.name != null || uuidIsMaker(entity.uuid)) named(name)?.let { state.nameTag = CustomName.overHead(tag, name, it) }
        } catch (t: Throwable) {
            failed = true
            System.err.println("[TripleAddons] Shared looks turned off because they failed: $t")
        }
    }

    /** The size of another player, if they share it. */
    fun sizeOf(state: AvatarRenderState): OwnSize.Shared? {
        if (!d.seeLooks || !d.seeLookSizes || looks.isEmpty()) return null
        val player = Minecraft.getInstance().level?.getEntity(state.id) as? Player ?: return null
        return if (player === Minecraft.getInstance().player) null else lookOf(player.uuid)?.size
    }

    /** Players in this server whose look you see. */
    fun around(): Int {
        val mc = Minecraft.getInstance()
        val me = mc.user.profileId
        return mc.connection?.onlinePlayers?.count { it.profile.id() != me && lookOf(it.profile.id()) != null } ?: 0
    }

    private fun refresh() {
        val now = System.currentTimeMillis()
        if (refreshing || now < nextRefresh) return
        refreshing = true
        worker.execute {
            val result = runCatching { list.update(System.currentTimeMillis()) }
            Minecraft.getInstance().execute {
                refreshing = false
                result.onSuccess {
                    failures = 0
                    seeProblem = ""
                }.onFailure {
                    failures++
                    seeProblem = "No connection"
                    if (failures == 1) System.err.println("[TripleAddons] Could not get the shared looks: $it")
                }
                nextRefresh = System.currentTimeMillis() + wait(failures, REFRESH_MS)
            }
        }
    }

    private fun show(list: Map<String, JsonElement>) {
        val read = HashMap<String, LookServer.Look>()
        for ((id, look) in list) LookServer.parse(look, id == LookServer.MAKER)?.let { read[id] = it }
        Minecraft.getInstance().execute { looks = read }
    }

    /** Longer each time it fails, so a server that is down isn't asked all the time. */
    private fun wait(failures: Int, first: Long) = (first shl failures.coerceIn(0, 10)).coerceAtMost(MAX_WAIT_MS)

    // ───────────────────────── What the others can see of yours ─────────────────────────

    /** Null until the server says it. */
    var access: LookServer.Access? = null
        private set
    private var nextAccess = 0L

    private var accessFailures = 0

    /** Often, so you know soon when you are given something. */
    private fun refreshAccess() {
        val now = System.currentTimeMillis()
        if (now < nextAccess) return
        nextAccess = now + wait(accessFailures, REFRESH_MS)
        val me = idOf(Minecraft.getInstance().user.profileId)
        worker.execute {
            val result = runCatching { LookServer.access(me) }
            Minecraft.getInstance().execute { result.onSuccess { accessFailures = 0; gotAccess(it) }.onFailure { accessFailures++ } }
        }
    }

    private fun gotAccess(new: LookServer.Access?) {
        val old = access
        access = new
        if (new == null) return
        AccessNews.update(new)
        // A cape the server didn't take for lack of access may get in now
        val hash = CustomCape.shared()?.hash ?: return
        if (hash in new.capes || hash == new.sent || !new.all && new.images + new.gifs == 0) return
        if (old == null || new.images > old.images || new.gifs > old.gifs) {
            d.lookOnServer.remove(Minecraft.getInstance().user.profileId.toString())
            retryAt = 0
            shareFailures = 0
        }
    }

    /** What the others see of you, in a couple of words. */
    fun accessStatus(): Pair<String, Boolean> {
        val a = access ?: return "Checking" to false
        if (a.all) return "Everything" to false
        val left = a.images + a.gifs
        return listOfNotNull(
            "Name", "size".takeIf { a.size }, "cape".takeIf { a.capes.isNotEmpty() },
            "$left cape${if (left == 1) "" else "s"} to send".takeIf { left > 0 },
        ).joinToString(", ") to false
    }

    // ───────────────────────── Sharing yours ─────────────────────────

    private var wanted = ""
    private var wantedAt = 0L
    private var retryAt = 0L
    private var shareFailures = 0
    private var sending = false

    private var seeProblem = ""
    private var shareProblem = ""

    private fun onServer() = d.lookOnServer[Minecraft.getInstance().user.profileId.toString()] ?: "null"

    // ───────────────────────── Asking before sharing ─────────────────────────

    /** Joining a server fills the chat, so it waits a bit. */
    private const val ASK_AFTER_S = 10

    private var secondsHere = 0
    /** Once each time you play, so leaving it for later doesn't bother you. */
    private var asked = false

    /** There is something the others would see, and you haven't said if you want that. */
    private fun shouldAsk() = LookServer.available && d.shareUnanswered && !DungeonState.inDungeon &&
        (CustomName.shared() != null || OwnSize.shared() != null || (ownFile() && d.shareCapeFile) || onServer() != "null")

    /** Asks in the chat who already had a look. Who has just made one is asked when they close the menu. */
    private fun ask(mc: Minecraft) {
        if (asked || mc.level == null || mc.hasSingleplayerServer() || mc.gui.screen() != null) { secondsHere = 0; return }
        if (++secondsHere < ASK_AFTER_S || !shouldAsk()) return
        asked = true
        Chat.clickable("Do you want other players with the mod to see your look? Nothing is sent until you choose.", Chat.Button("§b[Choose]", "/ta share", "What they see and what is sent"))
    }

    /** The /ta menu was closed. */
    fun askAfterMenu() {
        if (asked || !shouldAsk()) return
        asked = true
        Minecraft.getInstance().gui.setScreen(ShareScreen())
    }

    fun answer(share: Boolean) {
        d.shareLook = share
        d.shareAnswered = true
        AddonsConfig.save()
    }

    /** Your look is on the server, from now or from when nobody was asked. */
    fun isOnServer() = onServer() != "null"

    /** Sends your look when it isn't the one the server has, and deletes it when you stop sharing. */
    private fun share(mc: Minecraft) {
        // What was already there stays as it was until they answer
        if (d.shareUnanswered) return
        val cape = if (d.sharing) CustomCape.shared() else null
        if (d.sharing && cape == null && CustomCape.preparing) return
        val look = if (d.sharing) LookServer.write(CustomName.shared(), cape, OwnSize.shared()) else "null"
        val now = System.currentTimeMillis()
        if (look != wanted) { wanted = look; wantedAt = now; retryAt = 0; shareFailures = 0 }
        if (sending || look == onServer() || now - wantedAt < SETTLE_MS || now < retryAt) return
        sending = true
        val uuid = mc.user.profileId
        val picture = cape?.hash
        val before = CustomCape.sentBefore()
        val me = idOf(uuid)
        signed({ who ->
            if (!LookServer.save(who, look) && picture != null) {
                val mine = LookServer.access(me)?.capes.orEmpty()
                LookServer.saveCape(who, CustomCape.sentPicture(picture), before.lastOrNull { it in mine })
            }
        }) { sent(uuid, look, it.exceptionOrNull()) }
    }

    /** Does [action] in the background with the certificate that says who you are, and gives the result to the client thread. */
    fun <T> signed(action: (LookServer.Identity) -> T, done: (Result<T>) -> Unit) {
        val mc = Minecraft.getInstance()
        val uuid = mc.user.profileId
        (mc as MinecraftAccessor).`tripleAddons$certificates`().prepareKeyPair().orTimeout(30, TimeUnit.SECONDS).thenApplyAsync({ keys ->
            val pair = keys.orElseThrow { LookServer.Refused("no certificate") }
            val data = pair.publicKey().data()
            action(LookServer.Identity(uuid, data.expiresAt().toEpochMilli(), data.key().encoded, data.keySignature(), pair.privateKey()))
        }, worker).whenComplete { value, error ->
            mc.execute { done(if (error == null) Result.success(value) else Result.failure(error.cause ?: error)) }
        }
    }

    private fun sent(uuid: UUID, look: String, error: Throwable?) {
        sending = false
        val reason = (error as? LookServer.Refused)?.reason
        // Without access for the cape the rest is saved, and there is nothing to try again
        if (error == null || reason == "access") {
            shareFailures = 0
            shareProblem = if (error == null) "" else "No access for that cape"
            nextAccess = 0
            if (look == "null") d.lookOnServer.remove(uuid.toString()) else d.lookOnServer[uuid.toString()] = look
            AddonsConfig.save()
            return
        }
        shareFailures++
        retryAt = System.currentTimeMillis() + wait(shareFailures, 10_000)
        shareProblem = when (reason) {
            "wait" -> ""
            "blocked" -> "Your capes can't be shared"
            "picture" -> "Can't share that cape"
            "full" -> "Too many capes waiting"
            "old server" -> "The server is not updated"
            "no certificate", "expired", "certificate", "signature" -> "Restart the game"
            else -> "No connection"
        }
        if (shareFailures == 1) System.err.println("[TripleAddons] Could not share the look: ${reason ?: error}")
    }

    // ───────────────────────── For the menu ─────────────────────────

    /** How your look is doing, in a couple of words, and if it is a problem. */
    fun shareStatus(): Pair<String, Boolean> {
        val saved = onServer()
        return when {
            d.shareUnanswered -> "Not decided yet" to false
            wanted != saved && shareProblem.isNotEmpty() -> shareProblem to true
            !d.sharing -> (if (saved == "null") "Not shared" else "Deleting") to false
            wanted == "null" -> "Nothing to share" to false
            wanted == saved -> "Shared" to false
            else -> "Sending" to false
        }
    }

    fun seeStatus(): Pair<String, Boolean> = when {
        !d.seeLooks -> "Off" to false
        seeProblem.isNotEmpty() -> seeProblem to true
        else -> around().let { if (it == 1) "1 player" else "$it players" } to false
    }

    /** Your cape is a file of yours. */
    fun ownFile() = d.customCape && !d.cape.startsWith("mod:")

    /** How the file you wear is doing. */
    fun capeStatus(): Pair<String, Boolean> {
        val hash = CustomCape.shared()?.hash
        val a = access
        return when {
            !d.sharing || !d.shareCapeFile -> "Not shared" to false
            CustomCape.shareProblem.isNotEmpty() -> CustomCape.shareProblem to true
            CustomCape.preparing -> "Getting it ready" to false
            CustomCape.neverSent -> "Not sent yet" to false
            CustomCape.changedSinceSent -> "Changes not sent" to false
            hash != null && a != null && hash in a.capes -> "Approved" to false
            hash != null && a?.sent == hash -> if (a.rejected) "Not approved" to true else "Waiting for approval" to false
            shareProblem.isNotEmpty() -> shareProblem to true
            else -> "Sending" to false
        }
    }
}
