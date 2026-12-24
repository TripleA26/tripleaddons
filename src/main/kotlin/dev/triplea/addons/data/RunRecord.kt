package dev.triplea.addons.data

/**
 * One finished (or abandoned) dungeon run, as saved in `config/tripleaddons/runs/<floor>.jsonl`.
 * Plain fields with defaults so Gson can read files written by older or newer versions.
 */
class RunRecord {
    /** Format version of this record. */
    var v: Int = 1

    /** "E", "F1".."F7", "M1".."M7". */
    var floor: String = ""

    /** When the run started (epoch millis). */
    var startedAt: Long = 0L

    /** Total time measured by the mod, from the start (Mort) to the end of the run. */
    var durationMs: Long = 0L

    /** Time Hypixel printed in "☠ Defeated ... in 05m 12s", if seen (second precision). */
    var hypixelTimeMs: Long? = null

    /** The boss was defeated. */
    var completed: Boolean = false

    /** The start wasn't seen (you joined late or reconnected), so the times are not comparable. Never a PB. */
    var partial: Boolean = false

    var score: Int? = null
    var rank: String? = null

    /** Your class in this run ("Mage", "Archer"...), if the tab list showed it. */
    var myClass: String? = null

    /** Time of each split, from the start of the run, in the order they happened. */
    var splits: MutableList<Split> = mutableListOf()

    var deaths: MutableList<Death> = mutableListOf()

    /** Everyone in the run, you included. */
    var team: MutableList<Teammate> = mutableListOf()

    /** Secrets of the whole team and how many there were, crypts. 0 when the tab list didn't show them. */
    var secretsFound: Int = 0
    var secretsTotal: Int = 0
    var crypts: Int = 0

    /** Every room of the map, and the grid cells of the doors. Empty in the runs of older versions. */
    var rooms: MutableList<Room> = mutableListOf()
    var doors: MutableList<Int> = mutableListOf()

    class Room(
        var name: String = "",
        /** Name of a RoomType. */
        var type: String = "",
        /** Cells of the 11x11 grid of the map. */
        var cells: MutableList<Int> = mutableListOf(),
        /** When it was cleared, since the start of the run. -1 if it wasn't. */
        var atMs: Long = -1L,
        /** How long the one who was there the longest took. */
        var tookMs: Long = 0L,
        /** Who cleared it. Empty when nobody was seen in it. */
        var by: MutableList<String> = mutableListOf(),
    )

    class Split(
        /** Stable id used to compare runs: "blood", "watcher", "boss", "p.maxor", "end"... */
        var key: String = "",
        var label: String = "",
        var atMs: Long = 0L,
    )

    class Death(
        var name: String = "",
        /** "was killed by Withermancer", "fell into the void"... */
        var reason: String = "",
        var atMs: Long = 0L,
        /** Key of the split that was running when it happened ("p.storm", "boss", "clear"...). */
        var during: String = "",
    )

    class Teammate(
        var name: String = "",
        var clazz: String = "",
        var level: String = "",
        /** Secrets they found in this run. Null when it isn't known. */
        var secrets: Int? = null,
        /** Phase 3 of floor 7. */
        var terminals: Int = 0,
        var devices: Int = 0,
        var levers: Int = 0,
    )

    fun split(key: String): Split? = splits.firstOrNull { it.key == key }
}
