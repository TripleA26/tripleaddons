package dev.triplea.addons.gui

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.DropIcons
import dev.triplea.addons.data.ProfitTotals
import dev.triplea.addons.gui.AddonsScreen.C
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.item.ItemStack
import kotlin.math.max
import kotlin.math.min

/** What the profit HUD and the profit screen draw the same way: the graph, the item tiles and the colors. */
object ProfitArt {

    const val TILE = 20
    const val GOLD = 0xFFE7B24A.toInt()

    fun sign(v: Long) = if (v < 0) C.DANGER else C.OK

    /** The item colors, with the dark ones a bit lighter so they can be read on a dark panel. */
    fun readable(rgb: Int): Int = 0xFF000000.toInt() or when (rgb) {
        -1 -> C.TEXT and 0xFFFFFF
        0x5555FF -> 0x7C86FF
        0xAA00AA -> 0xC45BD6
        0xAA0000 -> 0xE0566B
        0x00AA00 -> 0x4CC25A
        0x000000, 0x555555 -> 0x80838E
        else -> rgb
    }

    // ── Text
    private val font get() = Minecraft.getInstance().font
    private val shadow get() = AddonsConfig.data.guiTextShadow

    fun spacedWidth(t: String) = t.sumOf { font.width(it.toString()) + 1 } - 1

    fun spaced(ctx: GuiGraphicsExtractor, t: String, x: Int, y: Int, color: Int) {
        var xx = x
        for (ch in t) { ctx.text(font, ch.toString(), xx, y, color, shadow); xx += font.width(ch.toString()) + 1 }
    }

    /** Text that ends at [x]. */
    fun right(ctx: GuiGraphicsExtractor, t: String, x: Int, y: Int, color: Int) = ctx.text(font, t, x - font.width(t), y, color, shadow)

    fun fit(text: String, maxW: Int): String {
        if (font.width(text) <= maxW) return text
        var t = text
        while (t.isNotEmpty() && font.width("$t…") > maxW) t = t.dropLast(1)
        return "$t…"
    }

    fun wrap(text: String, maxW: Int): List<String> {
        val lines = ArrayList<String>()
        var cur = ""
        for (word in text.split(' ')) {
            val next = if (cur.isEmpty()) word else "$cur $word"
            if (font.width(next) > maxW && cur.isNotEmpty()) { lines.add(cur); cur = word } else cur = next
        }
        if (cur.isNotEmpty()) lines.add(cur)
        return lines
    }

    /** Names of the chests in their colors. */
    fun chestColor(type: String): Int = when (type) {
        "Gold" -> 0xFFFFAA00
        "Diamond" -> 0xFF55FFFF
        "Emerald" -> 0xFF4CC25A
        "Obsidian" -> 0xFFC45BD6
        "Bedrock" -> 0xFFA3A6B3
        else -> 0xFFC79A62
    }.toInt()

    fun fade(color: Int, a: Float) = ((((color ushr 24) and 0xFF) * a.coerceIn(0f, 1f)).toInt() shl 24) or (color and 0xFFFFFF)

    /** An item on a tile of its rarity color. */
    fun tile(ctx: GuiGraphicsExtractor, drop: ProfitTotals.Drop, x: Int, y: Int, size: Int = TILE) = tile(ctx, DropIcons.get(drop.id), drop.color, x, y, size)

    fun tile(ctx: GuiGraphicsExtractor, stack: ItemStack, rarity: Int, x: Int, y: Int, size: Int = TILE) {
        val c = readable(rarity)
        ctx.fill(x, y, x + size, y + size, 0x70101116)
        ctx.fill(x, y, x + size, y + size, fade(c, 0.22f))
        ctx.fill(x, y + size - 1, x + size, y + size, fade(c, 0.85f))
        if (size < 18) small(ctx, stack, x + 1, y + 1, size - 2) else ctx.item(stack, x + (size - 16) / 2, y + (size - 16) / 2)
    }

    /** An item smaller than its usual 16 pixels. */
    fun small(ctx: GuiGraphicsExtractor, stack: ItemStack, x: Int, y: Int, size: Int) {
        ctx.pose().pushMatrix()
        ctx.pose().translate(x.toFloat(), y.toFloat())
        ctx.pose().scale(size / 16f, size / 16f)
        ctx.item(stack, 0, 0)
        ctx.pose().popMatrix()
    }

    /** Which point is drawn at column [c] of [w]. 0 = the start, before the first chest. */
    private fun indexAt(c: Int, w: Int, count: Int) = if (c >= w - 1) count else (c.toLong() * (count + 1) / w).toInt()

    /** Position in [points] under the mouse, or null at the start of the graph. */
    fun pointAt(c: Int, w: Int, points: List<ProfitTotals.Point>): Int? = (indexAt(c, w, points.size) - 1).takeIf { it >= 0 }

    /**
     * Your profit chest by chest: one step up or down for each one, green over zero and red under it.
     * [last] replaces the final value while it is still counting up.
     */
    fun graph(ctx: GuiGraphicsExtractor, points: List<ProfitTotals.Point>, x: Int, y: Int, w: Int, h: Int, last: Long? = null) {
        val n = points.size
        fun value(i: Int) = if (i == 0) 0L else if (i == n && last != null) last else points[i - 1].total
        var lo = 0L
        var hi = 1L
        for (i in 0..n) { lo = min(lo, value(i)); hi = max(hi, value(i)) }
        fun py(v: Long) = y + h - 1 - ((v - lo).toDouble() / (hi - lo) * (h - 1)).toInt()
        val zero = py(0L)
        ctx.fill(x, zero, x + w, zero + 1, 0x38FFFFFF)
        var from = 0
        var before = zero
        while (from < w) {
            val i = indexAt(from, w, n)
            var to = from + 1
            while (to < w && indexAt(to, w, n) == i) to++
            val v = value(i)
            val top = py(v)
            val color = sign(v)
            if (top < zero) ctx.fill(x + from, top + 1, x + to, zero, fade(color, 0.24f))
            else if (top > zero) ctx.fill(x + from, zero + 1, x + to, top, fade(color, 0.24f))
            if (i > 0) {
                ctx.fill(x + from, top, x + to, top + 1, color)
                if (top != before) ctx.fill(x + from, min(top, before), x + from + 1, max(top, before) + 1, color)
            }
            before = top
            from = to
        }
    }
}
