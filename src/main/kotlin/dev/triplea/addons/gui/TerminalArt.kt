package dev.triplea.addons.gui

import com.mojang.blaze3d.platform.NativeImage
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.TerminalSession
import dev.triplea.addons.dungeon.TerminalType
import dev.triplea.addons.feature.CustomName
import dev.triplea.addons.feature.DungeonMapHud
import dev.triplea.addons.feature.NameColors
import dev.triplea.addons.feature.NameColors.mix
import dev.triplea.addons.util.ColorUtil
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.Identifier
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** How a terminal looks and sounds. The ready-made ones and yours are the same thing. */
class TerminalLook(
    var name: String = "",
    /** Only the edges of the slots. */
    var lines: Boolean = false,
    /** The same ones as your name: [NameColors]. */
    var mode: Int = NameColors.FADE,
    var solid: Int = 0x3FB8AF,
    var stops: MutableList<Int> = mutableListOf(0x7FE8DC, 0x14C2B4),
    var move: Int = NameColors.STILL,
    var speed: Int = 100,
    /** Right clicks, and the column to hit in Melody. */
    var second: Int = 0xF0A63A,
    var background: Int = 0x101719,
    var opacity: Int = 80,
    var gap: Int = 2,
    var round: Int = 0,
    /** 0 none, 1 pop, 2 sink, 3 ring. */
    var effect: Int = 1,
    /** 0 none, then [TerminalMenu.SOUNDS]. */
    var sound: Int = 1,
    var volume: Int = 60,
) {
    fun copy(name: String) = TerminalLook(name, lines, mode, solid, stops.toMutableList(), move, speed, second, background, opacity, gap, round, effect, sound, volume)

    companion object {
        val READY = listOf(
            TerminalLook("Triple"),
            TerminalLook("Classic", mode = NameColors.SOLID, solid = 0x55DD55, second = 0xE0566B, background = 0x1A1A1A, opacity = 60, round = 5, effect = 0, sound = 5),
            TerminalLook("Necron", stops = mutableListOf(0xFF6A48, 0xA32020), second = 0xFFD24A, background = 0x1A0F0E, effect = 2, sound = 4),
            TerminalLook("Storm", stops = mutableListOf(0x9CF0FF, 0x3D7BFF), second = 0xFFD24A, background = 0x0E1420, round = 3, move = NameColors.SHINE, sound = 3, effect = 3),
            TerminalLook("Class", mode = NameColors.CLASS, sound = 2),
            TerminalLook("White", lines = true, mode = NameColors.SOLID, solid = 0xFFFFFF, second = 0xFFB347, opacity = 50, gap = 4, effect = 3, sound = 2),
            TerminalLook("Goldor", lines = true, stops = mutableListOf(0xFFE07A, 0xE08A1B), second = 0x55C8F0, background = 0x17130A, opacity = 65, gap = 3, effect = 1, sound = 5),
            TerminalLook("Rainbow", lines = true, mode = NameColors.RAINBOW, move = NameColors.SLIDE, second = 0xFFFFFF, opacity = 60, gap = 4, round = 5, effect = 3, sound = 3),
        )
        const val MAX_OWN = 6

        /** The one you use now. */
        val current: TerminalLook get() {
            val d = AddonsConfig.data
            return d.terminalOwn.firstOrNull { it.name == d.terminalLook } ?: READY.firstOrNull { it.name == d.terminalLook } ?: READY[0]
        }

        fun freeName() = generateSequence(1) { it + 1 }.map { "Custom $it" }.first { n -> AddonsConfig.data.terminalOwn.none { it.name == n } }

        /** Renames the one you use, if it's yours and no other has that name. */
        fun rename(name: String) {
            val d = AddonsConfig.data
            val now = current
            if (d.terminalOwn.none { it === now } || (d.terminalOwn + READY).any { it !== now && it.name == name }) return
            now.name = name
            d.terminalLook = name
        }

        /** The one you use, to change it. A ready-made one stays as it is: you get a copy. Null = no room for more. */
        fun edit(): TerminalLook? {
            val d = AddonsConfig.data
            val now = current
            if (d.terminalOwn.any { it === now }) return now
            if (d.terminalOwn.size >= MAX_OWN) return null
            val name = freeName()
            return now.copy(name).also { d.terminalOwn.add(it); d.terminalLook = name }
        }
    }
}

