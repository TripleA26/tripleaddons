/*
 * Titles and slot layout from Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/utils/skyblock/dungeon/terminals/TerminalTypes.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.dungeon

import kotlin.math.abs
import kotlin.math.sign

/** The six terminals of floor 7: where their slots are in the chest and how big we draw them. */
enum class TerminalType(val label: String, val rows: Int, val cols: Int, val top: Int, val left: Int, val chestRows: Int, val cell: Int) {
    PANES("Panes", 3, 5, 1, 2, 5, 34),
    SAME_COLOR("Same color", 3, 3, 1, 3, 5, 40),
    NUMBERS("Numbers", 2, 5, 1, 2, 4, 38),
    STARTS_WITH("Starts with", 3, 7, 1, 1, 5, 30),
    SELECT("Select all", 4, 7, 1, 1, 6, 29),
    MELODY("Melody", 3, 5, 1, 1, 6, 24),
}

/** What we need to know of an item. [glint] = it shines because it was already clicked. */
class TermItem(val id: String, val name: String = "", val count: Int = 1, val glint: Boolean = false)

/**
 * What a terminal asks for right now. [need] has one number for each slot of the grid: 0 = nothing to do there.
 * Numbers: the number of the slot. Same color: how many clicks, negative = right clicks. The rest: 1.
 */
class TermView(
    val type: TerminalType,
    val rows: Int,
    val cols: Int,
    val top: Int,
    val left: Int,
    val need: IntArray,
    /** Same color: the color everything goes to. */
    val goal: Int = -1,
    /** Melody: the column to hit, where the light is and the row being played (0 = the first one). */
    val target: Int = -1,
    val at: Int = -1,
    val active: Int = 0,
) {
    /** Place in the chest of slot [i] of the grid. */
    fun slot(i: Int) = (top + i / cols) * 9 + left + i % cols
}

/** Reads the terminals. No Minecraft classes, so it can be tested alone. */
object Terminals {

    /** [arg] = the letter or the color of the title. */
    class Match(val type: TerminalType, val arg: String = "") {
        val title: String get() = when (type) {
            TerminalType.NUMBERS -> "Click in order"
            TerminalType.STARTS_WITH -> "Starts with $arg"
            TerminalType.SELECT -> arg.lowercase().replaceFirstChar { it.uppercase() } + " items"
            else -> type.label
        }
        override fun equals(other: Any?) = other is Match && other.type == type && other.arg == arg
        override fun hashCode() = type.hashCode() * 31 + arg.hashCode()
    }

    private val startsWith = Regex("^What starts with: ['\"](\\w)['\"]\\?$")
    private val select = Regex("^Select all the ([\\w ]+) items!$")

    fun identify(title: String): Match? = when (val t = title.trim()) {
        "Correct all the panes!" -> Match(TerminalType.PANES)
        "Change all to same color!" -> Match(TerminalType.SAME_COLOR)
        "Click in order!" -> Match(TerminalType.NUMBERS)
        "Click the button on time!" -> Match(TerminalType.MELODY)
        else -> startsWith.matchEntire(t)?.let { Match(TerminalType.STARTS_WITH, it.groupValues[1].uppercase()) }
            ?: select.matchEntire(t)?.let { Match(TerminalType.SELECT, it.groupValues[1].uppercase()) }
    }

    /** The title Hypixel gives it. */
    fun titleOf(m: Match): String = when (m.type) {
        TerminalType.PANES -> "Correct all the panes!"
        TerminalType.SAME_COLOR -> "Change all to same color!"
        TerminalType.NUMBERS -> "Click in order!"
        TerminalType.STARTS_WITH -> "What starts with: '${m.arg}'?"
        TerminalType.SELECT -> "Select all the ${m.arg} items!"
        TerminalType.MELODY -> "Click the button on time!"
    }

    /** The colors in the order a left click goes through them. */
    val COLOR_CYCLE = listOf("orange", "yellow", "green", "blue", "red")
    private const val PANE = "_stained_glass_pane"
    private const val BLACK = "black$PANE"

