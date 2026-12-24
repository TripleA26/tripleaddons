package dev.triplea.addons.dungeon.puzzle

/** Never loses, and between the moves that are as good it takes the one that gives the other more chances to fail. */
object TicTacToe {

    const val YOU = 'O'
    const val OTHER = 'X'
    const val EMPTY = ' '

    private val LINES = arrayOf(
        intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8), intArrayOf(0, 3, 6),
        intArrayOf(1, 4, 7), intArrayOf(2, 5, 8), intArrayOf(0, 4, 8), intArrayOf(2, 4, 6),
    )

    fun winner(board: CharArray): Char? =
        LINES.firstOrNull { board[it[0]] != EMPTY && board[it[0]] == board[it[1]] && board[it[0]] == board[it[2]] }?.let { board[it[0]] }

    fun over(board: CharArray): Boolean = winner(board) != null || board.none { it == EMPTY }

    /** The other starts, so it is your turn when it has one more. */
    fun yourTurn(board: CharArray): Boolean = !over(board) && board.count { it == OTHER } > board.count { it == YOU }

    fun best(board: CharArray): Int? =
        board.indices.filter { board[it] == EMPTY }.maxWithOrNull(compareBy({ sure(play(board, it, YOU), false) }, { hope(play(board, it, YOU), false) }))

    private fun play(board: CharArray, at: Int, who: Char) = board.copyOf().also { it[at] = who }

    /** Result if the other plays perfectly. A win counts more the sooner it comes. */
    private fun sure(board: CharArray, you: Boolean): Int {
        val free = board.count { it == EMPTY }
        winner(board)?.let { return if (it == YOU) 1 + free else -1 - free }
        if (free == 0) return 0
        val next = board.indices.filter { board[it] == EMPTY }.map { sure(play(board, it, if (you) YOU else OTHER), !you) }
        return if (you) next.max() else next.min()
    }

    /** Result if the other plays anything. */
    private fun hope(board: CharArray, you: Boolean): Double {
        winner(board)?.let { return if (it == YOU) 1.0 else -1.0 }
        val free = board.indices.filter { board[it] == EMPTY }
        if (free.isEmpty()) return 0.0
        val next = free.map { hope(play(board, it, if (you) YOU else OTHER), !you) }
        return if (you) next.max() else next.average()
    }
}