/** White shapes with smooth round corners, painted once for each size and tinted when they are drawn. */
private object Masks {
    private data class Key(val w: Int, val h: Int, val r: Int, val stroke: Int)

    private var made = 0
    private val cache = object : LinkedHashMap<Key, Identifier>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Identifier>): Boolean {
            if (size <= 48) return false
            Minecraft.getInstance().textureManager.release(eldest.value)
            return true
        }
    }

    /** [stroke] 0 = filled, more = only the edge, that thick. */
    fun get(w: Int, h: Int, r: Int, stroke: Int): Identifier = cache.getOrPut(Key(w, h, r, stroke)) {
        val image = NativeImage(w, h, false)
        for (y in 0 until h) for (x in 0 until w) {
            val inside = 0.5f - distance(x + 0.5f, y + 0.5f, w, h, r)
            val a = if (stroke == 0) inside else min(inside, stroke - inside + 1f)
            image.setPixel(x, y, ((a.coerceIn(0f, 1f) * 255).toInt() shl 24) or 0xFFFFFF)
        }
        val id = Identifier.fromNamespaceAndPath("tripleaddons", "terminal/${made++}")
        Minecraft.getInstance().textureManager.register(id, DynamicTexture({ "TripleAddons terminal" }, image))
        id
    }

    // RenderPipeline is in another package in 26.3, so the tinted blit is looked up by its shape
    private val pipeline = RenderPipelines::class.java.getField("GUI_TEXTURED").get(null)
    private val blit = GuiGraphicsExtractor::class.java.methods
        .first { it.name == "blit" && it.parameterCount == 11 && it.parameterTypes[1] == Identifier::class.java }

    fun draw(ctx: GuiGraphicsExtractor, shape: Identifier, x: Int, y: Int, w: Int, h: Int, color: Int) {
        blit.invoke(ctx, pipeline, shape, x, y, 0f, 0f, w, h, w, h, color)
    }

    /** From the edge of the rounded box, negative inside. */
    private fun distance(x: Float, y: Float, w: Int, h: Int, r: Int): Float {
        val dx = abs(x - w / 2f) - w / 2f + r
        val dy = abs(y - h / 2f) - h / 2f + r
        val ox = max(dx, 0f); val oy = max(dy, 0f)
        return min(max(dx, dy), 0f) + sqrt(ox * ox + oy * oy) - r
    }
}

/** Where everything of a terminal goes, in pixels of the window. [u] = the size of one unit. */
class TerminalLayout(s: TerminalSession, look: TerminalLook, cx: Int, cy: Int, val u: Float) {
    private fun px(units: Float) = (units * u).roundToInt()

    private val v = s.view!!
    private val d = AddonsConfig.data
    val melody = v.type == TerminalType.MELODY
    val rows = v.rows
    val cols = v.cols
    val cell = px(v.type.cell.toFloat())
    val gap = px(look.gap.toFloat())
    val step = cell + gap
    val pad = px(6f)
    val head = if (d.terminalTitle || d.terminalTime) px(13f) else 0
    val bar = if (d.terminalProgress) px(6f) else 0
    /** Room for the arrows of Melody, over and under the rows. */
    val arrows = if (melody) px(9f) else 0
    val buttonW = if (melody) px(52f) else 0
    val w = cols * step - gap + (if (melody) gap + px(4f) + buttonW else 0)
    val gridH = rows * step - gap
    val x = cx - w / 2
    /** The whole box. */
    val boxH = gridH + arrows * 2 + head + bar + pad * 2
    val boxY = cy - boxH / 2
    /** The first row. */
    val y = boxY + pad + head + bar + arrows
    val buttonX = x + w - buttonW

