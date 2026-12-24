package dev.triplea.addons.feature

import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.TextColor

/** The colors and letters of a name. [text] is what to write instead of it, only for the maker of the mod. */
class NameLook(val colors: NameColors.Spec, val bold: Boolean, val italic: Boolean, val underline: Boolean, val text: String? = null)

/** A name whose letters get their color each time they are drawn, so the ones that are already in the chat move too. */
open class PaintedName(private val text: () -> String, private val look: () -> NameLook?) {

    /** A text color that belongs to a letter of a name. */
    interface Letter {
        fun `tripleAddons$paint`(name: PaintedName, letter: Int)
        fun `tripleAddons$scrambled`(): Boolean
    }

    private var colors = IntArray(0)
    private var colorsAt = 0L

    /** Color of a letter right now, 0xRRGGBB, or -1 if the name has no look any more. Worked out once every few milliseconds for the whole name. */
    fun colorOf(letter: Int): Int {
        val now = System.nanoTime()
        val n = text().length
        if (colors.size != n || now - colorsAt > 4_000_000L) {
            colors = paint(n, now / 1e9) ?: return -1
            colorsAt = now
        }
        return colors[letter.coerceIn(0, n - 1)]
    }

    /** The color of each of the [n] letters, or null if the name has no look any more. */
    protected open fun paint(n: Int, seconds: Double): IntArray? {
        val spec = (look() ?: return null).colors
        return IntArray(n) { NameColors.at(it, n, seconds, spec) }
    }

    /** The letter is drawn as a random one right now. */
    open fun scrambled(letter: Int): Boolean = false

    /** The name on its own. */
    fun component(base: Style = Style.EMPTY): MutableComponent {
        val out = Component.empty()
        val name = text()
        val l = look() ?: return out.append(Component.literal(name).withStyle(base))
        name.forEachIndexed { i, c ->
            val color = TextColor.fromRgb(colorOf(i))
            (color as Any as? Letter)?.`tripleAddons$paint`(this, i)
            out.append(Component.literal(c.toString()).withStyle(base.withColor(color).withBold(l.bold).withItalic(l.italic).withUnderlined(l.underline)))
        }
        return out
    }
}
