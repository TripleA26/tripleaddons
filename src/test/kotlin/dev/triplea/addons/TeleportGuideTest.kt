package dev.triplea.addons

import dev.triplea.addons.dungeon.BlockRay
import dev.triplea.addons.dungeon.GyroClock
import kotlin.math.abs
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TeleportGuideTest {

    private fun walk(vararg v: Double): List<Triple<Int, Int, Int>> {
        val out = ArrayList<Triple<Int, Int, Int>>()
        BlockRay.first<Unit>(v[0], v[1], v[2], v[3], v[4], v[5]) { x, y, z -> out.add(Triple(x, y, z)); null }
        return out
    }

    @Test
    fun `goes straight along one axis, both ways`() {
        assertEquals((0..5).map { Triple(it, 70, -3) }, walk(0.5, 70.5, -2.5, 5.5, 70.5, -2.5))
        assertEquals((5 downTo 0).map { Triple(it, 70, -3) }, walk(5.5, 70.5, -2.5, 0.5, 70.5, -2.5))
    }

    @Test
    fun `never skips a block and ends in the last one`() {
        val r = java.util.Random(7)
        repeat(300) {
            val v = DoubleArray(6) { (r.nextDouble() - 0.5) * 80 }
            val path = walk(*v)
            for ((a, b) in path.zipWithNext()) {
                assertEquals(1, abs(a.first - b.first) + abs(a.second - b.second) + abs(a.third - b.third))
            }
            assertEquals(Triple(floor(v[0]).toInt(), floor(v[1]).toInt(), floor(v[2]).toInt()), path.first())
            assertEquals(Triple(floor(v[3]).toInt(), floor(v[4]).toInt(), floor(v[5]).toInt()), path.last())
        }
    }

    @Test
    fun `stops at the first block that counts`() {
        assertEquals(3, BlockRay.first(0.5, 0.5, 0.5, 9.5, 0.5, 0.5) { x, _, _ -> if (x >= 3) x else null })
        assertNull(BlockRay.first(0.5, 0.5, 0.5, 2.5, 0.5, 0.5) { x, _, _ -> if (x >= 3) x else null })
    }

    @Test
    fun `the action bar starts the cooldown once, also when it keeps saying it`() {
        val c = GyroClock()
        assertTrue(c.bar(1000, 30_000))
        // It stays for 8 seconds, and you click again meanwhile
        for (t in 2000L..9000L step 1000) { c.clicked(t - 100); assertFalse(c.bar(t, 30_000)) }
        assertEquals(22_000, c.left(9000))
        assertEquals(0, c.left(31_000))
        assertTrue(c.bar(31_050, 30_000))
        assertEquals(30_000, c.left(31_050))
    }

    @Test
    fun `an answer that comes late still counts`() {
        val c = GyroClock()
        c.clicked(0)
        for (i in 0..4) c.particle(2000L + i, 80.0, 30_000)
        assertEquals(30_000, c.left(2004))
        // The action bar comes after the particles: it's the same use
        assertFalse(c.bar(2300, 30_000))
        assertEquals(29_704, c.left(2300))
    }

    @Test
    fun `the server corrects the cooldown, never too short`() {
        val c = GyroClock()
        c.bar(100, 30_000)
        // 12 can be 12.9: what was counted is better if it fits
        c.clicked(17_200); assertFalse(c.told(17_300, 12))
        assertEquals(12_800, c.left(17_300))
        c.clicked(20_000); assertTrue(c.told(20_100, 20))
        assertEquals(21_000, c.left(20_100))
        // Marked as ready, but it wasn't
        c.reset()
        c.clicked(50_000); assertTrue(c.told(50_100, 0))
        assertEquals(1000, c.left(50_100))
        assertEquals(12, GyroClock.secondsTold("This ability is on cooldown for 12s."))
        assertNull(GyroClock.secondsTold("Party > Someone: This ability is on cooldown for 12s."))
    }

    @Test
    fun `two quick clicks are both answered`() {
        val c = GyroClock()
        c.clicked(0); c.clicked(150)
        c.bar(200, 30_000)
        assertTrue(c.told(350, 21))
        assertEquals(22_000, c.left(350))
    }

    @Test
    fun `the other ability of the wand doesn't count`() {
        val c = GyroClock()
        c.bar(0, 30_000)
        c.clicked(5000); c.otherClick()
        assertFalse(c.told(5100, 8))
        assertEquals(24_900, c.left(5100))
    }

    @Test
    fun `the sound of the rift starts the cooldown, only after your click`() {
        val c = GyroClock()
        assertFalse(c.sound(0, 30_000))
        c.clicked(1000)
        assertTrue(c.sound(1100, 30_000))
        // The rest of the answers are about the same use
        for (i in 0..4) assertFalse(c.particle(1150L + i, 80.0, 30_000))
        assertFalse(c.bar(1200, 30_000))
        // Somebody else's, while you click too early
        c.clicked(9000); assertFalse(c.sound(9100, 30_000))
        assertEquals(22_000, c.left(9100))
    }

    @Test
    fun `the particles of the rift count when they come together`() {
        val c = GyroClock()
        c.clicked(0)
        for (i in 0..5) c.particle(i * 10L, 70.0 + i, 30_000)
        assertEquals(0, c.left(60))
        for (i in 0..4) c.particle(100L + i, 80.0 + i * 0.001, 30_000)
        assertEquals(30_000, c.left(104))
        // A click too early, with the rift still there
        c.clicked(5000)
        for (i in 0..9) c.particle(5100L + i, 80.0, 30_000)
        assertEquals(25_004, c.left(5100))
    }

    @Test
    fun `mages wait less`() {
        assertEquals(30_000, GyroClock.cooldown(false, 50, true))
        assertEquals(15_000, GyroClock.cooldown(true, 50, false))
        assertEquals(7_500, GyroClock.cooldown(true, 50, true))
        assertEquals(42, GyroClock.roman("XLII"))
        assertEquals(50, GyroClock.roman("L"))
        assertEquals(39, GyroClock.roman("XXXIX"))
        assertEquals(27, GyroClock.roman("27"))
        assertEquals(0, GyroClock.roman(""))
    }
}
