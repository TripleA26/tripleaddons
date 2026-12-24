package dev.triplea.addons

import dev.triplea.addons.dungeon.SectionGates
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SectionGatesTest {

    private val g = SectionGates()

    private fun act(n: Int, of: Int, now: Double = 0.0, what: String = "activated a terminal") = g.chat("Someone $what! ($n/$of)", now)
    private fun state() = g.section to g.standing

    @Test
    fun `a real run`() {
        assertEquals(0 to 0, state())
        g.chat(SectionGates.START, 0.0)
        assertEquals(1 to 1, state())
        act(1, 7, what = "activated a lever"); act(2, 7)
        assertEquals(1, g.chat(SectionGates.DESTROYED, 60.0))
        assertEquals(1 to 0, state())
        (3..7).forEach { act(it, 7) }
        assertEquals(2 to 2, state())
        repeat(3) { act(1, 8, what = "completed a device") }
        g.chat("[BOSS] Goldor: I will replace that gate with a stronger one!", 0.0)
        (2..7).forEach { act(it, 8) }
        assertEquals(2 to 2, state())
        assertEquals(2, g.chat(SectionGates.DESTROYED, 500.0))
        act(8, 8)
        assertEquals(3 to 3, state())
        (1..6).forEach { act(it, 7) }
        assertEquals(3, g.chat(SectionGates.DESTROYED, 900.0))
        act(7, 7)
        assertEquals(4 to 0, state())
        (1..7).forEach { act(it, 7) }
        assertEquals(4 to 0, state())
        g.chat(SectionGates.END, 1300.0)
        assertEquals(0 to 0, state())
    }

    @Test
    fun `the gate is still up when the section is done`() {
        g.chat(SectionGates.START, 0.0)
        (1..7).forEach { act(it, 7, 100.0) }
        g.tick(140.0)
        assertEquals(1 to 1, state())
        g.tick(200.0)
        assertEquals(2 to 2, state())

        (1..8).forEach { act(it, 8, 300.0) }
        assertEquals(2, g.chat(SectionGates.DESTROYED, 320.0))
        assertEquals(3 to 3, state())

        // The next section answers before our 5 seconds end
        (1..7).forEach { act(it, 7, 400.0) }
        act(1, 7, 495.0)
        assertEquals(4 to 0, state())
        g.tick(600.0)
        assertEquals(4 to 0, state())
    }

    @Test
    fun `a gate destroyed ahead stays destroyed`() {
        g.chat(SectionGates.START, 0.0)
        g.chat(SectionGates.DESTROYED, 10.0)
        assertEquals(2, g.chat(SectionGates.DESTROYED, 20.0))
        (1..7).forEach { act(it, 7) }
        assertEquals(2 to 0, state())
    }

    @Test
    fun `nothing outside the terminals`() {
        assertEquals(0, g.chat(SectionGates.DESTROYED, 0.0))
        act(1, 7)
        assertEquals(0 to 0, state())
    }

    @Test
    fun `the gate is the biggest group of blocks`() {
        val gate = (90..110).flatMap { x -> (110..125).map { Triple(x, it, 122) } }
        assertEquals(listOf(90, 110, 122, 110, 125, 122), SectionGates.box(gate + Triple(95, 140, 115)))
        assertNull(SectionGates.box(gate.take(5)))
        assertNull(SectionGates.box(emptyList()))
    }
}
