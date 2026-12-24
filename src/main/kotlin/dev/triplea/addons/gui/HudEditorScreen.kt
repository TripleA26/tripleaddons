/*
 * Snapping and scaling based on NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/ui/hud/HudEditorScreen.kt
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/ui/hud/HudElement.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.gui

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.feature.I4Alert
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.util.InputCompat
import dev.triplea.addons.util.Popup
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Moves and resizes every HUD element of the mod (the I4 popup and everything registered in [HudManager]):
 *  - drag with the left mouse button to move. Edges and centers are magnetic: they snap to the screen
 *    edges, the screen center and the edges of the other elements, with a guide line where they snap
 *  - scroll over an element to resize it
 *  - arrow keys nudge the selected element 1 px (Shift = 10 px)
 *  - R resets the selected element, Esc saves and closes
 * Every element shows example data while the editor is open, so you can place it before a run.
 * Positions are stored as fractions of the screen, so they still make sense after changing window size or GUI scale.
 */
class HudEditorScreen(private val parent: Screen? = null) : Screen(Component.literal("TripleAddons HUD")) {

    private companion object {
        const val SNAP = 5f
        const val MIN_SCALE = 0.3f
        const val MAX_SCALE = 5f
        const val YELLOW = 0xFFFFDC3C.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val MUTED = 0xFF8A90A6.toInt()
    }

    /** Something the editor can move: the I4 popup (centered text) or a [HudElement] (left/top). */
    private interface Editable {
        val label: String
        fun bounds(w: Int, h: Int): FloatArray
        fun draw(ctx: GuiGraphicsExtractor, w: Int, h: Int)
        fun moveTo(left: Float, top: Float, w: Int, h: Int)
        var scale: Float
        fun reset()
    }

    private class PopupEditable : Editable {
        private val data get() = AddonsConfig.data
        private val title get() = I4Alert.title(me).ifEmpty { if (I4Alert.subtitle(me).isEmpty()) "§7(empty popup)" else "" }
        private val subtitle get() = I4Alert.subtitle(me)
        private val me get() = net.minecraft.client.Minecraft.getInstance().player?.name?.string ?: "Steve"

        override val label = "I4 popup"
        override fun bounds(w: Int, h: Int) = Popup.bounds(title, subtitle, data.i4AlertX * w, data.i4AlertY * h, data.i4AlertScale)
        override fun draw(ctx: GuiGraphicsExtractor, w: Int, h: Int) =
            Popup.draw(ctx, title, subtitle, data.i4AlertX * w, data.i4AlertY * h, data.i4AlertScale)

        override fun moveTo(left: Float, top: Float, w: Int, h: Int) {
            val b = bounds(w, h)
            data.i4AlertX = (left + (b[2] - b[0]) / 2f) / w
            data.i4AlertY = top / h
        }

        override var scale: Float
            get() = data.i4AlertScale
            set(v) { data.i4AlertScale = v }

        override fun reset() {
            data.i4AlertX = 0.5f
            data.i4AlertY = 0.444f
            data.i4AlertScale = 1f
        }
    }

    private class ElementEditable(val e: HudElement) : Editable {
        private fun lines() = (if (e.shouldShow()) e.lines(example = false) else emptyList()).ifEmpty { e.lines(example = true) }
        override val label get() = e.name
        override fun bounds(w: Int, h: Int) = e.bounds(lines(), w, h)
        override fun draw(ctx: GuiGraphicsExtractor, w: Int, h: Int) = e.draw(ctx, lines(), w, h)
        override fun moveTo(left: Float, top: Float, w: Int, h: Int) = e.moveTo(left, top, w, h)

        override var scale: Float
            get() = e.pos.scale
            set(v) { e.pos.scale = v }

        override fun reset() = e.resetPosition()
    }

    // Only what is turned on in the menu, otherwise the editor is full of things you don't use
    private val items: List<Editable> =
        (if (AddonsConfig.data.i4Alert) listOf<Editable>(PopupEditable()) else emptyList()) +
            HudManager.elements.filter { it.isEnabled() }.map { ElementEditable(it) }

    private var selected: Editable? = items.firstOrNull()
    private var dragging: Editable? = null
    private var grabX = 0f
    private var grabY = 0f
    private val guidesX = ArrayList<Float>()
    private val guidesY = ArrayList<Float>()

    override fun isPauseScreen() = false

    /** Keep the game visible behind the editor, just a bit darker. */
    override fun extractBackground(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, deltaTicks: Float) {
        context.fill(0, 0, width, height, 0x55000000)
    }

    private fun inside(b: FloatArray, mx: Float, my: Float) = mx >= b[0] && mx <= b[2] && my >= b[1] && my <= b[3]

    /** Top-most element under the mouse (the last one drawn wins). */
    private fun at(mx: Float, my: Float): Editable? = items.lastOrNull { inside(it.bounds(width, height), mx, my) }

