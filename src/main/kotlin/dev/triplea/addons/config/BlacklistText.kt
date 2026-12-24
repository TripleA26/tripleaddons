package dev.triplea.addons.config

import dev.triplea.addons.config.AddonsConfig.Entry

/**
 * The blacklist as text, to pass it to somebody else: one player per line, "Name - reason".
 *
 * It is meant to be pasted in Discord, so it goes inside a code block: outside of one, Discord takes the
 * underscores of names like __Bob__ as formatting and they are lost when somebody copies the message.
 */
object BlacklistText {

    const val MAX_REASON = 60
    /** More than this isn't a list somebody made by hand. */
    const val MAX_PLAYERS = 5000

    private const val FENCE = "```"
    private val COLOR = Regex("§.")
    private val CONTROL = Regex("[\\p{Cc}\\p{Cf}]+")
    private val SPACES = Regex("\\s+")
    /** "• ", "- ", "* " or "12. " before the name. */
    private val BULLET = Regex("^(?:[•*\\-]|\\d+[.)])\\s+")
    /** The name alone, or with the reason after " - " or ": ". Other text with several words isn't a player. */
    private val LINE = Regex("^(\\w{1,16})(?:(?:\\s+[-–—]|:)\\s+(.*))?$")

    /** What an import would do. */
    class Found(val new: List<Entry>, val known: Int)

    fun write(list: List<Entry>): String = buildString {
        append(FENCE).append('\n')
        append("TripleAddons blacklist (").append(list.size).append(")\n")
        for (e in list) {
            append(e.name)
            val reason = clean(e.reason)
            if (reason.isNotEmpty()) append(" - ").append(reason)
            append('\n')
        }
        append(FENCE)
    }

    /** The players of [text], each once. Lines that aren't a player are skipped. */
    fun read(text: String): List<Entry> {
        val found = LinkedHashMap<String, Entry>()
        for (raw in text.lineSequence()) {
            val line = raw.replace(COLOR, "").replace(FENCE, "").replace(CONTROL, " ").trim().replace(BULLET, "")
            val match = LINE.matchEntire(line) ?: continue
            val name = match.groupValues[1]
            if (!AddonsConfig.NAME_REGEX.matches(name)) continue
            val entry = Entry(name, clean(match.groupValues[2]))
            // Twice in the list: the one that says why
            val before = found[name.lowercase()]
            if (before == null || before.reason.isEmpty()) found[name.lowercase()] = entry
            if (found.size >= MAX_PLAYERS) break
        }
        return found.values.toList()
    }

    /** Splits the players of [text] into the ones [mine] doesn't have and the ones it does. [self] is never added. */
    fun compare(text: String, mine: List<Entry>, self: String): Found {
        val have = mine.mapTo(HashSet()) { it.name.lowercase() }
        val (known, new) = read(text).filterNot { it.name.equals(self, ignoreCase = true) }.partition { it.name.lowercase() in have }
        return Found(new, known.size)
    }

    /** The reason can end up in party chat, in the message before the kick: one short line without colors. */
    private fun clean(reason: String) = reason.replace(COLOR, "").replace(CONTROL, " ").replace(SPACES, " ").trim().take(MAX_REASON).trim()
}
