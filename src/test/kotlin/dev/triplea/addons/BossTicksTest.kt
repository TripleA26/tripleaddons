package dev.triplea.addons

import dev.triplea.addons.dungeon.BossTicks
import dev.triplea.addons.dungeon.BossTicks.Timer
import dev.triplea.addons.dungeon.Relic
import dev.triplea.addons.dungeon.RelicRace
import dev.triplea.addons.util.WorldTicks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BossTicksTest {

    @Test
    fun `a whole boss`() {
        val b = BossTicks()
        b.chat("[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE!", 100.0)
        Timer.entries.forEach { assertNull(b.left(it, 101.0)) }
        b.chat("[BOSS] Storm: Pathetic Maxor, just like expected.", 1000.0)
        assertEquals(15.0, b.left(Timer.PAD, 1105.0))
        assertEquals(415.0, b.left(Timer.LIGHTNING, 1105.0))
        b.chat("[BOSS] Storm: I should have known that I stood no chance.", 2000.0)
        Timer.entries.filter { it != Timer.TERMINALS }.forEach { assertNull(b.left(it, 2001.0)) }
        assertEquals(63.0, b.left(Timer.TERMINALS, 2001.0))
        b.chat("[BOSS] Goldor: Who dares trespass into my domain?", 2064.0)
        assertEquals(60.0, b.left(Timer.GOLDOR, 2064.0))
        assertEquals(1.0, b.left(Timer.GOLDOR, 2064.0 + 60 * 25 + 59))
        b.chat("The Core entrance is opening!", 4000.0)
        assertNull(b.left(Timer.GOLDOR, 4001.0))
    }

    @Test
    fun `only the first call of Storm is the pillar`() {
        val b = BossTicks()
        b.chat("[BOSS] Storm: THUNDER LET ME BE YOUR CATALYST!", 0.0, 62)
        assertEquals(52.0, b.left(Timer.PILLAR, 10.0))
        assertEquals(62, b.length(Timer.PILLAR))
        b.chat("[BOSS] Storm: ENERGY HEED MY CALL!", 100.0, 62)
        assertNull(b.left(Timer.PILLAR, 101.0))
    }

    @Test
    fun `the time of the world removes the ticks counted by mistake`() {
        val w = WorldTicks()
        var time = 5_000L
        w.sync(time)
        repeat(30) {
            repeat(21) { w.tick() } // one too many each second
            time += 20
            w.sync(time)
        }
        assertTrue(w.count - 600 in -1..1, "${w.count}")
    }

    @Test
    fun `a world with the time stopped changes nothing`() {
        val w = WorldTicks()
        repeat(20) {
            repeat(20) { w.tick() }
            w.sync(6_000)
        }
        assertEquals(400, w.count)
    }

    @Test
    fun `a jump in the time of the world changes nothing`() {
        val w = WorldTicks()
        var time = 0L
        repeat(10) {
            repeat(20) { w.tick() }
            time += if (it == 6) 5_000 else 20
            w.sync(time)
        }
        assertEquals(200, w.count)
    }

    @Test
    fun `relics from the death of Necron to the cauldron`() {
        val r = RelicRace()
        r.necronDied(1000)
        assertEquals(1061, r.spawnAt)
        assertTrue(r.chat("Triple picked the Corrupted Green Relic!", 1070))
        val e = assertNotNull(r.placed(Relic.GREEN, 1111))
        assertEquals(41, e.took)
        assertEquals(9, r.pickupDelay(e))
        assertNull(r.placed(Relic.GREEN, 1112))
        assertNull(r.placed(Relic.RED, 1112)) // nobody has picked it up
    }

    @Test
    fun `each cauldron is only of its relic`() {
        for (a in Relic.entries) for (b in Relic.entries) {
            val (x, _, z) = a.cauldron
            assertEquals(a == b, b.atCauldron(x + 0.5, z + 0.5), "$a $b")
        }
        assertEquals(Relic.BLUE, Relic.of("Corrupted Blue Relic"))
        assertNull(Relic.of("Wither Relic"))
    }
}
