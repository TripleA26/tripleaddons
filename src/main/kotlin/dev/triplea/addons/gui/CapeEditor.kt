package dev.triplea.addons.gui

import com.mojang.blaze3d.platform.NativeImage
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.LookServer
import dev.triplea.addons.feature.CapeFile
import dev.triplea.addons.feature.CustomCape
import dev.triplea.addons.gui.AddonsScreen.C
import dev.triplea.addons.util.InputCompat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Places a picture on your cape: the frame in the middle is the cape, and the picture moves, grows and turns behind it.
 * [added] = the file is new: one that already is a cape has nothing to adjust, so this closes on its own.
 * With animations you also choose which part of them you want. Your player wears each change.
 */
class CapeEditor(private val parent: Screen?, private val added: Boolean = false) : Screen(Component.literal("TripleAddons cape")) {

    private val options = CustomCape.options()
    private val before = options.cut
    private val name = CustomCape.current()?.name.orEmpty()

    private var picture: CapeFile.Picture? = null
    private var problem = ""
    private var start = CapeFile.Cut()
    private var cut = CapeFile.Cut()
    /** When your player gets the last change. 0 = it already has it. */
    private var applyAt = 0L

    private val fnt get() = Minecraft.getInstance().font
    private val sh get() = AddonsConfig.data.guiTextShadow

    init {
        CustomCape.open { p ->
            if (p == null || !CapeFile.isPicture(p, options.readAs)) {
                problem = if (p == null) "Could not read that file" else "This file already is a whole cape"
                if (added && Minecraft.getInstance().gui.screen() === this) onClose()
                return@open
            }
            start = (before ?: CapeFile.Cut.at(p.width, p.height, options.position)).fixed(p.width, p.height, p.frames.size)
            cut = start
            picture = p
        }
    }

    // ───────────────────────── Layout ─────────────────────────

    private val k: Float
        get() {
            val size = AddonsConfig.data.guiSize
            val game = Minecraft.getInstance().window.guiScale.toFloat()
            return if (size <= 0 || game <= 0f) 1f else size / game
        }

    private class Box(val x: Int, val y: Int, val w: Int, val h: Int) {
        operator fun contains(at: Pair<Int, Int>) = at.first >= x && at.first < x + w && at.second >= y && at.second < y + h
    }

    private val panel: Box
        get() {
            val vw = (width / k).toInt()
            val vh = (height / k).toInt()
            val w = min(500, vw - 16)
            val h = min(300, vh - 16)
            return Box((vw - w) / 2, (vh - h) / 2, w, h)
        }
    private val animated get() = (picture?.frames?.size ?: 1) > 1
    private val canvas get() = panel.let { Box(it.x + 10, it.y + 30, it.w - 30 - SIDE_W, it.h - 30 - 30 - 16 - (if (animated) STRIP_H + 8 else 0)) }
    private val zoomBar get() = canvas.let { Box(it.x + 34, it.y + it.h + 4, it.w - 34 - 32, 14) }
    private val strip get() = canvas.let { Box(it.x + HANDLE, it.y + it.h + 22, it.w - HANDLE * 2, STRIP_H) }

    /** The cape, in the middle of the canvas. */
    private val frame: Box
        get() {
            val c = canvas
            val h = min(c.h - 16, (c.w - 16) * 16 / 10)
            val w = (h * 10f / 16).roundToInt()
            return Box(c.x + (c.w - w) / 2, c.y + (c.h - h) / 2, w, h)
        }

    private class Button(val label: String, val desc: String, val box: Box, val main: Boolean = false, val on: () -> Unit)

