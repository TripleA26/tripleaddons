/*
 * Bear spawn time from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/F4Features.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.dungeon

import kotlin.math.abs
import kotlin.math.max

/**
 * When the next Spirit Bear appears. The ring of blocks around Thorn's arena turns from coal to sea lanterns with each
 * kill, and the bear comes a fixed time after the last one. Times are server ticks.
 */
class BearClock(var delay: Float = DELAY) {

    private var fullAt = NEVER
    private var last = -1
    private var came = false

    fun reset() {
        fullAt = NEVER
        last = -1
        came = false
    }

    /** [lit] lanterns out of [total], and whether a bear that wasn't there before has appeared. True if [delay] changed. */
    fun update(tick: Int, lit: Int, total: Int, newBear: Boolean): Boolean {
        val before = last
        last = lit
        if (lit < total) {
            fullAt = NEVER
            came = false
            return false
        }
        // Already full the first time it's seen: there is no way to know since when
        if (before in 0 until total) { fullAt = tick; came = false }
        if (!newBear || came) return false
        came = true
        if (fullAt == NEVER) return false
        val took = tick - fullAt
        if (abs(took - DELAY) > MARGIN) return false
        delay = delay * 0.8f + took * 0.2f
        return true
    }

    /** Ticks until the bear, 0 if it's due, or null when it isn't on its way. */
    fun left(tick: Int): Float? {
        if (fullAt == NEVER || came) return null
        val left = delay - (tick - fullAt)
        return if (left < -GIVE_UP) null else max(0f, left)
    }

    companion object {
        const val DELAY = 68f
        private const val MARGIN = 20f
        private const val GIVE_UP = 40
        private const val NEVER = Int.MIN_VALUE
    }
}
