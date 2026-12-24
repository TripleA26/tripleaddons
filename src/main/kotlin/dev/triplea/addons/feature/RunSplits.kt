package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.RunRecord
import dev.triplea.addons.data.RunStore
import dev.triplea.addons.dungeon.DungeonFloor
import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.dungeon.DungeonRun.formatTime
import dev.triplea.addons.dungeon.PersonalBests
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.RunEndEvent
import dev.triplea.addons.event.RunStartEvent
import dev.triplea.addons.event.SplitEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.DungeonState
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs

/**
 * Live splits with your personal bests, like a speedrun timer:
 *
 *   Blood open   1:04.2  -2.8      green = ahead of your PB, red = behind, gold = best segment ever
 *   Portal       2:41.0  +1.2
 *   Maxor        3:10.5            (running: shows the delta only once you are behind)
 *   Storm        4:02.0            (gray = PB time of the splits still to come)
 *
 * Compares against your PB run (or, with "compare: best segments", against your sum of best). At the end of the run it
 * prints a short summary in your chat (only you see it): time vs PB, new PB, gold splits.
 * Everything comes from the local run history, see [PersonalBests].
 */
object RunSplits : HudElement("run_splits", "Run splits", 0.01f, 0.36f) {

    override fun isEnabled() = AddonsConfig.data.splitsHud


    private const val GREEN = "§a"
    private const val RED = "§c"
    private const val GOLD = "§6"
    private const val GRAY = "§7"
    private const val DARK = "§8"

    /** Bests of the floor being played, taken at the start so the run compares against what you had before it. */
    private var bests: PersonalBests.Bests? = null

    fun init() {
        HudManager.register(this)
        Events.on<RunStartEvent> { bests = PersonalBests.of(it.floor.id) }
        Events.on<SplitEvent> { onSplit(it) }
        Events.on<RunEndEvent> { onRunEnd(it.record) }
    }

    private val compareBestSegments get() = AddonsConfig.data.splitsCompare == 1

    /** Time to compare a split against: PB run's split, or the sum of best segments up to it. */
    private fun target(b: PersonalBests.Bests, key: String): Long? =
        if (compareBestSegments) b.bestCumulative(key) else b.pbRun?.split(key)?.atMs

    private fun delta(ms: Long): String {
        val sign = if (ms < 0) "-" else "+"
        val a = abs(ms)
        return if (a >= 60_000) sign + formatTime(a) else sign + "%.1f".format(a / 1000.0)
    }

    /** Segment of [split] in the current run, null if the split before it is missing. */
    private fun segmentOf(splits: List<RunRecord.Split>, index: Int): Long? {
        val prevAt = if (index == 0) 0L else splits[index - 1].atMs
        return splits[index].atMs - prevAt
    }

    private fun isGold(b: PersonalBests.Bests, splits: List<RunRecord.Split>, index: Int): Boolean {
        val s = splits[index]
        val best = b.bestSegments[s.key] ?: return false
        val prevKey = splits.getOrNull(index - 1)?.key
        if (b.order.indexOf(s.key) != (prevKey?.let { b.order.indexOf(it) + 1 } ?: 0)) return false
        val seg = segmentOf(splits, index) ?: return false
        return seg < best
    }

    private fun onSplit(e: SplitEvent) {
        if (!AddonsConfig.data.splitsChat || e.split.key == "end") return
        val b = bests ?: return
        val t = target(b, e.split.key) ?: return
        val splits = DungeonRun.splits
        val i = splits.indexOfFirst { it.key == e.split.key }
        val gold = i >= 0 && isGold(b, splits, i)
        val d = e.split.atMs - t
        val color = if (gold) GOLD else if (d <= 0) GREEN else RED
        Chat.line("§f${e.split.label} §7${formatTime(e.split.atMs)} $color${delta(d)}${if (gold) " §6✦" else ""}")
    }

