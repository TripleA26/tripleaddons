package dev.triplea.addons.dungeon.map

import dev.triplea.addons.data.RunRecord

/**
 * Who cleared each room. It adds up the time everyone spends in each room until its mark appears, so passing through
 * a room, or being there only when the last mob dies, doesn't count as clearing it.
 */
class RoomCredits {

    private class Done(val at: Long, val took: Long, val by: List<String>)

    /** Cell to the time of each player in it. */
    private val time = HashMap<Int, HashMap<String, Long>>()
    private val done = HashMap<Int, Done>()
    private var last = 0L

    /** [where]: the cell of the map each living player is in. */
    fun update(before: Collection<DungeonMap.Room>, after: Collection<DungeonMap.Room>, where: Map<String, Int>, now: Long) {
        val passed = if (last == 0L) 0L else (now - last).coerceIn(0, MAX_STEP)
        last = now
        for ((name, cell) in where) time.getOrPut(cell) { HashMap() }.merge(name, passed, Long::plus)
        for (room in RoomClear.newlyCleared(before, after, COUNTED)) {
            if (room.cells.any { it in done }) continue
            val spent = HashMap<String, Long>()
            for (c in room.cells) time[c]?.forEach { (name, ms) -> spent.merge(name, ms, Long::plus) }
            val most = spent.values.maxOrNull() ?: 0L
            val by = spent.entries.filter { it.value > 0 && it.value >= most * SHARE }.sortedByDescending { it.value }.map { it.key }
            val result = Done(now, most, by)
            room.cells.forEach { done[it] = result }
        }
    }

    /** The rooms as they are saved with the run. */
    fun rooms(rooms: Collection<DungeonMap.Room>, startedAt: Long): List<RunRecord.Room> = rooms.map { r ->
        val d = r.cells.firstNotNullOfOrNull { done[it] }
        RunRecord.Room(
            r.data?.name ?: "", r.type.name, r.cells.toMutableList(),
            d?.let { (it.at - startedAt).coerceAtLeast(0) } ?: -1L, d?.took ?: 0L, d?.by.orEmpty().toMutableList(),
        )
    }

    private companion object {
        /** Everything with something to clear: not the entrance or the fairy room. */
        val COUNTED = setOf(RoomType.NORMAL, RoomType.RARE, RoomType.CHAMPION, RoomType.PUZZLE, RoomType.TRAP, RoomType.BLOOD)

        /** Part of the time of who was there the longest that you need to share the room. */
        const val SHARE = 0.4
        const val MAX_STEP = 1000L
    }
}
