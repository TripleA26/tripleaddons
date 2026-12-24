package dev.triplea.addons.dungeon

import dev.triplea.addons.data.RunRecord
import dev.triplea.addons.data.RunStore

/**
 * Personal bests of a floor, worked out from the saved run history (nothing extra is stored, so they can never get
 * out of sync with the runs, and deleting a run file resets them).
 *
 *  - PB run: your fastest completed run (late-join runs never count). Live splits compare against its split times.
 *  - Best segments ("gold" splits): the fastest you have ever done each part (Blood, Portal, Maxor...), from any run.
 *  - Sum of best: all best segments added up, the time you could do if every part went perfectly.
 */
object PersonalBests {

    class Bests(
        val floor: String,
        val pbRun: RunRecord?,
        /** Split key -> fastest duration of that segment (time since the split before it). */
        val bestSegments: Map<String, Long>,
        /** Split keys in run order (from the PB run, or the most complete run). */
        val order: List<String>,
        val labels: Map<String, String>,
        val completedRuns: Int,
        /** Runs that hold the PB or a best segment: deleting them would change your bests. */
        val keepRuns: Set<RunRecord> = emptySet(),
    ) {
        val pbMs: Long? get() = pbRun?.durationMs

        /** Cumulative time at a split if every segment up to it was your best one. */
        fun bestCumulative(key: String): Long? {
            var sum = 0L
            for (k in order) {
                sum += bestSegments[k] ?: return null
                if (k == key) return sum
            }
            return null
        }

        val sumOfBest: Long? get() = order.lastOrNull { it != "end" }?.let { bestCumulative(it) }
    }

    private val cache = HashMap<String, Bests>()

    fun of(floor: String): Bests = cache.getOrPut(floor.uppercase()) { compute(floor.uppercase()) }

    /** Call when a run of this floor was saved. */
    fun invalidate(floor: String) {
        cache.remove(floor.uppercase())
    }

    /** Segment durations of a run: key -> time since the split before it. */
    fun segments(splits: List<RunRecord.Split>): Map<String, Long> {
        val out = LinkedHashMap<String, Long>()
        var prev = 0L
        for (s in splits) {
            out[s.key] = (s.atMs - prev).coerceAtLeast(0L)
            prev = s.atMs
        }
        return out
    }

    /** Splits every completed run of the floor should have. */
    private fun expectedKeys(floor: String): List<String> {
        val f = DungeonFloor.parse(floor) ?: return emptyList()
        return listOf("blood", "watcher", "boss") + (BossPhases.of(f)?.phases?.map { "p.${it.key}" } ?: emptyList())
    }

    private fun eligible(r: RunRecord) = r.completed && !r.partial && r.durationMs > 0 && r.splits.isNotEmpty()

    private fun compute(floor: String): Bests {
        val runs = RunStore.runs(floor).filter(::eligible)
        // A run that missed a split (a chat line didn't arrive) can't be the PB: its times aren't comparable.
        // If no run has every split (e.g. Hypixel changed a boss line), fall back to all completed runs.
        val expected = expectedKeys(floor)
        val full = runs.filter { r -> expected.all { k -> r.split(k) != null } }
        val pb = full.ifEmpty { runs }.minByOrNull { it.durationMs }
        val template = pb ?: runs.maxByOrNull { it.splits.size }
        val order = template?.splits?.map { it.key }?.filter { it != "end" } ?: emptyList()
        val labels = template?.splits?.associate { it.key to it.label } ?: emptyMap()
        val expectedPrev = order.withIndex().associate { (i, k) -> k to order.getOrNull(i - 1) }

        val best = HashMap<String, Long>()
        val holder = HashMap<String, RunRecord>()
        for (r in runs) {
            var prevKey: String? = null
            var prevAt = 0L
            for (s in r.splits) {
                // Only count a segment when the run also has the split right before it,
                // otherwise it would cover two parts (a missed "Blood open" would make "Watcher" look slow or fast)
                if (s.key != "end" && s.key in expectedPrev && expectedPrev[s.key] == prevKey) {
                    val ms = (s.atMs - prevAt).coerceAtLeast(0L)
                    if (ms < (best[s.key] ?: Long.MAX_VALUE)) { best[s.key] = ms; holder[s.key] = r }
                }
                prevKey = s.key
                prevAt = s.atMs
            }
        }
        val keep = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<RunRecord, Boolean>())
        pb?.let { keep.add(it) }
        keep.addAll(holder.values)
        return Bests(floor, pb, best, order, labels, runs.size, keep)
    }
}