    fun cellX(i: Int) = x + i % cols * step
    fun cellY(i: Int) = y + i / cols * step

    /** The slot at this point, or -1. In Melody the button counts as slot 0. */
    fun at(mx: Double, my: Double): Int {
        if (melody) return if (mx >= buttonX && mx < buttonX + buttonW && my >= y && my < y + gridH) 0 else -1
        // The gap belongs to the slot before it, so a click never falls in between
        val c = floor((mx - x + gap / 2.0) / step).toInt()
        val r = floor((my - y + gap / 2.0) / step).toInt()
        return if (c in 0 until cols && r in 0 until rows) r * cols + c else -1
    }
}

/** Draws a terminal. The pose has to be in pixels of the window. */
object TerminalArt {

    private const val WHITE = 0xFFFFFF
    private const val INK = 0x101114
    private const val EFFECT_MS = 220f
    private const val WRONG_MS = 250f
    private const val WRONG = 0xE0566B

    private val font get() = Minecraft.getInstance().font
    private fun luma(c: Int) = ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
    private fun argb(c: Int, a: Float) = ((a.coerceIn(0f, 1f) * 255).roundToInt() shl 24) or (c and 0xFFFFFF)

    /** The color at place [p] (0..1), with the same modes and movements as your name. */
    fun colorAt(look: TerminalLook, p: Double, seconds: Double): Int {
        val t = seconds * look.speed / 100.0
        val slide = if (look.move == NameColors.SLIDE) t * 0.7 else 0.0
        fun bounce(v: Double) = 1.0 - abs(1.0 - (((v % 2.0) + 2.0) % 2.0))
        val c = when (look.mode) {
            NameColors.SOLID -> if (slide > 0) mix(look.solid, if (luma(look.solid) > 170) 0 else WHITE, 0.35 * bounce(p - slide)) else look.solid
            NameColors.RAINBOW -> ColorUtil.hsvToRgb((((p * 0.8 - slide / 2) % 1.0 + 1.0) % 1.0).toFloat(), 0.55f, 1f)
            NameColors.CLASS -> (DungeonMapHud.classColor(CustomName.currentClass()) and WHITE).let { NameColors.ramp(listOf(mix(it, WHITE, 0.35), mix(it, 0, 0.15)), bounce(p - slide)) }
            else -> NameColors.ramp(look.stops, bounce(p - slide))
        }
        return when (look.move) {
            NameColors.SHINE -> { val at = (t % 2.6) / 1.1 * 1.5 - 0.25; mix(c, WHITE, 0.8 * exp(-(p - at) * (p - at) / 0.012)) }
            NameColors.BREATHE -> mix(c, 0, 0.32 * (0.5 + 0.5 * sin(t * 2.4)))
            else -> c
        }
    }

    /** The color of everything you can click now. The same for all, so none looks like the first one. */
    fun mainColor(look: TerminalLook, seconds: Double): Int = when {
        look.mode == NameColors.CLASS -> (DungeonMapHud.classColor(CustomName.currentClass()) and WHITE).let { moved(look, it, seconds) }
        look.mode == NameColors.FADE && look.move != NameColors.SLIDE -> moved(look, look.stops.maxBy(::strength), seconds)
        look.mode == NameColors.SOLID -> moved(look, look.solid, seconds)
        else -> colorAt(look, 0.0, seconds)
    }

    /** All the slots at the same time. */
    private fun moved(look: TerminalLook, c: Int, seconds: Double): Int {
        val t = seconds * look.speed / 100.0
        return when (look.move) {
            NameColors.SLIDE -> mix(c, if (luma(c) > 170) 0 else WHITE, 0.15 + 0.15 * sin(t * 2.4))
            NameColors.SHINE -> { val at = (t % 2.6) - 0.5; mix(c, WHITE, 0.4 * exp(-at * at / 0.03)) }
            NameColors.BREATHE -> mix(c, 0, 0.32 * (0.5 + 0.5 * sin(t * 2.4)))
            else -> c
        }
    }

