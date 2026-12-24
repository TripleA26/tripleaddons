package dev.triplea.addons.gui

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.DropIcons
import dev.triplea.addons.data.Prices
import dev.triplea.addons.data.ProfitPeriod
import dev.triplea.addons.data.ProfitTotals
import dev.triplea.addons.feature.ChestDrops
import dev.triplea.addons.feature.ProfitTracker
import dev.triplea.addons.gui.AddonsScreen.C
import dev.triplea.addons.util.InputCompat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Details of the profit tracker (/ta profit): the result with its graph on top, every drop of the chosen period on
 * the left, costs and floors on the right. Clicking a floor shows only that one. Same look and size settings as the
 * /ta menu.
 */
class ProfitScreen(private val parent: Screen? = null) : Screen(Component.literal("Catacombs profit")) {

    private val fnt get() = Minecraft.getInstance().font
    private val sh get() = AddonsConfig.data.guiTextShadow

    private val k: Float
        get() {
            val size = AddonsConfig.data.guiSize
            val game = Minecraft.getInstance().window.guiScale.toFloat()
            return if (size <= 0 || game <= 0f) 1f else size / game
        }
    private val vw get() = (width / k).toInt()
    private val vh get() = (height / k).toInt()
    private val pw get() = min(460, vw - 16)
    private val ph get() = min(300, vh - 16)
    private val px get() = (vw - pw) / 2
    private val py get() = (vh - ph) / 2
    private val sideW get() = min(168, pw * 2 / 5)
    private val headH = 22
    private val tabsH = 18
    private val listX get() = px + 10
    private val listW get() = pw - sideW - 26
    /** Not much room: a big GUI scale or a small window. */
    private val tight get() = ph < 240
    private val heroH get() = if (tight) 36 else 64
    private val heroTop get() = py + headH + tabsH + 1
    private val bodyTop get() = heroTop + heroH
    private val listTop get() = bodyTop + 16
    private val listBottom get() = py + ph - 8

    private var period = ProfitTracker.hudPeriod
    private var floor: String? = null
    private var scroll = 0
    private var resetArmedUntil = 0L

    private class Hit(val x: Int, val y: Int, val w: Int, val h: Int, val run: () -> Unit)
    private val hits = ArrayList<Hit>()

    // ───────────────────────── Numbers ─────────────────────────
    private var key: Any? = null
    private lateinit var totals: ProfitTotals
    private var floors: List<Pair<String, Long>> = emptyList()

    private fun update() {
        val now = listOf(ProfitTracker.stateKey(), period, floor)
        if (now == key) return
        key = now
        val entries = ProfitTracker.entries(period)
        val seen = entries.filter { it.kind != "time" }.mapNotNull { it.floor }.distinct()
        if (floor != null && floor !in seen) floor = null
        floors = seen.sorted().map { it to ProfitTracker.totals(period, it).profit }
        totals = ProfitTracker.totals(period, floor)
    }

    // ───────────────────────── Drawing ─────────────────────────
    private var lastFrame = 0L
    private var lineX = -1f
    private var lineW = 0f

    override fun isPauseScreen() = false

    override fun extractBackground(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, deltaTicks: Float) {
        // The game stays visible behind, like in the /ta menu
    }

    override fun extractRenderState(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        super.extractRenderState(context, mouseX, mouseY, delta)
        update()
        context.pose().pushMatrix()
        context.pose().scale(k, k)
        draw(context, (mouseX / k).toInt(), (mouseY / k).toInt())
        context.pose().popMatrix()
    }

    private fun inside(mx: Int, my: Int, x: Int, y: Int, w: Int, h: Int) = mx >= x && mx < x + w && my >= y && my < y + h

