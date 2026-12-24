package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import kotlin.math.abs
import kotlin.math.exp

/** "TripleAddons" in the chat, whoever writes it: its own colors, and a light that scrambles the letters it goes over. */
object BrandWord {

    private const val WORD = "TripleAddons"

    private val COLORS = listOf(0xFF6FD8, 0xB45CFF, 0x6A7BFF, 0xB45CFF, 0xFF6FD8)
    private const val LIGHT = 0xBFFFF6

    /** Seconds from one light to the next, and the ones it takes to cross the word. */
    private const val PERIOD = 3.6
    private const val CROSSING = 1.1

    /** The word with the capital letters it was written with. */
    private class Word(private val written: String) : PaintedName({ written }, { LOOK }) {
        override fun paint(n: Int, seconds: Double) = IntArray(n) { color(it, n, seconds) }
        override fun scrambled(letter: Int) = scrambled(letter, written.length, System.nanoTime() / 1e9)
    }

    private val LOOK = NameLook(NameColors.Spec(NameColors.FADE, COLORS[0], COLORS, false, 0, NameColors.SLIDE, 100), bold = true, italic = false, underline = false)

    private val words = HashMap<String, PaintedName>()

    fun painted(word: String): PaintedName? {
        if (!AddonsConfig.data.brandInChat || !word.equals(WORD, ignoreCase = true)) return null
        if (words.size > 50) words.clear()
        return words.getOrPut(word) { Word(word) }
    }

    /** Where the light is, in letters. Past the end of the word until the next one starts. */
    private fun light(n: Int, seconds: Double) = seconds % PERIOD / CROSSING * (n + 3) - 2

    /** Color (0xRRGGBB) of letter [i] of [n]. */
    internal fun color(i: Int, n: Int, seconds: Double): Int {
        val place = (i / n.toDouble() + seconds * 0.35) % 1.0
        val base = NameColors.ramp(COLORS, place)
        val behind = light(n, seconds) - i
        // It comes suddenly and goes away slowly
        val glow = if (behind < 0) exp(-behind * behind * 2) else exp(-behind / 2.5)
        return NameColors.mix(base, LIGHT, glow.coerceIn(0.0, 1.0))
    }

    /** The letter is another one right now: the two under the light. */
    internal fun scrambled(i: Int, n: Int, seconds: Double) = abs(light(n, seconds) - i - 0.5) < 1
}