    /** How much a color stands out: strong and bright. */
    private fun strength(c: Int) = ColorUtil.rgbToHsv(c).let { it[1] * it[2] }

    /** In Click in order: the color [ahead] numbers after the one to click. Paler each time, almost white from the third. */
    fun aheadColor(look: TerminalLook, ahead: Int, seconds: Double): Int =
        mix(mainColor(look, seconds), WHITE, when (ahead) { 0 -> 0.0; 1 -> 0.5; else -> 0.82 })

    private fun aheadAlpha(ahead: Int) = when (ahead) { 0 -> 1f; 1 -> 0.82f; 2 -> 0.62f; else -> 0.36f }

    // ───────────────────────── Shapes ─────────────────────────

    private fun box(ctx: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, r: Int, color: Int) {
        if (color ushr 24 == 0) return
        if (r <= 0) ctx.fill(x, y, x + w, y + h, color)
        else Masks.draw(ctx, Masks.get(w, h, min(r, min(w, h) / 2), 0), x, y, w, h, color)
    }

    private fun edge(ctx: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, r: Int, t: Int, color: Int) {
        if (r > 0) {
            Masks.draw(ctx, Masks.get(w, h, min(r, min(w, h) / 2), t), x, y, w, h, color)
            return
        }
        ctx.fill(x, y, x + w, y + t, color)
        ctx.fill(x, y + h - t, x + w, y + h, color)
        ctx.fill(x, y + t, x + t, y + h - t, color)
        ctx.fill(x + w - t, y + t, x + w, y + h - t, color)
    }

    /** Text with whole pixels, so the letters are never uneven. */
    private fun text(ctx: GuiGraphicsExtractor, t: String, x: Int, y: Int, color: Int, zoom: Int, shadow: Boolean) {
        ctx.pose().pushMatrix()
        ctx.pose().translate(x.toFloat(), y.toFloat())
        ctx.pose().scale(zoom.toFloat(), zoom.toFloat())
        ctx.text(font, t, 0, 0, color, shadow)
        ctx.pose().popMatrix()
    }

    private fun centered(ctx: GuiGraphicsExtractor, t: String, cx: Int, cy: Int, color: Int, zoom: Int, shadow: Boolean) =
        text(ctx, t, cx - (font.width(t) - 1) * zoom / 2, cy - 7 * zoom / 2, color, zoom, shadow)

    private fun zoom(units: Float) = max(1, units.roundToInt())

    /** One slot. [ahead] 0: click it now; more: it comes later. A color of -1 = nothing to do there. */
    private fun slot(ctx: GuiGraphicsExtractor, look: TerminalLook, x: Int, y: Int, w: Int, h: Int, u: Float, color: Int, ahead: Int, hover: Boolean) {
        val strong = ahead == 0
        val a = aheadAlpha(ahead)
        val r = (look.round * u).roundToInt()
        if (color < 0) {
            if (look.lines) edge(ctx, x, y, w, h, r, max(1, (0.67f * u).roundToInt()), argb(WHITE, 0.2f)) else box(ctx, x, y, w, h, r, argb(WHITE, 0.07f))
        } else if (look.lines) {
            box(ctx, x, y, w, h, r, argb(color, if (strong) 0.45f else 0.18f * a))
            edge(ctx, x, y, w, h, r, max(1, (if (strong) 2.2f * u else 0.8f * u).roundToInt()), argb(color, if (strong) 1f else a + 0.1f))
        } else box(ctx, x, y, w, h, r, argb(color, a))
        if (hover) {
            if (look.lines) box(ctx, x, y, w, h, r, argb(WHITE, 0.16f))
            else edge(ctx, x, y, w, h, r, max(1, (1.4f * u).roundToInt()), argb(WHITE, 1f))
        }
    }