    private fun spacedWidth(t: String) = ProfitArt.spacedWidth(t)
    private fun spaced(ctx: GuiGraphicsExtractor, t: String, x: Int, y: Int, color: Int) = ProfitArt.spaced(ctx, t, x, y, color)
    private fun right(ctx: GuiGraphicsExtractor, t: String, x: Int, y: Int, color: Int) = ProfitArt.right(ctx, t, x, y, color)
    private fun fit(text: String, maxW: Int) = ProfitArt.fit(text, maxW)

    private fun sign(v: Long) = ProfitArt.sign(v)
    private var tip: (() -> Unit)? = null

    private fun draw(ctx: GuiGraphicsExtractor, mx: Int, my: Int) {
        hits.clear()
        val x = px
        val y = py
        ctx.fill(x - 1, y - 1, x + pw + 1, y + ph + 1, C.LINE)
        ctx.fill(x, y, x + pw, y + ph, C.BG)
        ctx.fill(x, y + headH, x + pw, y + headH + 1, C.LINE)
        ctx.fill(x, y + headH + tabsH, x + pw, y + headH + tabsH + 1, C.LINE)
        spaced(ctx, "CATACOMBS", x + 10, y + 7, C.TEXT)
        spaced(ctx, "PROFIT", x + 10 + spacedWidth("CATACOMBS") + 6, y + 7, C.ACCENT)
        if (parent != null) headerButton(ctx, "BACK", x + pw - 8, mx, my) { onClose() }

        drawTabs(ctx, mx, my)
        tip = null
        drawHero(ctx, mx, my)
        ctx.fill(x, bodyTop, x + pw, bodyTop + 1, C.LINE)
        drawList(ctx, mx, my)
        drawSide(ctx, x + pw - sideW, bodyTop + 1, mx, my)
        tip?.let {
            ctx.nextStratum()
            it()
        }
    }

    private fun headerButton(ctx: GuiGraphicsExtractor, label: String, right: Int, mx: Int, my: Int, run: () -> Unit) {
        val w = spacedWidth(label) + 12
        val x = right - w
        val over = inside(mx, my, x, py + 3, w, 16)
        ctx.fill(x, py + 3, x + w, py + 19, C.LINE)
        ctx.fill(x + 1, py + 4, x + w - 1, py + 18, if (over) C.SELECTED else C.BOX)
        spaced(ctx, label, x + 6, py + 7, if (over) C.TEXT else C.MUTED)
        hits.add(Hit(x, py + 3, w, 16, run))
    }

    private fun drawTabs(ctx: GuiGraphicsExtractor, mx: Int, my: Int) {
        var tx = px + 10
        val ty = py + headH + 1
        for (p in ProfitPeriod.entries) {
            val label = p.label.uppercase()
            val w = spacedWidth(label)
            val over = inside(mx, my, tx - 5, ty, w + 10, tabsH - 1)
            if (over && p != period) ctx.fill(tx - 5, ty, tx + w + 5, ty + tabsH - 1, C.HOVER_ROW)
            spaced(ctx, label, tx, ty + 5, if (p == period) C.WHITE else if (over) C.TEXT else C.MUTED)
            hits.add(Hit(tx - 5, ty, w + 10, tabsH - 1) { period = p; scroll = 0 })
            if (p == period) slideLine(tx.toFloat(), w.toFloat())
            tx += w + 14
        }
        ctx.fill(lineX.roundToInt(), ty + tabsH - 2, (lineX + lineW).roundToInt(), ty + tabsH, C.ACCENT)
    }

    /** The line under the tabs slides to the chosen one, at the speed set for the menu. */
    private fun slideLine(x: Float, w: Float) {
        val now = System.nanoTime()
        val dt = ((now - lastFrame) / 1e9f).coerceIn(0f, 0.1f)
        lastFrame = now
        if (lineX < 0f || !AddonsConfig.data.guiAnimations) { lineX = x; lineW = w; return }
        val t = 1f - exp(-dt * 18f * AddonsConfig.data.guiAnimSpeed.coerceIn(25, 300) / 100f)
        lineX += (x - lineX) * t
        lineW += (w - lineW) * t
    }

