package dev.triplea.addons

import dev.triplea.addons.dungeon.RagnarockClock
import dev.triplea.addons.dungeon.RagnarockClock.Step
import dev.triplea.addons.dungeon.SpringCharge
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpringRagnarockTest {

    private val low = 0.6984127f
    private val second = 0.82539684f

    @Test
    fun `each note goes higher`() {
        val c = SpringCharge()
        assertEquals(0.0, c.height)
        val heights = listOf(low, low, second, second, second, second, second, second, 0.8888889f).map { c.note(it); c.height }
        assertEquals(listOf(3.0, 6.5, 9.0, 11.5, 13.5, 16.0, 18.0, 19.0, 20.5), heights)
    }

    @Test
    fun `a lost note is made up for at the next pitch, and it stays at the top`() {
        val c = SpringCharge()
        c.note(low)
        c.note(second)
        assertEquals(9.0, c.height)
        repeat(30) { c.note(1.7777778f) }
        assertEquals(SpringCharge.MAX, c.height)
        assertTrue(c.full)
        c.reset()
        assertEquals(0.0, c.height)
    }

    @Test
    fun `other sounds don't charge`() {
        val c = SpringCharge()
        assertFalse(c.note(1f))
        assertFalse(c.note(4.047619f))
        c.note(second)
        assertFalse(c.note(low))
        assertEquals(9.0, c.height)
    }

    private val lore = listOf("Damage: +200", "Strength: +255 (+30) (+20)", "", "After not taking damage for 3s, gain 1.5x this", "weapon's ❁ Strength for 10s.")
    private val axe = RagnarockClock.weapon(lore)!!

    @Test
    fun `reads the strength of the item`() {
        assertEquals(255, axe.strength)
        assertEquals(382, axe.gained)
        assertEquals(2000, RagnarockClock.weapon(listOf("Strength: +1,000", "gain 2x this weapon's"))!!.gained)
        assertNull(RagnarockClock.weapon(listOf("Damage: +200")))
    }

    @Test
    fun `a cast from start to end counts once`() {
        val c = RagnarockClock()
        assertEquals(Step.CASTING, c.bar("CASTING IN 3s", 0.0, axe))
        assertNull(c.bar("CASTING IN 2s", 20.0, axe))
        assertEquals(40.0, c.left(20.0))
        assertEquals(Step.ACTIVE, c.bar("CASTING", 60.0, axe))
        // Changing the item keeps the strength, and the text comes again and again
        for (t in 61..275) assertNull(c.bar("CASTING", t.toDouble(), axe))
        assertEquals(100.0, c.left(160.0))
        assertNull(c.step(260.0))
    }

    @Test
    fun `being hit cancels it`() {
        val c = RagnarockClock()
        c.bar("CASTING IN 3s", 0.0, axe)
        assertEquals(Step.CANCELLED, c.chat("Ragnarock was cancelled due to being hit!", 30.0))
        assertNull(c.bar("CANCELLED", 31.0, axe))
        assertEquals(Step.CASTING, c.bar("CASTING IN 3s", 32.0, axe))
    }

    @Test
    fun `nothing without the item`() {
        val c = RagnarockClock()
        assertNull(c.bar("CASTING IN 3s", 0.0, null))
        assertNull(c.bar("CASTING", 10.0, null))
        assertNull(c.howl(20.0, axe))
    }

    @Test
    fun `the howl only counts at the end of the cast`() {
        val c = RagnarockClock()
        c.bar("CASTING IN 3s", 0.0, axe)
        assertNull(c.howl(2.0, axe))
        assertEquals(Step.ACTIVE, c.howl(59.0, axe))
        assertNull(c.bar("CASTING", 60.0, axe))
    }
}
