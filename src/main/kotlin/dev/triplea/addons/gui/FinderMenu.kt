package dev.triplea.addons.gui

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.RunStore
import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.dungeon.FinderParty
import dev.triplea.addons.dungeon.FinderText
import dev.triplea.addons.dungeon.RewardChests
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.RunEndEvent
import dev.triplea.addons.feature.FinderStats
import dev.triplea.addons.gui.AddonsScreen.C
import dev.triplea.addons.util.InputCompat
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemLore
import java.util.Optional
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The Party Finder of dungeons as a list: one line for each party, with its note and the classes it needs. The real
 * menu is open underneath, and every click of yours is one normal click on its slot.
 */
object FinderMenu {

    private class Row(val slot: Int, val stack: ItemStack, val party: FinderParty)
    private class Button(val label: String, val slot: Int)

    /** What is on screen, worked out again only when the items change. */
    private class View {
        var rows: List<Row> = emptyList()
        var buttons: List<Button> = emptyList()
        var previous: Int? = null
        var next: Int? = null
        /** Hypixel says there are no parties. */
        var empty = false
        /** Still showing what the menu had before it was opened again, until its items come. */
        var stale = false
        val filled get() = rows.isNotEmpty() || empty || buttons.isNotEmpty()
    }

    private const val FILL_MS = 1_200L
    private const val AGAIN_MS = 1_500L
    private const val CURSOR_MS = 3_000L
    private const val CLICK_MS = 250L
    /** Resting the mouse on a party this long asks for the data of its players. */
    private const val REST_MS = 450L
    private const val RED = 0xFF5555

    private const val WIDTH = 380
    private const val HEAD = 22
    private const val ROW = 20
    private const val ROWS = 9
    private const val FOOT = 24
    /** Notes of the parties you can't join. */
    private const val DIM = 0xFF6E717B.toInt()
    private const val SOFT = 0xFFA2A5B0.toInt()
    private const val GOLD = 0xFFE8B64C.toInt()

    private val d get() = AddonsConfig.data
    private val fnt get() = Minecraft.getInstance().font

    private var container = -1
    private var since = 0L
    private var lastSeen = 0L
    private var key: Any? = null
    private var view: View? = null
    private var failed = false
    private var lastClick = 0L
    /** When the parties last changed places: a click just after it was meant for another one. */
    private var movedAt = 0L
    private var scroll = 0
    private var looking: String? = null
    private var lookingSince = 0L
    private var askedRuns = false