    private fun extraMs() =
        if (period == ProfitPeriod.SESSION || period == ProfitPeriod.TODAY || floor == null) ProfitTracker.pendingMs(ProfitTracker.filter(floor)) else 0L

    /** The profit in big, and next to it how you got there chest by chest. */
    private fun drawHero(ctx: GuiGraphicsExtractor, mx: Int, my: Int) {
        val t = totals
        val l = px + 14
        val zoom = if (tight) 2f else 3f
        val top = heroTop + if (tight) 5 else 9
        val number = ChestDrops.fmt(t.profit)
        ctx.pose().pushMatrix()
        ctx.pose().translate(l.toFloat(), top.toFloat())
        ctx.pose().scale(zoom, zoom)
        ctx.text(fnt, number, 0, 0, sign(t.profit), sh)
        ctx.pose().popMatrix()
        floor?.let { ctx.text(fnt, it, l + (fnt.width(number) * zoom).toInt() + 5, top, C.ACCENT, sh) }

        val ry = top + if (tight) 18 else 31
        fun rate(value: Long?, unit: String, x: Int): Int {
            val n = value?.let { ChestDrops.fmt(it) } ?: "-"
            ctx.text(fnt, n, x, ry, if (value != null && value < 0) C.DANGER else C.TEXT, sh)
            ctx.text(fnt, unit, x + fnt.width(n), ry, C.MUTED, sh)
            return x + fnt.width(n + unit)
        }
        rate(t.perRun(), "/run", rate(t.perHour(extraMs()), "/h", l) + 10)

        val gx = px + if (tight) 142 else 164
        val gw = px + pw - 14 - gx
        val gy = heroTop + if (tight) 5 else 9
        val gh = heroH - (gy - heroTop) * 2
        ProfitArt.graph(ctx, t.points, gx, gy, gw, gh)
        if (!inside(mx, my, gx, heroTop, gw, heroH)) return
        val p = ProfitArt.pointAt(mx - gx, gw, t.points)?.let { t.points[it] } ?: return
        ctx.fill(mx, gy, mx + 1, gy + gh, C.FAINT)
        val what = (if (p.entry.kind == "reroll") "Kismet Feather" else "${p.entry.chest} Chest") + (p.entry.floor?.let { " $it" } ?: "")
        val change = (if (p.delta >= 0) "+" else "") + ChestDrops.fmt(p.delta)
        val total = "Total ${ChestDrops.fmt(p.total)}"
        tip = {
            val w = max(fnt.width("$what  $change"), fnt.width(total)) + 10
            val bx = min(mx + 6, px + pw - 6 - w)
            val by = gy + 2
            ctx.fill(bx - 1, by - 1, bx + w + 1, by + 26, C.LINE)
            ctx.fill(bx, by, bx + w, by + 25, 0xF0101116.toInt())
            ctx.text(fnt, what, bx + 5, by + 4, C.TEXT, sh)
            right(ctx, change, bx + w - 5, by + 4, sign(p.delta))
            ctx.text(fnt, total, bx + 5, by + 14, C.MUTED, sh)
        }
    }

