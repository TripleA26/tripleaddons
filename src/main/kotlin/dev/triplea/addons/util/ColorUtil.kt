package dev.triplea.addons.util

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** HSV <-> RGB helpers for the color picker. Colors are 0xRRGGBB, hue is 0..1, saturation and value 0..1. */
object ColorUtil {

    fun hsvToRgb(h: Float, s: Float, v: Float): Int {
        val hh = (h - kotlin.math.floor(h)) * 6f
        val i = hh.toInt()
        val f = hh - i
        val p = v * (1f - s)
        val q = v * (1f - s * f)
        val t = v * (1f - s * (1f - f))
        val (r, g, b) = when (i) {
            0 -> Triple(v, t, p)
            1 -> Triple(q, v, p)
            2 -> Triple(p, v, t)
            3 -> Triple(p, q, v)
            4 -> Triple(t, p, v)
            else -> Triple(v, p, q)
        }
        return ((r * 255f).roundToInt().coerceIn(0, 255) shl 16) or
            ((g * 255f).roundToInt().coerceIn(0, 255) shl 8) or
            (b * 255f).roundToInt().coerceIn(0, 255)
    }

    /** Returns [hue, saturation, value]. */
    fun rgbToHsv(rgb: Int): FloatArray {
        val r = ((rgb shr 16) and 0xFF) / 255f
        val g = ((rgb shr 8) and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val d = mx - mn
        val h = when {
            d == 0f -> 0f
            mx == r -> (((g - b) / d) % 6f) / 6f
            mx == g -> (((b - r) / d) + 2f) / 6f
            else -> (((r - g) / d) + 4f) / 6f
        }
        val s = if (mx == 0f) 0f else d / mx
        return floatArrayOf(if (h < 0f) h + 1f else h, s, mx)
    }

    /** From [a] (0) to [b] (1). */
    fun mix(a: Int, b: Int, t: Double): Int {
        fun part(shift: Int): Int {
            val from = a shr shift and 0xFF
            return (from + ((b shr shift and 0xFF) - from) * t).roundToInt().coerceIn(0, 255) shl shift
        }
        return part(16) or part(8) or part(0)
    }

    fun opaque(rgb: Int): Int = 0xFF000000.toInt() or (rgb and 0xFFFFFF)

    @Suppress("unused")
    private fun near(a: Float, b: Float) = abs(a - b) < 0.0001f
}
