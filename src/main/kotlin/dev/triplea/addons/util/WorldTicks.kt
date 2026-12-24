package dev.triplea.addons.util

import kotlin.math.abs

/**
 * Ticks of the world, for timers that repeat for minutes and can't drift. It counts the ticks one by one, and every
 * second or so the server says the time of its world, which puts right the ones counted by mistake.
 */
class WorldTicks {

    /** Only grows with the ticks, except when a mistake is put right. */
    var count = 0L
        private set

    /** Ticks put right since the last [reset], for the log. */
    var corrected = 0L
        private set

    /** Times of the world in a row that agree with the count. Below [TRUST] they aren't used. */
    var agreed = 0
        private set

    private var anchorTime = -1L
    private var anchorCount = 0L
    private var lastTime = -1L
    private var lastCount = 0L

    fun reset() {
        lastTime = -1L
        agreed = 0
        corrected = 0
    }

    fun tick() { count++ }

    /** The server says that its world is at [time]. */
    fun sync(time: Long) {
        val passed = time - lastTime
        val counted = count - lastCount
        val fits = lastTime >= 0 && passed > 0 && abs(passed - counted) <= MAX_ERROR
        lastTime = time
        lastCount = count
        if (!fits) {
            // The first one, a world with the time stopped, or a jump
            agreed = 0
            anchorTime = time
            anchorCount = count
            return
        }
        if (++agreed < TRUST) return
        val error = (time - anchorTime) - (count - anchorCount)
        if (abs(error) < 2) return // the packet can come just before or after its tick
        count += error
        lastCount = count
        corrected += abs(error)
    }

    companion object {
        const val TRUST = 3
        private const val MAX_ERROR = 10L
    }
}
