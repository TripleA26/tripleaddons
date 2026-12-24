package dev.triplea.addons

import dev.triplea.addons.dungeon.map.DungeonMap.Room
import dev.triplea.addons.dungeon.map.RoomClear
import dev.triplea.addons.dungeon.map.RoomState
import dev.triplea.addons.dungeon.map.RoomType
import kotlin.test.Test
import kotlin.test.assertEquals

class RoomClearTest {
    private fun room(key: String, state: RoomState, vararg cells: Int, type: RoomType = RoomType.NORMAL) =
        Room(key).also { it.state = state; it.type = type; it.cells.addAll(cells.toList()) }

    private fun cleared(before: Room?, after: Room) = RoomClear.newlyCleared(listOfNotNull(before), listOf(after)).size

    @Test fun markAppears() {
        assertEquals(1, cleared(room("a", RoomState.DISCOVERED, 0), room("a", RoomState.CLEARED, 0)))
        assertEquals(1, cleared(room("a", RoomState.DISCOVERED, 0), room("a", RoomState.GREEN, 0)))
    }

    @Test fun onlyOnce() {
        assertEquals(0, cleared(room("a", RoomState.CLEARED, 0), room("a", RoomState.GREEN, 0)))
        assertEquals(0, cleared(room("a", RoomState.CLEARED, 0), room("a", RoomState.CLEARED, 0)))
    }

    @Test fun sameRoomWithAnotherNameOrMoreCells() {
        assertEquals(1, cleared(room("?0", RoomState.DISCOVERED, 0, 1), room("Mines", RoomState.CLEARED, 0, 1, 2)))
        assertEquals(0, cleared(room("?0", RoomState.CLEARED, 0, 1), room("Mines", RoomState.CLEARED, 0, 1, 2)))
    }

    @Test fun notWhenYouJoinLate() {
        assertEquals(0, cleared(null, room("a", RoomState.CLEARED, 0)))
        assertEquals(0, cleared(room("a", RoomState.UNDISCOVERED, 0), room("a", RoomState.CLEARED, 0)))
    }

    @Test fun roomsWithoutStarredMobs() {
        assertEquals(0, cleared(room("a", RoomState.DISCOVERED, 0, type = RoomType.PUZZLE), room("a", RoomState.GREEN, 0, type = RoomType.PUZZLE)))
    }
}
