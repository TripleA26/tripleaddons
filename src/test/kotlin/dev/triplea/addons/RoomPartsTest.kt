package dev.triplea.addons

import dev.triplea.addons.dungeon.map.DungeonMap
import dev.triplea.addons.dungeon.map.RoomData
import dev.triplea.addons.dungeon.map.RoomDatabase
import dev.triplea.addons.dungeon.map.RoomParts
import dev.triplea.addons.dungeon.map.RoomType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RoomPartsTest {
    private fun data(name: String, shape: String) = RoomData(name, RoomType.NORMAL, shape, emptyList(), 0, 0, 0)
    private val ravine = data("Lava Ravine", "L")
    private fun names(known: Map<Int, RoomData>, unknown: Set<Int>, joined: Set<Int>) =
        RoomParts.complete(known, unknown, joined).mapValues { it.value.name }

    /** Two cells side by side and the third one under the left one. */
    @Test fun thirdCellOfAnL() {
        assertEquals(mapOf(22 to "Lava Ravine"), names(mapOf(0 to ravine, 2 to ravine), setOf(22), setOf(1, 11)))
    }

    @Test fun firstCellMissing() {
        assertEquals(mapOf(0 to "Lava Ravine"), names(mapOf(2 to ravine, 22 to ravine), setOf(0), setOf(1, 11)))
    }

    @Test fun severalCellsInARow() {
        val room = data("Mossy", "1x4")
        assertEquals(mapOf(4 to "Mossy", 2 to "Mossy", 0 to "Mossy"), names(mapOf(6 to room), setOf(0, 2, 4), setOf(1, 3, 5)))
    }

    @Test fun neighbourBehindADoorStaysUnnamed() {
        assertEquals(emptyMap(), names(mapOf(0 to ravine, 2 to ravine), setOf(22), setOf(1)))
    }

    @Test fun completeRoomTakesNoMore() {
        assertEquals(emptyMap(), names(mapOf(0 to ravine, 2 to ravine, 22 to ravine), setOf(4), setOf(1, 3, 11)))
        assertEquals(emptyMap(), names(mapOf(0 to data("Old Trap", "1x1")), setOf(2), setOf(1)))
    }

    /** x = 10 and the next x = 0 are consecutive indexes but not neighbours. */
    @Test fun rowsDoNotWrap() {
        assertEquals(emptyMap(), names(mapOf(10 to ravine), setOf(12), setOf(11)))
    }

    @Test fun shapesOfTheRoomList() {
        RoomDatabase.load()
        assertTrue(RoomDatabase.all.isNotEmpty())
        assertEquals(setOf("1x1", "1x2", "1x3", "1x4", "2x2", "L"), RoomDatabase.all.map { it.shape }.toSet())
        assertEquals(listOf(1, 2, 3, 4, 4, 3), listOf("1x1", "1x2", "1x3", "1x4", "2x2", "L").map(RoomParts::cellsOf))
    }

    /** The grid with one room, its joins included. Only the cells in [named] know their room. */
    private fun grid(room: RoomData, rooms: Set<Pair<Int, Int>>, named: (Int, Int) -> Boolean): Array<DungeonMap.Cell?> {
        val cells = arrayOfNulls<DungeonMap.Cell>(121)
        for (x in 0..10) for (z in 0..10) {
            val sides = listOf(x / 2, (x + 1) / 2).flatMap { a -> listOf(a to z / 2, a to (z + 1) / 2) }
            if (!rooms.containsAll(sides)) continue
            val kind = if (x % 2 == 0 && z % 2 == 0) DungeonMap.Kind.ROOM else DungeonMap.Kind.JOIN
            cells[z * 11 + x] = DungeonMap.Cell(kind).apply { if (named(x, z)) data = room }
        }
        return cells
    }

    /** Museum in the corner of the map, with the three chunks of its far corner not loaded. */
    @Test fun farCornerOfA2x2() {
        val cells = grid(data("Museum", "2x2"), setOf(4 to 0, 5 to 0, 4 to 1, 5 to 1)) { x, z -> x to z !in setOf(9 to 0, 10 to 0, 10 to 1) }
        assertEquals(3, cells.count { it != null && it.data == null })
        RoomParts.fill(cells)
        assertEquals(List(9) { "Museum" }, cells.filterNotNull().map { it.data?.name })
    }

    /** Any shape, whichever of its cells are loaded, ends in one piece. */
    @Test fun everyShapeFromAnyOfItsCells() {
        val shapes = mapOf(
            "1x2" to listOf(0 to 0, 1 to 0), "1x3" to listOf(0 to 0, 0 to 1, 0 to 2), "1x4" to listOf(0 to 0, 1 to 0, 2 to 0, 3 to 0),
            "2x2" to listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1), "L" to listOf(0 to 0, 1 to 0, 0 to 1),
        )
        for ((shape, rooms) in shapes) for (mask in 1 until (1 shl rooms.size)) {
            val loaded = rooms.filterIndexed { i, _ -> mask shr i and 1 == 1 }.map { it.first * 2 to it.second * 2 }
            val cells = grid(data(shape, shape), rooms.toSet()) { x, z -> x to z in loaded }
            RoomParts.fill(cells)
            assertTrue(cells.all { it == null || it.data != null }, "$shape, loaded $loaded")
        }
    }

    /** Hypixel's map shows the door between them, so the other room stays apart. */
    @Test fun roomBehindADoorStaysApart() {
        val cells = arrayOfNulls<DungeonMap.Cell>(121)
        cells[0] = DungeonMap.Cell(DungeonMap.Kind.ROOM).apply { data = ravine }
        cells[1] = DungeonMap.Cell(DungeonMap.Kind.DOOR)
        cells[2] = DungeonMap.Cell(DungeonMap.Kind.ROOM)
        RoomParts.fill(cells)
        assertEquals(null, cells[2]!!.data)
    }
}