    override fun shouldShow() = AddonsConfig.data.splitsHud && DungeonState.inDungeon && DungeonRun.floor != null

    override fun lines(example: Boolean): List<String> {
        val floor = DungeonRun.floor
        if (floor == null || DungeonRun.state == DungeonRun.State.IDLE) return if (example) exampleLines() else emptyList()
        val b = bests ?: PersonalBests.of(floor.id).also { bests = it }
        val splits = DungeonRun.splits.filter { it.key != "end" }
        val elapsed = DungeonRun.elapsedMs
        val out = ArrayList<String>()
        val title = (if (floor.master) "§c§l" else "§b§l") + floor.id
        val vs = when {
            DungeonRun.partial -> " §8late join, not compared"
            b.pbRun == null -> " §8no PB yet"
            compareBestSegments -> " §8vs best segments"
            else -> " §8vs PB ${formatTime(b.pbMs ?: 0)}"
        }
        out.add(title + vs)

        // Reached splits in their real order, then the ones still to come in the PB's order
        val ordered = splits.map { it.key } + b.order.filter { k -> splits.none { it.key == k } }

        var nextShown = false
        for (key in ordered) {
            val i = splits.indexOfFirst { it.key == key }
            val label = splits.getOrNull(i)?.label ?: b.labels[key] ?: key
            val t = if (DungeonRun.partial) null else target(b, key)
            if (i >= 0) {
                val s = splits[i]
                val d = t?.let { s.atMs - it }
                val gold = !DungeonRun.partial && isGold(b, DungeonRun.splits, DungeonRun.splits.indexOf(s))
                val dText = d?.let { " " + (if (gold) GOLD else if (it <= 0) GREEN else RED) + delta(it) } ?: ""
                out.add("§f$label §7${formatTime(s.atMs)}$dText")
            } else if (!nextShown && DungeonRun.running) {
                // The split running right now: live time, and the delta once you are behind
                nextShown = true
                val d = t?.let { elapsed - it }
                val dText = if (d != null && d > 0) " $RED${delta(d)}" else ""
                out.add("§e$label §f${formatTime(elapsed)}$dText")
            } else {
                out.add("$DARK$label $GRAY${t?.let { formatTime(it) } ?: "-"}")
            }
        }
        if (DungeonRun.running && ordered.isEmpty()) out.add("§e${DungeonRun.currentLabel} §f${formatTime(elapsed)}")
        b.sumOfBest?.let { if (AddonsConfig.data.splitsShowSumOfBest) out.add("${DARK}Sum of best $GRAY${formatTime(it)}") }
        return out
    }

    private fun exampleLines() = listOf(
        "§c§lM7 §8vs PB 6:12.4",
        "§fBlood open §71:04.2 §a-2.8",
        "§fWatcher clear §71:58.9 §6-4.1",
        "§fBoss entry §72:20.3 §c+1.2",
        "§eMaxor §f2:51.0",
        "${DARK}Storm ${GRAY}3:44.1",
        "${DARK}Terminals ${GRAY}4:31.7",
        "${DARK}Sum of best ${GRAY}5:58.3",
    )

    private fun onRunEnd(r: RunRecord) {
        val before = bests
        bests = null
        PersonalBests.invalidate(r.floor)
        if (!AddonsConfig.data.splitsSummary || !r.completed || r.partial) return
        val floorName = DungeonFloor.parse(r.floor)?.displayName ?: r.floor
        val old = before?.pbMs
        val golds = if (before == null) 0 else r.splits.indices.count { i -> r.splits[i].key != "end" && isGold(before, r.splits, i) }
        val head = when {
            old == null -> "§aFirst saved run on $floorName: §f${formatTime(r.durationMs)}"
            r.durationMs < old -> "§6§lNEW PB! §r§e$floorName §f${formatTime(r.durationMs)} §a${delta(r.durationMs - old)}"
            else -> "§7$floorName §f${formatTime(r.durationMs)} §c${delta(r.durationMs - old)} §7vs PB"
        }
        val extra = buildList {
            r.score?.let { add("§7Score §f$it${r.rank?.let { rk -> " ($rk)" } ?: ""}") }
            if (golds > 0) add("§6$golds best split${if (golds == 1) "" else "s"}")
            if (r.deaths.isNotEmpty()) add("§c${r.deaths.size} death${if (r.deaths.size == 1) "" else "s"}")
        }
        Chat.line(head)
        if (extra.isNotEmpty()) Chat.line(extra.joinToString(" §8· "))
    }