    private fun buttons(): List<Button> = buildList {
        val p = panel
        val x = p.x + p.w - 10 - SIDE_W
        val y = p.y + p.h - 30 - 66
        val w = (SIDE_W - 4) / 2
        add(Button("Fill", "The picture covers the whole cape", Box(x, y, w, 16)) { change(cut.copy(x = 0.5f, y = 0.5f, zoom = 100f)) })
        add(Button("Whole", "The whole picture fits in the cape", Box(x + w + 4, y, w, 16)) {
            picture?.let { change(cut.copy(x = 0.5f, y = 0.5f, zoom = cut.whole(it.width, it.height))) }
        })
        add(Button("Turn", "A quarter turn to the right", Box(x, y + 20, w, 16)) { change(cut.copy(x = 1 - cut.y, y = cut.x, turn = cut.turn + 1)) })
        add(Button("Mirror", "Swaps left and right", Box(x + w + 4, y + 20, w, 16)) {
            // The mirror goes before the turn, so on its side it needs half a turn more
            change(cut.copy(x = 1 - cut.x, mirror = !cut.mirror, turn = if (cut.turn % 2 == 0) cut.turn else cut.turn + 2))
        })
        var right = p.x + p.w - 10
        fun foot(label: String, desc: String, main: Boolean = false, on: () -> Unit) {
            val bw = fnt.width(label) + 14
            right -= bw
            add(Button(label, desc, Box(right, p.y + p.h - 23, bw, 16), main, on))
            right -= 4
        }
        if (LookServer.available) foot("Send for approval", "The others see it like this once it is approved", true) { send() }
        foot("Done", "Only on your screen for now") { onClose() }
        foot("Cancel", "Leaves it as it was") { cut = start; options.cut = before; applyAt = 0; onClose() }
    }

    private fun fills(): List<Pair<Int, Box>> {
        val p = panel
        val x = p.x + p.w - 10 - SIDE_W
        val each = SIDE_W / FILLS.size
        return FILLS.mapIndexed { i, c -> c to Box(x + i * each, p.y + p.h - 30 - 14, each - 2, 11) }
    }

    // ───────────────────────── Changes ─────────────────────────

    private fun change(to: CapeFile.Cut) {
        val p = picture ?: return
        val now = to.fixed(p.width, p.height, p.frames.size)
        if (now == cut) return
        cut = now
        applyAt = System.currentTimeMillis() + 150
    }

    private fun apply() {
        applyAt = 0
        options.cut = if (cut == start) before else cut
    }

    private fun send() {
        if (picture == null) return
        apply()
        AddonsConfig.data.shareCapeFile = true
        CustomCape.send()
        onClose()
    }

    /** Width and height of the picture once it is turned. */
    private fun turnedSize(p: CapeFile.Picture) = if (cut.turn % 2 == 0) p.width to p.height else p.height to p.width

    /** Pixels of the menu for each one of the picture. */
    private fun density(p: CapeFile.Picture) = (frame.w / CapeFile.Cut.size(p.width, p.height, cut.turn, cut.zoom).first).toFloat()

    /** Changes the zoom without moving what is at that point of the screen. */
    private fun zoomTo(zoom: Float, mx: Float, my: Float) {
        val p = picture ?: return
        val f = frame
        val (tw, th) = turnedSize(p)
        val dx = mx - (f.x + f.w / 2f)
        val dy = my - (f.y + f.h / 2f)
        val old = density(p)
        val z = zoom.coerceIn(lowest(p), CapeFile.Cut.MAX_ZOOM)
        val new = old * z / cut.zoom
        change(cut.copy(x = cut.x + (dx / old - dx / new) / tw, y = cut.y + (dy / old - dy / new) / th, zoom = z))
    }

    private fun lowest(p: CapeFile.Picture) = (cut.whole(p.width, p.height) / 2).coerceAtLeast(CapeFile.Cut.MIN_ZOOM)

    private fun move(dx: Float, dy: Float) {
        val p = picture ?: return
        val (tw, th) = turnedSize(p)
        val s = density(p)
        change(cut.copy(x = cut.x - dx / s / tw, y = cut.y - dy / s / th))
    }

    private fun lastFrame(p: CapeFile.Picture) = if (cut.last < 0) p.frames.size - 1 else cut.last

    // ───────────────────────── Pictures ─────────────────────────