    private fun drawList(ctx: GuiGraphicsExtractor, mx: Int, my: Int) {
        val x = listX
        val r = x + listW
        val each = r - 62
        val head = listTop - 12
        ctx.text(fnt, "Drop", x + 4, head, C.MUTED, sh)
        right(ctx, "Each", each, head, C.MUTED)
        right(ctx, "Value", r - 4, head, C.MUTED)
        ctx.fill(x, listTop - 2, r, listTop - 1, C.LINE)
        val drops = totals.drops
        if (drops.isEmpty()) {
            ctx.text(fnt, "No drops here yet.", x + 4, listTop + 6, C.TEXT, sh)
            ctx.text(fnt, fit("Open a chest after a run or at Croesus.", listW - 8), x + 4, listTop + 18, C.MUTED, sh)
            return
        }
        val viewH = listBottom - listTop
        val total = drops.size * ROW
        scroll = scroll.coerceIn(0, max(0, total - viewH))
        ctx.enableScissor(x, listTop, r, listBottom)
        drops.forEachIndexed { i, d ->
            val y = listTop + i * ROW - scroll
            if (y + ROW <= listTop || y >= listBottom) return@forEachIndexed
            if (inside(mx, my, x, y, listW, ROW) && my in listTop until listBottom) ctx.fill(x, y, r, y + ROW, C.HOVER_ROW)
            ProfitArt.tile(ctx, d, x + 2, y + 1, ROW - 2)
            val nx = x + ROW + 6
            val ty = y + (ROW - 8) / 2
            val priced = d.count - d.unpriced
            val unit = if (priced > 0) ChestDrops.fmt(d.value / priced) else "?"
            right(ctx, unit, each, ty, C.MUTED)
            right(ctx, if (priced > 0) ChestDrops.fmt(d.value) else "no price", r - 4, ty, if (d.value > 0) ProfitArt.GOLD else C.MUTED)
            val count = if (d.count > 1) " x${d.count}" else ""
            val name = fit(d.name, each - fnt.width(unit) - 8 - nx - fnt.width(count))
            ctx.text(fnt, name, nx, ty, ProfitArt.readable(d.color), sh)
            ctx.text(fnt, count, nx + fnt.width(name), ty, C.MUTED, sh)
        }
        ctx.disableScissor()
        if (total > viewH) {
            val barH = max(14, viewH * viewH / total)
            val barY = listTop + (viewH - barH) * scroll / (total - viewH)
            ctx.fill(r + 2, listTop, r + 4, listBottom, C.BOX)
            ctx.fill(r + 2, barY, r + 4, barY + barH, C.SCROLL)
        }
    }

    private fun drawSide(ctx: GuiGraphicsExtractor, x: Int, top: Int, mx: Int, my: Int) {
        val bottom = py + ph
        ctx.fill(x, top, x + sideW, bottom, C.SIDE)
        ctx.fill(x, top, x + 1, bottom, C.LINE)
        val l = x + 10
        val r = x + sideW - 10
        val t = totals
        var y = top + if (tight) 5 else 9

        fun row(label: String, value: String, color: Int = C.TEXT, icon: ItemStack? = null) {
            if (icon != null) ProfitArt.small(ctx, icon, l, y - 1, 10)
            ctx.text(fnt, label, if (icon != null) l + 13 else l, y, C.MUTED, sh)
            right(ctx, value, r, y, color)
            y += if (tight) 11 else 13
        }
        fun cost(n: Int, what: String, coins: Long, icon: ItemStack) =
            row(ProfitTracker.plural(n, what), ChestDrops.fmt(-coins), if (coins > 0) C.DANGER else C.MUTED, icon)
        fun line() { ctx.fill(l, y + 1, r, y + 2, C.LINE); y += if (tight) 6 else 8 }

        row(ProfitTracker.plural(t.runs, "run"), ProfitTracker.time(t.ms + extraMs()))
        line()
        row("Drops", ChestDrops.fmt(t.revenue), ProfitArt.GOLD)
        cost(t.chests, "chest", t.chestCoins, DropIcons.CHEST)
        if (t.filter.kismets) cost(t.kismets, "feather", t.kismetCoins, DropIcons.get(ProfitTotals.KISMET))
        if (t.filter.keys) cost(t.keys, "chest key", t.keyCoins, DropIcons.get(ProfitTotals.KEY))

        val buttonsY = bottom - 20
        if (floors.size > 1 || floor != null) {
            line()
            val all = listOf<Pair<String?, Long?>>(null to null) + floors
            val lines = max(1, (buttonsY - 4 - y) / 12)
            if (lines * 2 >= all.size) {
                val cw = (r - l + 6) / 2
                all.forEachIndexed { i, (id, profit) -> floorCell(ctx, id, profit, l - 3 + (i % 2) * cw, y + (i / 2) * 12, cw - 3, mx, my) { if (id == floor) null else id } }
            } else {
                // No room for all of them: one cell that goes to the next floor
                val at = all.indexOfFirst { it.first == floor }.coerceAtLeast(0)
                floorCell(ctx, all[at].first, all[at].second, l - 3, y, r - l + 6, mx, my) { all[(at + 1) % all.size].first }
            }
        }

        val note = Prices.lastError?.let { "Some prices failed to load" }
            ?: if (t.unpriced > 0) "${t.unpriced} without a price" else null
        if (note != null && y + 12 < buttonsY && floors.size <= 1) ctx.text(fnt, fit(note, r - l), l, buttonsY - 13, C.FAINT, sh)

        val armed = System.currentTimeMillis() < resetArmedUntil
        val half = (r - l - 4) / 2
        button(ctx, "New session", l, buttonsY, half + 8, mx, my, C.TEXT) { ProfitTracker.newSession(); period = ProfitPeriod.SESSION; scroll = 0 }
        button(ctx, if (armed) "Sure?" else "Reset", l + half + 12, buttonsY, half - 8, mx, my, if (armed) C.DANGER else C.MUTED) {
            if (System.currentTimeMillis() < resetArmedUntil) {
                ProfitTracker.reset()
                resetArmedUntil = 0L
                scroll = 0
            } else resetArmedUntil = System.currentTimeMillis() + 3000
        }
    }