    /** Names the items of a color can start with. Some keep the ones of old versions. */
    fun prefixes(color: String): List<String> = when (val c = color.lowercase()) {
        "black" -> listOf("black", "ink")
        "blue" -> listOf("blue", "lapis")
        "brown" -> listOf("brown", "cocoa")
        "white" -> listOf("white", "bone", "wool")
        "green" -> listOf("green", "cactus")
        "red" -> listOf("red", "rose")
        "yellow" -> listOf("yellow", "dandelion")
        "silver", "light gray" -> listOf("silver", "light gray")
        else -> listOf(c)
    }

    /**
     * What the chest asks for, or null while its items are still arriving. [items] = the slots of the chest without
     * your inventory. [goal] keeps the color chosen the first time in Same color.
     */
    fun read(m: Match, items: List<TermItem?>, goal: Int = -1): TermView? {
        val t = m.type
        if (items.size < t.chestRows * 9) return null
        if (t == TerminalType.MELODY) return melody(items)
        var left = t.left
        var cols = t.cols
        if (t == TerminalType.NUMBERS && items[t.top * 9 + 1].let { it != null && it.id != BLACK }) { left = 1; cols = 7 }
        val grid = List(t.rows * cols) { items[(t.top + it / cols) * 9 + left + it % cols] ?: return null }
        fun view(need: IntArray, goal: Int = -1) = TermView(t, t.rows, cols, t.top, left, need, goal)
        return when (t) {
            TerminalType.PANES -> view(IntArray(grid.size) { if (grid[it].id == "red$PANE") 1 else 0 })
            TerminalType.NUMBERS -> view(IntArray(grid.size) { if (grid[it].id == "red$PANE") grid[it].count else 0 })
            TerminalType.STARTS_WITH -> view(IntArray(grid.size) { if (grid[it].name.startsWith(m.arg, true) && !grid[it].glint) 1 else 0 })
            TerminalType.SELECT -> {
                val names = prefixes(m.arg)
                view(IntArray(grid.size) { i -> if (!grid[i].glint && grid[i].id != BLACK && names.any { grid[i].name.startsWith(it, true) }) 1 else 0 })
            }
            else -> {
                val colors = grid.map { COLOR_CYCLE.indexOf(it.id.removeSuffix(PANE)) }
                val to = if (goal >= 0) goal else COLOR_CYCLE.indices.minBy { g -> colors.sumOf { abs(clicks(it, g)) } }
                view(IntArray(grid.size) { clicks(colors[it], to) }, to)
            }
        }
    }

    /** Clicks from a color to another, negative = right clicks, whatever is shorter. */
    fun clicks(from: Int, to: Int): Int {
        if (from < 0) return 0
        val ahead = Math.floorMod(to - from, COLOR_CYCLE.size)
        return if (ahead > 2) ahead - COLOR_CYCLE.size else ahead
    }

    private fun melody(items: List<TermItem?>): TermView? {
        val buttons = (1..4).filter { items[it * 9 + 7]?.id?.endsWith("_terracotta") == true }
        if (buttons.isEmpty()) return null
        val rows = buttons.size
        val target = (1..5).firstOrNull { items[it]?.id == "magenta$PANE" } ?: return null
        val light = (0 until rows * 9).firstOrNull { items[9 + it]?.id == "lime$PANE" && it % 9 in 1..5 }
        val active = buttons.indexOfFirst { items[it * 9 + 7]?.id == "lime_terracotta" }.takeIf { it >= 0 } ?: light?.let { it / 9 } ?: return null
        return TermView(TerminalType.MELODY, rows, 5, 1, 1, IntArray(rows * 5), target = target - 1, at = light?.let { it % 9 - 1 } ?: -1, active = active)
    }
}

/**
 * One terminal from the moment you open it until it closes, even if the server opens its menu again after each click.
 * Your clicks show at once; if the server doesn't agree after a while, what it says comes back.
 */
class TerminalSession(val match: Terminals.Match, val openedAt: Long) {

    private class Click(val slot: Int, val from: Int, val to: Int, val at: Long)

    /** A click to draw: slot and when. */
    class Mark(val slot: Int, val at: Long)

