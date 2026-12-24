package dev.triplea.addons.dungeon.puzzle

/**
 * Finds a way to step on every block of an ice floor once and finish at the exit. Works from any place and with part of
 * the floor already done, so it can find another way after a wrong step.
 *
 * Between all the ways it looks for the easiest to walk: few turns, and turns where a block stops you.
 */
class IceFill(private val size: Int) {

    private val cells = size * size
    private val around = Array(cells) { c ->
        val x = c % size
        val z = c / size
        intArrayOf(
            if (x + 1 < size) c + 1 else -1, if (z + 1 < size) c + size else -1,
            if (x > 0) c - 1 else -1, if (z > 0) c - size else -1,
        )
    }

    private var end = 0
    private var open = 0L
    private var budget = 0
    private var best = Int.MAX_VALUE
    private var bestPath: IntArray? = null
    private val path = IntArray(cells + 1)

    /**
     * [ice] = the blocks still to be stepped on, one bit each (x + z * size). [start] doesn't have to be one of them.
     * Null if there is no way.
     */
    fun solve(ice: Long, start: Int, end: Int, effort: Int = 400_000): List<Int>? {
        this.end = end
        open = ice
        best = Int.MAX_VALUE
        bestPath = null
        val left = ice and bit(start).inv()
        if (left == 0L) return if (start == end) listOf(start) else null
        if (left and bit(end) == 0L) return null
        path[0] = start
        // First any way, fast, then better ones
        budget = effort
        step(start, left, -1, 1, 0, true)
        if (bestPath == null) return null
        budget = effort
        step(start, left, -1, 1, 0, false)
        return bestPath?.toList()
    }

    private fun step(at: Int, left: Long, dir: Int, length: Int, cost: Int, anyWay: Boolean): Boolean {
        if (cost >= best) return false
        if (left == 0L) {
            if (at != end) return false
            best = cost
            bestPath = path.copyOf(length)
            return anyWay
        }
        if (at == end || budget-- <= 0 || !possible(at, left)) return false
        // Four directions, in the order they are tried
        var tried = 0
        repeat(4) {
            var pick = -1
            var pickValue = Int.MAX_VALUE
            for (d in 0..3) {
                val n = around[at][d]
                if (tried and (1 shl d) != 0 || n < 0 || left and bit(n) == 0L) continue
                val exits = around[n].count { it >= 0 && left and bit(it) != 0L }
                val value = if (anyWay) exits * 2 + (if (d == dir) 0 else 1) else (if (d == dir) 0 else 10) + exits
                if (value < pickValue) { pick = d; pickValue = value }
            }
            if (pick < 0) return false
            tried = tried or (1 shl pick)
            val n = around[at][pick]
            path[length] = n
            if (step(n, left and bit(n).inv(), pick, length + 1, cost + turnCost(at, dir, pick), anyWay)) return true
        }
        return false
    }

    /** On ice you go on sliding: a turn with nothing in front is harder. */
    private fun turnCost(at: Int, from: Int, to: Int): Int {
        if (from < 0 || from == to) return 0
        val ahead = around[at][from]
        return if (ahead >= 0 && open and bit(ahead) != 0L) 3 else 2
    }

    /** Everything left can still be reached, and no block but the exit is a dead end. */
    private fun possible(at: Int, left: Long): Boolean {
        var seen = 0L
        var edge = bit(at)
        while (edge != 0L) {
            var next = 0L
            var e = edge
            while (e != 0L) {
                val c = java.lang.Long.numberOfTrailingZeros(e)
                e = e and (e - 1)
                for (n in around[c]) if (n >= 0) next = next or (left and bit(n))
            }
            edge = next and seen.inv()
            seen = seen or next
        }
        if (seen != left) return false
        var r = left and bit(end).inv()
        while (r != 0L) {
            val c = java.lang.Long.numberOfTrailingZeros(r)
            r = r and (r - 1)
            var ways = 0
            for (n in around[c]) if (n >= 0 && (n == at || left and bit(n) != 0L)) ways++
            if (ways < 2) return false
        }
        return true
    }

    /** How many times you change direction. */
    fun turns(path: List<Int>): Int = (2 until path.size).count { path[it] - path[it - 1] != path[it - 1] - path[it - 2] }

    companion object {
        fun bit(c: Int): Long = 1L shl c
    }
}
