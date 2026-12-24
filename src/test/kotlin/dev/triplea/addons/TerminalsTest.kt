package dev.triplea.addons

import dev.triplea.addons.dungeon.MelodyMessage
import dev.triplea.addons.dungeon.TermItem
import dev.triplea.addons.dungeon.TerminalSession
import dev.triplea.addons.dungeon.TerminalSimulator
import dev.triplea.addons.dungeon.TerminalType
import dev.triplea.addons.dungeon.Terminals
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TerminalsTest {

    private val catalog = ('A'..'Z').flatMap { c -> listOf("one", "two").map { TermItem("${c.lowercase()}_$it", "$c$it") } }

    @Test
    fun `titles of hypixel`() {
        assertEquals(TerminalType.PANES, Terminals.identify("Correct all the panes!")?.type)
        assertEquals("S", Terminals.identify("What starts with: 'S'?")?.arg)
        assertEquals("LIGHT BLUE", Terminals.identify("Select all the LIGHT BLUE items!")?.arg)
        assertNull(Terminals.identify("Croesus"))
        for (t in TerminalType.entries) {
            val m = TerminalSimulator.random(t, Random(3))
            assertEquals(m, Terminals.identify(Terminals.titleOf(m)))
        }
    }

    @Test
    fun `following the solution solves every terminal`() {
        for (type in TerminalType.entries) repeat(200) { seed ->
            val rnd = Random(seed)
            val sim = TerminalSimulator(TerminalSimulator.random(type, rnd), rnd, catalog)
            val s = TerminalSession(sim.match, 0)
            var clicks = 0
            while (!sim.solved) {
                val v = assertNotNull(Terminals.read(sim.match, sim.items.toList(), s.view?.goal ?: -1))
                s.update(v, 0)
                if (type == TerminalType.MELODY) {
                    if (v.at == v.target) { assertTrue(sim.click((v.active + 1) * 9 + 7, false)); clicks++ } else sim.beat()
                    continue
                }
                val i = if (type == TerminalType.NUMBERS) s.need.indexOf(s.next) else s.need.indexOfFirst { it != 0 }
                val right = s.need[i] < 0
                assertTrue(s.click(i, right, 0, true), "$type $seed")
                assertTrue(sim.click(v.slot(i), right), "$type $seed")
                clicks++
                assertTrue(clicks < 60)
            }
            assertEquals(s.total, clicks, "$type takes the clicks it said")
        }
    }

    @Test
    fun `same color never needs more than two clicks in a slot`() {
        for (a in 0..4) for (b in 0..4) assertTrue(abs(Terminals.clicks(a, b)) <= 2)
        assertEquals(1, Terminals.clicks(4, 0))
        assertEquals(-1, Terminals.clicks(0, 4))
    }

    @Test
    fun `the legit version sends a wrong click and the cheater one doesn't`() {
        val sim = TerminalSimulator(Terminals.Match(TerminalType.NUMBERS), Random(1), catalog)
        val s = TerminalSession(sim.match, 0)
        s.update(Terminals.read(sim.match, sim.items.toList()), 0)
        val second = s.need.indexOf(2)
        assertFalse(s.click(second, false, 10, stopWrong = true))
        assertTrue(s.click(second, false, 10, stopWrong = false))
        assertEquals(1, s.next, "it doesn't count as done")
        assertEquals(second, s.wrong?.slot, "and it still turns red")
    }

    @Test
    fun `a lost click comes back and a good one stays`() {
        val rnd = Random(1)
        val sim = TerminalSimulator(Terminals.Match(TerminalType.NUMBERS), rnd, catalog)
        fun read() = Terminals.read(sim.match, sim.items.toList())
        val s = TerminalSession(sim.match, 0)
        s.update(read(), 0)
        val first = s.need.indexOf(1)
        assertFalse(s.click(s.need.indexOf(2), false, 10, true), "out of order")
        assertTrue(s.click(first, false, 10, true))
        assertEquals(2, s.next)
        s.update(read(), 100)
        assertEquals(2, s.next, "still waiting for the server")
        s.update(read(), 1_000)
        assertEquals(1, s.next, "the server never got it")
        assertTrue(s.click(first, false, 1_000, true))
        sim.click(read()!!.slot(first), false)
        s.update(read(), 1_100)
        s.update(read(), 5_000)
        assertEquals(2, s.next)
    }

    @Test
    fun `two fast clicks on the same slot`() {
        val m = Terminals.Match(TerminalType.SAME_COLOR)
        fun view(first: String) = Terminals.read(m, List(45) { i ->
            val grid = i / 9 in 1..3 && i % 9 in 3..5
            TermItem("${if (!grid) "black" else if (i == 12) first else "green"}_stained_glass_pane")
        }, 2)
        val s = TerminalSession(m, 0)
        s.update(view("orange"), 0)
        assertEquals(2, s.need[0])
        s.click(0, false, 1, true); s.click(0, false, 2, true)
        assertEquals(0, s.need[0])
        s.update(view("yellow"), 50)
        assertEquals(0, s.need[0], "the server only answered the first one")
        s.update(view("green"), 90)
        assertEquals(0, s.left)
    }

    @Test
    fun `an item that always shines stays clicked once the items come again`() {
        val m = Terminals.Match(TerminalType.STARTS_WITH, "N")
        val v = Terminals.read(m, List(45) { TermItem("x", if (it == 10) "Nether Star" else "Dirt") })
        val s = TerminalSession(m, 0)
        s.update(v, 0)
        s.click(0, false, 1, true)
        s.update(v, 50, again = true) { it == 0 }
        s.update(v, 5_000)
        assertEquals(0, s.left)
    }

    @Test
    fun `waits for the items`() {
        val m = Terminals.Match(TerminalType.PANES)
        assertNull(Terminals.read(m, List(45) { if (it == 11) null else TermItem("red_stained_glass_pane") }))
        assertNull(Terminals.read(m, emptyList()))
    }

    @Test
    fun `numbers with seven columns`() {
        val v = Terminals.read(Terminals.Match(TerminalType.NUMBERS), List(36) { i ->
            val grid = i / 9 in 1..2 && i % 9 in 1..7
            TermItem(if (grid) "red_stained_glass_pane" else "black_stained_glass_pane", "", if (grid) (i / 9 - 1) * 7 + i % 9 else 1)
        })!!
        assertEquals(14, v.need.count { it > 0 })
        assertEquals(10, v.slot(0))
    }

    @Test
    fun `melody message`() {
        assertEquals("Melody 33%", MelodyMessage.fill("Melody {percent}", 1, 3))
        assertEquals("[##-] 2/3, 1 left", MelodyMessage.fill("[bar] {done}, {left} left".replace("[bar]", "{bar}"), 2, 3))
        assertEquals("100%", MelodyMessage.fill("{percent}", 3, 3))
        assertEquals("Melody ", MelodyMessage.clean("Melody {percent"))
        assertEquals("Melody {done}", MelodyMessage.clean("Melody {done}"))
    }
}
