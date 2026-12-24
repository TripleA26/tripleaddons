package dev.triplea.addons.util

/**
 * Messages the user can color from the GUI without typing codes: the color and bold are kept as `&x&l` at the start
 * of the saved text (so old configs and hand-typed codes keep working), and the GUI only edits the rest.
 */
object StyledText {

    /** Minecraft's 16 chat colors: code and RGB. */
    val COLORS: List<Pair<Char, Int>> = listOf(
        '0' to 0x000000, '1' to 0x0000AA, '2' to 0x00AA00, '3' to 0x00AAAA,
        '4' to 0xAA0000, '5' to 0xAA00AA, '6' to 0xFFAA00, '7' to 0xAAAAAA,
        '8' to 0x555555, '9' to 0x5555FF, 'a' to 0x55FF55, 'b' to 0x55FFFF,
        'c' to 0xFF5555, 'd' to 0xFF55FF, 'e' to 0xFFFF55, 'f' to 0xFFFFFF,
    )

    class Parts(val color: Char?, val bold: Boolean, val text: String)

    private val LEADING = Regex("^(?:[&§][0-9a-fA-FlLrR])+")

    fun parse(raw: String): Parts {
        val m = LEADING.find(raw) ?: return Parts(null, false, raw)
        var color: Char? = null
        var bold = false
        m.value.chunked(2).forEach { code ->
            val c = code[1].lowercaseChar()
            when {
                c == 'l' -> bold = true
                c == 'r' -> { color = null; bold = false }
                else -> { color = c; bold = false } // a color code resets bold in Minecraft
            }
        }
        return Parts(color, bold, raw.substring(m.value.length))
    }

    fun build(color: Char?, bold: Boolean, text: String): String =
        (color?.let { "&$it" } ?: "") + (if (bold) "&l" else "") + text

    /** `&` codes to `§` codes, for drawing. */
    fun render(raw: String): String = raw.replace('&', '§')
}
