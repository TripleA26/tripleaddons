package dev.triplea.addons

import dev.triplea.addons.util.TickMeter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TickMeterTest {

    private fun running(ticks: Int = 100) = TickMeter().also { m -> for (i in 1..ticks) m.tick(i * 50L) }

    @Test
    fun `steady server`() {
        val m = running()
        assertEquals(100, m.total)
        assertEquals(20.0, m.tps(5_000)!!, 0.3)
        assertEquals(0.5, m.ahead(5_025), 0.05)
    }

    @Test
    fun `the clock stops with the server and catches up`() {
        val m = running()
        assertEquals(2_000, m.silentMs(7_000))
        assertEquals(100, m.total)
        assertEquals(m.ahead(5_500), m.ahead(7_000))
        assertTrue(m.tps(7_000)!! < 13)
        assertTrue(m.tick(7_000))
        repeat(39) { m.tick(7_000) }
        assertEquals(140, m.total)
        assertTrue(m.ahead(7_000) in -6.0..1.0)
    }

    @Test
    fun `ticks that arrive in bunches don't move the time in jumps`() {
        val m = running()
        var last = m.total + m.ahead(5_000)
        for (now in 5_010L..9_000L step 10) {
            if (now % 150 == 0L) repeat(3) { m.tick(now) }
            val at = m.total + m.ahead(now)
            assertTrue(at - last in 0.0..0.6, "$last -> $at at $now")
            last = at
        }
    }

    @Test
    fun `extra packets aren't ticks`() {
        val m = TickMeter()
        val random = java.util.Random(1)
        for (i in 1..2_000) {
            m.tick(i * 50L)
            if (random.nextInt(5) == 0) m.tick(i * 50L + random.nextInt(50))
        }
        assertEquals(2_000.0, m.total.toDouble(), 5.0)
        assertTrue(m.extra > 300)
    }

    @Test
    fun `a slow server still shows with extra packets`() {
        val m = TickMeter()
        for (i in 1..1_000) {
            m.tick(i * 80L)
            if (i % 5 == 0) m.tick(i * 80L + 10)
        }
        assertTrue(m.tps(80_000)!! < 15.5, "${m.tps(80_000)}")
    }

    @Test
    fun `a freeze of the game is not lag, and a new world starts over`() {
        val m = running()
        m.forgive(8_000)
        assertEquals(10, m.silentMs(8_010))
        m.reset()
        assertEquals(0, m.silentMs(20_000))
        assertNull(m.tps(20_000))
    }
}
