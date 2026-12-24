package dev.triplea.addons.dungeon

import java.util.Locale

/** Reads the texts of the dungeon reward chests and Croesus. Plain strings in (no color codes), no game classes. */
object ChestText {

    val CHESTS = listOf("Wood", "Gold", "Diamond", "Emerald", "Obsidian", "Bedrock")

    private val REWARDS = Regex("^(WOOD|GOLD|DIAMOND|EMERALD|OBSIDIAN|BEDROCK) CHEST REWARDS(?: \\(\\d+\\))?$")
    private val KISMET = Regex("^You used a Kismet Feather!(?: \\(\\d+\\))?$")
    private val ESSENCE = Regex("^(\\w+) Essence(?: x([\\d,]+))?$")
    private val SHARD = Regex("^(.+) Shard(?: x([\\d,]+))?$")
    private val COINS = Regex("^([\\d,]+) Coins?$")
    private val CROESUS = Regex("^(?:\\(\\d+/\\d+\\) )?Croesus$")
    private val RUN_TITLE = Regex("^(Master )?(?:Mode )?(?:The )?Catacombs - (?:Floor ([IVX]+)|Entrance)$")
    private val RUN_MENU = Regex("^(?:Master )?(?:Mode )?(?:The )?Catacombs - (?:Flo|Entr)")
    private val BOOK = Regex("^Enchanted Book \\((.+ (?:[IVX]+|\\d+))\\)$")
    private val PET = Regex("^\\[Lvl \\d+] (.+)$")
    private val AMOUNT = Regex("^(.+) x([\\d,]+)$")
    private val PET_TIERS = mapOf(
        0xFFFFFF to "COMMON", 0x55FF55 to "UNCOMMON", 0x5555FF to "RARE", 0xAA00AA to "EPIC", 0xFFAA00 to "LEGENDARY", 0xFF55FF to "MYTHIC",
    )
    private val RUN_FLOOR = Regex("^(?:Tier: |Floor: )?Floor ([IVX]+)$")
    private val BOOK_LINE = Regex("^[A-Z][A-Za-z' -]+ (?:[IVX]+|\\d+)$")

    /** Chest type of a menu title ("Obsidian", "Obsidian Chest"), or null. */
    fun chestTitle(title: String): String? = CHESTS.firstOrNull { title == it || title == "$it Chest" }

    /** "OBSIDIAN CHEST REWARDS" in chat: Hypixel only prints it once the chest is really yours. */
    fun openedChest(line: String): String? =
        REWARDS.matchEntire(line.trim())?.let { m -> CHESTS.first { it.equals(m.groupValues[1], ignoreCase = true) } }

    fun usedKismet(line: String) = KISMET.matches(line.trim())

    class Cost(val coins: Long, val key: Boolean)

    /** What a chest costs, from the lore of its open button. null = the button isn't there yet or it is already opened. */
    fun cost(lore: List<String>): Cost? {
        if (isOpened(lore)) return null
        val from = lore.indexOfFirst { it.trim().removeSuffix(":") == "Cost" }
        if (from < 0) return null
        var coins = 0L
        var key = false
        for (raw in lore.drop(from + 1)) {
            val line = raw.trim()
            if (line.isEmpty()) break
            COINS.matchEntire(line)?.let { coins += number(it.groupValues[1]) }
            if (line.removeSuffix(" x1").removePrefix("1x ") == "Dungeon Chest Key") key = true
        }
        // Without a key in your inventory the button may only say it below the cost
        if (lore.any { it.trim() == "Requires a Dungeon Chest Key" }) key = true
        return Cost(coins, key)
    }

    /** "Wither Essence x16" -> (ESSENCE_WITHER, 16). */
    fun essence(name: String): Pair<String, Int>? = ESSENCE.matchEntire(name)?.let { m ->
        "ESSENCE_" + m.groupValues[1].uppercase(Locale.ROOT) to count(m.groupValues[2])
    }

    /** "Apex Dragon Shard" -> (SHARD_APEX_DRAGON, 1). */
    fun shard(name: String): Pair<String, Int>? = SHARD.matchEntire(name)?.let { m ->
        "SHARD_" + m.groupValues[1].uppercase(Locale.ROOT).replace(' ', '_').replace("'", "") to count(m.groupValues[2])
    }

    // ── The menu of one run in Croesus: every chest is an item with what it has in its lore

    /** Menu of one run. The title can be cut before the floor. */
    fun isRunMenu(title: String) = RUN_MENU.containsMatchIn(title)

    /** The rewards written in the lore of a chest, or empty if it doesn't list them. */
    fun contents(lore: List<String>): List<String> {
        val from = lore.indexOfFirst { it.trim().removeSuffix(":") == "Contents" }
        if (from < 0) return emptyList()
        return lore.drop(from + 1).map { it.trim() }.takeWhile { it.isNotEmpty() && it.removeSuffix(":") != "Cost" }
    }

    fun isOpened(lore: List<String>) = lore.any { it.contains("already opened", ignoreCase = true) }

