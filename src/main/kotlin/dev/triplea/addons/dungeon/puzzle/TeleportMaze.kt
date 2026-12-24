package dev.triplea.addons.dungeon.puzzle

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * After each teleport you are left looking towards the pad that finishes the maze. One look leaves many pads in line,
 * so the looks of every teleport are put together. Pads are numbered in fours, one group for each cell.
 */
class TeleportMaze(val pads: List<Pad>) {

    /** Center of the pad. [cell] is -1 for the start and the end. */
    class Pad(val x: Double, val z: Double, val cell: Int)

    private class Look(val x: Double, val z: Double, val dx: Double, val dz: Double)

    private val looks = ArrayList<Look>()
    private val used = HashSet<Int>()

    /** Pads in the line of every look. */
    var inLine: Set<Int> = emptySet()
        private set

    /** The pad to take now from the cell you are in. */
    var next: Int? = null
        private set

    /** The one that finishes, when only one is left. */
    val sure: Int? get() = inLine.singleOrNull()

    val started: Boolean get() = looks.isNotEmpty() || used.isNotEmpty()

    fun isUsed(pad: Int) = pad in used

    fun near(x: Double, z: Double, within: Double = 3.0): Int? =
        pads.indices.minByOrNull { hypot(pads[it].x - x, pads[it].z - z) }?.takeIf { hypot(pads[it].x - x, pads[it].z - z) <= within }

    /** You went from one place to another and were left looking at [yaw] degrees. */
    fun teleported(fromX: Double, fromZ: Double, toX: Double, toZ: Double, yaw: Float) {
        near(fromX, fromZ)?.let { if (pads[it].cell >= 0) used.add(it) }
        val to = near(toX, toZ) ?: return
        next = null
        if (pads[to].cell < 0) { think(); return }
        used.add(to)
        val a = Math.toRadians(yaw.toDouble())
        looks.add(Look(toX, toZ, -sin(a), cos(a)))
        think()
        next = choose(pads[to].cell)
    }

    private fun think() {
        if (looks.isEmpty()) return
        inLine = pads.indices.filter { i -> pads[i].cell >= 0 && i !in used && looks.all { hits(it, pads[i]) } }.toSet()
    }

    /** A square a bit bigger than the pad is in front of the look. */
    private fun hits(l: Look, p: Pad): Boolean {
        val x = p.x - l.x
        val z = p.z - l.z
        if (x * l.dx + z * l.dz <= 0) return false
        return abs(x * l.dz - z * l.dx) <= HALF * (abs(l.dx) + abs(l.dz))
    }

    private fun off(p: Pad): Double = looks.sumOf { l ->
        val x = p.x - l.x
        val z = p.z - l.z
        val d = hypot(x, z)
        if (d < 1e-6) 0.0 else Math.toDegrees(acos(((x * l.dx + z * l.dz) / d).coerceIn(-1.0, 1.0)))
    }

    private fun choose(cell: Int): Int? {
        val here = pads.indices.filter { pads[it].cell == cell && it !in used }
        return here.filter { it in inLine }.minByOrNull { off(pads[it]) } ?: here.minByOrNull { off(pads[it]) }
    }

    companion object {
        private const val HALF = 1.25
    }
}
