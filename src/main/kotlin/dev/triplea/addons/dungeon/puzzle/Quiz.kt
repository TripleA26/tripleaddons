/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/solvers/puzzles/QuizSolver.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.dungeon.puzzle

/**
 * Reads the questions of Oruo from the chat and looks for them in [answers], the list of the mod. [learned] has the ones it
 * didn't have or had wrong, saved when you got them right.
 */
class Quiz(
    private val answers: Map<String, List<String>>,
    private val learned: MutableMap<String, Learned>,
    private val year: () -> Int,
) {

    /** [instead] is what the list of the mod said then, null if it didn't have the question. */
    class Learned(val answer: String, val instead: List<String>?)

    var question: String? = null
        private set
    val options = arrayOfNulls<String>(3)
    var stage = 0
        private set
    var finished = false
        private set

    /** The option you clicked last. */
    private var clicked: Int? = null
    private val lines = ArrayList<String>()

    /** 0 to 2, or null while it isn't known. */
    val answer: Int?
        get() {
            val q = question ?: return null
            if (YEAR in q) return find(listOf("Year ${year()}"))
            val list = listed(q)
            val own = learned[plain(q).trim()]
            // Yours goes first, unless a newer version of the mod has changed that answer
            if (own != null && own.instead == list) find(listOf(own.answer))?.let { return it }
            return list?.let(::find) ?: own?.let { find(listOf(it.answer)) }
        }

    private fun find(good: List<String>): Int? {
        val (no, yes) = good.partition { it.startsWith("!") }
        // "Which of these is not...": the only one that isn't in the list
        if (yes.isEmpty()) return options.indices.singleOrNull { i -> options[i]?.let { o -> no.none { same(o, it.drop(1)) } } ?: return null }
        return options.indexOfFirst { o -> o != null && yes.any { same(o, it) } }.takeIf { it >= 0 }
    }

    /** The three options are there and none of them is a known answer. */
    val unsure: Boolean get() = options.all { it != null } && answer == null

    fun click(option: Int) { clicked = option }

    /** You got it right with [option]. Returns the answer if it is a new one. */
    private fun learn(option: Int): String? {
        val q = question ?: return null
        val said = options[option] ?: return null
        if (YEAR in q || answer == option) return null
        learned[plain(q).trim()] = Learned(said, listed(q))
        return said
    }

    private fun listed(q: String): List<String>? {
        val asked = plain(q)
        return answers.entries.firstOrNull { (key, _) -> plain(key).let { it in asked || asked.length >= 30 && asked in it } }?.value
    }

    /** Returns true when the wait for the next question starts, with its number in [stage]. [me] is your name. */
    fun chat(text: String, me: String, onLearned: (String) -> Unit = {}): Boolean {
        if (text.startsWith(ORUO)) {
            val said = text.removePrefix(ORUO)
            val right = RIGHT.find(said)
            if (right != null) {
                if (right.groupValues[1] == me) clicked?.let(::learn)?.let(onLearned)
                if ("final question" in said) finished = true
                clear()
                return false
            }
            val next = when {
                said.startsWith("I am Oruo") -> 1
                said.startsWith("2 questions left") -> 2
                said.startsWith("One more question") -> 3
                else -> return false
            }
            clear()
            stage = next
            return true
        }
        if (stage == 0 || finished) return false
        val option = "ⓐⓑⓒ".indexOf(text.firstOrNull() ?: return false)
        if (option >= 0) {
            if (option == 0) question = join()
            options[option] = text.drop(1).trim()
            return false
        }
        if (text.startsWith("Question #")) { lines.clear(); return false }
        if (':' !in text && '[' !in text) lines.add(text)
        return false
    }

    /** The question can take two lines. */
    private fun join(): String? {
        val end = lines.indexOfLast { it.endsWith("?") }
        if (end < 0) return lines.lastOrNull()
        val from = (end downTo maxOf(0, end - 2)).firstOrNull { STARTS.containsMatchIn(lines[it]) } ?: end
        return lines.subList(from, end + 1).joinToString(" ")
    }

    private fun clear() {
        question = null
        options.fill(null)
        clicked = null
        lines.clear()
    }

    companion object {
        private const val ORUO = "[STATUE] Oruo the Omniscient: "
        private val RIGHT = Regex("^(\\w{1,16}) answered .*correctly!$")
        private val STARTS = Regex("^(?:What|Which|How|Who|Where|When)\\b")

        private const val YEAR = "What SkyBlock year is it?"

        /** Hypixel writes some names in more than one way: Spider's Den, Spiders Den, the Hub, Hub. */
        private fun plain(s: String) = s.lowercase().filter { it.isLetterOrDigit() || it == ' ' }.split(' ').filter { it.isNotEmpty() && it != "the" }.joinToString(" ", " ", " ")

        /** A number is enough: "81" is "81 Fairy Souls". */
        private fun same(option: String, answer: String) =
            if (answer.all { it.isDigit() }) option.substringBefore(' ').replace(",", "") == answer else plain(option) == plain(answer)

        /** The first year of SkyBlock started on 11 June 2019, and each one lasts 124 hours. */
        fun yearAt(ms: Long): Int = ((ms / 1000 - 1_560_276_000) / 446_400).toInt() + 1
    }
}
