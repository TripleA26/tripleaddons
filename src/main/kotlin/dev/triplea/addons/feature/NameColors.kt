package dev.triplea.addons.feature

import dev.triplea.addons.util.ColorUtil
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** The color of each letter of your custom name at a given moment. No Minecraft classes, so it can be tested alone. */
object NameColors {

    const val SOLID = 0
    const val FADE = 1
    const val RAINBOW = 2
    const val CLASS = 3

    const val STILL = 0
    const val SLIDE = 1
    const val SHINE = 2
    const val BREATHE = 3

    /** Letters a repeated fade takes to go from the first color to the last one. */
    private const val REPEAT = 8

    class Spec(
        val mode: Int,
        val solid: Int,
        val stops: List<Int>,
        val repeat: Boolean,
        val classColor: Int,
        val move: Int,
        val speed: Int,
    )

    /** Color (0xRRGGBB) of letter [i] of [n], [seconds] into the animation. */
    fun at(i: Int, n: Int, seconds: Double, s: Spec): Int {
        val t = seconds * s.speed / 100.0
        // The whole name goes from the first color to the last one, so a long name only makes it smoother
        val whole = if (n > 1) i.coerceIn(0, n - 1) / (n - 1).toDouble() else 0.0
        val p = if (s.mode == FADE && s.repeat) i / (REPEAT - 1).toDouble() else whole
        val slide = if (s.move == SLIDE) t * 0.7 else 0.0
        val c = when (s.mode) {
            SOLID -> if (s.move == SLIDE) mix(s.solid, 0xFFFFFF, 0.35 * bounce(p - slide)) else s.solid
            RAINBOW -> ColorUtil.hsvToRgb((((whole * 0.8 - slide / 2) % 1.0 + 1.0) % 1.0).toFloat(), 0.62f, 1f)
            CLASS -> ramp(listOf(mix(s.classColor, 0, 0.12), mix(s.classColor, 0xFFFFFF, 0.45)), bounce(p - slide))
            else -> ramp(s.stops, bounce(p - slide))
        }
        return when (s.move) {
            SHINE -> {
                // A light goes across, then a pause
                val at = (t % 2.6) / 1.1 * (n + 4) - 2
                mix(c, 0xFFFFFF, 0.85 * exp(-(i - at) * (i - at) / 1.6))
            }
            BREATHE -> mix(c, 0, 0.38 * (0.5 + 0.5 * sin(t * 2.4)))
            else -> c
        }
    }

    /** 0..1..0..1: goes and comes back. */
    private fun bounce(v: Double): Double {
        val m = ((v % 2.0) + 2.0) % 2.0
        return 1.0 - abs(1.0 - m)
    }

    fun ramp(stops: List<Int>, p: Double): Int {
        if (stops.isEmpty()) return 0xFFFFFF
        if (stops.size == 1) return stops[0] and 0xFFFFFF
        val v = p.coerceIn(0.0, 1.0) * (stops.size - 1)
        val i = min(v.toInt(), stops.size - 2)
        return mix(stops[i], stops[i + 1], v - i)
    }

    fun mix(a: Int, b: Int, t: Double): Int {
        fun ch(s: Int): Int {
            val x = (a shr s) and 0xFF
            return (x + (((b shr s) and 0xFF) - x) * t).toInt().coerceIn(0, 255) shl s
        }
        return ch(16) or ch(8) or ch(0)
    }
}
