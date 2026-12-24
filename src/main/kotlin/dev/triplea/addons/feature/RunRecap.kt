package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.RunRecord
import dev.triplea.addons.data.RunStore
import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.dungeon.RunStats
import dev.triplea.addons.dungeon.SecretCounts
import dev.triplea.addons.dungeon.SecretTally
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.RunEndEvent
import dev.triplea.addons.event.RunStartEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.gui.RecapScreen
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.DungeonState
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import java.util.Locale
import java.util.UUID

/** What each player did, when the run ends: a line for each one in your chat, and a map with who cleared each room. */
object RunRecap {

    private val d get() = AddonsConfig.data

    /** What everyone had at the start. */
    private class Start {
        var command: Map<String, Long>? = null
        var api: Map<String, Long> = emptyMap()
        val accounts = HashMap<String, UUID>()
    }

    private var start = Start()
    private var last: RunRecord? = null

    fun init() {
        SecretCounts.init()
        Events.on<ChatEvent> {
            // Before the run starts: other mods ask the same when it does, and hide the answer from us
            if (it.text == "Starting in 2 seconds." && DungeonState.inDungeon && on()) askCommand(start)
        }
        Events.on<RunStartEvent> { if (!it.partial && on()) onStart() }
        Events.on<RunEndEvent> { onEnd(it.record) }
        Events.on<WorldChangeEvent> { start = Start() }
    }

    private fun on() = d.runRecap && d.runRecapSecrets

    private fun askCommand(s: Start) = SecretCounts.askCommand { if (it.isNotEmpty()) s.command = it }

    private fun onStart() {
        val s = start
        // The tab list takes a moment to have everybody
        SecretCounts.after(20) {
            if (s !== start) return@after
            s.accounts.putAll(SecretCounts.accounts(DungeonRun.names))
            SecretCounts.askApi(DungeonRun.names.toSet(), s.accounts) { s.api = it }
        }
        SecretCounts.after(120) { if (s === start && s.command == null) askCommand(s) }
    }

    private fun onEnd(run: RunRecord) {
        val s = start
        start = Start()
        if (!d.runRecap) return
        last = run
        if (run.split("end") == null) return // you left
        if (!on() || run.partial || (s.command == null && s.api.isEmpty())) return show(run)
        val names = run.team.map { it.name }.toSet()
        val tally = SecretTally(s.command.orEmpty(), s.api)
        var shown = false
        var command: Map<String, Long>? = if (s.command == null) emptyMap() else null
        var api: Map<String, Long>? = if (s.api.isEmpty()) emptyMap() else null

        fun ready(force: Boolean) {
            if (shown || (!force && (command == null || api == null))) return
            shown = true
            val found = tally.found(command.orEmpty(), api.orEmpty(), run.secretsFound)
            run.team.forEach { it.secrets = found[it.name] }
            if (found.isNotEmpty()) RunStore.update(run)
            show(run)
        }
        fun askApi(again: Boolean) {
            SecretCounts.askApi(names, s.accounts) { now ->
                // Hypixel hasn't saved the run yet
                val late = again && now.isNotEmpty() && run.secretsFound > 0 && now.all { s.api[it.key] == it.value }
                if (late) SecretCounts.after(120) { askApi(false) }
                else { api = now; ready(false) }
            }
        }
        if (command == null) SecretCounts.askCommand { command = it; ready(false) }
        if (api == null) askApi(true)
        SecretCounts.after(240) { ready(true) }
    }

    // ───────────────────────── Chat ─────────────────────────

    private fun show(run: RunRecord) {
        print(run)
        val mc = Minecraft.getInstance()
        if (d.runRecapOpen && run.rooms.isNotEmpty() && mc.gui.screen() == null) mc.gui.setScreen(RecapScreen(run))
    }