    override fun extractRenderState(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        super.extractRenderState(context, mouseX, mouseY, delta)
        HudManager.editorFrame()

        dragging?.let { updateDrag(it, mouseX.toFloat(), mouseY.toFloat()) }
        val hovered = at(mouseX.toFloat(), mouseY.toFloat())

        guidesX.forEach { context.fill(it.roundToInt(), 0, it.roundToInt() + 1, height, YELLOW) }
        guidesY.forEach { context.fill(0, it.roundToInt(), width, it.roundToInt() + 1, YELLOW) }

        for (item in items) {
            val b = item.bounds(width, height)
            val l = b[0].roundToInt() - 2
            val t = b[1].roundToInt() - 2
            val r = b[2].roundToInt() + 2
            val bo = b[3].roundToInt() + 2
            val active = item === dragging || item === hovered || item === selected
            val border = if (active) AddonsConfig.accent else 0x66FFFFFF
            context.fill(l, t, r, bo, 0x44000000)
            context.fill(l, t, r, t + 1, border)
            context.fill(l, bo - 1, r, bo, border)
            context.fill(l, t, l + 1, bo, border)
            context.fill(r - 1, t, r, bo, border)
            item.draw(context, width, height)
        }

        val font = Minecraft.getInstance().font
        val sel = selected
        if (sel != null) {
            val b = sel.bounds(width, height)
            val info = "${sel.label}   X ${b[0].roundToInt()}   Y ${b[1].roundToInt()}   Scale ${"%.1f".format(sel.scale)}"
            context.text(font, info, (width - font.width(info)) / 2, height - 34, WHITE, true)
        }
        val help = "Drag: move (magnetic edges)   ·   Scroll: resize   ·   Arrows: nudge (Shift = 10 px)   ·   R: reset   ·   Esc: save"
        context.text(font, help, (width - font.width(help)) / 2, height - 22, MUTED, true)
    }

    private fun updateDrag(item: Editable, mx: Float, my: Float) {
        val b = item.bounds(width, height)
        val boxW = b[2] - b[0]
        val boxH = b[3] - b[1]
        var left = mx - grabX
        var top = my - grabY

        // Magnets: screen edges + center, and the edges / centers of every other element
        val xs = arrayListOf(0f, width / 2f, width.toFloat())
        val ys = arrayListOf(0f, height / 2f, height.toFloat())
        for (other in items) {
            if (other === item) continue
            val o = other.bounds(width, height)
            xs += listOf(o[0], (o[0] + o[2]) / 2f, o[2])
            ys += listOf(o[1], (o[1] + o[3]) / 2f, o[3])
        }
        guidesX.clear()
        guidesY.clear()
        snap(left, boxW, xs)?.let { (newLeft, line) -> left = newLeft; guidesX.add(line) }
        snap(top, boxH, ys)?.let { (newTop, line) -> top = newTop; guidesY.add(line) }

        left = left.coerceIn(0f, max(0f, width - boxW))
        top = top.coerceIn(0f, max(0f, height - boxH))
        item.moveTo(left, top, width, height)
    }

    /** Snaps the start, center or end of a box of [size] at [start] to the closest line. Returns (new start, line). */
    private fun snap(start: Float, size: Float, lines: List<Float>): Pair<Float, Float>? {
        var best: Pair<Float, Float>? = null
        var bestDist = SNAP + 0.01f
        for (line in lines) {
            for (offset in floatArrayOf(0f, size / 2f, size)) {
                val d = abs(start + offset - line)
                if (d < bestDist) {
                    bestDist = d
                    best = (line - offset) to line
                }
            }
        }
        return best
    }

    override fun mouseClicked(click: MouseButtonEvent, doubled: Boolean): Boolean {
        if (click.button() == InputCompat.MOUSE_BUTTON_LEFT) {
            val mx = click.x.toFloat()
            val my = click.y.toFloat()
            val item = at(mx, my)
            if (item != null) {
                val b = item.bounds(width, height)
                dragging = item
                selected = item
                grabX = mx - b[0]
                grabY = my - b[1]
                return true
            }
        }
        return super.mouseClicked(click, doubled)
    }

    override fun mouseReleased(click: MouseButtonEvent): Boolean {
        if (dragging != null) {
            dragging = null
            guidesX.clear()
            guidesY.clear()
            AddonsConfig.save()
        }
        return super.mouseReleased(click)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontalAmount: Double, verticalAmount: Double): Boolean {
        val item = at(mouseX.toFloat(), mouseY.toFloat()) ?: selected
        if (verticalAmount == 0.0 || item == null) return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount)
        selected = item
        val next = ((item.scale + (if (verticalAmount > 0) 0.1f else -0.1f)) * 10f).roundToInt() / 10f
        item.scale = next.coerceIn(MIN_SCALE, MAX_SCALE)
        return true
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val item = selected ?: return super.keyPressed(event)
        val step = if (event.hasShiftDown()) 10f else 1f
        when (event.key) {
            InputCompat.KEY_LEFT -> nudge(item, -step, 0f)
            InputCompat.KEY_RIGHT -> nudge(item, step, 0f)
            InputCompat.KEY_UP -> nudge(item, 0f, -step)
            InputCompat.KEY_DOWN -> nudge(item, 0f, step)
            InputCompat.KEY_R -> item.reset()
            else -> return super.keyPressed(event)
        }
        return true
    }

    private fun nudge(item: Editable, dx: Float, dy: Float) {
        val b = item.bounds(width, height)
        val left = (b[0] + dx).coerceIn(0f, max(0f, width - (b[2] - b[0])))
        val top = (b[1] + dy).coerceIn(0f, max(0f, height - (b[3] - b[1])))
        item.moveTo(left, top, width, height)
    }

    override fun onClose() {
        AddonsConfig.save()
        // Back to the main GUI if we came from there
        if (parent != null) Minecraft.getInstance().gui.setScreen(parent) else super.onClose()
    }
}
