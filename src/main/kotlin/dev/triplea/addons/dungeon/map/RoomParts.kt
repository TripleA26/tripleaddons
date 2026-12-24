package dev.triplea.addons.dungeon.map

/**
 * Completes big rooms. A room of several cells is recognised cell by cell, and some can stay without a room: their blocks
 * are not in the room list, or they are too far away to be loaded and only Hypixel's map shows them. Those cells take the
 * room they are joined to, as long as that room still has cells to place.
 *
 * Indexes are those of the 11×11 grid of [DungeonMap].
 */
object RoomParts {

    /** Cells of a room shape: "L" is 3, "2x2" is 4, "1x3" is 3. */
    fun cellsOf(shape: String): Int {
        if (shape == "L") return 3
        val sides = shape.split('x').mapNotNull { it.toIntOrNull() }
        return if (sides.size == 2) sides[0] * sides[1] else 1
    }

    /**
     * The room of each cell of [unknown] that is part of a room in [known].
     *
     * @param known recognised room cells
     * @param unknown room cells that are built but not recognised
     * @param joined cells between two rooms where they touch without a door
     */
    fun complete(known: Map<Int, RoomData>, unknown: Set<Int>, joined: Set<Int>): Map<Int, RoomData> {
        val placed = HashMap(known)
        val found = LinkedHashMap<Int, RoomData>()
        var again = true
        while (again) {
            again = false
            for (cell in unknown) {
                if (cell in placed) continue
                val room = neighbours(cell).filter { (between, _) -> between in joined }
                    .mapNotNull { (_, other) -> placed[other] }
                    .firstOrNull { r -> placed.values.count { it.name == r.name } < cellsOf(r.shape) } ?: continue
                placed[cell] = room
                found[cell] = room
                again = true
            }
        }
        return found
    }

    /** Gives their room to the cells and joins of [cells] that don't have one, whether they come from the blocks or the map. */
    fun fill(cells: Array<DungeonMap.Cell?>) {
        val rooms = HashMap<Int, RoomData>()
        val unknown = LinkedHashSet<Int>()
        val joined = HashSet<Int>()
        cells.forEachIndexed { i, c ->
            when (c?.kind) {
                DungeonMap.Kind.ROOM -> c.data?.let { rooms[i] = it } ?: unknown.add(i)
                DungeonMap.Kind.JOIN -> joined.add(i)
                else -> {}
            }
        }
        rooms.putAll(complete(rooms, unknown, joined))
        for (i in unknown + joined) {
            val c = cells[i] ?: continue
            if (c.data != null) continue
            val room = (if (i in unknown) rooms[i] else roomAcross(i, rooms)) ?: continue
            c.data = room
            c.roomType = room.type
        }
    }

    /** The room of a join: the one on all its sides (two cells, or four in the middle of a 2x2). */
    private fun roomAcross(join: Int, rooms: Map<Int, RoomData>): RoomData? {
        val x = join % 11
        val z = join / 11
        val xs = if (x % 2 == 0) listOf(x) else listOf(x - 1, x + 1)
        val zs = if (z % 2 == 0) listOf(z) else listOf(z - 1, z + 1)
        val around = xs.flatMap { cx -> zs.map { cz -> rooms[cz * 11 + cx] } }
        return around.first()?.takeIf { room -> around.all { it?.name == room.name } }
    }

    /** The rooms around a room cell, each with the cell between them. */
    private fun neighbours(cell: Int): List<Pair<Int, Int>> {
        val x = cell % 11
        val z = cell / 11
        return listOfNotNull(
            (cell - 1 to cell - 2).takeIf { x >= 2 },
            (cell + 1 to cell + 2).takeIf { x <= 8 },
            (cell - 11 to cell - 22).takeIf { z >= 2 },
            (cell + 11 to cell + 22).takeIf { z <= 8 },
        )
    }
}
