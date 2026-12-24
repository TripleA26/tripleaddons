package dev.triplea.addons.dungeon

import kotlin.math.abs
import kotlin.math.floor

/** Goes through every block a straight line touches, in order. No Minecraft classes, so it can be tested alone. */
object BlockRay {

    /** Calls [visit] with each block from the start to the end and stops at the first one that gives something. */
    fun <T : Any> first(
        x0: Double, y0: Double, z0: Double, x1: Double, y1: Double, z1: Double,
        visit: (x: Int, y: Int, z: Int) -> T?,
    ): T? {
        val from = doubleArrayOf(x0, y0, z0)
        val dir = doubleArrayOf(x1 - x0, y1 - y0, z1 - z0)
        val at = IntArray(3) { floor(from[it]).toInt() }
        val step = IntArray(3) { if (dir[it] > 0) 1 else if (dir[it] < 0) -1 else 0 }
        // How far along the line (0 to 1) the next block of each axis starts, and how much each block takes
        val each = DoubleArray(3) { if (step[it] == 0) Double.POSITIVE_INFINITY else abs(1 / dir[it]) }
        val next = DoubleArray(3) {
            when (step[it]) {
                1 -> (at[it] + 1 - from[it]) * each[it]
                -1 -> (from[it] - at[it]) * each[it]
                else -> Double.POSITIVE_INFINITY
            }
        }
        while (true) {
            visit(at[0], at[1], at[2])?.let { return it }
            val axis = if (next[0] <= next[1] && next[0] <= next[2]) 0 else if (next[1] <= next[2]) 1 else 2
            if (next[axis] > 1) return null
            at[axis] += step[axis]
            next[axis] += each[axis]
        }
    }
}
