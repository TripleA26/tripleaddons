package dev.triplea.addons.dungeon

import kotlin.random.Random

/** Makes terminals like the ones of floor 7 and answers the clicks as the server does. */
class TerminalSimulator(val match: Terminals.Match, private val rnd: Random, private val catalog: List<TermItem>) {

    val type get() = match.type
    val items: Array<TermItem> = Array(type.chestRows * 9) { FILLER }
    var solved = false
        private set

    private var row = 1
    private var target = 1
    private var light = 1
    private var step = 1

    private val grid: List<Int> = (0 until type.rows * type.cols).map { (type.top + it / type.cols) * 9 + type.left + it % type.cols }

    init {
        when (type) {
            TerminalType.PANES -> {
                grid.forEach { items[it] = pane(if (rnd.nextInt(4) == 0) "lime" else "red") }
                items[grid.random(rnd)] = pane("red")
            }
            TerminalType.NUMBERS -> grid.zip((1..grid.size).shuffled(rnd)).forEach { (i, n) -> items[i] = pane("red", n) }
            TerminalType.SAME_COLOR -> {
                do grid.forEach { items[it] = pane(Terminals.COLOR_CYCLE.random(rnd)) } while (grid.map { items[it].id }.distinct().size == 1)
            }
            TerminalType.STARTS_WITH -> {
                val (yes, no) = catalog.partition { it.name.startsWith(match.arg, true) }
                fill(yes, no)
            }
            TerminalType.SELECT -> fill(itemsOf(match.arg), COLORS.filter { it != match.arg }.flatMap(::itemsOf))
            TerminalType.MELODY -> { target = 1 + rnd.nextInt(5); melody() }
        }
    }

    private fun fill(yes: List<TermItem>, no: List<TermItem>) {
        grid.forEach { items[it] = if (rnd.nextInt(10) < 3) yes.random(rnd) else no.random(rnd) }
        items[grid.random(rnd)] = yes.random(rnd)
    }

    /** Clicks the slot of the chest. True if something changed. */
    fun click(slot: Int, right: Boolean): Boolean {
        if (solved) return false
        val item = items.getOrNull(slot) ?: return false
        if (type == TerminalType.MELODY) {
            if (slot != row * 9 + 7 || light != target) return false
            row++
            if (row > type.rows) solved = true else {
                val old = target
                do target = 1 + rnd.nextInt(5) while (target == old)
            }
            melody()
            return true
        }
        if (slot !in grid) return false
        when (type) {
            TerminalType.PANES -> items[slot] = pane(if (item.id == RED) "lime" else "red")
            TerminalType.NUMBERS -> {
                if (item.id != RED || grid.any { items[it].id == RED && items[it].count < item.count }) return false
                items[slot] = pane("lime", item.count)
            }
            TerminalType.SAME_COLOR -> {
                val now = Terminals.COLOR_CYCLE.indexOf(item.id.removeSuffix("_stained_glass_pane"))
                items[slot] = pane(Terminals.COLOR_CYCLE[Math.floorMod(now + (if (right) -1 else 1), Terminals.COLOR_CYCLE.size)])
            }
            else -> {
                if (item.glint || !wanted(item)) return false
                items[slot] = TermItem(item.id, item.name, item.count, glint = true)
            }
        }
        solved = when (type) {
            TerminalType.PANES, TerminalType.NUMBERS -> grid.none { items[it].id == RED }
            TerminalType.SAME_COLOR -> grid.map { items[it].id }.distinct().size == 1
            else -> grid.none { !items[it].glint && wanted(items[it]) }
        }
        return true
    }

    private fun wanted(item: TermItem) =
        if (type == TerminalType.STARTS_WITH) item.name.startsWith(match.arg, true) else Terminals.prefixes(match.arg).any { item.name.startsWith(it, true) }

    /** Melody: the light moves one place. Called twice a second. */
    fun beat() {
        if (type != TerminalType.MELODY || solved) return
        light += step
        if (light <= 1 || light >= 5) step = -step
        melody()
    }

    private fun melody() {
        items.fill(FILLER)
        for (r in listOf(0, type.rows + 1)) items[r * 9 + target] = pane("magenta")
        for (r in 1..type.rows) {
            for (c in 1..5) items[r * 9 + c] = pane(if (r != row) "white" else if (c == light) "lime" else "red")
            items[r * 9 + 7] = TermItem(if (r == row) "lime_terracotta" else "red_terracotta", " ")
        }
    }

    companion object {
        private const val RED = "red_stained_glass_pane"
        private val FILLER = pane("black")
        private val LETTERS = listOf("A", "B", "C", "D", "G", "M", "N", "R", "S", "T", "W")
        private val COLORS = listOf("WHITE", "ORANGE", "MAGENTA", "LIGHT BLUE", "YELLOW", "LIME", "PINK", "GRAY", "SILVER", "CYAN", "PURPLE", "BLUE", "BROWN", "GREEN", "RED", "BLACK")

        private fun pane(color: String, count: Int = 1) = TermItem("${color}_stained_glass_pane", " ", count)

        private fun itemsOf(color: String): List<TermItem> {
            val id = if (color == "SILVER") "light_gray" else color.lowercase().replace(' ', '_')
            val name = id.split('_').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
            val dye = when (color) {
                "WHITE" -> TermItem("bone_meal", "Bone Meal")
                "BLUE" -> TermItem("lapis_lazuli", "Lapis Lazuli")
                "BLACK" -> TermItem("ink_sac", "Ink Sac")
                "BROWN" -> TermItem("cocoa_beans", "Cocoa Beans")
                else -> TermItem("${id}_dye", "$name Dye")
            }
            return listOf(TermItem("${id}_wool", "$name Wool"), TermItem("${id}_concrete", "$name Concrete"), TermItem("${id}_stained_glass", "$name Stained Glass"), dye)
        }

        fun random(type: TerminalType, rnd: Random = Random) = Terminals.Match(type, when (type) {
            TerminalType.STARTS_WITH -> LETTERS.random(rnd)
            TerminalType.SELECT -> COLORS.random(rnd)
            else -> ""
        })
    }
}