    fun init() {
        Events.on<ChatEvent> { e -> FinderText.chatClass(e.text)?.let(::playing) }
        Events.on<RunEndEvent> { e -> e.record.myClass?.takeIf { it in FinderText.CLASSES }?.let(::playing) }
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is ContainerScreen) return@register
            ScreenMouseEvents.allowMouseClick(screen).register { s, click -> !clicked(s, click.x, click.y, click.button()) }
            ScreenMouseEvents.allowMouseRelease(screen).register { s, _ -> !replaces(s) }
            ScreenMouseEvents.allowMouseDrag(screen).register { s, _, _, _ -> !replaces(s) }
            ScreenMouseEvents.allowMouseScroll(screen).register { s, _, _, _, amount ->
                if (!replaces(s)) true else { scroll -= (amount * ROW).toInt(); false }
            }
        }
    }

    // ───────────────────────── Your class ─────────────────────────

    private fun playing(clazz: String) {
        if (clazz == d.finderSeenClass) return
        d.finderSeenClass = clazz
        AddonsConfig.save()
    }

    /** The first time nothing has said your class yet: it is the one of your last run. Reading the files can take a moment. */
    private fun classOfLastRun() {
        askedRuns = true
        Thread({
            val clazz = try {
                RunStore.allRuns().filter { it.myClass in FinderText.CLASSES }.maxByOrNull { it.startedAt }?.myClass
            } catch (_: Exception) { null } ?: return@Thread
            Minecraft.getInstance().execute { if (d.finderSeenClass.isEmpty()) playing(clazz) }
        }, "TripleAddons-finder-class").apply { isDaemon = true }.start()
    }

    // ───────────────────────── What is open ─────────────────────────

    private fun isFiller(stack: ItemStack) =
        stack.isEmpty || RewardChests.plainName(stack).isEmpty() || stack.item.toString().endsWith("glass_pane")

    private fun update(screen: AbstractContainerScreen<*>): View? {
        val menu = screen.menu as? ChestMenu ?: return null
        val title = RewardChests.title(screen)
        if (title == "Catacombs Gate") {
            for (s in menu.slots) if (s.container !is Inventory && !s.item.isEmpty) FinderText.gateClass(RewardChests.lore(s.item))?.let(::playing)
            return null
        }
        if (!FinderText.isList(title)) return null
        val now = System.currentTimeMillis()
        if (menu.containerId != container) {
            val again = view?.filled == true && now - lastSeen < AGAIN_MS
            container = menu.containerId
            since = now
            key = null
            if (again) view?.stale = true else {
                view = View()
                scroll = 0
                looking = null
                if (d.finderSeenClass.isEmpty() && !askedRuns) classOfLastRun()
            }
        }
        lastSeen = now
        val v = view ?: return null
        if (v.filled && !menu.carried.isEmpty && now - lastClick < CURSOR_MS) return v
        val slots = menu.slots.filter { it.container !is Inventory }.map { it.item }
        val settled = now - since >= FILL_MS
        val state = listOf(slots.map { System.identityHashCode(it) }, settled)
        if (state == key) return v
        // Its items are still on their way
        if (v.stale && !settled && slots.count { !it.isEmpty } < 9) return v
        if (slots.any { !it.isEmpty && FinderText.isKuudra(RewardChests.lore(it)) }) { view = null; return null }
        key = state
        v.stale = false
        read(v, slots, now)
        if (settled && !v.filled) report(slots)
        return v
    }

    private fun read(v: View, slots: List<ItemStack>, now: Long) {
        val rows = ArrayList<Row>()
        val others = ArrayList<Button>()
        val bottom = slots.size - 9
        var refresh: Int? = null
        var create: Int? = null
        var remove: Int? = null
        var settings: Int? = null
        v.previous = null; v.next = null; v.empty = false
        slots.forEachIndexed { i, stack ->
            if (isFiller(stack)) return@forEachIndexed
            val name = RewardChests.plainName(stack)
            val party = FinderText.party(name, RewardChests.lore(stack), redLines(stack))
            if (party != null) { if (i < bottom) rows += Row(i, stack.copy(), party); return@forEachIndexed }
            when (stack.item.toString().substringAfter(':')) {
                "bedrock" -> v.empty = true
                "emerald_block" -> refresh = i
                "redstone_block" -> create = i
                "nether_star" -> settings = i
                "bookshelf" -> remove = i
                else -> when {
                    "previous" in name.lowercase() -> v.previous = i
                    "next" in name.lowercase() -> v.next = i
                    name != "Close" && i >= bottom -> others += Button(name, i)
                }
            }
        }
        val sorted = rows.sortedBy { order(it.party) }
        if (sorted.map { it.party.leader } != v.rows.map { it.party.leader }) movedAt = now
        v.rows = sorted
        v.buttons = listOfNotNull(refresh?.let { Button("Refresh", it) }, create?.let { Button("New party", it) },
            remove?.let { Button("Remove yours", it) }, settings?.let { Button("Settings", it) }) + others
    }

    /** Hypixel writes why you can't join in red. */
    private fun redLines(stack: ItemStack): Set<Int> {
        val lines = stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()
        return lines.indices.filterTo(HashSet()) { i ->
            // The first letters say it: a red word in the middle is something else
            val first = lines[i].visit({ style, text -> if (text.isBlank()) Optional.empty() else Optional.of(style.color?.value == RED || text.startsWith("§c")) }, Style.EMPTY)
            first.orElse(false) && !lines[i].string.startsWith(" ")
        }
    }

    private var reported = false

    /** Writes a menu we couldn't read to the log, once, so it can be added. */
    private fun report(items: List<ItemStack>) {
        if (reported) return
        reported = true
        System.err.println("[TripleAddons] Menu not recognized: Party Finder")
        items.forEachIndexed { i, s -> if (!isFiller(s)) System.err.println("[TripleAddons]   $i: ${s.item} ${RewardChests.plainName(s)} | ${RewardChests.lore(s).joinToString(" / ")}") }
    }

    /** Our menu is drawn for this screen. An empty one waits a moment for its items before giving up. */
    @JvmStatic
    fun replaces(screen: Screen): Boolean {
        if (failed || !d.finderList || screen !is ContainerScreen) return false
        return try {
            val v = update(screen) ?: return false
            v.filled || System.currentTimeMillis() - since < FILL_MS
        } catch (t: Throwable) {
            fail(t)
            false
        }
    }

    private fun fail(t: Throwable) {
        if (!failed) System.err.println("[TripleAddons] Party Finder menu: ${t.stackTraceToString()}")
        failed = true
    }

    // ───────────────────────── Parties ─────────────────────────

    private fun self() = Minecraft.getInstance().user.name
    private fun mine(p: FinderParty) = p.leader.equals(self(), ignoreCase = true) || p.members.any { it.name.equals(self(), ignoreCase = true) }
    private fun banned(p: FinderParty) = (p.members.map { it.name } + p.leader).firstOrNull(AddonsConfig::isBlacklisted)
    private fun closed(p: FinderParty) = p.locked != null || p.members.size >= FinderParty.SIZE

    /** Yours, the ones that need you, the rest, carries, and at the end the ones you can't join. */
    private fun order(p: FinderParty) = when {
        mine(p) -> 0
        closed(p) || banned(p) != null -> 4
        p.carry -> 3
        p.wants(d.finderSeenClass) -> 1
        else -> 2
    }

    // ───────────────────────── Clicks ─────────────────────────

    private class Hit(val x: Int, val y: Int, val w: Int, val h: Int, val run: () -> Unit)
    private val hits = ArrayList<Hit>()

    private fun clicked(screen: Screen, x: Double, y: Double, button: Int): Boolean {
        if (!replaces(screen)) return false
        val cx = (x / k).toInt()
        val cy = (y / k).toInt()
        if (button == InputCompat.MOUSE_BUTTON_LEFT) hits.lastOrNull { inside(cx, cy, it.x, it.y, it.w, it.h) }?.run?.invoke()
        return true
    }

    private fun press(slot: Int) {
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return
        val screen = mc.gui.screen() as? ContainerScreen ?: return
        val now = System.currentTimeMillis()
        if (view?.stale != false || now - lastClick < CLICK_MS || !screen.menu.carried.isEmpty && now - lastClick < CURSOR_MS) return
        lastClick = now
        mc.gameMode?.handleContainerInput(screen.menu.containerId, slot, 0, ContainerInput.PICKUP, player)
    }

    // ───────────────────────── Drawing ─────────────────────────

    private var k = 1f
    private var mx = 0
    private var my = 0

    private fun inside(mx: Int, my: Int, x: Int, y: Int, w: Int, h: Int) = mx >= x && mx < x + w && my >= y && my < y + h
    private fun over(x: Int, y: Int, w: Int, h: Int) = inside(mx, my, x, y, w, h)
    private fun text(ctx: GuiGraphicsExtractor, t: String, x: Int, y: Int, color: Int) = ctx.text(fnt, t, x, y, color, d.guiTextShadow)
    private fun cut(t: String, w: Int) = if (fnt.width(t) <= w) t else fnt.plainSubstrByWidth(t, w - fnt.width("...")).trimEnd() + "..."

    @JvmStatic
    fun draw(screen: AbstractContainerScreen<*>, ctx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int): Boolean {
        if (!replaces(screen)) return false
        val v = view ?: return false
        val game = Minecraft.getInstance().window.guiScale.toFloat()
        k = if (d.guiSize <= 0 || game <= 0f) 1f else d.guiSize / game
        val vw = (screen.width / k).toInt()
        val vh = (screen.height / k).toInt()
        mx = (mouseX / k).toInt()
        my = (mouseY / k).toInt()
        val w = min(WIDTH, vw - 12)
        val h = min(HEAD + ROWS * ROW + FOOT, vh - 12)
        hits.clear()
        ctx.pose().pushMatrix()
        try {
            ctx.pose().scale(k, k)
            val hovered = panel(ctx, v, (vw - w) / 2, (vh - h) / 2, w, h)
            hovered?.let {
                val lines = tooltip(it)
                // Next to the list when there is room, so it doesn't cover the other parties
                val beside = (((vw + w) / 2) * k).toInt() - 6
                val room = beside + 18 + lines.maxOf(fnt::width) <= screen.width
                ctx.setTooltipForNextFrame(fnt, lines, Optional.empty(), if (room) beside else mouseX, mouseY)
            }
        } catch (t: Throwable) {
            fail(t)
        } finally {
            ctx.pose().popMatrix()
        }
        return true
    }

    private fun panel(ctx: GuiGraphicsExtractor, v: View, x: Int, y: Int, w: Int, h: Int): Row? {
        ctx.fill(x, y, x + w, y + h, C.BG)
        val floors = v.rows.mapNotNull { it.party.floor }.distinct()
        text(ctx, "Party Finder" + if (floors.size == 1) " ${floors[0]}" else "", x + 8, y + 7, C.WHITE)
        d.finderSeenClass.ifEmpty { null }?.let {
            text(ctx, it, x + w - 8 - fnt.width(it), y + 7, C.OK)
            text(ctx, "You play ", x + w - 8 - fnt.width("You play $it"), y + 7, SOFT)
        }

        val top = y + HEAD
        val bottom = y + h - FOOT
        val full = v.rows.size * ROW
        scroll = scroll.coerceIn(0, max(0, full - (bottom - top)))
        var hovered: Row? = null
        ctx.enableScissor(x, top, x + w, bottom)
        v.rows.forEachIndexed { i, r ->
            val ry = top + i * ROW - scroll
            val from = max(ry, top)
            val to = min(ry + ROW, bottom)
            if (from >= to) return@forEachIndexed
            if (over(x, from, w, to - from)) {
                hovered = r
                ctx.fill(x, ry, x + w, ry + ROW, C.HOVER_ROW)
            }
            row(ctx, r, x + 8, ry, w - 16, floors.size > 1)
            if (!mine(r.party)) hits += Hit(x, from, w, to - from) { if (System.currentTimeMillis() - movedAt >= CLICK_MS) press(r.slot) }
        }
        ctx.disableScissor()
        if (full > bottom - top) {
            val size = max(16, (bottom - top) * (bottom - top) / full)
            val at = top + (bottom - top - size) * scroll / (full - (bottom - top))
            ctx.fill(x + w - 2, at, x + w, at + size, C.SCROLL)
        }
        if (v.rows.isEmpty()) {
            val t = if (v.empty) "No parties" else "Loading..."
            text(ctx, t, x + (w - fnt.width(t)) / 2, (top + bottom) / 2 - 4, SOFT)
        }

        var bx = x + 8
        fun button(label: String, slot: Int, at: Int) {
            val bw = fnt.width(label)
            val hover = over(at - 4, bottom, bw + 8, FOOT)
            text(ctx, label, at, bottom + 9, if (hover) C.WHITE else SOFT)
            hits += Hit(at - 4, bottom, bw + 8, FOOT) { press(slot) }
        }
        for (b in v.buttons) { button(b.label, b.slot, bx); bx += fnt.width(b.label) + 16 }
        var right = x + w - 8
        v.next?.let { right -= fnt.width("Next"); button("Next", it, right); right -= 16 }
        v.previous?.let { right -= fnt.width("Previous"); button("Previous", it, right) }
        return hovered
    }

    /** The head, what they say, and at the end the classes they need or why it isn't for you. */
    private fun row(ctx: GuiGraphicsExtractor, r: Row, x: Int, y: Int, w: Int, floor: Boolean) {
        val p = r.party
        val out = closed(p) || banned(p) != null
        ctx.item(r.stack, x, y + 2)
        var end = x + w
        fun put(t: String, color: Int) { end -= fnt.width(t); text(ctx, t, end, y + 6, color); end -= 6 }
        when {
            mine(p) -> put("Your party", C.OK)
            banned(p) != null -> put("Blacklist", C.DANGER)
            p.locked != null -> put(cut(p.needs ?: "", w / 2), C.DANGER)
            closed(p) -> put("Full", C.DANGER)
            else -> {
                for (c in FinderText.CLASSES.filter { !p.has(it) }.sortedBy { it == d.finderSeenClass }) put(c, if (c == d.finderSeenClass) C.OK else SOFT)
                if (p.carry) put("Carry", GOLD)
            }
        }
        var from = x + 22
        if (floor && p.floor != null) { text(ctx, p.floor, from, y + 6, if (out) DIM else SOFT); from += 20 }
        text(ctx, cut(p.note.ifEmpty { "${p.leader}'s party" }, end - from - 6), from, y + 6, if (out) DIM else if (p.note.isEmpty()) SOFT else C.TEXT)
    }

    /** The one of Hypixel, with the Catacombs level and best S+ of each player next to their name. */
    private fun tooltip(r: Row): List<Component> {
        val p = r.party
        val lines = Screen.getTooltipFromItem(Minecraft.getInstance(), r.stack).toMutableList()
        val now = System.currentTimeMillis()
        if (looking != p.leader) { looking = p.leader; lookingSince = now }
        if (d.finderStats) {
            if (now - lookingSince >= REST_MS) FinderStats.want(p.members.map { it.name })
            for (m in p.members) {
                val s = FinderStats.of(m.name)?.stats ?: continue
                val at = lines.indexOfFirst { FinderText.memberName(ChatFormatting.stripFormatting(it.string) ?: "") == m.name }
                if (at < 0) continue
                val best = s.floors[p.floor]?.sPlus ?: 0L
                val text = "  Cata ${floor(s.cata).toInt()}" + if (best > 0) ", S+ " + DungeonRun.formatTime(best, false) else ""
                lines[at] = lines[at].copy().append(Component.literal(text).withStyle(Style.EMPTY.withColor(ChatFormatting.DARK_AQUA).withItalic(false)))
            }
        }
        banned(p)?.let { lines += Component.literal("$it is in your blacklist").withStyle(ChatFormatting.RED) }
        return lines
    }
}
