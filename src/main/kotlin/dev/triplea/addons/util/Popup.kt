package dev.triplea.addons.util

import dev.triplea.addons.config.AddonsConfig
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import dev.triplea.addons.feature.CustomName
import kotlin.math.max

/**
 * Big title + subtitle on the screen (like a vanilla title, but ours so it never touches the server's titles).
 * It is drawn from MixinHud and only exists on your screen. Position and size come from the config
 * (i4AlertX / i4AlertY / i4AlertScale) and are edited in the HUD editor (/ta hud).
 *
 * Positions are fractions of the screen: x = horizontal center of the text, y = top of the title.
 */
object Popup {

    private const val TITLE_SCALE = 2.5f
    private const val SUBTITLE_SCALE = 1.5f
    private const val GAP = 4f
    private const val LINE = 9f // height of one line of text

    private class Current(val title: String, val subtitle: String, val until: Long)

    private var current: Current? = null

    fun show(title: String, subtitle: String = "", millis: Long = 2500) {
        if (title.isEmpty() && subtitle.isEmpty()) return
        current = Current(title, subtitle, System.currentTimeMillis() + millis)
    }

    @JvmStatic
    fun render(ctx: GuiGraphicsExtractor) {
        val popup = current ?: return
        if (System.currentTimeMillis() > popup.until) {
            current = null
            return
        }
        val window = Minecraft.getInstance().window
        val data = AddonsConfig.data
        draw(
            ctx, popup.title, popup.subtitle,
            data.i4AlertX * window.guiScaledWidth, data.i4AlertY * window.guiScaledHeight, data.i4AlertScale,
        )
    }

    /** Box the popup takes, in GUI pixels: left, top, right, bottom. */
    fun bounds(title: String, subtitle: String, cx: Float, top: Float, scale: Float): FloatArray {
        val font = Minecraft.getInstance().font
        val hasTitle = title.isNotEmpty()
        val hasSub = subtitle.isNotEmpty()
        val titleW = if (hasTitle) font.width(named(title)) * TITLE_SCALE * scale else 0f
        val subW = if (hasSub) font.width(named(subtitle)) * SUBTITLE_SCALE * scale else 0f
        val titleH = if (hasTitle) LINE * TITLE_SCALE * scale else 0f
        val subH = if (hasSub) LINE * SUBTITLE_SCALE * scale else 0f
        val gap = if (hasTitle && hasSub) GAP * scale else 0f
        val half = max(titleW, subW) / 2f
        return floatArrayOf(cx - half, top, cx + half, top + titleH + gap + subH)
    }

    fun draw(ctx: GuiGraphicsExtractor, title: String, subtitle: String, cx: Float, top: Float, scale: Float) {
        var y = top
        if (title.isNotEmpty()) {
            drawCentered(ctx, title, cx, y, TITLE_SCALE * scale)
            y += LINE * TITLE_SCALE * scale + GAP * scale
        }
        if (subtitle.isNotEmpty()) drawCentered(ctx, subtitle, cx, y, SUBTITLE_SCALE * scale)
    }

    /** The text with your custom name, if it's in it. */
    private fun named(text: String): Component = Component.literal(text).let { if (CustomName.inPopups) CustomName.decorate(it as Component) else it }

    private fun drawCentered(ctx: GuiGraphicsExtractor, text: String, cx: Float, y: Float, scale: Float) {
        val font = Minecraft.getInstance().font
        val shown = named(text)
        val width = font.width(shown) * scale
        ctx.pose().pushMatrix()
        ctx.pose().translate(cx - width / 2f, y)
        ctx.pose().scale(scale, scale)
        ctx.text(font, shown, 0, 0, 0xFFFFFFFF.toInt(), true)
        ctx.pose().popMatrix()
    }
}
