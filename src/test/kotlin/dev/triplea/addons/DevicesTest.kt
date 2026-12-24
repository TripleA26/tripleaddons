package dev.triplea.addons

import dev.triplea.addons.dungeon.I4Board
import dev.triplea.addons.dungeon.SimonSays
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DevicesTest {

    private val ss = SimonSays()

    private fun stage(vararg places: Int, skip: Boolean = true) {
        ss.buttons(false, 0.0)
        places.forEach { ss.lantern(it, skip) }
        ss.buttons(true, 0.0)
    }

    @Test
    fun `each stage has its own order`() {
        stage(5)
        assertEquals(listOf(5), ss.left)
        ss.clicked(5)
        assertEquals(emptyList(), ss.left)
        stage(5, 9)
        assertEquals(listOf(5, 9), ss.left)
        ss.clicked(9)
        assertEquals(listOf(5, 9), ss.left, "a wrong click of yours doesn't count")
        ss.clicked(5); ss.wentIn(5)
        assertEquals(listOf(9), ss.left, "the answer of the server isn't a second click")
        ss.wentIn(9)
        assertEquals(emptyList(), ss.left)
        stage(5, 9, 2)
        assertEquals(listOf(5, 9, 2), ss.left, "three lanterns are only a skip at the start")
    }

    @Test
    fun `clicks before the buttons are there don't count`() {
        ss.lantern(5, true)
        ss.clicked(5)
        assertEquals(listOf(5), ss.left)
    }

    @Test
    fun `a skip leaves the first one out`() {
        stage(1, 2, 3)
        assertEquals(listOf(2, 3), ss.left)
        ss.clicked(2)
        assertEquals(listOf(3), ss.left)
        ss.clicked(3)
        stage(2, 3, 4)
        assertEquals(listOf(2, 3, 4), ss.left)
    }

    @Test
    fun `lanterns between the clicks of a skip still count`() {
        ss.start(100.0); ss.lantern(1, true)
        ss.start(104.0); ss.lantern(2, true)
        ss.start(108.0); ss.lantern(3, true)
        ss.buttons(true, 130.0)
        assertTrue(ss.skippedStart)
        assertEquals(listOf(2, 3), ss.left)
        ss.start(135.0)
        assertEquals(emptyList(), ss.left, "with the buttons there, it's a new start")
        ss.lantern(7, true); ss.buttons(true, 150.0)
        assertFalse(ss.skippedStart)
        assertEquals(listOf(7), ss.left)
    }

    @Test
    fun `a teammate starts it again with a skip`() {
        stage(4); ss.wentIn(8); ss.buttons(false, 200.0)
        ss.start(205.0)
        listOf(1, 2, 3).forEach { ss.lantern(it, true) }
        ss.buttons(true, 230.0)
        assertEquals(listOf(2, 3), ss.left)
    }

    @Test
    fun `the first button pressed corrects a skip`() {
        stage(1, 2, 3)
        ss.clicked(1)
        assertEquals(listOf(2, 3), ss.left)
        ss.reset()
        stage(1, 2, 3, skip = false)
        assertEquals(listOf(1, 2, 3), ss.left)
        ss.wentIn(2)
        assertEquals(listOf(3), ss.left)
    }

    @Test
    fun `it broke when nothing lights up again`() {
        assertFalse(ss.broke(500.0))
        stage(5)
        assertFalse(ss.broke(500.0))
        ss.buttons(false, 500.0)
        assertFalse(ss.broke(510.0))
        ss.lantern(5, true); ss.lantern(6, true)
        assertFalse(ss.broke(530.0))
        ss.buttons(true, 540.0); ss.buttons(false, 600.0)
        assertTrue(ss.broke(620.0))
        assertEquals(emptyList(), ss.left)
        assertFalse(ss.broke(700.0))
    }

    private val i4 = I4Board()

    @Test
    fun `places of the wall`() {
        assertEquals(0, I4Board.at(64, 130))
        assertEquals(5, I4Board.at(68, 128))
        assertEquals(8, I4Board.at(68, 126))
        assertNull(I4Board.at(65, 130))
        assertNull(I4Board.at(62, 130))
        for (b in 0 until I4Board.BLOCKS) assertEquals(b, I4Board.at(I4Board.x(b), I4Board.y(b)))
    }

    @Test
    fun `aims between two blocks that are left`() {
        i4.emerald(0, true)
        assertEquals(listOf(0, 1), i4.aim?.hits)
        i4.gone(0, true)
        i4.emerald(1, true)
        assertEquals(listOf(1, 2), i4.aim?.hits, "0 is already hit")
        i4.emerald(4, true)
        assertEquals(setOf(0, 1), i4.hit, "the next one can come before the old one goes")
        i4.gone(1, true)
        assertEquals(4, i4.target)
    }

    @Test
    fun `next is where most blocks are left`() {
        for (b in listOf(0, 1, 2, 3)) { i4.emerald(b, true); i4.gone(b, true) }
        i4.emerald(4, true)
        assertEquals(listOf(4, 5), i4.aim?.hits)
        assertEquals(listOf(7, 8), i4.next?.hits)
        for (b in listOf(4, 5, 6, 7, 8)) { i4.emerald(b, true); i4.gone(b, true) }
        assertNull(i4.next)
        assertEquals(9, i4.hit.size)
    }

    @Test
    fun `one arrow aims at the block`() {
        i4.emerald(4, false)
        assertEquals(66.5 to 128.5, i4.aim?.let { it.x to it.y })
        assertEquals(1, i4.next?.hits?.size)
    }

    @Test
    fun `a block already hit means it started again`() {
        i4.emerald(0, true); i4.emerald(1, true); i4.emerald(0, true)
        assertEquals(emptySet(), i4.hit)
        assertEquals(0, i4.target)
    }

    @Test
    fun `the three arrows of the terminator hit both blocks`() {
        // From the plate, 14.5 blocks away from the wall, with the arrows five degrees apart
        for (a in I4Board.aims(true)) {
            val yaw = Math.atan((a.x - 63.5) / 14.5)
            val sides = listOf(-5.0, 5.0).map { 63.5 + 14.5 * Math.tan(yaw + Math.toRadians(it)) }
            assertEquals(a.hits.map { I4Board.x(it) }, sides.map { Math.floor(it).toInt() })
        }
        assertEquals(0.6, I4Board.lift(14.5, 2.0), 0.15)
    }
}