    /** What happens on a slot you just clicked. */
    private fun effect(ctx: GuiGraphicsExtractor, look: TerminalLook, x: Int, y: Int, w: Int, h: Int, u: Float, color: Int, p: Float) {
        // Drawn at its size and stretched, so it doesn't need a new shape for each frame
        fun at(scale: Float, draw: () -> Unit) {
            ctx.pose().pushMatrix()
            ctx.pose().translate(x + w / 2f, y + h / 2f)
            ctx.pose().scale(scale, scale)
            ctx.pose().translate(-(x + w / 2f), -(y + h / 2f))
            draw()
            ctx.pose().popMatrix()
        }
        val r = (look.round * u).roundToInt()
        when (look.effect) {
            1 -> at(1f + 0.28f * p) { box(ctx, x, y, w, h, r, argb(color, 0.9f * (1 - p))) }
            2 -> at(1f - p) { box(ctx, x, y, w, h, r, argb(color, 0.9f * (1 - p))) }
            3 -> at(1f + 0.5f * p) { edge(ctx, x, y, w, h, r, max(1, (1.8f * u).roundToInt()), argb(color, 1 - p)) }
        }
    }

    // ───────────────────────── The terminal ─────────────────────────

    /** Draws [s]. [mx], [my] = the mouse in pixels of the window. */
    fun draw(ctx: GuiGraphicsExtractor, s: TerminalSession, look: TerminalLook, l: TerminalLayout, mx: Double, my: Double, now: Long) {
        val v = s.view ?: return
        val d = AddonsConfig.data
        val u = l.u
        val seconds = System.nanoTime() / 1e9
        val dark = look.opacity > 50 && luma(look.background) > 140
        val ink = if (dark) 0x2C2C30 else WHITE
        val over = if (s.doneAt > 0) -1 else l.at(mx, my)

        if (look.opacity > 0) box(ctx, l.x - l.pad, l.boxY, l.w + l.pad * 2, l.boxH, if (look.round > 0) ((look.round + 4) * u).roundToInt() else 0, argb(look.background, look.opacity / 100f))
        val tz = zoom(u * 0.95f)
        if (d.terminalTitle) text(ctx, s.match.title, l.x, l.boxY + l.pad, argb(ink, 1f), tz, !dark)
        if (d.terminalTime) {
            val t = "%.2f".format(java.util.Locale.ROOT, if (s.doneAt > 0) s.took else (now - s.openedAt) / 1000f)
            text(ctx, t, l.x + l.w - (font.width(t) - 1) * tz, l.boxY + l.pad, argb(if (d.terminalTitle) mix(ink, look.background, 0.3) else ink, 1f), tz, !dark)
        }
        if (d.terminalProgress && s.total > 0) {
            val by = l.y - l.arrows - (4.5f * u).roundToInt()
            val n = s.total
            val done = n - s.left
            val space = if (n > 1) max(1, ((if (n > 14) 0.67f else 1.34f) * u).roundToInt()) else 0
            for (i in 0 until n) {
                val x0 = l.x + i * (l.w + space) / n
                val x1 = l.x + (i + 1) * (l.w + space) / n - space
                val on = i < done
                ctx.fill(x0, by, x1, by + max(1, (2 * u).roundToInt()), if (on) argb(colorAt(look, if (n > 1) i / (n - 1.0) else 0.0, seconds), 1f) else argb(ink, 0.2f))
            }
        }
        if (l.melody) melody(ctx, s, look, l, over == 0, now, seconds, ink) else grid(ctx, s, look, l, over, now, seconds)
    }