    class Reward(val name: String, val id: String, val count: Int)

    /**
     * One line of the contents. [color] is the color of the name (the tier of a pet is only there), [idOf] the id of an
     * item by its name and [known] whether there is a price for an id.
     */
    fun reward(line: String, color: Int, idOf: (String) -> String?, known: (String) -> Boolean): Reward {
        BOOK.matchEntire(line)?.let { return Reward(it.groupValues[1], bookId(it.groupValues[1], known), 1) }
        essence(line)?.let { (id, n) -> return Reward(line.substringBefore(" x"), id, n) }
        PET.matchEntire(line)?.let { m ->
            val tier = PET_TIERS[color] ?: return Reward(line, "", 1)
            return Reward(line, "PET-${m.groupValues[1].uppercase(Locale.ROOT).replace(' ', '_')}-$tier", 1)
        }
        val amount = AMOUNT.matchEntire(line)
        val name = amount?.groupValues?.get(1) ?: line
        val n = amount?.let { count(it.groupValues[2]) } ?: 1
        val id = idOf(name) ?: idOf(name.removePrefix("Shiny ")) ?: shard(line)?.first ?: when {
            name.endsWith(" Dye") -> "DYE_" + name.removeSuffix(" Dye").uppercase(Locale.ROOT).replace(' ', '_')
            else -> ""
        }
        return Reward(name, id, n)
    }

    /** "Wisdom I" -> ENCHANTMENT_ULTIMATE_WISDOM_1. The menu doesn't say which ones are ultimate, the Bazaar does. */
    private fun bookId(name: String, known: (String) -> Boolean): String {
        val level = name.substringAfterLast(' ').let { l -> l.toIntOrNull() ?: roman(l) }
        val base = name.substringBeforeLast(' ').uppercase(Locale.ROOT).replace("'", "").replace(' ', '_').replace('-', '_')
        return listOf("ENCHANTMENT_${base}_$level", "ENCHANTMENT_ULTIMATE_${base}_$level").let { ids -> ids.firstOrNull(known) ?: ids[0] }
    }

    enum class RunState { NEW, OPENED, DONE }

    /** State of a run in the Croesus list, null if it isn't a run. */
    fun runState(lore: List<String>): RunState? = when {
        lore.any { it.trim() == "No more chests to open!" } -> RunState.DONE
        openedType(lore) != null -> RunState.OPENED
        lore.any { it.trim() == "No chests opened yet!" } -> RunState.NEW
        else -> null
    }

    /** "Opened Chest: Wood" -> Wood. */
    fun openedType(lore: List<String>): String? = lore.firstOrNull { it.trim().startsWith("Opened Chest:", ignoreCase = true) }?.substringAfter(':')?.trim()

    fun isCroesus(title: String) = CROESUS.matches(title)

    /** The item in the middle of the list when you have no runs left. */
    fun isNoRuns(name: String) = name.trim() == "No treasures!"

    /** "Master Catacombs - Floor VII" -> M7. The title is sometimes cut before the number, then null. */
    fun runTitleFloor(title: String): String? = RUN_TITLE.matchEntire(title)?.let { m ->
        val roman = m.groupValues[2]
        if (roman.isEmpty()) "E" else (if (m.groupValues[1].isNotEmpty()) "M" else "F") + roman(roman)
    }

    /** Floor of a run in the Croesus menu, from the name and lore of its head. */
    fun runItemFloor(name: String, lore: List<String>): String? {
        if ("Catacombs" !in name) return null
        val n = lore.firstNotNullOfOrNull { RUN_FLOOR.matchEntire(it.trim())?.groupValues?.get(1) } ?: return null
        return (if ("Master" in name) "M" else "F") + roman(n)
    }

    /** Name of an enchanted book: the menu calls them all "Enchanted Book", the enchant is in the lore. */
    fun bookName(id: String, lore: List<String>): String {
        lore.take(4).firstOrNull { BOOK_LINE.matches(it.trim()) }?.let { return it.trim() }
        val level = id.substringAfterLast('_').toIntOrNull() ?: 0
        val words = id.removePrefix("ENCHANTMENT_").removePrefix("ULTIMATE_").substringBeforeLast('_').lowercase(Locale.ROOT).split('_')
        return words.joinToString(" ") { w -> w.replaceFirstChar { it.uppercase(Locale.ROOT) } } + " " + toRoman(level)
    }

    private fun count(s: String) = if (s.isEmpty()) 1 else number(s).toInt().coerceAtLeast(1)
    private fun number(s: String) = s.replace(",", "").toLongOrNull() ?: 0L

    fun roman(r: String): Int {
        val v = mapOf('I' to 1, 'V' to 5, 'X' to 10)
        var total = 0
        for (i in r.indices) {
            val c = v[r[i]] ?: 0
            val n = if (i + 1 < r.length) v[r[i + 1]] ?: 0 else 0
            total += if (c < n) -c else c
        }
        return total
    }

    private fun toRoman(n: Int) = listOf("", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X").getOrElse(n) { n.toString() }
}
