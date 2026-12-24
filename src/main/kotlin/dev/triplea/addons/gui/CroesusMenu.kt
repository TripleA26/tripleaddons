package dev.triplea.addons.gui

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.DropIcons
import dev.triplea.addons.data.Prices
import dev.triplea.addons.data.ProfitTotals
import dev.triplea.addons.data.SkyblockItems
import dev.triplea.addons.dungeon.ChestText
import dev.triplea.addons.dungeon.Croesus
import dev.triplea.addons.dungeon.RewardChests
import dev.triplea.addons.event.ChestOpenedEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.feature.ChestDrops
import dev.triplea.addons.gui.AddonsScreen.C
import dev.triplea.addons.util.InputCompat
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack
import kotlin.math.max
import kotlin.math.min

/**
 * Our own look for three menus: the Croesus list, the chests of one run and a reward chest. The real menu is still
 * open underneath and every click of yours on a button is one normal click on its slot. Whatever we don't recognize is
 * kept as a button at the bottom, and "Original" goes back to the vanilla menu.
 */
object CroesusMenu {

    private enum class Kind { RUNS, RUN, CHEST }

    /** What is on screen, worked out again only when the items or the prices change. */
    private class View(val kind: Kind, val title: String) {
        var runs: List<Croesus.Run> = emptyList()
        var offers: List<Croesus.Offer> = emptyList()
        var chest: RewardChests.Chest? = null
        var others: List<Pair<Int, ItemStack>> = emptyList()
        /** Croesus says there is nothing left. */
        var empty = false
        /** The menu has its buttons, but nothing where the runs go. */
        var bare = false
        /** This chest is already yours. */
        var opened = false
        /** Still showing what the same menu had before it was opened again, until its items come. */
        var stale = false

        /** The same menu, opened again by the server. */
        fun again() = View(kind, title).also {
            it.runs = runs; it.offers = offers; it.chest = chest; it.others = others
            it.empty = empty; it.bare = bare; it.opened = opened; it.stale = true
        }
        val filled: Boolean get() = when (kind) {
            Kind.RUNS -> runs.isNotEmpty() || empty
            Kind.RUN -> offers.isNotEmpty()
            Kind.CHEST -> chest != null
        }
    }

    private const val FILL_MS = 1_200L
    private const val CURSOR_MS = 3_000L
    private const val AGAIN_MS = 1_000L

    private val d get() = AddonsConfig.data
    private val fnt get() = Minecraft.getInstance().font
    private val sh get() = d.guiTextShadow

    private var container = -1
    private var since = 0L
    private var lastSeen = 0L
    private var key: Any? = null
    private var view: View? = null
    private var original = false
    private var lastClick = 0L
    private var scroll = 0

