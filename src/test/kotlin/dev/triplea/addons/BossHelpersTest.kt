package dev.triplea.addons

import dev.triplea.addons.dungeon.BearClock
import dev.triplea.addons.dungeon.LividColor
import dev.triplea.addons.dungeon.LividPicker
import dev.triplea.addons.dungeon.LividShield
import dev.triplea.addons.dungeon.ReviveTimers
import dev.triplea.addons.dungeon.ThornHits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BossHelpersTest {

    @Test
    fun `the red ceiling before the clones is not an answer`() {
        val p = LividPicker()
        repeat(400) { assertNull(p.pick(LividColor.RED, 1)) }
        // Clones out, the color comes a moment later
        repeat(5) { assertNull(p.pick(LividColor.RED, 9)) }
        assertEquals(LividColor.LIME, p.pick(LividColor.LIME, 9))
    }

    @Test
    fun `red is the answer when it stays red with the clones out`() {
        val p = LividPicker()
        repeat(LividPicker.RED_WAIT) { assertNull(p.pick(LividColor.RED, 9)) }
        assertEquals(LividColor.RED, p.pick(LividColor.RED, 9))
    }

    @Test
    fun `counts down from the last lantern and learns the time`() {
        val c = BearClock()
        c.update(0, 24, 25, false)
        assertNull(c.left(0))
        c.update(10, 25, 25, false)
        assertEquals(68f, c.left(10))
        assertEquals(8f, c.left(70))
        assertTrue(c.update(73, 25, 25, true)) // 63 ticks
        assertEquals(67f, c.delay)
        assertNull(c.left(74))
        // Next round
        c.update(200, 0, 25, false)
        c.update(300, 25, 25, false)
        assertEquals(67f, c.left(300))
    }

    @Test
    fun `a ring that was already full gives no time`() {
        val c = BearClock()
        c.update(5, 25, 25, false)
        assertNull(c.left(6))
        c.update(9, 25, 25, true)
        assertEquals(BearClock.DELAY, c.delay)
    }

    @Test
    fun `gives up if the bear never comes`() {
        val c = BearClock()
        c.update(0, 29, 30, false)
        c.update(1, 30, 30, false)
        assertEquals(0f, c.left(80))
        assertNull(c.left(200))
    }

    private fun ThornHits.hold(bar: Float, master: Boolean) = (1..10).count { update(bar, master) }

    @Test
    fun `last bear comes once, with one hit left`() {
        for (master in listOf(false, true)) {
            val total = ThornHits.total(master)
            val h = ThornHits()
            for (left in total downTo 0) {
                // The bar slides past the values in between
                h.update((left + 0.6f) / total, master)
                assertEquals(if (left == 1) 1 else 0, h.hold(left / total.toFloat(), master), "$left of $total")
                assertEquals(left, h.left)
            }
        }
    }

    @Test
    fun `the bar filling up at the start is not a hit`() {
        val h = ThornHits()
        var alerts = 0
        for (i in 0..40) if (h.update(i / 40f, false)) alerts++
        alerts += h.hold(1f, false)
        assertEquals(0, alerts)
        assertEquals(4, h.left)
    }

    @Test
    fun `health from the name tag`() {
        assertEquals("4.2M", LividColor.healthIn("§d﴾ §d§lLivid§r §a4.2M§c❤ §d﴿"))
        assertEquals("7M", LividColor.healthIn("﴾ Livid 7M❤ ﴿"))
        assertEquals("350M", LividColor.healthIn("§5﴾ §5§lLivid§r §e350M§f/§a600M§c❤ §5﴿"))
        assertNull(LividColor.healthIn("Livid"))
    }

    @Test
    fun `each terracotta has its own time`() {
        val t = ReviveTimers<String>()
        assertTrue(t.died("a", 100, 300f))
        assertTrue(t.died("b", 160, 300f))
        assertFalse(t.died("a", 170, 300f)) // same pot sent again
        assertEquals(200f, t.left("a", 200, 300f))
        assertEquals(260f, t.left("b", 200, 300f))
        assertEquals(290, t.potGone("a", 390, 300f))
        assertNull(t.potGone("a", 391, 300f))
        assertEquals(setOf("b"), t.pots)
        t.dropLate(600, 300f)
        assertTrue(t.pots.isEmpty())
    }

    @Test
    fun `the time stays when the pot goes away early`() {
        val t = ReviveTimers<String>()
        t.died("a", 100, 300f)
        assertEquals(60, t.potGone("a", 160, 300f))
        assertNull(t.potGone("a", 170, 300f)) // only told once
        assertEquals(230f, t.left("a", 170, 300f))
        assertFalse(t.died("a", 180, 300f))
        assertTrue(t.died("a", 420, 300f)) // died again in the same place
        assertEquals(300f, t.left("a", 420, 300f))
    }

    @Test
    fun `learns the revive time, close to the usual one`() {
        assertEquals(300f, ReviveTimers.known(0f, 300f))
        assertEquals(300f, ReviveTimers.known(202f, 300f)) // saved by 0.35.0 from a pot that went away early
        assertEquals(306f, ReviveTimers.known(306f, 300f))
        assertEquals(302f, ReviveTimers.learn(300f, 310, 300f), 0.01f)
        assertEquals(300f, ReviveTimers.learn(300f, 200, 300f))
    }

    @Test
    fun `Livid can be hurt 17 seconds after his first line`() {
        val s = LividShield()
        s.chat("[BOSS] Livid: I respect you for making it to here, but I'll be your undoing.", 50.0)
        assertNull(s.left(50.0))
        s.chat(LividShield.START, 100.0)
        assertEquals(340.0, s.left(100.0))
        assertEquals(1.0, s.left(439.0))
        assertNull(s.left(440.0))
    }
}
