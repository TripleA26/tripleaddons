package dev.triplea.addons.dungeon

import dev.triplea.addons.data.RunRecord

/** What each player did in a run, worked out from what was saved. */
class RunStats(val run: RunRecord) {

    class Player(val mate: RunRecord.Teammate, val solo: List<RunRecord.Room>, val shared: List<RunRecord.Room>, val deaths: List<RunRecord.Death>) {
        val name get() = mate.name
        /** A shared room is split between the ones who cleared it. */
        val share = solo.size + shared.sumOf { 1.0 / it.by.size }
        /** "4+1": four alone and one with others. */
        val count = "${solo.size}${if (shared.isEmpty()) "" else "+${shared.size}"}"
        val rooms = (solo + shared).sortedBy { it.atMs }
    }

    val cleared = run.rooms.filter { it.atMs >= 0 }

    /** The one who cleared the most goes first. */
    val players: List<Player> = run.team.map { t ->
        val mine = cleared.filter { t.name in it.by }
        Player(t, mine.filter { it.by.size == 1 }, mine.filter { it.by.size > 1 }, run.deaths.filter { it.name == t.name })
    }.sortedWith(compareByDescending<Player> { it.share }.thenByDescending { it.mate.secrets ?: 0 })

    /** 0 when somebody's aren't known. */
    val mostSecrets = if (players.any { it.mate.secrets == null }) 0 else players.maxOfOrNull { it.mate.secrets!! } ?: 0

    companion object {
        private val TYPES = mapOf("NORMAL" to "Room", "CHAMPION" to "Miniboss", "RARE" to "Rare room")

        fun nameOf(room: RunRecord.Room) = room.name.ifEmpty { TYPES[room.type] ?: room.type.lowercase().replaceFirstChar(Char::uppercase) }

        fun plural(n: Int, what: String) = "$n $what${if (n == 1) "" else "s"}"

        /** For the party chat, which has no colors and takes 256 characters. */
        fun partyLine(stats: RunStats, room: Int): String {
            val full = stats.players.map { p ->
                listOfNotNull(
                    "${p.name} ${p.count}r",
                    p.mate.secrets?.let { "${it}s" },
                    p.deaths.size.takeIf { it > 0 }?.let { "${it}d" },
                ).joinToString(" ")
            }
            var line = "Rooms, secrets, deaths: "
            for ((i, p) in full.withIndex()) {
                val next = line + (if (i == 0) "" else " | ") + p
                if (next.length > room) break
                line = next
            }
            return line
        }
    }
}
