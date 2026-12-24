package dev.triplea.addons.gui

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.RunRecord
import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.dungeon.PersonalBests
import dev.triplea.addons.dungeon.RunStats
import dev.triplea.addons.feature.DungeonMapHud
import dev.triplea.addons.feature.RunRecap
import dev.triplea.addons.gui.AddonsScreen.C
import dev.triplea.addons.util.InputCompat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The map of a run with every room in the color of who cleared it, and what each player did next to it. The mouse over
 * a player leaves only their rooms lit, and over a room says who cleared it and when.
 */
class RecapScreen(private val run: RunRecord, private val parent: Screen? = null) : Screen(Component.literal("Run recap")) {

    private val stats = RunStats(run)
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

    /** Pixels of a room and of the gap between two. */
    private val room get() = if (vh >= 226 && vw >= 440) 26 else 18
    private val gap get() = room / 4
    private val mapSize get() = room * 6 + gap * 5
    private val pw get() = min(mapSize + 20 + 254, vw - 8)
    private val ph get() = HEAD + mapSize + 20
    private val px get() = (vw - pw) / 2
    private val py get() = (vh - ph) / 2

    /** Two of the same class would have the same color: the second one is paler. */
    private val colors: Map<String, Int> = HashMap<String, Int>().also { out ->
        val seen = HashMap<String, Int>()
        for (p in stats.players) {
            val n = seen.merge(p.mate.clazz, 1, Int::plus)!! - 1
            out[p.name] = mix(DungeonMapHud.classColor(p.mate.clazz), C.WHITE, min(0.75f, n * 0.6f))
        }
    }
    private val averages = stats.players.associate { it.name to RunRecap.average(run, it.name) }
    private val best = PersonalBests.of(run.floor).pbMs

    private class Hit(val x: Int, val y: Int, val w: Int, val h: Int, val run: () -> Unit)
    private val hits = ArrayList<Hit>()
    /** Clicking a player keeps their rooms lit. */
    private var chosen: String? = null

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

    private fun inside(mx: Int, my: Int, x: Int, y: Int, w: Int, h: Int) = mx >= x && mx < x + w && my >= y && my < y + h
    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(s: Int) = (((a shr s) and 0xFF) + (((b shr s) and 0xFF) - ((a shr s) and 0xFF)) * t).roundToInt().coerceIn(0, 255)
        return 0xFF000000.toInt() or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun draw(ctx: GuiGraphicsExtractor, mx: Int, my: Int) {
        hits.clear()
        val x = px
        val y = py
        ctx.fill(x - 1, y - 1, x + pw + 1, y + ph + 1, C.LINE)
        ctx.fill(x, y, x + pw, y + ph, C.BG)
        ctx.fill(x, y + HEAD - 1, x + pw, y + HEAD, C.LINE)

        val floor = run.floor
        ProfitArt.spaced(ctx, floor, x + 10, y + 7, C.ACCENT)
        var hx = x + 10 + ProfitArt.spacedWidth(floor) + 10
        fun head(text: String, color: Int) { ctx.text(fnt, text, hx, y + 7, color, sh); hx += fnt.width(text) + 8 }
        head(DungeonRun.formatTime(run.durationMs), C.TEXT)
        if (run.completed && !run.partial && best == run.durationMs) head("PB", ProfitArt.GOLD)
        run.score?.let { head("$it ${run.rank ?: ""}".trim(), C.TEXT) }
        if (!run.completed) head("Failed", C.DANGER)

        val lit = playerRows(ctx, x + mapSize + 20, y + HEAD, mx, my) ?: chosen
        drawMap(ctx, x + 10, y + HEAD + 10, lit, mx, my)
    }

    // ───────────────────────── Players ─────────────────────────

