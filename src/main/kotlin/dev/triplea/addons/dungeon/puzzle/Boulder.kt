package dev.triplea.addons.dungeon.puzzle

/**
 * Seven columns and six rows of boulders between the door and the chest. Row 0 is the one of the chest. The eight rooms
 * that exist have a known answer, and it looks itself for shorter ones and for a way after a wrong push.
 */
object Boulder {

    const val COLS = 7
    const val ROWS = 6

    /** Push the boulder at [col], [row] towards [dc], [dr]. */
    class Push(val col: Int, val row: Int, val dc: Int, val dr: Int) {
        override fun toString() = "$col,$row>$dc,$dr"
        override fun equals(other: Any?) = other is Push && other.toString() == toString()
        override fun hashCode() = toString().hashCode()
    }

    fun at(col: Int, row: Int) = row * COLS + col

    /**
     * From the cell you are in ([row] == [ROWS] is outside, next to the door) to row 0, with as few pushes as possible.
     * Null = no way, empty = nothing to push. A boulder pushed against another one goes into it: the known answers do it.
     * [button] says if a boulder has a button on that side. One that has just been pushed keeps its button.
     */
    fun solve(grid: String, col: Int, row: Int, button: (Push) -> Boolean = { true }): List<Push>? {
        class State(val grid: String, val spot: Int, val pushes: List<Push>)
        val start = if (row >= ROWS) (0 until COLS).sortedBy { kotlin.math.abs(it - COLS / 2) }.map { at(it, ROWS) } else listOf(at(col, row))
        val seen = HashSet<Pair<String, Int>>()
        // Walking is free, a push is not: the ones with fewer pushes always come out first
        val queue = ArrayDeque<State>()
        start.forEach { queue.add(State(grid, it, emptyList())) }
        while (queue.isNotEmpty() && seen.size < 200_000) {
            val s = queue.removeFirst()
            if (!seen.add(s.grid to s.spot)) continue
            val c = s.spot % COLS
            val r = s.spot / COLS
            if (r == 0) return s.pushes
            for ((dc, dr) in SIDES) {
                val nc = c + dc
                val nr = r + dr
                if (nc !in 0 until COLS || nr !in 0..ROWS) continue
                if (nr == ROWS || s.grid[at(nc, nr)] == '0') {
                    queue.addFirst(State(s.grid, at(nc, nr), s.pushes))
                    continue
                }
                val bc = nc + dc
                val br = nr + dr
                if (bc !in 0 until COLS || br !in 0 until ROWS) continue
                val push = Push(nc, nr, dc, dr)
                val again = s.pushes.lastOrNull()?.let { it.dc == dc && it.dr == dr && it.col + dc == nc && it.row + dr == nr } == true
                if (!again && (grid[at(nc, nr)] != '1' || !button(push))) continue
                val after = StringBuilder(s.grid).apply { setCharAt(at(nc, nr), '0'); setCharAt(at(bc, br), '1') }.toString()
                queue.addLast(State(after, at(nc, nr), s.pushes + push))
            }
        }
        return null
    }

    private val SIDES = arrayOf(0 to -1, 1 to 0, -1 to 0, 0 to 1)
}