    private inner class Texture(name: String) {
        val id: Identifier = Identifier.fromNamespaceAndPath("tripleaddons", "cape_editor_$name")
        private var texture: DynamicTexture? = null
        private var shown = -1

        fun show(key: Int, make: () -> BufferedImage) {
            if (key == shown) return
            shown = key
            val img = make()
            val argb = img.getRGB(0, 0, img.width, img.height, null, 0, img.width)
            val old = texture?.pixels?.takeIf { it.width == img.width && it.height == img.height }
            val to = old ?: NativeImage(img.width, img.height, false)
            for (y in 0 until img.height) for (x in 0 until img.width) to.setPixel(x, y, argb[y * img.width + x])
            if (old != null) texture!!.upload() else {
                texture = DynamicTexture({ "TripleAddons cape editor" }, to)
                Minecraft.getInstance().textureManager.register(id, texture!!)
            }
        }

        fun release() { if (texture != null) Minecraft.getInstance().textureManager.release(id); texture = null; shown = -1 }
    }

    private val main = Texture("picture")
    private val film = Texture("film")

    /** The frame of this moment, of the part that you chose. */
    private fun playing(p: CapeFile.Picture): Int {
        val last = lastFrame(p)
        when (drag) { Drag.FIRST -> return cut.first; Drag.LAST -> return last; else -> {} }
        val total = (cut.first..last).sumOf { p.delays[it].toLong() }
        var t = System.currentTimeMillis() * options.speed.coerceIn(25, 300) / 100 % max(1, total)
        for (i in cut.first..last) { t -= p.delays[i]; if (t < 0) return i }
        return last
    }

    // ───────────────────────── Drawing ─────────────────────────

    override fun isPauseScreen() = false

    override fun extractBackground(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, deltaTicks: Float) {}

    override fun extractRenderState(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        super.extractRenderState(context, mouseX, mouseY, delta)
        if (applyAt != 0L && System.currentTimeMillis() >= applyAt) apply()
        context.pose().pushMatrix()
        context.pose().scale(k, k)
        draw(context, (mouseX / k).toInt(), (mouseY / k).toInt())
        context.pose().popMatrix()
    }

    private fun box(ctx: GuiGraphicsExtractor, b: Box, border: Int, fill: Int) {
        ctx.fill(b.x, b.y, b.x + b.w, b.y + b.h, border)
        ctx.fill(b.x + 1, b.y + 1, b.x + b.w - 1, b.y + b.h - 1, fill)
    }

    private fun draw(ctx: GuiGraphicsExtractor, mx: Int, my: Int) {
        val at = mx to my
        val b = panel
        ctx.fill(b.x - 1, b.y - 1, b.x + b.w + 1, b.y + b.h + 1, C.LINE)
        ctx.fill(b.x, b.y, b.x + b.w, b.y + b.h, C.BG)
        ctx.fill(b.x, b.y + 22, b.x + b.w, b.y + 23, C.LINE)
        ctx.text(fnt, "Adjust your cape", b.x + 10, b.y + 7, C.TEXT, sh)
        val p = picture
        val about = if (p == null) name else "$name   ${p.fileW}x${p.fileH}"
        ctx.text(fnt, about, b.x + b.w - 10 - fnt.width(about), b.y + 7, C.MUTED, sh)

        var hint = "Drag to move it, scroll to zoom"
        drawCanvas(ctx, p)
        if (p != null) {
            drawZoom(ctx, p)
            if (animated) { drawFilm(ctx, p); if (at in Box(strip.x - HANDLE, strip.y, strip.w + HANDLE * 2, strip.h)) hint = "Drag the ends to choose a part. Together, they leave a still picture" }
        }

        val side = b.x + b.w - 10 - SIDE_W
        val top = b.y + 30
        val bottom = b.y + b.h - 30 - 72
        if (!PlayerPreview.draw(ctx, side, top, SIDE_W, bottom - top, k, 200f)) ctx.text(fnt, "Join a world to see it", side, top + 10, C.FAINT, sh)

        for (btn in buttons()) {
            val over = at in btn.box
            if (over) hint = btn.desc
            box(ctx, btn.box, if (btn.main || over) C.ACCENT else C.LINE, if (btn.main) C.ACCENT else C.BOX)
            ctx.text(fnt, btn.label, btn.box.x + (btn.box.w - fnt.width(btn.label)) / 2, btn.box.y + 4, if (btn.main) C.ON_TEXT else C.TEXT, sh && !btn.main)
        }
        ctx.text(fnt, "Background", side, b.y + b.h - 30 - 26, C.MUTED, sh)
        for ((color, f) in fills()) {
            if (at in f) hint = "Around the picture and behind its see-through parts"
            box(ctx, f, if (cut.fill == color) C.WHITE else C.LINE, color or 0xFF000000.toInt())
        }
        val room = buttons().minOf { if (it.box.y > b.y + b.h - 26) it.box.x else Int.MAX_VALUE } - b.x - 18
        fnt.split(Component.literal(hint), room).take(2).let { lines ->
            lines.forEachIndexed { i, l -> ctx.text(fnt, l, b.x + 10, b.y + b.h - (if (lines.size > 1) 24 else 19) + i * 10, C.MUTED, sh) }
        }
    }

