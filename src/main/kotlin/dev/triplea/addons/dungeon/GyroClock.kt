package dev.triplea.addons.dungeon

import kotlin.math.abs
import kotlin.math.max

/** Cooldown of the Gyrokinetic Wand. No Minecraft classes, so it can be tested alone. */
class GyroClock {

    private var clickedAt = NEVER
    private var barAt = NEVER
    private var readyAt = NEVER
    private var burstAt = NEVER
    private var burstY = 0.0
    private var burst = 0

    /** You left clicked with the wand: what the server answers next is about the rift. */
    fun clicked(now: Long) { clickedAt = now; burst = 0 }

    /** You right clicked: that is the other ability of the wand, with its own cooldown of 10 seconds. */
    fun otherClick() { clickedAt = NEVER }

    /** The sound of the rift. True when the cooldown starts. */
    fun sound(now: Long, cooldownMs: Long): Boolean {
        if (!waiting(now) || left(now) > EARLY_MS) return false
        readyAt = now + cooldownMs
        return true
    }

    /**
     * The action bar says that the ability was used. It keeps saying it for a while, so only the first time counts.
     * True when the cooldown starts.
     */
    fun bar(now: Long, cooldownMs: Long): Boolean {
        val again = barAt != NEVER && now - barAt < BAR_GAP_MS
        barAt = now
        if (again) return false
        // The particles may have come a moment before
        if (abs(left(now) - cooldownMs) < ANSWER_MS) return false
        readyAt = now + cooldownMs
        return true
    }

    /** "This ability is on cooldown for 12s." The seconds are rounded, so what was counted stays if it fits. */
    fun told(now: Long, seconds: Int): Boolean {
        if (!waiting(now)) return false
        val left = left(now)
        if (left > (seconds - 1) * 1000L && left <= (seconds + 1) * 1000L && left > 0) return false
        readyAt = now + (seconds + 1) * 1000L
        return true
    }

    /**
     * The rift starts with several particles at the same height, all at once. An older rift can still be there when
     * you click too early, so they only count when the wand should be ready. True when the cooldown starts.
     */
    fun particle(now: Long, y: Double, cooldownMs: Long): Boolean {
        if (!waiting(now) || left(now) > EARLY_MS) return false
        if (now - burstAt > BURST_MS || abs(y - burstY) > 0.02) { burstAt = now; burstY = y; burst = 0 }
        if (++burst < BURST) return false
        readyAt = now + cooldownMs
        return true
    }

    fun left(now: Long): Long = if (readyAt == NEVER) 0 else max(0, readyAt - now)

    fun reset() { clickedAt = NEVER; barAt = NEVER; readyAt = NEVER; burstAt = NEVER; burst = 0 }

    fun waiting(now: Long) = clickedAt != NEVER && now - clickedAt <= ANSWER_MS

    companion object {
        private const val NEVER = -1L

        /** How long the server may take to answer a click, also when it lags. */
        private const val ANSWER_MS = 2500L

        /** The action bar is sent again and again; after this long without the ability, it is a new use. */
        private const val BAR_GAP_MS = 2500L

        /** How wrong the count can be, for a use that comes before it ends. */
        private const val EARLY_MS = 1500L
        private const val BURST_MS = 120L
        private const val BURST = 5
        const val COOLDOWN_MS = 30_000L

        private val ON_COOLDOWN = Regex("^This ability is on cooldown for (\\d+)s\\.$")

        fun secondsTold(chat: String): Int? = ON_COOLDOWN.matchEntire(chat)?.groupValues?.get(1)?.toIntOrNull()

        /** Mages wait less: 25%, and 1% more for every two levels, twice that when they are the only mage. */
        fun cooldown(mage: Boolean, level: Int, onlyMage: Boolean): Long {
            if (!mage) return COOLDOWN_MS
            val less = 25 + level / 2 * (if (onlyMage) 2 else 1)
            return COOLDOWN_MS * (100 - less.coerceAtMost(100)) / 100
        }

        /** "XLII" -> 42 */
        fun roman(text: String): Int {
            val values = text.map { ROMAN[it] ?: return text.toIntOrNull() ?: 0 }
            return values.indices.sumOf { i -> if (i + 1 < values.size && values[i] < values[i + 1]) -values[i] else values[i] }
        }

        private val ROMAN = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100)
    }
}