    val type get() = match.type
    var view: TermView? = null
        private set
    var total = 0
        private set
    val marks = ArrayList<Mark>()
    var wrong: Mark? = null
        private set
    /** When it was finished, 0 = not yet. */
    var doneAt = 0L
    /** Seconds it took. */
    var took = 0f
    private val pending = ArrayList<Click>()
    /** Slots with an item that always shines: the item can't say if it was clicked, so we remember it. */
    private val remembered = HashSet<Int>()
    private var shown = IntArray(0)

    val need: IntArray get() = shown
    /** The next number to click. */
    val next: Int get() = shown.filter { it > 0 }.minOrNull() ?: 0
    val left: Int get() = when (type) {
        TerminalType.MELODY -> view?.let { it.rows - done } ?: 0
        TerminalType.NUMBERS -> shown.count { it != 0 }
        else -> shown.sumOf { abs(it) }
    }
    /** Melody: rows done. */
    val done: Int get() = if (doneAt > 0) view?.rows ?: 0 else view?.active ?: 0

    /** [always] = this slot has an item that shines from the start. [again] = the items came again since the last time. */
    fun update(v: TermView?, now: Long, again: Boolean = false, always: (Int) -> Boolean = { false }) {
        if (v != null) {
            if (again) for (c in pending) if (always(c.slot)) remembered.add(c.slot)
            view = v
            for (slot in pending.map { it.slot }.distinct()) {
                val said = v.need[slot]
                val last = pending.indexOfLast { it.slot == slot && it.to == said }
                if (last >= 0) pending.subList(0, last + 1).removeAll { it.slot == slot }
            }
        }
        pending.removeAll { now - it.at > WAIT_MS && it.slot !in remembered }
        marks.removeAll { now - it.at > 1_000 }
        val base = view ?: return
        shown = base.need.copyOf()
        for (slot in remembered) if (slot in shown.indices) shown[slot] = 0
        for (c in pending) shown[c.slot] = c.to
        if (total == 0) total = if (type == TerminalType.MELODY) base.rows else left
    }

    /** You clicked slot [i] of the grid. False = nothing to send. A wrong click is only sent if [stopWrong] is false. */
    fun click(i: Int, right: Boolean, now: Long, stopWrong: Boolean): Boolean {
        val v = view ?: return false
        if (doneAt > 0) return false
        // On time or not, the server decides: with ping you click before you see it
        if (type == TerminalType.MELODY) { marks.add(Mark(0, now)); return true }
        val n = shown.getOrElse(i) { return false }
        val ok = when (type) {
            TerminalType.NUMBERS -> n != 0 && n == next
            TerminalType.SAME_COLOR -> n > 0 && !right || n < 0 && right
            else -> n != 0
        }
        if (!ok) { wrong = Mark(i, now); return !stopWrong }
        val to = if (type == TerminalType.SAME_COLOR) n - n.sign else 0
        pending.add(Click(i, n, to, now))
        shown[i] = to
        marks.add(Mark(i, now))
        return v.need.isNotEmpty()
    }

    fun finish(now: Long) {
        if (doneAt > 0) return
        doneAt = now
        took = (now - openedAt) / 1000f
    }

    private companion object {
        /** How long a click waits for the server. */
        const val WAIT_MS = 700L
    }
}

/** The message of Melody, with the words that change. */
object MelodyMessage {
    val WORDS = listOf("percent", "done", "left", "bar")
    private val word = Regex("\\{(\\w+)}")
    private val broken = Regex("\\{(?!(?:percent|done|left|bar)})\\w*}?")

    fun value(name: String, done: Int, rows: Int): String? = when (name) {
        "percent" -> "${Math.round(done * 100.0 / rows)}%"
        "done" -> "$done/$rows"
        "left" -> "${rows - done}"
        "bar" -> "[" + "#".repeat(done) + "-".repeat(rows - done) + "]"
        else -> null
    }

    fun fill(text: String, done: Int, rows: Int): String =
        word.replace(text) { value(it.groupValues[1], done, rows) ?: it.value }.trim()

    /** Deleting a letter of one of the words deletes the whole word. */
    fun clean(text: String): String = broken.replace(text, "")
}
