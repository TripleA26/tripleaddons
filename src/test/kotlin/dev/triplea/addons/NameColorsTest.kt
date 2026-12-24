package dev.triplea.addons

import dev.triplea.addons.feature.CustomName
import dev.triplea.addons.feature.NameColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NameColorsTest {

    private val stops = listOf(0xFF0000, 0x00FF00, 0x0000FF)

    private fun spec(mode: Int = NameColors.FADE, repeat: Boolean = false, move: Int = NameColors.STILL) =
        NameColors.Spec(mode, 0x3FB8AF, stops, repeat, 0x00AA00, move, 100)

    @Test
    fun `the fade takes the whole name however long it is`() {
        for (n in listOf(3, 16, 32)) {
            assertEquals(0xFF0000, NameColors.at(0, n, 5.0, spec()))
            assertEquals(0x0000FF, NameColors.at(n - 1, n, 5.0, spec()))
        }
        assertEquals(0x00FF00, NameColors.at(1, 3, 0.0, spec()))
        assertEquals(0xFF0000, NameColors.at(0, 1, 0.0, spec()))
    }

    @Test
    fun `a repeated fade goes and comes back`() {
        val s = spec(repeat = true)
        assertEquals(0x0000FF, NameColors.at(7, 32, 0.0, s))
        assertEquals(0xFF0000, NameColors.at(14, 32, 0.0, s))
    }

    @Test
    fun `every mode gives a color at any time`() {
        for (mode in 0..3) for (move in 0..3) for (t in 0..200) for (i in 0 until 12) {
            assertTrue(NameColors.at(i, 12, t * 0.37, spec(mode, t % 2 == 0, move)) in 0..0xFFFFFF)
        }
    }

    private fun find(text: String) = CustomName.names(text) { word -> word.takeIf { it == "Ana" } }.map { it.first.first }

    @Test
    fun `only whole names`() {
        assertEquals(listOf(6), find("[MVP] Ana: hi"))
        assertEquals(emptyList(), find("Anastasia, xAna, Ana_2"))
        assertEquals(listOf(0, 9), find("Ana, and Ana"))
        assertEquals(listOf(2), find("§aAna"))
    }
}