    fun init() {
        Croesus.init()
        Events.on<ChestOpenedEvent> { e ->
            Croesus.opened(e.chest.type)
            view?.let { if (it.chest?.type == e.chest.type) it.opened = true }
        }
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is ContainerScreen) return@register
            ScreenMouseEvents.allowMouseClick(screen).register { s, click -> !clicked(s, click.x, click.y, click.button()) }
            ScreenMouseEvents.allowMouseRelease(screen).register { s, _ -> !replaces(s) }
            ScreenMouseEvents.allowMouseDrag(screen).register { s, _, _, _ -> !replaces(s) }
            ScreenMouseEvents.allowMouseScroll(screen).register { s, _, _, _, amount ->
                if (!replaces(s)) true else { scroll -= (amount * 21).toInt(); false }
            }
        }
    }

    // ───────────────────────── What is open ─────────────────────────

    private fun kindOf(title: String): Kind? = when {
        ChestText.isCroesus(title) -> Kind.RUNS
        ChestText.isRunMenu(title) -> Kind.RUN
        ChestText.chestTitle(title) != null -> Kind.CHEST
        else -> null
    }

    private fun wanted(kind: Kind) = if (kind == Kind.CHEST) d.chestMenu else d.croesusMenu

    private fun update(screen: AbstractContainerScreen<*>): View? {
        val menu = screen.menu as? ChestMenu ?: return null
        val title = RewardChests.title(screen)
        val kind = kindOf(title) ?: return null
        val now = System.currentTimeMillis()
        if (menu.containerId != container || view?.title != title) {
            container = menu.containerId
            since = now
            key = null
            val before = view
            view = if (before != null && before.title == title && before.filled && now - lastSeen < AGAIN_MS) before.again() else View(kind, title).also { scroll = 0 }
        }
        lastSeen = now
        Prices.ensureStarted()
        SkyblockItems.ensureStarted()
        val v = view ?: return null
        // The item you clicked is on the cursor until the server answers
        if (v.filled && !menu.carried.isEmpty && now - lastClick < CURSOR_MS) return v
        val slots = menu.slots.filter { it.container !is Inventory }
        val state = listOf(
            slots.map { System.identityHashCode(it.item) }, Prices.lastUpdate, SkyblockItems.revision,
            d.profitEssence, d.profitKeys, d.bazaarSellOffer, v.opened, now - since >= FILL_MS,
        )
        if (state == key) return v
        key = state
        val settled = now - since >= FILL_MS
        if (v.stale) {
            // Nothing in it yet
            if (!settled && slots.all { it.item.isEmpty }) return v
            v.stale = false
            v.chest = null
            v.opened = false
        }
        val used = HashSet<Int>()
        when (kind) {
            Kind.RUNS -> v.runs = Croesus.runs(menu).onEach { used.add(it.slot) }
            Kind.RUN -> v.offers = Croesus.readRun(menu).onEach { used.add(it.slot) }
            Kind.CHEST -> {
                readChest(v, menu, slots.getOrNull(RewardChests.OPEN_SLOT)?.item ?: ItemStack.EMPTY, settled)
                v.offers = Croesus.offers
                for (i in 0 until RewardChests.BUTTONS) used.add(i)
            }
        }
        if (kind == Kind.RUNS) {
            val inside = slots.dropLast(9).filterNot { isFiller(it.item) }
            v.empty = v.runs.isEmpty() && inside.any { ChestText.isNoRuns(RewardChests.plainName(it.item)) }
            v.bare = v.runs.isEmpty() && inside.isEmpty() && slots.any { !it.item.isEmpty }
            if (v.empty) slots.forEachIndexed { i, s -> if (ChestText.isNoRuns(RewardChests.plainName(s.item))) used.add(i) }
        }
        // No button for Close: Escape already does it
        v.others = slots.mapIndexedNotNull { i, s -> if (i in used || isFiller(s.item) || RewardChests.plainName(s.item) == "Close") null else i to s.item.copy() }
        if (settled && !v.filled && !v.bare && wanted(kind)) report(title, slots.map { it.item })
        return v
    }

    /** An opened chest has no price on its button, and it can be empty: then it shows what you saw in it before. */
    private fun readChest(v: View, menu: ChestMenu, button: ItemStack, settled: Boolean) {
        val type = ChestText.chestTitle(v.title)!!
        val said = ChestText.isOpened(RewardChests.lore(button))
        val chest = if (said) null else RewardChests.chestIn(menu, type)
        if (chest != null) {
            if (v.opened) { if (v.chest == null) v.chest = chest } else { v.chest = chest; Croesus.look(chest) }
            return
        }
        val known = Croesus.known(type)
        val left = RewardChests.openedIn(menu, type)
        // No price can also mean that it's still loading, so without his word it waits a moment
        if (!said && !v.opened && known?.opened != true && !(settled && left != null)) return
        v.opened = true
        v.chest = known?.chest ?: left ?: v.chest ?: RewardChests.Chest(type, RewardChests.floor, 0L, false, emptyList())
        if (said) Croesus.opened(type)
    }

    private val reported = HashSet<String>()

    /** Writes a menu we couldn't read to the log, once, so it can be added. */
    private fun report(title: String, items: List<ItemStack>) {
        if (!reported.add(title)) return
        System.err.println("[TripleAddons] Menu not recognized: $title")
        items.forEachIndexed { i, s ->
            if (!isFiller(s)) System.err.println("[TripleAddons]   $i: ${RewardChests.plainName(s)} | ${RewardChests.lore(s).joinToString(" / ")}")
        }
    }

    private fun isFiller(stack: ItemStack): Boolean =
        stack.isEmpty || RewardChests.plainName(stack).isEmpty() || stack.item.toString().endsWith("glass_pane")

    /** Our menu is drawn for this screen. Empty ones wait a moment for their items before giving up. */
    @JvmStatic
    fun replaces(screen: Screen): Boolean {
        if (original || screen !is ContainerScreen) return false
        return try {
            val v = update(screen) ?: return false
            wanted(v.kind) && (v.filled || v.bare || System.currentTimeMillis() - since < FILL_MS)
        } catch (t: Throwable) {
            fail(t)
            false
        }
    }

    private var failed = false

    private fun fail(t: Throwable) {
        if (!failed) System.err.println("[TripleAddons] Croesus menu: $t")
        failed = true
    }

    // ───────────────────────── Clicks ─────────────────────────

    private class Hit(val x: Int, val y: Int, val w: Int, val h: Int, val run: () -> Unit)
    private val hits = ArrayList<Hit>()

    private fun clicked(screen: Screen, x: Double, y: Double, button: Int): Boolean {
        if (!replaces(screen)) {
            // The way back to our menu, next to the vanilla one
            val s = screen as? ContainerScreen ?: return false
            if (!original || button != InputCompat.MOUSE_BUTTON_LEFT || view?.let { wanted(it.kind) } != true || !onReturn(s, x.toInt(), y.toInt())) return false
            original = false
            return true
        }
        if (button == InputCompat.MOUSE_BUTTON_LEFT) {
            val mx = (x / k).toInt()
            val my = (y / k).toInt()
            hits.lastOrNull { inside(mx, my, it.x, it.y, it.w, it.h) }?.run?.invoke()
        }
        return true
    }

    /** One click of yours = one left click on that slot of the real menu. */
    private fun clickSlot(slot: Int) {
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return
        val screen = mc.gui.screen() as? ContainerScreen ?: return
        val now = System.currentTimeMillis()
        if (slot < 0 || view?.stale == true || !screen.menu.carried.isEmpty && now - lastClick < CURSOR_MS) return
        lastClick = now
        mc.gameMode?.handleContainerInput(screen.menu.containerId, slot, 0, ContainerInput.PICKUP, player)
    }

    // ───────────────────────── Drawing ─────────────────────────

    private var vw = 0
    private var vh = 0
    private var k = 1f
    private var px = 0
    private var py = 0
    private var pw = 0
    private var ph = 0
    private var mx = 0
    private var my = 0
    private const val HEAD = 22
    private const val FOOT = 24
    /** Height of the bottom bar, 0 when it has no buttons. */
    private var foot = FOOT
    private val tight get() = ph - foot < 186

    private fun inside(mx: Int, my: Int, x: Int, y: Int, w: Int, h: Int) = mx >= x && mx < x + w && my >= y && my < y + h
    private fun over(x: Int, y: Int, w: Int, h: Int) = inside(mx, my, x, y, w, h)

    @JvmStatic
    fun draw(screen: AbstractContainerScreen<*>, ctx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int): Boolean {
        if (!replaces(screen)) return false
        val v = view ?: return false
        val game = Minecraft.getInstance().window.guiScale.toFloat()
        k = if (d.guiSize <= 0 || game <= 0f) 1f else d.guiSize / game
        vw = (screen.width / k).toInt()
        vh = (screen.height / k).toInt()
        mx = (mouseX / k).toInt()
        my = (mouseY / k).toInt()
        pw = min(if (v.kind == Kind.RUNS) 400 else 430, vw - 16)
        val buttons = v.others.any { v.kind != Kind.CHEST || !isReroll(it.second) }
        foot = if (buttons || v.kind != Kind.CHEST && !v.filled && !nothing(v)) FOOT else 0
        ph = min(when (v.kind) {
            Kind.RUNS -> if (nothing(v)) HEAD + 60 + foot else HEAD + 12 + ((v.runs.maxOfOrNull { it.slot / 9 } ?: 4) - (v.runs.minOfOrNull { it.slot / 9 } ?: 1) + 1).coerceAtLeast(2) * 38 + 4 + foot
            else -> 212 + foot
        }, vh - 12)
        px = (vw - pw) / 2
        py = (vh - ph) / 2
        hits.clear()
        ctx.pose().pushMatrix()
        try {
            ctx.pose().scale(k, k)
            frame(ctx, v)
            when (v.kind) {
                Kind.RUNS -> drawRuns(ctx, v, mouseX, mouseY)
                Kind.RUN -> drawRun(ctx, v)
                Kind.CHEST -> drawChest(ctx, v)
            }
            drawOthers(ctx, v, mouseX, mouseY)
        } catch (t: Throwable) {
            fail(t)
        } finally {
            ctx.pose().popMatrix()
        }
        return true
    }

    private fun text(ctx: GuiGraphicsExtractor, t: String, x: Int, y: Int, color: Int) = ctx.text(fnt, t, x, y, color, sh)
    private fun right(ctx: GuiGraphicsExtractor, t: String, x: Int, y: Int, color: Int) = ProfitArt.right(ctx, t, x, y, color)

    private fun big(ctx: GuiGraphicsExtractor, t: String, x: Int, y: Int, color: Int, zoom: Float = 2f) {
        ctx.pose().pushMatrix()
        ctx.pose().translate(x.toFloat(), y.toFloat())
        ctx.pose().scale(zoom, zoom)
        ctx.text(fnt, t, 0, 0, color, sh)
        ctx.pose().popMatrix()
    }

    private fun border(ctx: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, c: Int) {
        ctx.fill(x, y, x + w, y + 1, c)
        ctx.fill(x, y + h - 1, x + w, y + h, c)
        ctx.fill(x, y + 1, x + 1, y + h - 1, c)
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, c)
    }

    private fun frame(ctx: GuiGraphicsExtractor, v: View) {
        ctx.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, C.LINE)
        ctx.fill(px, py, px + pw, py + ph, C.BG)
        ctx.fill(px, py + HEAD, px + pw, py + HEAD + 1, C.LINE)
        if (foot > 0) ctx.fill(px, py + ph - foot, px + pw, py + ph - foot + 1, C.LINE)
        val (main, extra) = when (v.kind) {
            Kind.RUNS -> "CROESUS" to v.title.substringBefore(" Croesus", "").trim('(', ')')
            Kind.RUN -> "CROESUS" to (RewardChests.floor ?: "")
            Kind.CHEST -> "${ChestText.chestTitle(v.title)} CHEST".uppercase() to (RewardChests.floor ?: "")
        }
        val color = if (v.kind == Kind.CHEST) ProfitArt.chestColor(ChestText.chestTitle(v.title)!!) else C.TEXT
        ProfitArt.spaced(ctx, main, px + 10, py + 7, color)
        if (extra.isNotEmpty()) ProfitArt.spaced(ctx, extra, px + 16 + ProfitArt.spacedWidth(main), py + 7, C.ACCENT)
        val label = "Original menu"
        val w = fnt.width(label) + 12
        button(ctx, label, px + pw - 6 - w, py + 4, w, 14, C.MUTED) { original = true }
        if (v.kind == Kind.RUNS) {
            val left = v.runs.count { it.state == ChestText.RunState.NEW }
            if (left > 0) right(ctx, "$left to open", px + pw - 14 - w, py + 7, C.MUTED)
        }
    }

    private fun button(ctx: GuiGraphicsExtractor, label: String, x: Int, y: Int, w: Int, h: Int, color: Int, fill: Int = C.BOX, run: () -> Unit) {
        val hover = over(x, y, w, h)
        ctx.fill(x, y, x + w, y + h, C.LINE)
        ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1, if (hover && fill == C.BOX) C.FOLDER_OPEN else fill)
        if (hover && fill != C.BOX) ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0x28FFFFFF)
        text(ctx, label, x + (w - fnt.width(label) + 1) / 2, y + (h - 7) / 2, if (hover && color == C.MUTED) C.TEXT else color)
        hits.add(Hit(x, y, w, h, run))
    }

    /** The rest of the buttons of the menu: go back, pages... */
    private fun drawOthers(ctx: GuiGraphicsExtractor, v: View, mouseX: Int, mouseY: Int) {
        var x = px + 8
        val y = py + ph - foot + 4
        for ((slot, stack) in v.others) {
            if (v.kind == Kind.CHEST && isReroll(stack)) continue // it has its own button
            val name = ProfitArt.fit(RewardChests.plainName(stack), 90)
            val w = 16 + fnt.width(name) + 9
            if (x + w > px + pw - 8) break
            val hover = over(x, y, w, 17)
            if (hover) {
                ctx.fill(x, y, x + w, y + 17, C.HOVER_ROW)
                ctx.setTooltipForNextFrame(fnt, stack, mouseX, mouseY)
            }
            ProfitArt.small(ctx, stack, x + 2, y + 2, 13)
            text(ctx, name, x + 18, y + 5, if (hover) C.TEXT else C.MUTED)
            hits.add(Hit(x, y, w, 17) { clickSlot(slot) })
            x += w + 4
        }
    }

    /** Nothing left in Croesus. Without his message it waits a moment, in case the runs are still coming. */
    private fun nothing(v: View) = v.empty || v.bare && System.currentTimeMillis() - since >= FILL_MS

    private fun waiting(ctx: GuiGraphicsExtractor) = text(ctx, "Loading...", px + 12, py + HEAD + 12, C.MUTED)

    // ── The list of runs

    private fun drawRuns(ctx: GuiGraphicsExtractor, v: View, mouseX: Int, mouseY: Int) {
        if (nothing(v)) {
            val t = "No chests to open"
            return text(ctx, t, px + (pw - fnt.width(t)) / 2, py + HEAD + (ph - HEAD - foot - 7) / 2, C.MUTED)
        }
        if (v.runs.isEmpty()) return waiting(ctx)
        val firstRow = v.runs.minOf { it.slot / 9 }
        val rows = v.runs.maxOf { it.slot / 9 } - firstRow + 1
        val gap = 4
        val w = (pw - 20 - gap * 6) / 7
        val top = py + HEAD + 8
        val h = min(34, (ph - HEAD - foot - 12) / max(rows, 2) - gap)
        for (run in v.runs) {
            // Same places as in the original menu, where runs are in columns 1 to 7
            val x = px + 10 + (run.slot % 9 - 1).coerceIn(0, 6) * (w + gap)
            val y = top + (run.slot / 9 - firstRow) * (h + gap)
            val done = run.state == ChestText.RunState.DONE
            val hover = over(x, y, w, h)
            val fill = when (run.state) {
                ChestText.RunState.NEW -> C.FOLDER_OPEN
                ChestText.RunState.OPENED -> C.FOLDER
                ChestText.RunState.DONE -> C.BOX
            }
            ctx.fill(x, y, x + w, y + h, fill)
            if (hover) border(ctx, x, y, w, h, C.ACCENT)
            val head = min(16, h - 14)
            ProfitArt.small(ctx, run.stack, x + 4, y + 3, head)
            val floor = run.floor ?: "?"
            text(ctx, floor, x + w - 5 - fnt.width(floor), y + 3 + (head - 8) / 2, if (done) C.FAINT else if (floor.startsWith("M")) C.DANGER else C.TEXT)
            val opened = run.opened
            val (label, color) = when {
                done -> "Done" to C.FAINT
                opened != null -> opened to ProfitArt.chestColor(opened)
                else -> "New" to C.WHITE
            }
            text(ctx, ProfitArt.fit(label, w - 8), x + 5, y + h - 11, color)
            if (run.rerolled) ProfitArt.small(ctx, DropIcons.get(ProfitTotals.KISMET), x + 6 + head, y + 3 + (head - 9) / 2, 9)
            if (done && !hover) ctx.fill(x, y, x + w, y + h, 0x50000000)
            if (hover) ctx.setTooltipForNextFrame(fnt, run.stack, mouseX, mouseY)
            hits.add(Hit(x, y, w, h) { clickSlot(run.slot) })
        }
    }

    // ── The chests of one run

    private fun priceText(drop: RewardChests.Drop) = if (drop.unitPrice == null) "?" else ChestDrops.fmt(drop.value)
    private fun priceColor(drop: RewardChests.Drop) = if (drop.value > 0) ProfitArt.GOLD else C.MUTED
    private fun best(chest: RewardChests.Chest) = chest.drops.filter(Croesus::counts).sortedByDescending { it.value }
    private fun icon(drop: RewardChests.Drop) = if (drop.stack.isEmpty) DropIcons.get(drop.id) else drop.stack

    private fun drawRun(ctx: GuiGraphicsExtractor, v: View) {
        if (v.offers.isEmpty()) return waiting(ctx)
        val sideW = if (tight) 136 else 168
        val top = py + HEAD + 6
        val bottom = py + ph - foot - 4
        val listW = pw - sideW - 14
        val h = min(29, (bottom - top + 3) / max(6, v.offers.size))
        var shown = v.offers.first()
        v.offers.forEachIndexed { i, offer ->
            val x = px + 8
            val y = top + i * h
            val rowH = h - 3
            val hover = over(x, y, listW, rowH)
            if (hover) shown = offer
            val winner = i == 0 && !offer.opened && offer.profit > 0
            ctx.fill(x, y, x + listW, y + rowH, if (winner) C.FOLDER_OPEN else C.BOX)
            if (hover) border(ctx, x, y, listW, rowH, C.ACCENT)
            val iconSize = min(16, rowH - 4)
            ProfitArt.small(ctx, offer.stack, x + 5, y + (rowH - iconSize) / 2, iconSize)
            val nx = x + iconSize + 11
            val two = rowH >= 22
            text(ctx, offer.type, nx, y + if (two) 4 else (rowH - 7) / 2, if (offer.opened) C.MUTED else ProfitArt.chestColor(offer.type))
            val cost = costText(offer)
            if (two) text(ctx, cost, nx, y + 15, C.MUTED)
            val profit = if (offer.chest.drops.isEmpty()) "" else ChestDrops.fmt(offer.profit)
            right(ctx, profit, x + listW - 6, y + (rowH - 7) / 2, if (offer.opened) C.MUTED else ProfitArt.sign(offer.profit))
            // The best drops that fit in between
            val from = nx + max(48, if (two) fnt.width(cost) else 0) + 6
            val size = min(18, rowH - 4)
            var ix = x + listW - 12 - max(34, fnt.width(profit)) - size
            val fits = ((ix - from) / (size + 2) + 1).coerceIn(0, 6)
            for (drop in best(offer.chest).take(fits).reversed()) {
                ProfitArt.tile(ctx, icon(drop), drop.color, ix, y + (rowH - size) / 2, size)
                ix -= size + 2
            }
            hits.add(Hit(x, y, listW, rowH) { clickSlot(offer.slot) })
        }
        detail(ctx, shown, px + pw - sideW, sideW)
    }

    private fun costText(offer: Croesus.Offer): String = when {
        offer.opened -> "Opened"
        offer.chest.coins == 0L && !offer.chest.key -> "Free"
        offer.chest.coins == 0L -> "Key"
        else -> ChestDrops.fmt(offer.chest.coins) + if (offer.chest.key) " + key" else ""
    }

    /** Everything one chest has, on the right. */
    private fun detail(ctx: GuiGraphicsExtractor, offer: Croesus.Offer, x: Int, w: Int) {
        val top = py + HEAD + 1
        val bottom = py + ph - foot
        ctx.fill(x, top, x + w, bottom, C.SIDE)
        ctx.fill(x, top, x + 1, bottom, C.LINE)
        val l = x + 9
        val r = x + w - 9
        val chest = offer.chest
        var y = top + 7
        text(ctx, "${offer.type} Chest", l, y, ProfitArt.chestColor(offer.type))
        y += 14
        val costs = (if (chest.coins > 0) 1 else 0) + if (chest.key) 1 else 0
        val drops = best(chest)
        val room = ((bottom - 20 - costs * 12 - y) / 13).coerceAtLeast(1)
        val visible = if (drops.size > room) room - 1 else drops.size
        for (drop in drops.take(visible)) {
            ProfitArt.small(ctx, icon(drop), l, y - 1, 10)
            val price = priceText(drop)
            right(ctx, price, r, y, priceColor(drop))
            text(ctx, ProfitArt.fit(drop.name + if (drop.count > 1) " x${drop.count}" else "", r - fnt.width(price) - 6 - l - 13), l + 13, y, ProfitArt.readable(drop.color))
            y += 13
        }
        if (visible < drops.size) {
            text(ctx, "${drops.size - visible} more", l + 13, y, C.MUTED)
            right(ctx, ChestDrops.fmt(drops.drop(visible).sumOf { it.value }), r, y, ProfitArt.GOLD)
        }
        if (chest.drops.isEmpty()) return text(ctx, "Already opened", l, y, C.MUTED)
        y = bottom - 18 - costs * 12
        costs(ctx, chest, l, r, y)
        y = bottom - 13
        ctx.fill(l, y - 4, r, y - 3, C.LINE)
        text(ctx, "Profit", l, y, C.TEXT)
        right(ctx, ChestDrops.fmt(offer.profit), r, y, ProfitArt.sign(offer.profit))
    }

    private fun costs(ctx: GuiGraphicsExtractor, chest: RewardChests.Chest, l: Int, r: Int, from: Int): Int {
        var y = from
        if (chest.coins > 0) {
            text(ctx, "Chest", l, y, C.MUTED)
            right(ctx, ChestDrops.fmt(-chest.coins), r, y, C.DANGER)
            y += 12
        }
        if (chest.key) {
            val key = Croesus.keyCost(chest)
            text(ctx, "Chest key", l, y, C.MUTED)
            right(ctx, if (key > 0) ChestDrops.fmt(-key) else "0", r, y, if (key > 0) C.DANGER else C.MUTED)
            y += 12
        }
        return y
    }

    // ── One reward chest

    private fun isReroll(stack: ItemStack) = RewardChests.plainName(stack).startsWith("Reroll")

    private fun drawChest(ctx: GuiGraphicsExtractor, v: View) {
        val chest = v.chest ?: return waiting(ctx)
        val sideW = if (tight) 128 else 160
        val listW = pw - sideW - 14
        val top = py + HEAD + 6
        val bottom = py + ph - foot - 3
        val drops = best(chest) + chest.drops.filterNot(Croesus::counts)
        val row = 22
        scroll = scroll.coerceIn(0, max(0, drops.size * row - (bottom - top)))
        ctx.enableScissor(px, top, px + listW + 10, bottom)
        drops.forEachIndexed { i, drop ->
            val x = px + 8
            val y = top + i * row - scroll
            if (y + row <= top || y >= bottom) return@forEachIndexed
            if (over(x, y, listW, row)) ctx.fill(x, y, x + listW, y + row, C.HOVER_ROW)
            ProfitArt.tile(ctx, icon(drop), drop.color, x + 1, y + 1)
            val price = priceText(drop)
            right(ctx, price, x + listW - 5, y + 7, priceColor(drop))
            val count = if (drop.count > 1) " x${drop.count}" else ""
            val name = ProfitArt.fit(drop.name, listW - 38 - fnt.width(price) - fnt.width(count))
            text(ctx, name, x + 27, y + 7, ProfitArt.readable(drop.color))
            text(ctx, count, x + 27 + fnt.width(name), y + 7, C.MUTED)
        }
        ctx.disableScissor()
        if (drops.isEmpty()) text(ctx, "Already opened", px + 12, top + 6, C.MUTED)

        val sx = px + pw - sideW
        val stop = py + HEAD + 1
        val send = py + ph - foot
        ctx.fill(sx, stop, sx + sideW, send, C.SIDE)
        ctx.fill(sx, stop, sx + 1, send, C.LINE)
        val l = sx + 9
        val r = sx + sideW - 9
        val profit = Croesus.profit(chest)
        if (drops.isNotEmpty()) big(ctx, ChestDrops.fmt(profit), l, stop + 8, ProfitArt.sign(profit))
        var y = if (drops.isEmpty()) stop + 3 else costs(ctx, chest, l, r, stop + 31)

        // Buttons, from the bottom up
        var by = send - 22
        val menu = (Minecraft.getInstance().gui.screen() as? ContainerScreen)?.menu
        if (v.opened) text(ctx, "Opened", l, by + 5, C.MUTED)
        else button(ctx, if (chest.coins > 0) "Open for ${ChestDrops.fmt(chest.coins)}" else "Open", l, by, r - l, 17, C.ON_TEXT, C.ACCENT) { clickSlot(RewardChests.OPEN_SLOT) }
        val reroll = v.others.firstOrNull { isReroll(it.second) }
        if (reroll != null && menu != null && !v.opened) {
            by -= 20
            val used = RewardChests.lore(reroll.second).any { "already rerolled" in it }
            if (used) text(ctx, "Already rerolled", l, by + 5, C.MUTED)
            else {
                val price = Prices.cost(ProfitTotals.KISMET)
                button(ctx, "Reroll" + if (price != null) " for ${ChestDrops.fmt(price)}" else "", l, by, r - l, 17, C.TEXT) { clickSlot(reroll.first) }
            }
        }

        // The other chests of this run you know about
        val others = v.offers
        if (others.size < 2) return
        if (drops.isNotEmpty()) ctx.fill(l, y + 1, r, y + 2, C.LINE)
        y += 7
        val room = (by - 3 - y) / 11
        for (o in others.take(max(0, room))) {
            if (o.type == chest.type) ctx.fill(l - 3, y - 2, r + 3, y + 9, C.SELECTED)
            text(ctx, o.type, l, y, if (o.opened) C.MUTED else ProfitArt.chestColor(o.type))
            right(ctx, if (o.opened) "Opened" else ChestDrops.fmt(o.profit), r, y, if (o.opened) C.MUTED else ProfitArt.sign(o.profit))
            y += 11
        }
    }

    // ───────────────────────── Next to the vanilla menus ─────────────────────────

    private const val VANILLA_W = 176

    private fun vanillaTop(screen: AbstractContainerScreen<*>) = (screen.height - (114 + (screen.menu as ChestMenu).rowCount * 18)) / 2

    private fun onReturn(s: AbstractContainerScreen<*>, x: Int, y: Int): Boolean {
        val w = fnt.width("TripleAddons menu") + 12
        return inside(x, y, (s.width - w) / 2, vanillaTop(s) - 17, w, 14)
    }

    @JvmStatic
    fun drawPanel(screen: AbstractContainerScreen<*>, ctx: GuiGraphicsExtractor) {
        try {
            if (screen !is ContainerScreen) return
            val v = update(screen) ?: return
            k = 1f
            if (original && wanted(v.kind)) {
                val label = "TripleAddons menu"
                val w = fnt.width(label) + 12
                val x = (screen.width - w) / 2
                val y = vanillaTop(screen) - 17
                ctx.fill(x, y, x + w, y + 14, C.LINE)
                ctx.fill(x + 1, y + 1, x + w - 1, y + 13, C.BOX)
                text(ctx, label, x + 6, y + 3, C.TEXT)
            }
            if (!d.chestPanel || !v.filled || v.kind == Kind.RUNS) return
            val room = (screen.width - VANILLA_W) / 2 - 12
            val w = 128
            val zoom = min(1f, room / w.toFloat())
            if (zoom < 0.4f) return
            ctx.pose().pushMatrix()
            ctx.pose().translate((screen.width + VANILLA_W) / 2f + 6f, vanillaTop(screen).toFloat())
            ctx.pose().scale(zoom, zoom)
            panel(ctx, v, w)
            ctx.pose().popMatrix()
        } catch (t: Throwable) {
            fail(t)
        }
    }

    private fun panel(ctx: GuiGraphicsExtractor, v: View, w: Int) {
        val chest = v.chest?.takeIf { it.drops.isNotEmpty() }
        val drops = chest?.let { best(it).take(8) } ?: emptyList()
        val offers = if (chest == null || v.offers.size > 1) v.offers else emptyList()
        val costs = chest?.let { (if (it.coins > 0) 1 else 0) + if (it.key) 1 else 0 } ?: 0
        var h = 8
        if (chest != null) h += 24 + drops.size * 12 + costs * 12
        if (offers.isNotEmpty()) h += offers.size * 12 + if (chest != null) 7 else 0
        ctx.fill(-1, -1, w + 1, h + 1, C.LINE)
        ctx.fill(0, 0, w, h, C.BG)
        val l = 7
        val r = w - 7
        var y = 6
        if (chest != null) {
            val profit = Croesus.profit(chest)
            big(ctx, ChestDrops.fmt(profit), l, y, ProfitArt.sign(profit))
            y += 24
            for (drop in drops) {
                val price = priceText(drop)
                right(ctx, price, r, y, priceColor(drop))
                text(ctx, ProfitArt.fit(drop.name, r - l - fnt.width(price) - 5), l, y, ProfitArt.readable(drop.color))
                y += 12
            }
            y = costs(ctx, chest, l, r, y)
            if (offers.isNotEmpty()) {
                ctx.fill(l, y, r, y + 1, C.LINE)
                y += 6
            }
        }
        for (o in offers) {
            text(ctx, o.type, l, y, if (o.opened) C.MUTED else ProfitArt.chestColor(o.type))
            right(ctx, if (o.opened) "Opened" else ChestDrops.fmt(o.profit), r, y, if (o.opened) C.MUTED else ProfitArt.sign(o.profit))
            y += 12
        }
    }
}
