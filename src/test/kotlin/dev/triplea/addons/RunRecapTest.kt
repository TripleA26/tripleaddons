package dev.triplea.addons

import dev.triplea.addons.data.RunRecord
import dev.triplea.addons.dungeon.RunStats
import dev.triplea.addons.dungeon.SecretReply
import dev.triplea.addons.dungeon.SecretTally
import dev.triplea.addons.dungeon.map.DungeonMap
import dev.triplea.addons.dungeon.map.RoomCredits
import dev.triplea.addons.dungeon.map.RoomState
import dev.triplea.addons.dungeon.map.RoomType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RunRecapTest {

    private fun room(state: RoomState, vararg cells: Int, type: RoomType = RoomType.NORMAL) =
        DungeonMap.Room("r${cells[0]}").apply { this.state = state; this.type = type; this.cells.addAll(cells.toList()) }

    /** Plays [steps] of 250 ms, then the room gets its mark. */
    private fun clear(vararg steps: Pair<Int, Map<String, Int>>, type: RoomType = RoomType.NORMAL): RunRecord.Room {
        val credits = RoomCredits()
        val open = listOf(room(RoomState.DISCOVERED, 0, 1, 2, type = type))
        val done = listOf(room(RoomState.CLEARED, 0, 1, 2, type = type))
        var now = 1000L
        for ((n, where) in steps) repeat(n) { credits.update(open, open, where, now); now += 250 }
        credits.update(open, done, emptyMap(), now)
        credits.update(done, done, mapOf("Late" to 0), now + 250)
        return credits.rooms(done, 1000).single()
    }

    @Test
    fun `who spends the time gets the room, also from another cell of it`() {
        val r = clear(20 to mapOf("Ana" to 0, "Bob" to 2, "Cat" to 60), 4 to mapOf("Ana" to 0, "Dan" to 0))
        assertEquals(listOf("Ana", "Bob"), r.by)
        assertEquals(6000, r.atMs)
        assertTrue(r.tookMs in 5500..6000)
    }

    @Test
    fun `leaving just before the mark still counts`() =
        assertEquals(listOf("Ana"), clear(20 to mapOf("Ana" to 0), 2 to mapOf("Bob" to 0)).by)

    @Test
    fun `nobody seen, and rooms with nothing to clear`() {
        val r = clear(4 to emptyMap())
        assertTrue(r.by.isEmpty() && r.atMs >= 0)
        assertEquals(-1, clear(4 to mapOf("Ana" to 0), type = RoomType.FAIRY).atMs)
        assertEquals(listOf("Ana"), clear(4 to mapOf("Ana" to 0), type = RoomType.PUZZLE).by)
    }

    @Test
    fun `the answer of secretcount`() {
        val r = SecretReply()
        assertFalse(r.line("TripleA26: 9000"))
        assertTrue(r.line("Secret Counts:"))
        assertTrue(r.line("Bob_1: 2859"))
        assertTrue(r.line("TripleA26: 9275"))
        assertFalse(r.line("Party > TripleA26: 9275"))
        assertFalse(r.line("A mystical force prevents you digging there!"))
        assertEquals(mapOf("Bob_1" to 2859L, "TripleA26" to 9275L), r.counts)
    }

    @Test
    fun `secrets of each one`() {
        val t = SecretTally(mapOf("Me" to 100, "Coop" to 50), mapOf("Me" to 900, "Coop" to 700, "Bob" to 10, "Cat" to 20))
        val command = mapOf("Me" to 112L, "Coop" to 50L)
        assertEquals(mapOf("Me" to 12, "Coop" to 4, "Bob" to 0, "Cat" to 9), t.found(command, mapOf("Me" to 900, "Coop" to 704, "Bob" to 10, "Cat" to 29), 40))
        assertEquals(mapOf("Me" to 12, "Coop" to 0), t.found(command, mapOf("Me" to 900, "Coop" to 700, "Bob" to 10, "Cat" to 20), 40), "the API is late")
        assertEquals(mapOf("Me" to 12, "Coop" to 0, "Cat" to 1), t.found(command, mapOf("Bob" to 35991, "Cat" to 21), 40), "impossible numbers")
    }

    @Test
    fun `the message for the party fits`() {
        val run = RunRecord().apply {
            team = (1..5).map { RunRecord.Teammate("Player_Number_0$it", "Mage", "", 10 + it) }.toMutableList()
            rooms = mutableListOf(
                RunRecord.Room("A", "NORMAL", mutableListOf(0), 5, 5, mutableListOf(team[1].name)),
                RunRecord.Room("B", "NORMAL", mutableListOf(2), 5, 5, mutableListOf(team[1].name, team[0].name)),
                RunRecord.Room("C", "NORMAL", mutableListOf(4)),
            )
        }
        val stats = RunStats(run)
        assertEquals(2, stats.cleared.size)
        assertEquals(listOf(team(run, 1), team(run, 0)), stats.players.take(2).map { it.name })
        assertEquals(1.5, stats.players[0].share)
        val line = RunStats.partyLine(stats, 240)
        assertTrue(line.length <= 240 && line.startsWith("Rooms, secrets, deaths: ${team(run, 1)} 1+1r 12s | "), line)
        assertTrue(RunStats.partyLine(stats, 60).length <= 60)
    }

    private fun team(run: RunRecord, i: Int) = run.team[i].name
}
