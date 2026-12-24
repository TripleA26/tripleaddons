package dev.triplea.addons.dungeon

/**
 * A Catacombs floor: Entrance (number 0), F1..F7 or M1..M7.
 * [id] ("E", "F7", "M7") is what is saved on disk and typed in commands.
 */
data class DungeonFloor(val number: Int, val master: Boolean) {

    val id: String get() = if (number == 0) "E" else (if (master) "M" else "F") + number

    /** "Floor 7" / "Master 7" / "Entrance", for messages. */
    val displayName: String get() = when {
        number == 0 -> "Entrance"
        master -> "Master $number"
        else -> "Floor $number"
    }

    override fun toString() = id

    companion object {
        /** "F7", "m7", "E", "entrance", "7" (= F7). Null when it isn't a floor. */
        fun parse(text: String): DungeonFloor? {
            val t = text.trim().uppercase()
            if (t == "E" || t == "ENTRANCE" || t == "F0") return DungeonFloor(0, false)
            val master = t.startsWith("M")
            val digits = t.removePrefix("M").removePrefix("F")
            val n = digits.toIntOrNull() ?: return null
            if (n !in 1..7) return null
            return DungeonFloor(n, master)
        }

        /** The text between the parentheses of the scoreboard line "The Catacombs (M7)": "M7", "F3", "E". */
        fun fromScoreboard(inside: String): DungeonFloor? = parse(inside)
    }
}
