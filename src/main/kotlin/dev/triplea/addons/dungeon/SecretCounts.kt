package dev.triplea.addons.dungeon

import dev.triplea.addons.data.LookServer
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.feature.SharedLooks
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.stripCodes
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.minecraft.client.Minecraft
import java.util.UUID

/** Reads the answer to /secretcount: a title and a line for you and each member of your co-op. */
class SecretReply {
    private var titled = false
    val counts = LinkedHashMap<String, Long>()

    /** True when the line was part of the answer. */
    fun line(text: String): Boolean {
        if (text == "Secret Counts:") { titled = true; return true }
        if (!titled) return false
        val (name, count) = LINE.matchEntire(text)?.destructured ?: return false
        counts[name] = count.toLong()
        return true
    }

    private companion object {
        val LINE = Regex("(\\w{1,16}): (\\d{1,12})")
    }
}

/** What everyone had when the run started. The two counts are different things, so each one only compares with itself. */
class SecretTally(private val command: Map<String, Long>, private val api: Map<String, Long>) {

    /**
     * What each one found, from what they have now. [team] is what the whole team found: a number over it is wrong.
     * With both counts, the bigger one: the other is late.
     */
    fun found(commandNow: Map<String, Long>, apiNow: Map<String, Long>, team: Int): Map<String, Int> {
        // The API can take a while to notice the run: then nobody has found anything, which can't be
        val old = team > 0 && apiNow.all { (name, n) -> n == api[name] }
        fun less(now: Map<String, Long>, before: Map<String, Long>) = now.mapNotNull { (name, n) ->
            before[name]?.let { name to n - it }?.takeIf { it.second in 0..(if (team > 0) team.toLong() else MAX) }
        }.associate { it.first to it.second.toInt() }
        val out = HashMap(less(commandNow, command))
        if (!old) less(apiNow, api).forEach { (name, n) -> out.merge(name, n, ::maxOf) }
        return out
    }

    private companion object { const val MAX = 300L }
}

/**
 * Asks how many secrets everyone has ever found: you and your co-op with the /secretcount command, whose answer is
 * hidden, and the rest of the party to the API of Hypixel through our server.
 */
object SecretCounts {

    private const val TIMEOUT = 80
    /** Ticks without another line: the answer is complete. */
    private const val QUIET = 10

    private var reply: SecretReply? = null
    private var left = 0
    private var done: (Map<String, Long>) -> Unit = {}
    private var unknown = false
    private val later = ArrayList<Pair<Int, () -> Unit>>()

    fun init() {
        ClientReceiveMessageEvents.ALLOW_GAME.register { message, overlay -> overlay || !onMessage(message.string.stripCodes()) }
        Events.on<TickEvent> { onTick() }
    }

    /** True when the message is the answer to the command, so it isn't shown. */
    private fun onMessage(text: String): Boolean {
        val r = reply ?: return false
        if (text.startsWith("Unknown command.") && "secretcount" in text) {
            unknown = true
            finish()
            return true
        }
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty() || !lines.all(r::line)) return false
        left = QUIET
        return true
    }

    private fun onTick() {
        val due = later.filter { it.first <= 0 }
        later.removeAll(due)
        for (i in later.indices) later[i] = later[i].first - 1 to later[i].second
        due.forEach { it.second() }
        if (reply != null && --left <= 0) finish()
    }

    /** Runs [action] after some ticks, also if the world changes. */
    fun after(ticks: Int, action: () -> Unit) { later.add(ticks to action) }

    private fun finish() {
        val counts = reply?.counts ?: return
        reply = null
        done(counts)
    }

    fun askCommand(done: (Map<String, Long>) -> Unit) {
        finish()
        if (unknown || Minecraft.getInstance().player == null) return done(emptyMap())
        this.done = done
        reply = SecretReply()
        left = TIMEOUT
        Chat.sendCommand("secretcount")
    }

    /** The accounts of the team that this game knows. */
    fun accounts(names: Set<String>): Map<String, UUID> {
        val mc = Minecraft.getInstance()
        val out = HashMap<String, UUID>()
        for (p in mc.connection?.onlinePlayers.orEmpty()) if (p.profile.name() in names && p.profile.id().version() == 4) out[p.profile.name()] = p.profile.id()
        for (p in mc.level?.players().orEmpty()) if (p.name.string in names && p.uuid.version() == 4) out[p.name.string] = p.uuid
        return out
    }

    /** [names] whose account isn't in [known] are asked to Mojang, and added to it. */
    fun askApi(names: Set<String>, known: MutableMap<String, UUID>, done: (Map<String, Long>) -> Unit) {
        if (!LookServer.available || names.isEmpty()) return done(emptyMap())
        val ids = HashMap(known)
        SharedLooks.signed({ who ->
            for (n in names) if (n !in ids) runCatching { ids[n] = LookServer.accountOf(n) }
            val asked = ids.filterKeys { it in names }.entries.take(5)
            val counts = if (asked.isEmpty()) emptyMap() else LookServer.secrets(who, asked.map { it.value })
            asked.mapNotNull { (n, id) -> counts[id]?.let { n to it } }.toMap()
        }) { result ->
            known.putAll(ids)
            result.onFailure { System.err.println("[TripleAddons] No secrets from the API: ${(it as? LookServer.Refused)?.reason ?: it}") }
            done(result.getOrDefault(emptyMap()))
        }
    }
}