    private fun drawCanvas(ctx: GuiGraphicsExtractor, p: CapeFile.Picture?) {
        val c = canvas
        val f = frame
        box(ctx, c, C.LINE, C.BOX)
        if (p == null) {
            val text = problem.ifEmpty { "Reading the picture" }
            ctx.text(fnt, text, c.x + (c.w - fnt.width(text)) / 2, c.y + c.h / 2 - 4, if (problem.isNotEmpty()) C.DANGER else C.MUTED, sh)
            return
        }
        val now = playing(p)
        main.show(now) { p.frames[now].let { if (max(it.width, it.height) > 1024) CapeFile.small(it, 1024) else it } }
        ctx.fill(f.x, f.y, f.x + f.w, f.y + f.h, cut.fill or 0xFF000000.toInt())
        ctx.enableScissor(c.x + 1, c.y + 1, c.x + c.w - 1, c.y + c.h - 1)
        val s = density(p)
        val (tw, th) = turnedSize(p)
        val pose = ctx.pose()
        pose.pushMatrix()
        pose.translate(f.x + f.w / 2f + (0.5f - cut.x) * tw * s, f.y + f.h / 2f + (0.5f - cut.y) * th * s)
        pose.rotate((Math.PI / 2 * cut.turn).toFloat())
        // The corners are whole numbers: smaller ones, so it doesn't jump while you drag
        pose.scale(1f / FINE, 1f / FINE)
        val hw = (p.width * s * FINE / 2).roundToInt()
        val hh = (p.height * s * FINE / 2).roundToInt()
        ctx.blit(main.id, -hw, -hh, hw, hh, if (cut.mirror) 1f else 0f, if (cut.mirror) 0f else 1f, 0f, 1f)
        pose.popMatrix()
        val shade = 0xB4000000.toInt()
        ctx.fill(c.x, c.y, c.x + c.w, f.y, shade)
        ctx.fill(c.x, f.y + f.h, c.x + c.w, c.y + c.h, shade)
        ctx.fill(c.x, f.y, f.x, f.y + f.h, shade)
        ctx.fill(f.x + f.w, f.y, c.x + c.w, f.y + f.h, shade)
        if (drag == Drag.PICTURE) for (i in 1..2) {
            ctx.fill(f.x + f.w * i / 3, f.y, f.x + f.w * i / 3 + 1, f.y + f.h, 0x50FFFFFF)
            ctx.fill(f.x, f.y + f.h * i / 3, f.x + f.w, f.y + f.h * i / 3 + 1, 0x50FFFFFF)
        }
        ctx.fill(f.x - 1, f.y - 1, f.x + f.w + 1, f.y, C.ACCENT)
        ctx.fill(f.x - 1, f.y + f.h, f.x + f.w + 1, f.y + f.h + 1, C.ACCENT)
        ctx.fill(f.x - 1, f.y, f.x, f.y + f.h, C.ACCENT)
        ctx.fill(f.x + f.w, f.y, f.x + f.w + 1, f.y + f.h, C.ACCENT)
        ctx.disableScissor()
    }