    private fun print(run: RunRecord) {
        val stats = RunStats(run)
        if (stats.players.isEmpty()) return
        val head = listOfNotNull(
            "§fRecap §7${run.floor}",
            "§f${stats.cleared.size} §7rooms".takeIf { stats.cleared.isNotEmpty() },
            "§b${secrets(run)} §7secrets".takeIf { run.secretsFound > 0 },
        ).joinToString(" §8· ")
        Chat.table(listOf(head to "") + stats.players.map { line(stats, it) to details(run, it) }, listOf(
            Chat.Button("§8[§aMap§8]", "/ta recap", "§7Who cleared each room"),
            Chat.Button("§8[§9Party§8]", "/ta recap party", "§7Send it to your party"),
        ))
    }

    fun secrets(run: RunRecord) = "${run.secretsFound}${if (run.secretsTotal > 0) "/${run.secretsTotal}" else ""}"

    private val COLORS = mapOf("Archer" to "§c", "Berserk" to "§6", "Healer" to "§d", "Mage" to "§b", "Tank" to "§a")

    private fun line(stats: RunStats, p: RunStats.Player): String {
        val m = p.mate
        val found = m.secrets
        return listOfNotNull(
            "${COLORS[m.clazz] ?: "§f"}${p.name}",
            "§f${p.count} §7${if (p.count == "1") "room" else "rooms"}",
            if (found == null) null else "${if (found > 0 && found == stats.mostSecrets) "§6" else "§b"}$found §7${if (found == 1) "secret" else "secrets"}",
            "§e${m.terminals} §7${if (m.terminals == 1) "terminal" else "terminals"}".takeIf { m.terminals > 0 },
            "§c${RunStats.plural(p.deaths.size, "death")}".takeIf { p.deaths.isNotEmpty() },
        ).joinToString(" §8· ")
    }

    private fun details(run: RunRecord, p: RunStats.Player): String {
        val out = ArrayList<String>()
        for (r in p.rooms) {
            val others = r.by - p.name
            out += "§f${RunStats.nameOf(r)} §7${time(r.tookMs)}" + if (others.isEmpty()) "" else " §8with ${others.joinToString(", ")}"
        }
        if (p.shared.isNotEmpty()) out.add(0, "§7Cleared §f${p.solo.size} §7alone and §f${p.shared.size} §7with others")
        if (p.mate.devices + p.mate.levers > 0) out += "§e${RunStats.plural(p.mate.devices, "device")}§7, §e${RunStats.plural(p.mate.levers, "lever")}"
        p.deaths.forEach { out += "§c${time(it.atMs)} §7${it.reason}" }
        average(run, p.name)?.let { out += "§7$it" }
        return out.joinToString("\n").ifEmpty { "§7Nothing to tell" }
    }

    fun time(ms: Long) = DungeonRun.formatTime(ms, false)

    /** How they usually do in this floor with you, this run apart. Null without other runs. */
    fun average(run: RunRecord, name: String): String? {
        val runs = RunStore.runs(run.floor).filter { it !== run && it.completed && !it.partial && it.rooms.isNotEmpty() }
            .map { r -> RunStats(r).players.firstOrNull { it.name == name } }.filterNotNull()
        if (runs.isEmpty()) return null
        fun one(v: Double) = String.format(Locale.ROOT, "%.1f", v)
        val secrets = runs.mapNotNull { it.mate.secrets }.takeIf { it.isNotEmpty() }?.let { " and ${one(it.average())} secrets" } ?: ""
        return "Usually ${one(runs.map { it.share }.average())} rooms$secrets (${RunStats.plural(runs.size, "run")})"
    }

    // ───────────────────────── Commands ─────────────────────────

    private fun lastRun(): RunRecord? = (last ?: RunStore.allRuns().filter { it.rooms.isNotEmpty() }.maxByOrNull { it.startedAt })
        .also { if (it == null) Chat.info("No recap yet: it needs a run with the recap on.") }

    fun openLast(parent: Screen? = null) {
        val run = lastRun() ?: return
        val mc = Minecraft.getInstance()
        // The chat closes after its command
        mc.schedule { mc.gui.setScreen(RecapScreen(run, parent)) }
    }

    fun printLast() { lastRun()?.let(::print) }

    fun toParty() {
        val stats = RunStats(lastRun() ?: return)
        val start = "${Chat.PARTY_PREFIX} "
        Chat.sendCommand("pc $start${RunStats.partyLine(stats, 250 - start.length)}")
    }
}
