/*
 * Invincibility time from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/solvers/LividSolver.kt
 *
 * Invincibility time also in Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/boss/LividSolver.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.dungeon

/** How long Livid can't be hurt at the start of F5 and M5. Times are server ticks. */
class LividShield {

    private var from: Double? = null

    /** Reads a line of the chat. The countdown starts with his first line. */
    fun chat(line: String, now: Double) {
        if (line == START) from = now
    }

    fun reset() { from = null }

    /** Ticks left, or null when he can be hurt. */
    fun left(now: Double): Double? = from?.let { LENGTH - (now - it) }?.takeIf { it > 0 }

    companion object {
        const val START = "[BOSS] Livid: Welcome, you've arrived right on time. I am Livid, the Master of Shadows."

        /** 17 seconds. In 487 real fights he never fell before 18. */
        const val LENGTH = 340
    }
}