    private fun drawZoom(ctx: GuiGraphicsExtractor, p: CapeFile.Picture) {
        val z = zoomBar
        ctx.text(fnt, "Zoom", canvas.x, z.y + 3, C.TEXT, sh)
        val text = "${cut.zoom.roundToInt()}%"
        ctx.text(fnt, text, canvas.x + canvas.w - fnt.width(text), z.y + 3, C.MUTED, sh)
        val lo = ln(lowest(p))
        val x = z.x + (z.w * ((ln(cut.zoom) - lo) / (ln(CapeFile.Cut.MAX_ZOOM) - lo)).coerceIn(0f, 1f)).roundToInt()
        ctx.fill(z.x, z.y + 6, z.x + z.w, z.y + 8, C.LINE)
        ctx.fill(z.x, z.y + 6, x, z.y + 8, C.ACCENT)
        ctx.fill(x - 2, z.y + 2, x + 2, z.y + 12, C.WHITE)
    }

    private fun drawFilm(ctx: GuiGraphicsExtractor, p: CapeFile.Picture) {
        val s = strip
        val n = p.frames.size
        film.show(s.w) {
            val count = (s.w * p.height / (s.h * p.width)).coerceIn(1, min(n, 40))
            val each = max(1, s.w * 2 / count)
            BufferedImage(each * count, s.h * 2, BufferedImage.TYPE_INT_ARGB).also { out ->
                val g = out.createGraphics()
                for (i in 0 until count) g.drawImage(CapeFile.small(p.frames[i * n / count], 96), i * each, 0, each, s.h * 2, null)
                g.dispose()
            }
        }
        ctx.fill(s.x - HANDLE, s.y - 1, s.x + s.w + HANDLE, s.y + s.h + 1, C.LINE)
        ctx.blit(film.id, s.x, s.y, s.x + s.w, s.y + s.h, 0f, 1f, 0f, 1f)
        val from = s.x + s.w * cut.first / n
        val to = s.x + s.w * (lastFrame(p) + 1) / n
        ctx.fill(s.x, s.y, from, s.y + s.h, 0xC0000000.toInt())
        ctx.fill(to, s.y, s.x + s.w, s.y + s.h, 0xC0000000.toInt())
        ctx.fill(from, s.y - 1, to, s.y, C.ACCENT)
        ctx.fill(from, s.y + s.h, to, s.y + s.h + 1, C.ACCENT)
        for (x in listOf(from - HANDLE, to)) {
            ctx.fill(x, s.y - 1, x + HANDLE, s.y + s.h + 1, C.ACCENT)
            ctx.fill(x + 2, s.y + 5, x + 3, s.y + s.h - 5, C.ON_TEXT)
        }
        val now = s.x + s.w * (playing(p) * 2 + 1) / (n * 2)
        ctx.fill(now, s.y, now + 1, s.y + s.h, C.WHITE)
        val kept = lastFrame(p) - cut.first + 1
        val text = if (kept == 1) "Still picture" else "$kept of $n frames"
        ctx.fill(canvas.x + 4, canvas.y + 4, canvas.x + 10 + fnt.width(text), canvas.y + 16, 0xA0000000.toInt())
        ctx.text(fnt, text, canvas.x + 7, canvas.y + 6, C.TEXT, false)
    }

    // ───────────────────────── Mouse and keys ─────────────────────────

    private enum class Drag { PICTURE, ZOOM, FIRST, LAST }

    private var drag: Drag? = null

    private fun setZoom(mx: Float) {
        val p = picture ?: return
        val z = zoomBar
        val lo = ln(lowest(p))
        val f = frame
        zoomTo(exp(lo + ((mx - z.x) / z.w).coerceIn(0f, 1f) * (ln(CapeFile.Cut.MAX_ZOOM) - lo)), f.x + f.w / 2f, f.y + f.h / 2f)
    }

