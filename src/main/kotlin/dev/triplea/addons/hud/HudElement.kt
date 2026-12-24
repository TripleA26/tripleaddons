package dev.triplea.addons.hud

import dev.triplea.addons.config.AddonsConfig
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import kotlin.math.max

/**
 * A HUD element made of text lines that can be moved and resized in the HUD editor (/ta hud).
 *
 * Subclasses only say *what* to show ([lines]) and *when* ([shouldShow]); position, scale, background and
 * alignment are handled here. An element centered on the screen centers its text. The position is saved in the config under [id] as a fraction of the screen, so it
 * stays in place when the window or the GUI scale changes. Elements on the right half of the screen align their
 * text to the right, so they grow towards the middle instead of off the screen.
 */
abstract class HudElement(
    val id: String,
    val name: String,
    private val defaultX: Float,
    private val defaultY: Float,
) {

    /** Shown in game right now? (The editor always shows every element, with [lines] example = true.) */
    abstract fun shouldShow(): Boolean

    /** Turned on in the menu? The HUD editor only lists the elements that are on. */
    open fun isEnabled(): Boolean = true

    /** Lines to draw (with § codes). [example] = fake data for the editor when there is nothing real to show. */
    abstract fun lines(example: Boolean): List<String>

    /** Scale the element starts with (and goes back to on reset). */
    open val defaultScale: Float get() = 1f

    /** Optional dark box behind the text. */
    open val background: Boolean get() = AddonsConfig.data.hudBackground

    val pos: AddonsConfig.HudPos
        get() = AddonsConfig.data.hud.getOrPut(id) { AddonsConfig.HudPos(defaultX, defaultY, defaultScale) }

    /**
     * Popups: the saved point is the middle of the text, not its left edge, so a longer or shorter text
     * (270 vs 300, another player's name...) stays centered where you put it.
     */
    open val centerAnchored: Boolean get() = false
    private var lastW = 0f

    /** The HUD editor moved the box so its top-left corner is at ([left], [top]). */
    open fun moveTo(left: Float, top: Float, screenW: Int, screenH: Int) =
        pos.place(if (centerAnchored) left + lastW / 2f else left, top, screenW, screenH)

    fun resetPosition() {
        AddonsConfig.data.hud[id] = AddonsConfig.HudPos(defaultX, defaultY, defaultScale)
    }

    /** left, top, right, bottom in GUI pixels for the given lines. */
    open fun bounds(lines: List<String>, screenW: Int, screenH: Int): FloatArray {
        val font = Minecraft.getInstance().font
        val p = pos
        val w = (lines.maxOfOrNull { font.width(it) } ?: 0) * p.scale + PAD * 2 * p.scale
        val h = max(1, lines.size) * LINE * p.scale + PAD * 2 * p.scale - (if (lines.isEmpty()) 0f else 1f * p.scale)
        lastW = w
        val left = if (centerAnchored) p.px(screenW) - w / 2f else p.px(screenW)
        val top = p.py(screenH)
        return floatArrayOf(left, top, left + w, top + h)
    }

    open fun draw(ctx: GuiGraphicsExtractor, lines: List<String>, screenW: Int, screenH: Int) {
        if (lines.isEmpty()) return
        val font = Minecraft.getInstance().font
        val p = pos
        val b = bounds(lines, screenW, screenH)
        if (background && AddonsConfig.data.hudBgOpacity > 0) ctx.fill(b[0].toInt(), b[1].toInt(), b[2].toInt(), b[3].toInt(), (AddonsConfig.data.hudBgOpacity.coerceIn(0, 100) * 255 / 100) shl 24)
        // Centered on the screen (the editor snaps there) -> centered text; otherwise grow towards the middle
        val mid = (b[0] + b[2]) / 2f
        val centered = centerAnchored || kotlin.math.abs(mid - screenW / 2f) <= 2f
        val rightAlign = !centered && mid > screenW / 2f
        val innerW = (b[2] - b[0]) / p.scale - PAD * 2
        ctx.pose().pushMatrix()
        ctx.pose().translate(b[0] + PAD * p.scale, b[1] + PAD * p.scale)
        ctx.pose().scale(p.scale, p.scale)
        lines.forEachIndexed { i, line ->
            val x = when {
                centered -> ((innerW - font.width(line)) / 2f).toInt()
                rightAlign -> (innerW - font.width(line)).toInt()
                else -> 0
            }
            ctx.text(font, line, x, (i * LINE).toInt(), 0xFFFFFFFF.toInt(), true)
        }
        ctx.pose().popMatrix()
    }

    companion object {
        const val LINE = 10f
        const val PAD = 3f
    }
}
