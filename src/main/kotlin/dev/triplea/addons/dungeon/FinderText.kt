package dev.triplea.addons.dungeon

/** One party of the Party Finder of dungeons, as its item says. */
class FinderParty(
    val leader: String,
    /** "M7", "F3" or "E". Null when it can't be read. */
    val floor: String?,
    val note: String,
    val members: List<Member>,
    /** Levels you need, 0 when they don't ask for one. */
    val cata: Int,
    val classLevel: Int,
    /** Why you can't join, in the words of Hypixel. */
    val locked: String?,
) {
    class Member(val name: String, val clazz: String, val level: Int)

    /** Somebody sells the run. */
    val carry: Boolean get() = !NO_CARRY.containsMatchIn(note) && (CARRY.containsMatchIn(note) || COMP.containsMatchIn(note) && PRICE.containsMatchIn(note))

    /** What you don't have, in two or three words. Null when you can join. */
    val needs: String? get() {
        val why = locked ?: return null
        val level = why.filter { it.isDigit() }.ifEmpty { null }
        return when {
            level != null && "class" in why.lowercase() -> "Needs class $level"
            level != null && ("catacombs" in why.lowercase() || "dungeon" in why.lowercase()) -> "Needs cata $level"
            else -> why
        }
    }

    fun has(clazz: String) = members.any { it.clazz == clazz }

    /** Room for somebody who plays [clazz]. */
    fun wants(clazz: String) = clazz.isNotEmpty() && members.size < SIZE && !has(clazz)

    companion object {
        const val SIZE = 5
        private val CARRY = Regex("\\b(?:carry|carries|cary|caries|carrying|selling)\\b", RegexOption.IGNORE_CASE)
        private val COMP = Regex("\\bcomps?\\b", RegexOption.IGNORE_CASE)
        /** "25m", "7.5 mil", "800k". A small "5m" is a time, and "50k secrets" isn't money. */
        private val PRICE = Regex("\\b(?:\\d{2,3}\\s?m|\\d+[.,]\\d+\\s?m|\\d+\\s?mil|\\d{3}\\s?k)\\b(?!\\s*secret)", RegexOption.IGNORE_CASE)
        private val NO_CARRY = Regex("\\b(?:no|not|non|isn'?t)\\s+(?:a\\s+)?(?:carry|carries|cary|caries|carrying|selling)\\b", RegexOption.IGNORE_CASE)
    }
}

/** Reads the menus of the Party Finder. Everything comes without color codes. */
object FinderText {

    val CLASSES = listOf("Archer", "Berserk", "Healer", "Mage", "Tank")

    private val PARTY = Regex("^(?:\\[[^]]+] )?(\\w{1,16})'s Party$", RegexOption.IGNORE_CASE)
    private val MEMBER = Regex("^\\s*(?:\\[[^]]+] )?(\\w{1,16}): (\\w+) \\(\\D*(\\d+)\\D*\\)\\s*$")
    private val LEVEL = Regex("^(Dungeon|Catacombs|Class) Level Required: (\\d+)", RegexOption.IGNORE_CASE)
    private val LOCKED = Regex("^(?:Requires .*|You don't meet .*|You do not meet .*|Complete .* first!|You are (?:already )?in .*|This (?:party|group) is full.*)$", RegexOption.IGNORE_CASE)
    private val KEY = Regex("^(?:Dungeon|Floor|Note|Members|Class Level Required|Dungeon Level Required|Catacombs Level Required):.*", RegexOption.IGNORE_CASE)
    private val SELECTED = Regex("^(?:Currently )?Selected: (.+)$", RegexOption.IGNORE_CASE)
    private val YOUR_CLASS = Regex("^You have selected the (\\w+) Dungeon Class!$")
    private val ROMAN = mapOf("I" to 1, "II" to 2, "III" to 3, "IV" to 4, "V" to 5, "VI" to 6, "VII" to 7)

    fun isList(title: String) = title == "Party Finder"

    /** Kuudra has the same menu with the same name. */
    fun isKuudra(lore: List<String>) = lore.any { "Kuudra" in it || it.startsWith("Combat Level") }

    /** [red]: which lines of the lore are red, which is how Hypixel writes why you can't join. */
    fun party(name: String, lore: List<String>, red: Set<Int> = emptySet()): FinderParty? {
        val leader = PARTY.matchEntire(name.trim())?.groupValues?.get(1) ?: return null
        var master = false
        var floor: String? = null
        var note = ""
        var inNote = false
        var cata = 0
        var classLevel = 0
        var locked: String? = null
        val members = ArrayList<FinderParty.Member>()
        for ((at, raw) in lore.withIndex()) {
            val line = raw.trim()
            val member = MEMBER.matchEntire(raw)?.takeIf { it.groupValues[2] in CLASSES }
            when {
                line.isEmpty() -> inNote = false
                // A long note goes on in the next lines, and it can say anything
                inNote && !KEY.matches(line) && member == null && at !in red -> note += " $line"
                member != null -> { inNote = false; members += FinderParty.Member(member.groupValues[1], member.groupValues[2], member.groupValues[3].toInt()) }
                line.startsWith("Dungeon:") -> { inNote = false; master = "Master Mode" in line || "MM " in line }
                line.startsWith("Floor:") -> { inNote = false; floor = floorOf(line.substringAfter(':').trim()) }
                line.startsWith("Note:") -> { note = line.substringAfter(':').trim(); inNote = true }
                else -> {
                    inNote = false
                    val level = LEVEL.find(line)
                    if (level != null) {
                        val n = level.groupValues[2].toInt()
                        if (level.groupValues[1].equals("Class", ignoreCase = true)) classLevel = n else cata = n
                    } else if (LOCKED.matches(line) || at in red) locked = line.removeSuffix("!")
                }
            }
        }
        val name = floor?.let { if (it == "E") it else (if (master) "M" else "F") + it }
        return FinderParty(leader, name, note.trim(), members, cata, classLevel, locked)
    }

    private fun floorOf(text: String): String? {
        if (text.endsWith("Entrance")) return "E"
        val n = text.substringAfterLast(' ')
        return (ROMAN[n] ?: n.toIntOrNull()?.takeIf { it in 1..7 })?.toString()
    }

    /** Whose line this is in the list of members. */
    fun memberName(line: String): String? = MEMBER.find(line)?.groupValues?.get(1)

    /** What an option has chosen now. */
    fun selected(lore: List<String>): String? = lore.firstNotNullOfOrNull { SELECTED.matchEntire(it.trim())?.groupValues?.get(1)?.trim() }

    /** Your class, from its button in the Catacombs Gate. */
    fun gateClass(lore: List<String>): String? = if (lore.none { "dungeon class" in it.lowercase() }) null else selected(lore)?.takeIf { it in CLASSES }

    /** Your class, from the message when you change it. */
    fun chatClass(line: String): String? = YOUR_CLASS.matchEntire(line)?.groupValues?.get(1)?.takeIf { it in CLASSES }
}