    private fun setEnd(mx: Float) {
        val p = picture ?: return
        val n = p.frames.size
        val edge = ((mx - strip.x) / strip.w * n).roundToInt()
        if (drag == Drag.FIRST) change(cut.copy(first = edge.coerceIn(0, lastFrame(p))))
        else change(cut.copy(last = (edge - 1).coerceIn(cut.first, n - 1)))
    }

    override fun mouseClicked(click: MouseButtonEvent, doubled: Boolean): Boolean {
        if (click.button() != InputCompat.MOUSE_BUTTON_LEFT) return super.mouseClicked(click, doubled)
        val at = (click.x / k).toInt() to (click.y / k).toInt()
        buttons().firstOrNull { at in it.box }?.let { it.on(); return true }
        val p = picture ?: return super.mouseClicked(click, doubled)
        fills().firstOrNull { at in it.second }?.let { change(cut.copy(fill = it.first)); return true }
        val s = strip
        val z = zoomBar
        when {
            at in canvas -> drag = Drag.PICTURE
            at in Box(z.x - 4, z.y, z.w + 8, z.h) -> { drag = Drag.ZOOM; setZoom(at.first.toFloat()) }
            animated && at in Box(s.x - HANDLE, s.y - 1, s.w + HANDLE * 2, s.h + 2) -> {
                val from = s.x + s.w * cut.first / p.frames.size
                val to = s.x + s.w * (lastFrame(p) + 1) / p.frames.size
                drag = if (abs(at.first - from + HANDLE / 2) <= abs(at.first - to - HANDLE / 2)) Drag.FIRST else Drag.LAST
            }
            else -> return super.mouseClicked(click, doubled)
        }
        return true
    }

    override fun mouseDragged(click: MouseButtonEvent, dx: Double, dy: Double): Boolean {
        when (drag) {
            Drag.PICTURE -> move((dx / k).toFloat(), (dy / k).toFloat())
            Drag.ZOOM -> setZoom((click.x / k).toFloat())
            Drag.FIRST, Drag.LAST -> setEnd((click.x / k).toFloat())
            null -> return super.mouseDragged(click, dx, dy)
        }
        return true
    }

    override fun mouseReleased(click: MouseButtonEvent): Boolean {
        drag = null
        return super.mouseReleased(click)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontalAmount: Double, verticalAmount: Double): Boolean {
        val mx = (mouseX / k).toFloat()
        val my = (mouseY / k).toFloat()
        if (verticalAmount == 0.0 || (mx.toInt() to my.toInt()) !in canvas) return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount)
        zoomTo(cut.zoom * exp(verticalAmount.toFloat().coerceIn(-3f, 3f) * 0.1f), mx, my)
        return true
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val step = if (event.hasShiftDown()) 10f else 1f
        when (event.key) {
            InputCompat.KEY_LEFT -> move(-step, 0f)
            InputCompat.KEY_RIGHT -> move(step, 0f)
            InputCompat.KEY_UP -> move(0f, -step)
            InputCompat.KEY_DOWN -> move(0f, step)
            else -> return super.keyPressed(event)
        }
        return true
    }

    override fun removed() {
        if (applyAt != 0L) apply()
        main.release()
        film.release()
        CustomCape.closeEditor()
        AddonsConfig.save()
        super.removed()
    }

    override fun onClose() {
        if (applyAt != 0L) apply()
        if (parent != null) Minecraft.getInstance().gui.setScreen(parent) else super.onClose()
    }

    private companion object {
        const val SIDE_W = 116
        const val STRIP_H = 20
        const val HANDLE = 5
        const val FINE = 16
        val FILLS = listOf(CapeFile.DARK, 0x000000, 0xFFFFFF, 0x8A8F98, 0x9C2B2B, 0xC98A1B, 0x2F7D4A, 0x2A5CA8, 0x6B3FA0)
    }
}