    /** The player under the mouse, if any. */
    private fun playerRows(ctx: GuiGraphicsExtractor, x: Int, top: Int, mx: Int, my: Int): String? {
        val right = px + pw - 10
        val roomsX = right - 104
        val secretsX = right - 56
        ProfitArt.right(ctx, "Rooms", roomsX, top + 9, C.MUTED)
        ProfitArt.right(ctx, "Secrets", secretsX, top + 9, C.MUTED)
        ProfitArt.right(ctx, "Deaths", right, top + 9, C.MUTED)
        var y = top + 21
        var over: String? = null
        val h = if (room > 20) 24 else 16
        for (p in stats.players) {
            val on = inside(mx, my, x, y, right - x + 4, h)
            if (on) over = p.name
            if (on || chosen == p.name) ctx.fill(x, y, right + 4, y + h, if (chosen == p.name) C.SELECTED else C.HOVER_ROW)
            ctx.fill(x + 4, y + 4, x + 11, y + 11, colors[p.name] ?: C.MUTED)
            ctx.text(fnt, ProfitArt.fit(p.name, roomsX - x - 44), x + 16, y + 4, C.TEXT, sh)
            ProfitArt.right(ctx, p.count, roomsX, y + 4, C.TEXT)
            val s = p.mate.secrets
            ProfitArt.right(ctx, s?.toString() ?: "?", secretsX, y + 4, if (s == null) C.FAINT else if (s > 0 && s == stats.mostSecrets) ProfitArt.GOLD else C.TEXT)
            ProfitArt.right(ctx, p.deaths.size.toString(), right, y + 4, if (p.deaths.isEmpty()) C.FAINT else C.DANGER)
            if (h > 20) small(ctx, below(p), x + 16, y + 14, right - x - 16)
            hits.add(Hit(x, y, right - x + 4, h) { chosen = if (chosen == p.name) null else p.name })
            y += h
        }

        val bottom = py + ph - 10
        ctx.fill(x, y + 4, right, y + 5, C.LINE)
        ctx.text(fnt, "Team", x + 16, y + 9, C.MUTED, sh)
        ProfitArt.right(ctx, stats.cleared.size.toString(), roomsX, y + 9, C.TEXT)
        ProfitArt.right(ctx, if (run.secretsFound > 0) RunRecap.secrets(run) else "?", secretsX, y + 9, C.TEXT)
        ProfitArt.right(ctx, run.deaths.size.toString(), right, y + 9, if (run.deaths.isEmpty()) C.FAINT else C.DANGER)

        val who = stats.players.firstOrNull { it.name == (over ?: chosen) }
        val note = if (who == null) "4+1: cleared four alone and one with others".takeIf { stats.players.any { it.shared.isNotEmpty() } }
            else averages[who.name]?.let { "${who.name}: ${it.replaceFirstChar(Char::lowercase)}" }
        if (note != null && y + 22 <= bottom - 8) small(ctx, note, x + 4, bottom - 7, right - x)
        return over
    }

    private fun below(p: RunStats.Player): String {
        val m = p.mate
        return listOfNotNull(
            "${m.clazz} ${m.level}".trim().ifEmpty { null },
            RunStats.plural(m.terminals, "terminal").takeIf { m.terminals > 0 },
            RunStats.plural(m.devices, "device").takeIf { m.devices > 0 },
            RunStats.plural(m.levers, "lever").takeIf { m.levers > 0 },
        ).joinToString(", ")
    }

    private fun small(ctx: GuiGraphicsExtractor, text: String, x: Int, y: Int, w: Int) {
        ctx.pose().pushMatrix()
        ctx.pose().translate(x.toFloat(), y.toFloat())
        ctx.pose().scale(0.75f, 0.75f)
        ctx.text(fnt, ProfitArt.fit(text, (w / 0.75f).toInt()), 0, 0, C.MUTED, sh)
        ctx.pose().popMatrix()
    }

    // ───────────────────────── Map ─────────────────────────

    private fun off(i: Int) = (i / 2) * (room + gap) + (if (i % 2 == 1) room else 0)
    private fun len(i: Int) = if (i % 2 == 0) room else gap

