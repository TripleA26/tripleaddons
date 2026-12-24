package dev.triplea.addons.dungeon.puzzle

import java.util.PriorityQueue

/** The silverfish slides until something stops it. Finds the fewest hits to take it out, and with those, the shortest way. */
object IcePath {

    const val SIZE = 17
    val EXITS = 7..9

    class Spot(val col: Int, val row: Int) {
        override fun equals(other: Any?) = other is Spot && other.col == col && other.row == row
        override fun hashCode() = row * SIZE + col
        override fun toString() = "$col,$row"
    }

    private val SIDES = arrayOf(1 to 0, 0 to 1, -1 to 0, 0 to -1)

    /** The exit is at row 0. [wall] is asked only for places inside the board. The list starts at [from]; empty if there is no way. */
    fun solve(from: Spot, wall: (col: Int, row: Int) -> Boolean): List<Spot> {
        class Node(val at: Spot, val hits: Int, val length: Int, val before: Node?)
        val done = HashSet<Spot>()
        val queue = PriorityQueue<Node>(compareBy({ it.hits }, { it.length }))
        queue.add(Node(from, 0, 0, null))
        while (queue.isNotEmpty()) {
            val n = queue.poll()
            if (!done.add(n.at)) continue
            if (n.at.row == 0 && n.at.col in EXITS) return generateSequence(n) { it.before }.map { it.at }.toList().asReversed()
            for ((dx, dy) in SIDES) {
                var col = n.at.col
                var row = n.at.row
                var steps = 0
                while (col + dx in 0 until SIZE && row + dy in 0 until SIZE && !wall(col + dx, row + dy)) {
                    col += dx; row += dy; steps++
                }
                if (steps > 0) queue.add(Node(Spot(col, row), n.hits + 1, n.length + steps, n))
            }
        }
        return emptyList()
    }

    /** Still on the way from [a] to [b] (it is sliding). */
    fun between(p: Spot, a: Spot, b: Spot): Boolean =
        p.col in minOf(a.col, b.col)..maxOf(a.col, b.col) && p.row in minOf(a.row, b.row)..maxOf(a.row, b.row)
}
