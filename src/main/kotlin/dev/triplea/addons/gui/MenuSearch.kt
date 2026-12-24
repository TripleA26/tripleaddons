package dev.triplea.addons.gui

/** The search box of the menu: every word has to be somewhere in the option, in any order. */
object MenuSearch {
    /** What people write for longer names. The word itself is looked for too. */
    private val SHORT = mapOf(
        "ss" to "simon says", "hp" to "health", "colour" to "color", "term" to "terminal", "terms" to "terminal",
        "pf" to "party finder", "bl" to "blacklist", "rag" to "ragnarock", "drag" to "dragon", "tp" to "leap", "toggle" to "auto",
    )
    private val SPACES = Regex("\\s+")

    /** Each word typed, with the other ways of writing it. */
    fun words(text: String): List<List<String>> = text.lowercase().trim().split(SPACES).filter { it.isNotEmpty() }.map { listOfNotNull(it, SHORT[it]) }

    /** How well an option matches, 0 if any word is missing. Its name counts more than the feature it is in ([place]), and that more than [desc]. */
    fun score(words: List<List<String>>, label: String, place: String, desc: String): Int {
        val l = label.lowercase()
        val p = place.lowercase()
        val d = desc.lowercase()
        var total = 0
        for (ways in words) {
            val best = ways.maxOf { w ->
                when {
                    starts(l, w) -> 6
                    // One or two letters are inside too many words
                    w.length < 3 -> if (starts(p, w)) 3 else 0
                    w in l -> 4
                    w in p -> 3
                    w in d -> 1
                    else -> 0
                }
            }
            if (best == 0) return 0
            total += best
        }
        return total
    }

    private fun starts(text: String, word: String): Boolean {
        var i = text.indexOf(word)
        while (i >= 0) {
            if (i == 0 || !text[i - 1].isLetterOrDigit()) return true
            i = text.indexOf(word, i + 1)
        }
        return false
    }
}
