/*
 * Boss timings from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/floor7/TickTimers.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.dungeon

/** The timers of the F7 and M7 bosses. They start with what the boss says and count server ticks. */
class BossTicks {

    /** [ticks] = how long it takes, or how often it happens when it [repeats]. */
    enum class Timer(val label: String, val ticks: Int, val repeats: Boolean = false) {
        PAD("Pad", 20, repeats = true),
        LIGHTNING("Lightning", 520),
        PILLAR("Pillar", 55),
        TERMINALS("Terminals", 64),
        GOLDOR("Goldor", 60, repeats = true),
        NECRON("Necron", 60),
    }

    private class Running(val from: Double, val ticks: Int)

    private val running = HashMap<Timer, Running>()

    /** Only the first call of Storm is the one of the purple pillar. */
    private var pillarDone = false

    fun reset() {
        running.clear()
        pillarDone = false
    }

    private fun start(t: Timer, now: Double, ticks: Int = t.ticks) { running[t] = Running(now, ticks) }

    /** A line of chat at [now], in ticks. */
    fun chat(line: String, now: Double, pillarTicks: Int = Timer.PILLAR.ticks) {
        when (line) {
            "[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE!" -> reset()
            "[BOSS] Storm: Pathetic Maxor, just like expected." -> {
                start(Timer.PAD, now)
                start(Timer.LIGHTNING, now)
            }
            "[BOSS] Storm: ENERGY HEED MY CALL!", "[BOSS] Storm: THUNDER LET ME BE YOUR CATALYST!" -> if (!pillarDone) {
                pillarDone = true
                start(Timer.PILLAR, now, pillarTicks)
            }
            "[BOSS] Storm: I should have known that I stood no chance." -> {
                listOf(Timer.PAD, Timer.LIGHTNING, Timer.PILLAR).forEach(running::remove)
                start(Timer.TERMINALS, now)
            }
            "[BOSS] Goldor: Who dares trespass into my domain?" -> start(Timer.GOLDOR, now)
            "The Core entrance is opening!" -> running.remove(Timer.GOLDOR)
            "[BOSS] Necron: I'm afraid, your journey ends now." -> start(Timer.NECRON, now)
        }
    }

    /** Ticks left, or null when it isn't running. A timer that repeats goes from its length down to just over 0. */
    fun left(t: Timer, now: Double): Double? {
        val r = running[t] ?: return null
        val passed = (now - r.from).coerceAtLeast(0.0)
        if (t.repeats) return r.ticks - passed % r.ticks
        return (r.ticks - passed).takeIf { it > 0 }
    }

    /** How long the running one lasts, for the bar. */
    fun length(t: Timer): Int = running[t]?.ticks ?: t.ticks
}
