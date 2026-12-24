package dev.triplea.addons.feature

import kotlin.math.sqrt

/**
 * Puts the particles of a beam together: they come one after another, in a straight line and close to each other.
 * No Minecraft classes, so it can be tested alone.
 *
 * @param T what is kept of each particle until it's known whether it was part of a beam
 */
class BeamFinder<T> {

    class Beam<T>(val x: Double, val y: Double, val z: Double, var last: Long) {
        var ex = x; var ey = y; var ez = z
        var points = 1
        val held = ArrayList<T>()

        /** Enough particles in a line, and long enough, not to be something else. */
        val found get() = points >= MIN_POINTS && length >= MIN_LENGTH
        val length get() = dist(ex - x, ey - y, ez - z)
    }

    private val open = ArrayList<Beam<T>>()

    /** Adds a particle and returns the line it belongs to, which may be new. */
    fun add(x: Double, y: Double, z: Double, now: Long, what: T?): Beam<T> {
        val beam = open.lastOrNull { now - it.last <= GAP_MS && continues(it, x, y, z) }
        if (beam == null) return Beam<T>(x, y, z, now).also { if (what != null) it.held.add(what); open.add(it) }
        beam.ex = x; beam.ey = y; beam.ez = z
        beam.points++
        beam.last = now
        if (what != null) beam.held.add(what)
        return beam
    }

    /** Lines that got no more particles: they are taken off the list. */
    fun finished(now: Long): List<Beam<T>> {
        val done = open.filter { now - it.last > GAP_MS }
        open.removeAll(done.toSet())
        return done
    }

    fun clear() = open.clear()

    private fun continues(b: Beam<T>, x: Double, y: Double, z: Double): Boolean {
        val step = dist(x - b.ex, y - b.ey, z - b.ez)
        if (step < 0.05 || step > MAX_STEP) return false
        if (b.points == 1) return true
        val dx = b.ex - b.x; val dy = b.ey - b.y; val dz = b.ez - b.z
        val len = b.length
        val px = x - b.x; val py = y - b.y; val pz = z - b.z
        val along = (px * dx + py * dy + pz * dz) / len
        if (along <= len) return false
        val away = dist(px - dx / len * along, py - dy / len * along, pz - dz / len * along)
        // Short lines say little about the direction, so they get more room as they go on
        return away < 0.12 + 0.12 * (along / len - 1)
    }

    companion object {
        const val GAP_MS = 120L
        const val MIN_POINTS = 5
        const val MIN_LENGTH = 2.0
        const val MAX_STEP = 3.0
        private fun dist(x: Double, y: Double, z: Double) = sqrt(x * x + y * y + z * z)
    }
}
