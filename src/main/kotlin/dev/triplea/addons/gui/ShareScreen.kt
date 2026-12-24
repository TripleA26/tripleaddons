package dev.triplea.addons.gui

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.feature.SharedLooks
import dev.triplea.addons.gui.AddonsScreen.C
import dev.triplea.addons.util.InputCompat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import kotlin.math.min

/**
 * Asks if you want the others to see your look, with what is sent. Closing it without choosing sends nothing and leaves
 * the question for another day.
 */
class ShareScreen(private val parent: Screen? = null) : Screen(Component.literal("Share your look")) {

    private val fnt get() = Minecraft.getInstance().font
    private val sh get() = AddonsConfig.data.guiTextShadow

    private val k: Float
        get() {
            val size = AddonsConfig.data.guiSize
            val game = Minecraft.getInstance().window.guiScale.toFloat()
            return if (size <= 0 || game <= 0f) 1f else size / game
        }

    private val onServer = SharedLooks.isOnServer()

    private val parts = listOf(
        "The others see" to "The colors of your name. Your size and your own cape too, if you have access.",
        "Our server keeps" to "That look, under a code made from your UUID. The list of looks is public.",
        "It never gets" to "Your password, your session or the text you write as your name.",
    )
    private val last =
        if (onServer) "Your look is already there, from before this question. \"Don't share\" deletes it."
        else "You can change it whenever you want in Visual > Other players."

    private class Hit(val x: Int, val y: Int, val w: Int, val share: Boolean)
    private val hits = ArrayList<Hit>()

    override fun isPauseScreen() = false

    override fun extractBackground(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, deltaTicks: Float) {
        // The game stays visible behind, like in the /ta menu
    }

    override fun extractRenderState(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        super.extractRenderState(context, mouseX, mouseY, delta)
        context.pose().pushMatrix()
        context.pose().scale(k, k)
        draw(context, (mouseX / k).toInt(), (mouseY / k).toInt())
        context.pose().popMatrix()
    }

    private fun draw(ctx: GuiGraphicsExtractor, mx: Int, my: Int) {
        hits.clear()
        val vw = (width / k).toInt()
        val vh = (height / k).toInt()
        val w = min(WIDTH, vw - 8)
        val inner = w - PAD * 2
        val texts = parts.map { (title, text) -> title to ProfitArt.wrap(text, inner) }
        val end = ProfitArt.wrap(last, inner)
        val h = HEAD + 8 + texts.sumOf { 11 + it.second.size * 10 + 7 } + end.size * 10 + 8 + BUTTON + PAD
        val x = (vw - w) / 2
        val y = (vh - h) / 2

        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, C.LINE)
        ctx.fill(x, y, x + w, y + h, C.BG)
        ctx.fill(x, y + HEAD - 1, x + w, y + HEAD, C.LINE)
        ctx.text(fnt, "Do you want to share your look?", x + PAD, y + 7, C.WHITE, sh)

        var ty = y + HEAD + 8
        for ((title, lines) in texts) {
            ctx.text(fnt, title, x + PAD, ty, C.TEXT, sh)
            ty += 11
            for (line in lines) { ctx.text(fnt, line, x + PAD, ty, C.MUTED, sh); ty += 10 }
            ty += 7
        }
        for (line in end) { ctx.text(fnt, line, x + PAD, ty, C.TEXT, sh); ty += 10 }
        ty += 8

        // The same size and color: neither answer is the good one
        val bw = (inner - 6) / 2
        for ((i, share) in listOf(false, true).withIndex()) {
            val bx = x + PAD + i * (bw + 6)
            val over = mx in bx until bx + bw && my in ty until ty + BUTTON
            ctx.fill(bx, ty, bx + bw, ty + BUTTON, if (over) C.ACCENT else C.LINE)
            ctx.fill(bx + 1, ty + 1, bx + bw - 1, ty + BUTTON - 1, C.BOX)
            val label = if (share) "Share" else "Don't share"
            ctx.text(fnt, label, bx + (bw - fnt.width(label)) / 2, ty + 6, if (over) C.WHITE else C.TEXT, sh)
            hits.add(Hit(bx, ty, bw, share))
        }
    }

    override fun mouseClicked(click: MouseButtonEvent, doubled: Boolean): Boolean {
        if (click.button() == InputCompat.MOUSE_BUTTON_LEFT) {
            val mx = (click.x / k).toInt()
            val my = (click.y / k).toInt()
            hits.firstOrNull { mx in it.x until it.x + it.w && my in it.y until it.y + BUTTON }?.let {
                SharedLooks.answer(it.share)
                onClose()
                return true
            }
        }
        return super.mouseClicked(click, doubled)
    }

    override fun onClose() {
        if (parent != null) Minecraft.getInstance().gui.setScreen(parent) else super.onClose()
    }

    private companion object {
        const val WIDTH = 270
        const val HEAD = 22
        const val PAD = 10
        const val BUTTON = 20
    }
}
