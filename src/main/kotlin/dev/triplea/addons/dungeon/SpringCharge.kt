package dev.triplea.addons.dungeon

import kotlin.math.abs

/**
 * How high the Spring Boots would throw you, from the notes they play while you charge. No Minecraft classes, so it can
 * be tested alone.
 */
class SpringCharge {

    private var level = -1
    private var step = 0

    /** Blocks you would go up if you stopped sneaking now, 0 when there is no charge. */
    val height: Double get() = if (level < 0) 0.0 else HEIGHTS[level][step]

    /** It can't go any higher. */
    val full: Boolean get() = level == HEIGHTS.lastIndex

    /** A note of the boots. The pitch says how far the charge is, so a lost note is made up for at the next pitch. */
    fun note(pitch: Float): Boolean {
        val heard = PITCHES.indexOfFirst { abs(it - pitch) < 0.0005f }
        if (heard < 0 || heard < level) return false
        if (heard > level) { level = heard; step = 0 } else step = (step + 1).coerceAtMost(HEIGHTS[level].lastIndex)
        return true
    }

    fun reset() { level = -1; step = 0 }

    companion object {
        private val PITCHES = floatArrayOf(0.6984127f, 0.82539684f, 0.8888889f, 0.93650794f, 1.0476191f, 1.1746032f, 1.3174603f, 1.7777778f)

        /** Blocks for each note of each pitch. */
        private val HEIGHTS = arrayOf(
            doubleArrayOf(3.0, 6.5),
            doubleArrayOf(9.0, 11.5, 13.5, 16.0, 18.0, 19.0),
            doubleArrayOf(20.5, 22.5, 25.0, 26.5, 28.0, 29.0, 30.0, 31.0),
            doubleArrayOf(33.0, 34.0, 35.5, 37.0, 38.0, 39.5, 40.0),
            doubleArrayOf(41.0, 42.5, 43.5, 44.0, 45.0, 46.0, 47.0),
            doubleArrayOf(48.0, 49.0, 50.0, 51.0, 52.0, 53.0, 54.0, 55.0, 56.0, 56.0),
            doubleArrayOf(57.0, 58.0, 59.0, 60.0, 60.0),
            doubleArrayOf(61.0),
        )
        const val MAX = 61.0
    }
}
