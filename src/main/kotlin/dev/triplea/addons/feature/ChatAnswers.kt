package dev.triplea.addons.feature

import dev.triplea.addons.data.RunRecord
import dev.triplea.addons.dungeon.DungeonRun.formatTime
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What the chat commands say about your runs. Only plain text from the data it gets, so it can be tested without the game. */
object ChatAnswers {

    private fun time(ms: Long) = formatTime(ms, decimals = false)
    private fun many(n: Int, what: String) = if (n == 1) "1 $what" else "$n ${what}s"
    private fun RunRecord.timed() = completed && !partial && durationMs > 0

    fun today(runs: List<RunRecord>, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val day = LocalDate.ofInstant(Instant.ofEpochMilli(now), zone)
        val mine = runs.filter { it.completed && LocalDate.ofInstant(Instant.ofEpochMilli(it.startedAt), zone) == day }
        if (mine.isEmpty()) return "No runs today"
        val floors = mine.groupBy { it.floor }.entries.sortedByDescending { it.value.size }.take(3).joinToString(", ") { (floor, list) ->
            val times = list.filter { it.timed() }.map { it.durationMs }
            "$floor x${list.size}" + if (times.isEmpty()) "" else " (avg ${time(times.average().toLong())})"
        }
        return "${many(mine.size, "run")} today: $floors"
    }

    /** The runs you have done with [name]. */
    fun together(runs: List<RunRecord>, name: String): String {
        val shared = runs.filter { r -> r.team.any { it.name.equals(name, ignoreCase = true) } }
        if (shared.isEmpty()) return "No runs with $name yet"
        val (floor, list) = shared.groupBy { it.floor }.maxBy { it.value.size }
        val best = list.filter { it.timed() }.minOfOrNull { it.durationMs }
        return "${many(shared.size, "run")} with $name, mostly $floor" + (best?.let { ", best ${time(it)}" } ?: "")
    }
}