    private fun floorCell(ctx: GuiGraphicsExtractor, id: String?, profit: Long?, x: Int, y: Int, w: Int, mx: Int, my: Int, next: () -> String?) {
        if (id == floor) ctx.fill(x, y - 1, x + w, y + 10, C.SELECTED) else if (inside(mx, my, x, y - 1, w, 11)) ctx.fill(x, y - 1, x + w, y + 10, C.HOVER_ROW)
        ctx.text(fnt, id ?: "All floors", x + 3, y, if (id == floor) C.WHITE else C.TEXT, sh)
        if (profit != null) right(ctx, ChestDrops.fmt(profit), x + w - 3, y, sign(profit))
        hits.add(Hit(x, y - 1, w, 11) { floor = next(); scroll = 0 })
    }

    private fun button(ctx: GuiGraphicsExtractor, label: String, x: Int, y: Int, w: Int, mx: Int, my: Int, color: Int, run: () -> Unit) {
        val over = inside(mx, my, x, y, w, 14)
        ctx.fill(x, y, x + w, y + 14, C.LINE)
        ctx.fill(x + 1, y + 1, x + w - 1, y + 13, if (over) C.FOLDER_OPEN else C.BOX)
        ctx.text(fnt, label, x + (w - fnt.width(label)) / 2, y + 3, if (over && color == C.MUTED) C.TEXT else color, sh)
        hits.add(Hit(x, y, w, 14, run))
    }

    // ───────────────────────── Input ─────────────────────────
    override fun mouseClicked(click: MouseButtonEvent, doubled: Boolean): Boolean {
        if (click.button() == InputCompat.MOUSE_BUTTON_LEFT) {
            val mx = (click.x / k).toInt()
            val my = (click.y / k).toInt()
            hits.firstOrNull { inside(mx, my, it.x, it.y, it.w, it.h) }?.let { it.run(); return true }
        }
        return super.mouseClicked(click, doubled)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontalAmount: Double, verticalAmount: Double): Boolean {
        scroll -= (verticalAmount * ROW).toInt()
        return true
    }

    override fun onClose() {
        if (parent != null) Minecraft.getInstance().gui.setScreen(parent) else super.onClose()
    }

    private companion object {
        const val ROW = 21
    }
}
