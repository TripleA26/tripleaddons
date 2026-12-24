package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.util.DungeonState
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style
import java.util.Optional

/**
 * Your name the way you like it, on your screen, and the names the other players share ([SharedLooks]). The text is changed where it is drawn (chat lines, tab list, name
 * tag, our popups), never in the messages or the player list themselves, so everything that reads them still finds your
 * real name.
 */
object CustomName {

    const val MAX_LENGTH = 32

    private val d get() = AddonsConfig.data
    val realName: String get() = Minecraft.getInstance().user.name

    /** What is shown. An empty box keeps your real name, with the colors. */
    fun text(): String = d.nameText.trim().ifEmpty { realName }.take(MAX_LENGTH)

    val inChat: Boolean @JvmStatic get() = d.customName && d.nameInChat
    val inTab: Boolean @JvmStatic get() = d.customName && d.nameInTab
    val overHead: Boolean @JvmStatic get() = d.customName && d.nameOverHead
    val inPopups: Boolean @JvmStatic get() = d.customName && d.nameInPopups

    // ───────────────────────── Colors ─────────────────────────

    /** Class chosen in the menu to see how it looks; null = the one you play. */
    var previewClass: String? = null

    private var classAt = 0L

    /** The class of the name: the one you play, unless you are looking at another one in the menu. */
    fun currentClass(): String = previewClass ?: playedClass()

    /** The class you play, or the last one you played. */
    private fun playedClass(): String {
        val now = System.currentTimeMillis()
        if (DungeonState.inDungeon && now - classAt > 1000) {
            classAt = now
            DungeonRun.myClass()?.let { if (it in DungeonMapHud.CLASS_COLORS) d.nameLastClass = it }
        }
        return d.nameLastClass
    }

    private fun look(className: String) = NameLook(
        NameColors.Spec(
            d.nameMode, d.nameColor, d.nameStops, d.nameRepeat,
            DungeonMapHud.classColor(className) and 0xFFFFFF, d.nameMove, d.nameSpeed.coerceIn(25, 300),
        ),
        d.nameBold, d.nameItalic, d.nameUnderline,
    )

    private val own = PaintedName({ text() }) { look(currentClass()) }

    fun colorOf(letter: Int): Int = own.colorOf(letter)

    /** The name on its own. */
    fun component(base: Style = Style.EMPTY): MutableComponent = own.component(base)

    /** What the others see if you share it: the colors, and the text only if you are the maker of the mod. Null with the custom name off. */
    fun shared(): NameLook? {
        if (!d.customName) return null
        val look = look(playedClass())
        val text = text().takeIf { SharedLooks.isMaker && it != realName } ?: return look
        return NameLook(look.colors, look.bold, look.italic, look.underline, text)
    }

    // ───────────────────────── Replacing it in a text ─────────────────────────

    /** [text] with your name changed, or the same object when it isn't in it. */
    @JvmStatic
    fun decorate(text: Component): Component = replace(text, ::mine) ?: text

    /** A line of the chat, with your name, the ones the other players share and the one of the mod. */
    @JvmStatic
    fun inChat(text: FormattedText): FormattedText =
        replace(text) { word -> SharedLooks.named(word) ?: BrandWord.painted(word) ?: if (inChat) mine(word) else null } ?: text

    /** Another mod is reading the tab list to make its own one: it gets the real names, and its lines are changed when they are drawn. */
    @JvmStatic
    var readingTab = false

    /** A name of the tab list. */
    @JvmStatic
    fun inTab(text: Component): Component = inTab(text as FormattedText) as Component

    @JvmStatic
    fun inTab(text: FormattedText): FormattedText = replace(text) { word -> SharedLooks.named(word) ?: if (inTab) mine(word) else null } ?: text

    /** The name tag of another player. */
    fun overHead(tag: Component, name: String, painted: PaintedName): Component = replace(tag) { word -> painted.takeIf { word == name } } ?: tag

    private fun mine(word: String) = own.takeIf { word == realName }

    /** [text] with the names that [painted] knows changed, or null when there are none. */
    private fun replace(text: FormattedText, painted: (String) -> PaintedName?): Component? {
        try {
            if (names(text.string, painted).isEmpty()) return null

            // Letters with their style. The § codes that come inside the text become styles, so they keep working after the name
            val chars = StringBuilder()
            val styles = ArrayList<Style>()
            text.visit<Unit>({ base, part ->
                var style = base
                var i = 0
                while (i < part.length) {
                    val code = if (part[i] == '§' && i + 1 < part.length) ChatFormatting.getByCode(part[i + 1]) else null
                    if (code != null) {
                        style = if (code == ChatFormatting.RESET) base else style.applyLegacyFormat(code)
                        i += 2
                        continue
                    }
                    chars.append(part[i++])
                    styles.add(style)
                }
                Optional.empty()
            }, Style.EMPTY)

            val found = names(chars, painted)
            if (found.isEmpty()) return null
            val out = Component.empty()
            var from = 0
            for ((word, name) in found) {
                appendRuns(out, chars, styles, from, word.first)
                out.append(name.component(styles[word.first]))
                from = word.last + 1
            }
            appendRuns(out, chars, styles, from, chars.length)
            return out
        } catch (t: Throwable) {
            if (!warned) { warned = true; System.err.println("[TripleAddons] Could not change the name in a text: $t") }
            return null
        }
    }

    private var warned = false

    private fun appendRuns(out: MutableComponent, chars: CharSequence, styles: List<Style>, from: Int, to: Int) {
        var i = from
        while (i < to) {
            var j = i + 1
            while (j < to && styles[j] == styles[i]) j++
            out.append(Component.literal(chars.substring(i, j)).withStyle(styles[i]))
            i = j
        }
    }

    /** The whole words that [known] has something for, with where they are: "Triple" isn't in "TripleA". */
    internal fun <T : Any> names(text: CharSequence, known: (String) -> T?): List<Pair<IntRange, T>> {
        fun part(c: Char) = c == '_' || c in '0'..'9' || c in 'a'..'z' || c in 'A'..'Z'
        val out = ArrayList<Pair<IntRange, T>>()
        var i = 0
        while (i < text.length) {
            // A § code isn't a letter of the word after it
            if (text[i] == '§') { i += 2; continue }
            if (!part(text[i])) { i++; continue }
            val start = i
            while (i < text.length && part(text[i])) i++
            if (i - start in 2..16) known(text.substring(start, i))?.let { out.add(start until i to it) }
        }
        return out
    }

    // ───────────────────────── Chat ─────────────────────────

    /** The chat is cutting a message into lines right now. */
    @JvmStatic
    var cuttingChat = false

    private fun look() = "${d.customName}|${d.nameInChat}|${text()}|${d.nameBold}|${d.nameItalic}|${d.nameUnderline}"
    private var chatLook = ""

    fun menuOpened() { chatLook = look() }

    /** The lines already in the chat were cut to size with the old name: do them again. */
    fun menuClosed() {
        previewClass = null
        if (look() != chatLook) runCatching { Minecraft.getInstance().gui.hud.chat.rescaleChat() }
    }
}