    private fun grid(ctx: GuiGraphicsExtractor, s: TerminalSession, look: TerminalLook, l: TerminalLayout, over: Int, now: Long, seconds: Double) {
        val d = AddonsConfig.data
        val need = s.need
        val u = l.u
        val numbers = s.type == TerminalType.NUMBERS
        val next = s.next
        val main = mainColor(look, seconds)
        fun ahead(n: Int) = if (numbers) n - next else 0
        for (i in need.indices) {
            val n = need[i]
            val x = l.cellX(i)
            val y = l.cellY(i)
            val color = when {
                n == 0 -> -1
                numbers -> if (ahead(n) < d.terminalAhead) aheadColor(look, ahead(n), seconds) else -1
                n < 0 -> look.second
                else -> main
            }
            val strong = color >= 0 && (!numbers || n == next)
            if (color >= 0 || d.terminalSlots) slot(ctx, look, x, y, l.cell, l.cell, u, color, ahead(n), over == i && strong)
        }
        if (d.terminalPath && numbers) path(ctx, s, l)
        for (i in need.indices) {
            val n = need[i]
            if (n == 0 || !numbers && s.type != TerminalType.SAME_COLOR) continue
            val lit = !numbers || ahead(n) < d.terminalAhead
            val strong = !numbers || n == next
            val color = if (n < 0) look.second else if (numbers) aheadColor(look, ahead(n), seconds) else main
            val onDark = look.lines || ahead(n) > 2 || luma(color) <= 120
            val c = if (!onDark) INK else if (look.lines && lit) mix(color, WHITE, 0.4) else WHITE
            val cx = l.cellX(i) + l.cell / 2
            val cy = l.cellY(i) + l.cell / 2
            val big = zoom((if (strong) 2f else 1.5f) * u)
            centered(ctx, abs(n).toString(), cx, cy - (if (n < 0) (3.5f * u).roundToInt() else 0), argb(c, if (lit) 1f else 0.45f), big, onDark)
            if (n < 0) centered(ctx, "Right", cx, l.cellY(i) + (l.cell * 0.8f).roundToInt(), argb(c, 1f), zoom(0.85f * u), false)
        }
        for (m in s.marks) {
            val p = (now - m.at) / EFFECT_MS
            if (p in 0f..1f && m.slot in need.indices) effect(ctx, look, l.cellX(m.slot), l.cellY(m.slot), l.cell, l.cell, u, main, p)
        }
        s.wrong?.let { m ->
            val p = (now - m.at) / WRONG_MS
            if (p in 0f..1f) box(ctx, l.cellX(m.slot), l.cellY(m.slot), l.cell, l.cell, (look.round * u).roundToInt(), argb(WRONG, 0.75f * (1 - p)))
        }
    }

    /** A line from the number to click to the ones after it. */
    private fun path(ctx: GuiGraphicsExtractor, s: TerminalSession, l: TerminalLayout) {
        val lit = (0 until AddonsConfig.data.terminalAhead).map { s.need.indexOf(s.next + it) }.takeWhile { it >= 0 }
        val t = max(1, l.u.roundToInt())
        lit.zipWithNext().forEachIndexed { i, (a, b) ->
            val dx = (l.cellX(b) - l.cellX(a)).toFloat()
            val dy = (l.cellY(b) - l.cellY(a)).toFloat()
            // Out of both slots: how much of the line is inside one
            val inside = min(if (dx == 0f) 9f else l.cell / 2f / abs(dx), if (dy == 0f) 9f else l.cell / 2f / abs(dy))
            val length = hypot(dx, dy)
            if (length * (1 - 2 * inside) < l.gap + 2) return@forEachIndexed
            ctx.pose().pushMatrix()
            ctx.pose().translate(l.cellX(a) + l.cell / 2f, l.cellY(a) + l.cell / 2f)
            ctx.pose().rotate(atan2(dy, dx))
            ctx.fill((length * inside).roundToInt(), -t, (length * (1 - inside)).roundToInt(), t, argb(WHITE, if (i == 0) 0.85f else 0.3f))
            ctx.pose().popMatrix()
        }
    }

