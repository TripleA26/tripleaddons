package dev.triplea.addons

import dev.triplea.addons.feature.BeamFinder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

class BeamFinderTest {

    @Test
    fun `particles in a line are one beam`() {
        val f = BeamFinder<Int>()
        val beams = (0..20).map { f.add(it * 0.7, 70 + it * 0.1, it * -0.3, it / 10L, it) }
        assertEquals(1, beams.toSet().size)
        assertTrue(beams.last().found)
        assertEquals(14.0, beams.last().ex, 1e-9)
        assertEquals(21, beams.last().held.size)
    }

    @Test
    fun `two beams at once stay apart`() {
        val f = BeamFinder<Int>()
        val a = f.add(0.0, 70.0, 0.0, 0, null)
        val b = f.add(10.0, 70.0, 0.0, 0, null)
        for (i in 1..10) {
            assertEquals(a, f.add(0.0, 70.0, i * 0.8, i.toLong(), null))
            assertEquals(b, f.add(10.0, 70.0 + i * 0.8, 0.0, i.toLong(), null))
        }
        assertTrue(a.found && b.found)
        assertNotSame(a, b)
    }

    @Test
    fun `a firework is not a beam and comes back`() {
        val f = BeamFinder<Int>()
        val r = java.util.Random(4)
        repeat(40) { f.add(r.nextGaussian(), 70 + r.nextGaussian(), r.nextGaussian(), 0, it) }
        assertTrue(f.finished(50).isEmpty())
        val done = f.finished(500)
        assertFalse(done.any { it.found })
        assertEquals((0 until 40).toList(), done.flatMap { it.held }.sorted())
        assertTrue(f.finished(500).isEmpty())
    }

    @Test
    fun `a later shot is another beam`() {
        val f = BeamFinder<Int>()
        val first = (0..9).map { f.add(it * 0.5, 70.0, 0.0, 0, null) }.last()
        assertNotSame(first, f.add(5.0, 70.0, 0.0, 400, null))
    }
}