    private fun drawMap(ctx: GuiGraphicsExtractor, x0: Int, y0: Int, lit: String?, mx: Int, my: Int) {
        if (run.rooms.isEmpty()) {
            ctx.text(fnt, "No map for this run", x0, y0, C.MUTED, sh)
            return
        }
        // Small floors go in the middle
        val used = run.rooms.flatMap { it.cells }
        val x = x0 + (5 - used.maxOf { it % 11 } / 2) * (room + gap) / 2
        val y = y0 + (5 - used.maxOf { it / 11 } / 2) * (room + gap) / 2

        for (i in run.doors) {
            val dx = x + off(i % 11)
            val dy = y + off(i / 11)
            val inset = room / 3
            if (i % 11 % 2 == 1) ctx.fill(dx, dy + inset, dx + gap, dy + room - inset, DOOR) else ctx.fill(dx + inset, dy, dx + room - inset, dy + gap, DOOR)
        }
        var over: RunRecord.Room? = null
        for (r in run.rooms) {
            val by = r.by.filter { it in colors }
            val dim = lit != null && lit !in by
            val cells = r.cells.toHashSet()
            if (r.cells.any { inside(mx, my, x + off(it % 11), y + off(it / 11), len(it % 11), len(it / 11)) }) over = r
            val all = if (by.isEmpty()) listOf(if (r.atMs >= 0) UNKNOWN else OPEN) else by.map { colors.getValue(it) }
            for (i in r.cells) {
                val cx = x + off(i % 11)
                val cy = y + off(i / 11)
                val w = len(i % 11)
                val h = len(i / 11)
                // A shared room has a diagonal band for each one, that goes on through all its cells
                if (all.size == 1) ctx.fill(cx, cy, cx + w, cy + h, tone(all[0], dim))
                else for (row in 0 until h) {
                    var from = 0
                    while (from < w) {
                        val at = cx - x + from + cy - y + row
                        val to = min(w, from + BAND - at % BAND)
                        ctx.fill(cx + from, cy + row, cx + to, cy + row + 1, tone(all[at / BAND % all.size], dim))
                        from = to
                    }
                }
                val edge = if (over === r) C.WHITE else 0x50000000
                if (i - 11 !in cells) ctx.fill(cx, cy, cx + w, cy + 1, edge)
                if (i + 11 !in cells) ctx.fill(cx, cy + h - 1, cx + w, cy + h, edge)
                if (i % 11 == 0 || i - 1 !in cells) ctx.fill(cx, cy, cx + 1, cy + h, edge)
                if (i % 11 == 10 || i + 1 !in cells) ctx.fill(cx + w - 1, cy, cx + w, cy + h, edge)
            }
        }
        over?.let { tooltip(ctx, it, mx, my) }
    }

    private fun tone(c: Int, dim: Boolean) = mix(c, PANEL, if (dim) 0.8f else 0.15f)

    private fun tooltip(ctx: GuiGraphicsExtractor, r: RunRecord.Room, mx: Int, my: Int) {
        val lines = ArrayList<Pair<String, Int>>()
        lines += RunStats.nameOf(r) to C.WHITE
        if (r.atMs >= 0) {
            lines += "Cleared at ${RunRecap.time(r.atMs)}" + (if (r.tookMs >= 1000) ", took ${RunRecap.time(r.tookMs)}" else "") to C.MUTED
            r.by.forEach { lines += it to (colors[it] ?: C.TEXT) }
        } else if (r.type != "ENTRANCE" && r.type != "FAIRY") lines += "Not cleared" to C.MUTED
        val w = lines.maxOf { fnt.width(it.first) } + 10
        val h = lines.size * 11 + 7
        val x = min(mx + 8, vw - w - 2)
        val y = min(my + 8, vh - h - 2)
        ctx.nextStratum()
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, C.LINE)
        ctx.fill(x, y, x + w, y + h, PANEL)
        lines.forEachIndexed { i, (text, color) -> ctx.text(fnt, text, x + 5, y + 5 + i * 11, color, sh) }
    }

    override fun mouseClicked(click: MouseButtonEvent, doubled: Boolean): Boolean {
        if (click.button() == InputCompat.MOUSE_BUTTON_LEFT) {
            val mx = (click.x / k).toInt()
            val my = (click.y / k).toInt()
            hits.firstOrNull { inside(mx, my, it.x, it.y, it.w, it.h) }?.let { it.run(); return true }
        }
        return super.mouseClicked(click, doubled)
    }

    override fun onClose() {
        if (parent != null) Minecraft.getInstance().gui.setScreen(parent) else super.onClose()
    }

    private companion object {
        const val HEAD = 22
        const val BAND = 6
        val PANEL = 0xFF0E0F13.toInt()
        val DOOR = 0xFF2C2E36.toInt()
        /** Opened and not cleared, or the entrance. */
        val OPEN = 0xFF3A3D45.toInt()
        /** Cleared by somebody who was never seen in it. */
        val UNKNOWN = 0xFF7A7E88.toInt()
    }
}
