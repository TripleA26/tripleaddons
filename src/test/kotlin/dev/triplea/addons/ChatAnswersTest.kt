package dev.triplea.addons

import dev.triplea.addons.data.RunRecord
import dev.triplea.addons.feature.ChatAnswers
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals

class ChatAnswersTest {

    private val hour = 3_600_000L
    private val now = 10 * 24 * hour + 12 * hour

    private fun run(floor: String, at: Long, seconds: Int, vararg team: String) = RunRecord().also { r ->
        r.floor = floor
        r.startedAt = at
        r.durationMs = seconds * 1000L
        r.completed = true
        r.team = team.map { RunRecord.Teammate(it) }.toMutableList()
    }

    private val runs = listOf(
        run("M7", now - 30 * hour, 330, "Me", "Bob"),
        run("F7", now - 2 * hour, 300, "Me", "Bob"),
        run("F7", now - hour, 320, "Me", "Ann"),
        run("F7", now - 3 * hour, 310, "Me", "bob"),
    )

    @Test fun runsOfToday() {
        assertEquals("3 runs today: F7 x3 (avg 5:10)", ChatAnswers.today(runs, now, ZoneOffset.UTC))
        assertEquals("No runs today", ChatAnswers.today(runs, now + 48 * hour, ZoneOffset.UTC))
    }

    @Test fun runsTogether() {
        assertEquals("3 runs with Bob, mostly F7, best 5:00", ChatAnswers.together(runs, "Bob"))
        assertEquals("No runs with Carl yet", ChatAnswers.together(runs, "Carl"))
    }
}
