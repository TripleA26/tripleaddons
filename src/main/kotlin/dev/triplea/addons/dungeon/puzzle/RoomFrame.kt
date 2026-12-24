package dev.triplea.addons.dungeon.puzzle

/**
 * A 1x1 room can be turned four ways. This changes between the blocks of the world and the ones of the room, which go
 * from 0 to 30 and are always the same. [cornerX], [cornerZ] is the block of the world where the room starts.
 */
class RoomFrame(val cornerX: Int, val cornerZ: Int, val turn: Turn) {

    /** Where the first corner of the room is from its center. */
    enum class Turn(val dx: Int, val dz: Int) {
        NONE(-15, -15), RIGHT(15, -15), HALF(15, 15), LEFT(-15, 15);

        /** Room to world. */
        fun out(x: Double, z: Double): Pair<Double, Double> = when (this) {
            NONE -> x to z
            RIGHT -> -z to x
            HALF -> -x to -z
            LEFT -> z to -x
        }

        /** World to room. */
        fun back(x: Double, z: Double): Pair<Double, Double> = when (this) {
            NONE -> x to z
            RIGHT -> z to -x
            HALF -> -x to -z
            LEFT -> -z to x
        }
    }

    fun toWorld(x: Int, z: Int): Pair<Int, Int> {
        val (a, b) = turn.out(x.toDouble(), z.toDouble())
        return a.toInt() + cornerX to b.toInt() + cornerZ
    }

    fun toRoom(x: Int, z: Int): Pair<Int, Int> {
        val (a, b) = turn.back((x - cornerX).toDouble(), (z - cornerZ).toDouble())
        return a.toInt() to b.toInt()
    }

    companion object {
        /** [isMark] = whether the block of the world at x, z is the one that marks the corner. */
        fun find(centerX: Int, centerZ: Int, isMark: (Int, Int) -> Boolean): RoomFrame? =
            Turn.entries.firstOrNull { isMark(centerX + it.dx, centerZ + it.dz) }
                ?.let { RoomFrame(centerX + it.dx, centerZ + it.dz, it) }
    }
}
