package dev.triplea.addons.dungeon.map

import kotlin.math.exp
import kotlin.math.hypot

/**
 * Smooth movement for teammates on the map. The server only moves their arrows a few times per second, so each arrow is
 * played back slightly late (about one update): there is always a next position to walk to, at an even speed.
 * When a teammate goes in or out of your render distance, the head slides between the arrow and the real position.
 */
object TeammateMotion {

    class Pose(val x: Double, val z: Double, val yaw: Float)

    /**
     * One value (x, z or yaw) over time. Each one keeps its own rhythm, because the server sends whole map pixels:
     * walking slowly, x can change on every update and z only once in a while.
     */
    private class Track(private val angle: Boolean = false) {
        private class Sample(val at: Double, val value: Double)

        private val samples = ArrayDeque<Sample>()
        /** Usual time between two changes. */
        private var interval = 250.0

        val last: Double? get() = samples.lastOrNull()?.value

        fun clear() = samples.clear()

        fun push(value: Double, now: Double) {
            val prev = samples.lastOrNull()
            if (prev != null) {
                if (prev.value == value) return
                val gap = now - prev.at
                if (gap > MAX_GAP) {
                    // They were standing still: start moving now, not when they stopped
                    samples.addLast(Sample(now - interval, prev.value))
                } else {
                    interval += (gap - interval) * 0.25
                }
            }
            samples.addLast(Sample(now, value))
            while (samples.size > 16) samples.removeFirst()
        }

        fun at(now: Double): Double? {
            val time = now - interval * 1.3
            val i = samples.indexOfLast { it.at <= time }
            if (i < 0) return samples.firstOrNull()?.value
            val a = samples[i]
            val b = samples.getOrNull(i + 1) ?: return a.value
            val d = if (angle) turn(a.value.toFloat(), b.value.toFloat()).toDouble() else b.value - a.value
            return a.value + d * ((time - a.at) / (b.at - a.at)).coerceIn(0.0, 1.0)
        }
    }

    private class Arrow {
        val x = Track()
        val z = Track()
        val yaw = Track(angle = true)
        var pose: Pose? = null
        var at = 0.0
    }

    private class Shown(var pose: Pose, var real: Boolean, var at: Double) {
        var dx = 0.0
        var dz = 0.0
        var dyaw = 0f
    }

    /** Moves longer than this (blocks) are teleports: no walking through the walls. */
    private const val TELEPORT = 64.0
    private const val SLIDE_MS = 90.0
    /** Rounds the corners between two updates. */
    private const val EASE_MS = 80.0
    /** Longer than this without a change = standing still. */
    private const val MAX_GAP = 700.0

    private val arrows = HashMap<String, Arrow>()
    private val shown = HashMap<String, Shown>()

    fun reset() {
        arrows.clear()
        shown.clear()
    }

    /** Position of an arrow, called every tick. [now] in ms. */
    fun push(key: String, x: Double, z: Double, yaw: Float, now: Double) {
        val a = arrows.getOrPut(key) { Arrow() }
        val lx = a.x.last
        val lz = a.z.last
        if (lx != null && lz != null && hypot(x - lx, z - lz) > TELEPORT) {
            a.x.clear(); a.z.clear(); a.pose = null
        }
        a.x.push(x, now)
        a.z.push(z, now)
        a.yaw.push(yaw.toDouble(), now)
    }

    /** Where to draw an arrow at [now]. */
    fun arrow(key: String, now: Double): Pose? {
        val a = arrows[key] ?: return null
        val x = a.x.at(now) ?: return null
        val z = a.z.at(now) ?: return null
        val yaw = a.yaw.at(now)?.toFloat() ?: 0f
        val p = a.pose
        val pose = if (p == null || now - a.at > 1000) Pose(x, z, yaw) else {
            val k = 1 - exp(-(now - a.at) / EASE_MS)
            Pose(p.x + (x - p.x) * k, p.z + (z - p.z) * k, p.yaw + turn(p.yaw, yaw) * k.toFloat())
        }
        a.pose = pose
        a.at = now
        return pose
    }

    /** Final position on screen: slides over the jump when [real] (loaded player or arrow) changes. */
    fun settle(key: String, target: Pose, real: Boolean, now: Double): Pose {
        val s = shown[key]
        // First time, or not drawn for a while
        if (s == null || now - s.at > 1000) {
            shown[key] = Shown(target, real, now)
            return target
        }
        if (s.real != real) {
            s.real = real
            s.dx = s.pose.x - target.x
            s.dz = s.pose.z - target.z
            s.dyaw = turn(target.yaw, s.pose.yaw)
            if (hypot(s.dx, s.dz) > TELEPORT) { s.dx = 0.0; s.dz = 0.0; s.dyaw = 0f }
        } else {
            val k = exp(-(now - s.at) / SLIDE_MS)
            s.dx *= k
            s.dz *= k
            s.dyaw *= k.toFloat()
        }
        s.at = now
        s.pose = Pose(target.x + s.dx, target.z + s.dz, target.yaw + s.dyaw)
        return s.pose
    }

    /** Shortest turn from [from] to [to], in degrees. */
    private fun turn(from: Float, to: Float): Float = ((to - from) % 360f + 540f) % 360f - 180f
}
