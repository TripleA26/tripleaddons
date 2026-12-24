package dev.triplea.addons

import dev.triplea.addons.feature.BrandWord
import kotlin.test.Test
import kotlin.test.assertTrue

class BrandWordTest {

    @Test
    fun `the light scrambles every letter once and leaves the word readable`() {
        val n = 12
        val frames = (0 until 360).map { it / 100.0 }
        for (i in 0 until n) assertTrue(frames.any { BrandWord.scrambled(i, n, it) }, "letter $i")
        assertTrue(frames.all { t -> (0 until n).count { BrandWord.scrambled(it, n, t) } <= 2 })
        assertTrue(frames.count { t -> (0 until n).none { BrandWord.scrambled(it, n, t) } } > 200)
    }
}
