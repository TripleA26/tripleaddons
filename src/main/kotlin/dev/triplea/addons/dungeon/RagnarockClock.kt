package dev.triplea.addons.dungeon

/** Follows a Ragnarock from the texts of the server. Times are ticks. No Minecraft classes, so it can be tested alone. */
class RagnarockClock {

    enum class Step { CASTING, ACTIVE, CANCELLED }

    /** What the weapon gives: its Strength times the number in its description. */
    class Weapon(val strength: Int, val times: Double) {
        val gained: Int get() = (strength * times + 1e-6).toInt()
    }

    private var step: Step? = null
    private var since = 0.0
    private var castingSeen = NEVER

    var weapon: Weapon? = null
        private set

    /** The action bar. [held] is the Ragnarock in your hand, or null. Returns the step that starts with this text. */
    fun bar(text: String, now: Double, held: Weapon?): Step? {
        val current = step(now)
        return when {
            "CASTING IN" in text -> if (current == Step.CASTING || current == Step.ACTIVE || held == null) null else begin(Step.CASTING, now, held)
            "CASTING" in text -> {
                val again = now - castingSeen < REPEAT_TICKS
                castingSeen = now
                if (current == Step.CASTING) begin(Step.ACTIVE, now, held)
                else if (current == Step.ACTIVE || again || held == null) null
                else begin(Step.ACTIVE, now, held)
            }
            "CANCELLED" in text -> cancel(now)
            else -> null
        }
    }

    /** The howl when the cast ends, in case the action bar doesn't say it. */
    fun howl(now: Double, held: Weapon?): Step? {
        if (step(now) != Step.CASTING || now - since < CAST_TICKS - 20) return null
        castingSeen = now
        return begin(Step.ACTIVE, now, held)
    }

    fun chat(text: String, now: Double): Step? = if (CANCELLED.matches(text)) cancel(now) else null

    private fun cancel(now: Double): Step? = if (step(now) == Step.CASTING) begin(Step.CANCELLED, now, null) else null

    private fun begin(next: Step, now: Double, held: Weapon?): Step {
        step = next
        since = now
        if (held != null) weapon = held
        return next
    }

    /** What is going on right now. */
    fun step(now: Double): Step? = step?.takeIf {
        now - since < when (it) {
            Step.CASTING -> CAST_TICKS + LATE_TICKS
            Step.ACTIVE -> ACTIVE_TICKS
            Step.CANCELLED -> CANCELLED_TICKS
        }
    }

    /** Ticks left of the cast or of the Strength. */
    fun left(now: Double): Double = when (step(now)) {
        Step.CASTING -> CAST_TICKS - (now - since)
        Step.ACTIVE -> ACTIVE_TICKS - (now - since)
        else -> 0.0
    }.coerceAtLeast(0.0)

    fun reset() { step = null; weapon = null; castingSeen = NEVER }

    companion object {
        private const val NEVER = -1e9
        const val CAST_TICKS = 60.0
        const val ACTIVE_TICKS = 200.0
        private const val CANCELLED_TICKS = 40.0

        /** The server may lag at the end of the cast. */
        private const val LATE_TICKS = 40.0

        /** The action bar is sent again and again while the ability lasts. */
        private const val REPEAT_TICKS = 40.0

        private val CANCELLED = Regex("^Ragnarock was cancelled due to (?:being hit|taking damage)!$")
        private val STRENGTH = Regex("^Strength: \\+([\\d,]+(?:\\.\\d+)?)")
        private val TIMES = Regex("gain (\\d+(?:\\.\\d+)?)x")

        /** From the description of the item, without colors. The first number already has the reforge, books and gems in it. */
        fun weapon(lore: List<String>): Weapon? {
            val strength = lore.firstNotNullOfOrNull { STRENGTH.find(it.trim()) } ?: return null
            val times = TIMES.find(lore.joinToString(" ") { it.trim() })?.groupValues?.get(1)?.toDoubleOrNull() ?: 1.5
            return Weapon(strength.groupValues[1].replace(",", "").toDouble().toInt(), times)
        }
    }
}
