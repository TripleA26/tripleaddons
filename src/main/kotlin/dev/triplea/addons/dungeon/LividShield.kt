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
