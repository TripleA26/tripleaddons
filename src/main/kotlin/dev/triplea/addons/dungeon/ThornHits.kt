package dev.triplea.addons.dungeon

import kotlin.math.roundToInt

/** Bow hits Thorn has left, from his boss bar: every hit takes the same part of it, a quarter in F4 and a sixth in M4. */
class ThornHits {

    /** Hits left, or -1 before the bar has been seen. */
    var left = -1
        private set

    private var candidate = -1
    private var sameFor = 0

    fun reset() {
        left = -1
        candidate = -1
        sameFor = 0
    }

    /** Once per tick with the bar from 0 to 1. True when a hit has just left him with one. */
    fun update(progress: Float, master: Boolean): Boolean {
        val now = (progress * total(master)).roundToInt()
        // The bar slides to its new value, and fills up when he appears
        if (now != candidate) { candidate = now; sameFor = 0 }
        if (++sameFor < STEADY || now == left) return false
        val before = left
        left = now
        return now == 1 && before > 1
    }

    companion object {
        const val STEADY = 4
        fun total(master: Boolean) = if (master) 6 else 4
    }
}
