package dev.triplea.addons.hud

import dev.triplea.addons.config.AddonsConfig
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.world.scores.DisplaySlot
import net.minecraft.world.scores.PlayerTeam

/** Every movable HUD element. Features [register] theirs in init; MixinHud calls [render] once per frame. */
object HudManager {

    private val _elements = ArrayList<HudElement>()
    val elements: List<HudElement> get() = _elements

    fun register(element: HudElement) {
        if (_elements.none { it.id == element.id }) _elements.add(element)
    }

    /**
     * The HUD editor draws the elements itself, so the normal HUD hides them while it is open. The editor calls
     * [editorFrame] every frame; if it stops (closed, replaced by another screen) the HUD comes back on its own.
     */
    private var editorSeenAt = 0L

    fun editorFrame() {
        editorSeenAt = System.currentTimeMillis()
    }

    @JvmStatic
    fun render(ctx: GuiGraphicsExtractor) {
        if (System.currentTimeMillis() - editorSeenAt < 250) return
        val window = Minecraft.getInstance().window
        val w = window.guiScaledWidth
        val h = window.guiScaledHeight
        val side = if (AddonsConfig.data.hudAvoidSidebar) try { sidebarRect(w, h) } catch (_: Throwable) { null } else null
        for (e in _elements) {
            try {
                if (!e.shouldShow()) continue
                val lines = e.lines(example = false)
                val dx = if (side != null) pushLeft(e.bounds(lines, w, h), side, w) else 0f
                if (dx != 0f) {
                    ctx.pose().pushMatrix()
                    ctx.pose().translate(dx, 0f)
                    e.draw(ctx, lines, w, h)
                    ctx.pose().popMatrix()
                } else {
                    e.draw(ctx, lines, w, h)
                }
            } catch (t: Throwable) {
                // A broken element must never break the whole HUD
            }
        }
    }

    /** How far left an element on the right half must move so it doesn't overlap the scoreboard (0 = no need). */
    private fun pushLeft(b: FloatArray, side: FloatArray, screenW: Int): Float {
        if ((b[0] + b[2]) / 2f < screenW / 2f) return 0f
        if (b[3] <= side[1] || b[1] >= side[3]) return 0f // not at the same height
        if (b[2] <= side[0]) return 0f
        return (side[0] - 2f - b[2]).coerceAtLeast(-b[0])
    }

    /**
     * Where vanilla draws the scoreboard on the right: left, top, right, bottom in GUI pixels. Same layout as
     * vanilla (Hypixel hides the score numbers, so only the names count). null = no scoreboard.
     */
    private fun sidebarRect(screenW: Int, screenH: Int): FloatArray? {
        val mc = Minecraft.getInstance()
        val scoreboard = mc.level?.scoreboard ?: return null
        val objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR) ?: return null
        val font = mc.font
        val names = scoreboard.listPlayerScores(objective).filter { !it.isHidden }
            .sortedByDescending { it.value }.take(15)
            .map { s -> PlayerTeam.formatNameForTeam(scoreboard.getPlayersTeam(s.owner()), s.ownerName()) }
        if (names.isEmpty()) return null
        var width = font.width(objective.displayName)
        for (n in names) width = maxOf(width, font.width(n as Component))
        val height = names.size * font.lineHeight
        val bottom = screenH / 2f + height / 3f
        val left = screenW - width - 3f
        return floatArrayOf(left - 2f, bottom - height - font.lineHeight - 1f, screenW.toFloat(), bottom)
    }
}