    private fun melody(ctx: GuiGraphicsExtractor, s: TerminalSession, look: TerminalLook, l: TerminalLayout, over: Boolean, now: Long, seconds: Double, ink: Int) {
        val v = s.view ?: return
        val u = l.u
        val over100 = s.doneAt > 0
        val hit = !over100 && v.at == v.target
        if (!over100) {
            // Two arrows on the column to hit
            val cx = l.x + v.target * l.step + l.cell / 2
            val size = max(3, (5 * u).roundToInt())
            for (i in 0 until size) {
                val half = (size - i) * 3 / 2
                ctx.fill(cx - half, l.y - l.arrows + i, cx + half, l.y - l.arrows + i + 1, argb(look.second, 1f))
                ctx.fill(cx - half, l.y + l.gridH + l.arrows - 1 - i, cx + half, l.y + l.gridH + l.arrows - i, argb(look.second, 1f))
            }
        }
        val main = mainColor(look, seconds)
        for (i in 0 until l.rows * l.cols) {
            val r = i / l.cols
            val c = i % l.cols
            val lit = colorAt(look, c / (l.cols - 1.0), seconds)
            val color = when {
                r < s.done -> lit
                r == v.active && c == v.at -> main
                c == v.target -> look.second
                else -> -1
            }
            val light = r == v.active && c == v.at && !over100
            if (color == look.second && r > v.active) {
                slot(ctx, look, l.cellX(i), l.cellY(i), l.cell, l.cell, u, -1, 0, false)
                box(ctx, l.cellX(i), l.cellY(i), l.cell, l.cell, (look.round * u).roundToInt(), argb(color, 0.16f))
            } else if (color >= 0 || AddonsConfig.data.terminalSlots) slot(ctx, look, l.cellX(i), l.cellY(i), l.cell, l.cell, u, color, if (light) 0 else 1, false)
        }
        val color = main
        slot(ctx, look, l.buttonX, l.y, l.buttonW, l.gridH, u, if (hit) color else -1, 0, over)
        val label = if (over100) "Done" else if (hit) "Click" else "${s.done}/${v.rows}"
        val onDark = !hit || look.lines || luma(color) <= 120
        centered(ctx, label, l.buttonX + l.buttonW / 2, l.y + l.gridH / 2, argb(if (onDark) (if (hit) mix(color, WHITE, 0.4) else ink) else INK, 1f), zoom((if (hit || over100) 1.5f else 2f) * u), onDark && ink == WHITE)
        for (m in s.marks) {
            val p = (now - m.at) / EFFECT_MS
            if (p in 0f..1f) effect(ctx, look, l.buttonX, l.y, l.buttonW, l.gridH, u, color, p * 0.5f)
        }
    }

    /** A row of slots with the colors and the shape of [look], [w] wide, over its background. */
    fun swatches(ctx: GuiGraphicsExtractor, look: TerminalLook, x: Int, y: Int, w: Int, h: Int, u: Float) {
        box(ctx, x, y, w, h, 0, argb(look.background, max(look.opacity, 35) / 100f))
        val n = 4
        val gap = max(1, (look.gap * u * 0.5f).roundToInt())
        val cell = min((w - gap) / n - gap, h - (6 * u).roundToInt())
        val left = x + (w - n * (cell + gap) + gap) / 2
        val seconds = System.nanoTime() / 1e9
        // The corners are for slots of 20 units
        val small = cell / 20f
        // As they are in Click in order, then the one of the right clicks
        for (i in 0 until n) slot(ctx, look, left + i * (cell + gap), y + (h - cell) / 2, cell, cell, small, if (i == n - 1) look.second else aheadColor(look, i, seconds), if (i == n - 1) 0 else i, false)
    }

    /** How long it took, in the middle of the screen. */
    fun result(ctx: GuiGraphicsExtractor, took: Float, best: Float?, look: TerminalLook, cx: Int, cy: Int, u: Float) {
        val big = zoom(3 * u)
        val small = zoom(1.1f * u)
        centered(ctx, "%.2fs".format(java.util.Locale.ROOT, took), cx, cy, argb(WHITE, 1f), big, true)
        val new = best == null || took < best
        val color = if (new) (if (look.mode == NameColors.RAINBOW) WHITE else mainColor(look, 0.0)) else 0xC4C6CE
        centered(ctx, if (new) "New best" else "Best %.2fs".format(java.util.Locale.ROOT, best), cx, cy + big * 4 + small * 7, argb(color, 1f), small, true)
    }
}
