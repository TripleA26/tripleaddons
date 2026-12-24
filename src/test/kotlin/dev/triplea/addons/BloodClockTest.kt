package dev.triplea.addons

import dev.triplea.addons.dungeon.BloodClock
import dev.triplea.addons.gui.LeapMenu
import kotlin.test.Test
import kotlin.test.assertEquals

class BloodClockTest {

    @Test
    fun `first wave waits for the floor time and for the Watcher's line`() {
        assertEquals(420, BloodClock.firstWave(7, handleAt = 280, now = 300))
        // Later he moves in steps of 3 s
        assertEquals(480, BloodClock.firstWave(7, handleAt = 400, now = 410))
        assertEquals(540, BloodClock.firstWave(5, handleAt = 440, now = 450))
        assertEquals(540, BloodClock.firstWave(5, handleAt = 490, now = 500))
        assertEquals(600, BloodClock.firstWave(5, handleAt = 491, now = 500))
        // Not said yet: at least the time he needs after saying it
        assertEquals(420, BloodClock.firstWave(7, handleAt = -1, now = 100))
        assertEquals(480, BloodClock.firstWave(7, handleAt = -1, now = 400))
    }

    @Test
    fun `class levels in normal numbers`() {
        assertEquals("42", LeapMenu.number("XLII"))
        assertEquals("50", LeapMenu.number("L"))
        assertEquals("29", LeapMenu.number("XXIX"))
        assertEquals(null, LeapMenu.number(""))
    }

    @Test
    fun `everyone in the corner of their class`() {
        val order = listOf("Archer", "Berserk", "Healer", "Tank", "Mage")
        // You are the Tank
        assertEquals(listOf<Int?>(3, 2, 1, 0), LeapMenu.corners(listOf("Mage", "Healer", "Berserk", "Archer"), order))
        // You are the Mage: the Tank is there
        assertEquals(listOf<Int?>(3, 2, 1, 0), LeapMenu.corners(listOf("Tank", "Healer", "Berserk", "Archer"), order))
        // You are the Healer: the Mage takes that corner
        assertEquals(listOf<Int?>(3, 2, 1, 0), LeapMenu.corners(listOf("Tank", "Mage", "Berserk", "Archer"), order))
        // Two Mages, and somebody missing
        assertEquals(listOf<Int?>(0, 1, 2, null), LeapMenu.corners(listOf("Mage", "Mage", "Healer"), order))
    }

    @Test
    fun `time left of a head`() {
        fun left(elapsed: Float, travelled: Double) =
            BloodClock.landsIn(42f, elapsed, BloodClock.behind(42f, 11.7, elapsed, travelled))
        assertEquals(42f, left(0f, 0.0))
        assertEquals(21f, left(21f, 5.85), 0.1f)
        // A position that arrives a bit late or early doesn't move the time
        assertEquals(21f, left(21f, 5.0), 0.1f)
        assertEquals(21f, left(21f, 6.4), 0.1f)
        // It stopped for 10 ticks
        assertEquals(21f, left(31f, 5.85), 0.1f)
        // Seen when it had already done half of the way
        assertEquals(16f, left(5f, 7.243), 0.1f)
    }
}