    // --- commands -----------------------------------------------------------------------------------------------

    /** Floor for a command: the one typed, the one you are in, or the last one you played. */
    private fun floorFor(arg: String?): String? {
        if (arg != null) return DungeonFloor.parse(arg)?.id
        DungeonState.dungeonFloor?.let { return it.id }
        return RunStore.counts().keys.maxByOrNull { id -> RunStore.runs(id).lastOrNull()?.startedAt ?: 0L }
    }

    /** /ta pb [floor] */
    fun printPb(arg: String?): Int {
        val floor = floorFor(arg) ?: return Chat.error("Unknown floor. Use E, F1-F7 or M1-M7.").let { 0 }
        val b = PersonalBests.of(floor)
        val pb = b.pbRun ?: return Chat.info("No completed runs saved on $floor yet.").let { 1 }
        val date = SimpleDateFormat("dd/MM/yyyy").format(Date(pb.startedAt))
        Chat.info("§lPB $floor §r§f${formatTime(pb.durationMs)} §7($date, ${b.completedRuns} runs)")
        val segs = PersonalBests.segments(pb.splits)
        for (s in pb.splits) {
            if (s.key == "end") continue
            val seg = segs[s.key] ?: 0L
            val best = b.bestSegments[s.key]
            val goldText = if (best != null && best < seg) " §8(best §6${formatTime(best)}§8)" else ""
            Chat.line("§f${s.label} §7${formatTime(s.atMs)} §8· ${formatTime(seg)}$goldText")
        }
        b.sumOfBest?.let { Chat.line("§7Sum of best §6${formatTime(it)} §8(${delta(it - pb.durationMs)} vs PB)") }
        return 1
    }

    /** /ta runs [floor] */
    fun printRuns(arg: String?): Int {
        if (arg == null && DungeonState.dungeonFloor == null) {
            val counts = RunStore.counts()
            if (counts.isEmpty()) return Chat.info("No runs saved yet.").let { 1 }
            Chat.info("Saved runs: " + counts.entries.joinToString(" §8· ") { "§f${it.key} §7${it.value}" })
        }
        val floor = floorFor(arg) ?: return Chat.error("Unknown floor. Use E, F1-F7 or M1-M7.").let { 0 }
        val runs = RunStore.runs(floor)
        if (runs.isEmpty()) return Chat.info("No runs saved on $floor yet.").let { 1 }
        val pb = PersonalBests.of(floor).pbMs
        val fmt = SimpleDateFormat("dd/MM HH:mm")
        Chat.info("§lLast runs on $floor §r§7(${runs.size} saved)")
        runs.takeLast(10).reversed().forEach { r ->
            val status = when {
                !r.completed -> "§cfailed/left"
                r.partial -> "§8late join"
                pb != null && r.durationMs == pb -> "§6PB"
                pb != null -> "§7${delta(r.durationMs - pb)}"
                else -> ""
            }
            val score = r.score?.let { " §7$it${r.rank?.let { rk -> " $rk" } ?: ""}" } ?: ""
            val deaths = if (r.deaths.isNotEmpty()) " §c☠${r.deaths.size}" else ""
            Chat.line("§8${fmt.format(Date(r.startedAt))} §f${formatTime(r.durationMs)} $status$score$deaths")
        }
        return 1
    }
}
