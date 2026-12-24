/*
 * Revive times from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/TerracottaTimer.kt
 *
 * Revive times also in Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/boss/TerracottaTimer.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.dungeon

import kotlin.math.abs

/**
 * Terracottas waiting to come back. A dead one leaves a flower pot. The server can take the pot away long before it
 * revives, so that alone doesn't end the wait. [K] is the place of the pot. Times are server ticks.
 */
class ReviveTimers<K : Any> {

    private val since = LinkedHashMap<K, Int>()

    /** Pots that went away before time. */
    private val gone = HashSet<K>()

    val pots: Set<K> get() = since.keys

    fun clear() { since.clear(); gone.clear() }

    /** A pot appeared. False if it's one that is already being counted. */
    fun died(pot: K, tick: Int, total: Float): Boolean {
        if (pot in since && left(pot, tick, total) > 0) return false
        since[pot] = tick
        gone.remove(pot)
        return true
    }

    /** The pot went away: how long it was there, or null if it wasn't one of ours. The wait only ends if it was about time. */
    fun potGone(pot: K, tick: Int, total: Float): Int? {
        val took = tick - (since[pot] ?: return null)
        if (pot in gone) return null
        if (took >= total - MARGIN) since.remove(pot) else gone.add(pot)
        return took
    }

    /** Ticks left with a revive time of [total]. Below 0 when it's late. */
    fun left(pot: K, tick: Int, total: Float): Float = total - (tick - (since[pot] ?: tick))

    /** A pot can stay a bit longer than expected, which is useful to learn the time. After that, it's forgotten. */
    fun dropLate(tick: Int, total: Float) {
        since.values.removeIf { tick - it > total + LATE }
        gone.retainAll(since.keys)
    }

    companion object {
        const val FLOOR = 300f
        const val MASTER = 240f
        private const val LATE = 100
        private const val MARGIN = 30f

        /** What earlier runs said, or [usual] if there is nothing or it's too far from it. */
        fun known(saved: Float, usual: Float): Float = if (abs(saved - usual) <= MARGIN) saved else usual

        /** The revive time after seeing one take [took]. A pot can also go away for other reasons: those don't count. */
        fun learn(known: Float, took: Int, usual: Float): Float =
            if (abs(took - usual) <= MARGIN) known * 0.8f + took * 0.2f else known
    }
}
