package dev.triplea.addons.dungeon

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * F7 / M7 terminals, fourth device: nine blocks to shoot in a random order. Remembers the ones already hit and works out
 * where to aim. The blocks go from 0 to 8: three rows from top to bottom, and in each one from the lowest x to the highest.
 */
class I4Board {

    /** Somewhere to aim, in the coordinates of the wall, and the blocks that a shot there hits. */
    data class Aim(val x: Double, val y: Double, val hits: List<Int>)

    private val done = LinkedHashSet<Int>()

    /** The block that is an emerald right now. */
    var target: Int? = null
        private set

    val hit: Set<Int> get() = done

    /** Where to aim for the emerald. */
    var aim: Aim? = null
        private set

    /** Where to go after it: the place that covers the most blocks left, and the closest one of those. */
    var next: Aim? = null
        private set

    fun reset() {
        done.clear()
        target = null
        aim = null
        next = null
    }

    fun emerald(block: Int, spread: Boolean) {
        if (block == target) return
        target?.let(done::add)
        // It never asks twice for the same block, so it started again
        if (block in done) reset()
        target = block
        solve(spread)
    }

    /** The block isn't an emerald anymore. */
    fun gone(block: Int, spread: Boolean) {
        if (block != target) return
        done.add(block)
        target = null
        solve(spread)
    }

    /** [spread]: the bow shoots three arrows, and between two blocks the ones on the sides hit both. */
    fun solve(spread: Boolean) {
        val aims = aims(spread)
        val now = target
        val left = (0 until BLOCKS).filter { it != now && it !in done }
        fun worth(a: Aim) = a.hits.count { it in left }
        val from = aim
        if (now != null) aim = aims.filter { now in it.hits }.minWith(compareBy({ -worth(it) }, { far(it, from) }))
        val at = aim
        next = aims.filter { worth(it) > 0 }.minWithOrNull(compareBy({ -worth(it) }, { far(it, at) }))
    }

    private fun far(a: Aim, b: Aim?) = if (b == null) 0.0 else abs(a.x - b.x) + abs(a.y - b.y)

    companion object {
        const val BLOCKS = 9
        const val X = 64
        const val TOP = 130

        fun x(block: Int) = X + block % 3 * 2
        fun y(block: Int) = TOP - block / 3 * 2

        /** The number of the block at a place of the wall, or null. */
        fun at(x: Int, y: Int): Int? {
            val dx = x - X
            val dy = TOP - y
            return if (dx in 0..4 && dy in 0..4 && dx % 2 == 0 && dy % 2 == 0) dy / 2 * 3 + dx / 2 else null
        }

        private val SINGLE = (0 until BLOCKS).map { Aim(x(it) + 0.5, y(it) + 0.5, listOf(it)) }
        private val SPREAD = (0 until BLOCKS).filter { it % 3 < 2 }.map { Aim(x(it) + 1.5, y(it) + 0.5, listOf(it, it + 1)) }

        fun aims(spread: Boolean) = if (spread) SPREAD else SINGLE

        /**
         * How much higher than the target to look, for a bow at full power and a target [across] blocks away on the
         * floor plan: an arrow leaves a bit under your eyes and falls on the way.
         */
        fun lift(across: Double, up: Double): Double {
            val flat = SPEED * across / sqrt(across * across + up * up)
            var gone = 0.0
            var fall = 0.0
            var speed = flat
            var down = 0.0
            while (gone < across && speed > 0.01) {
                val part = ((across - gone) / speed).coerceAtMost(1.0)
                gone += speed * part
                fall += down * part
                speed *= DRAG
                down = down * DRAG + GRAVITY
            }
            return fall + UNDER_EYES
        }

        private const val SPEED = 3.0
        private const val DRAG = 0.99
        private const val GRAVITY = 0.05
        private const val UNDER_EYES = 0.1
    }
}
