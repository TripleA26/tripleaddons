package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.ActiveClock
import dev.triplea.addons.data.DropIcons
import dev.triplea.addons.data.Prices
import dev.triplea.addons.data.ProfitEntry
import dev.triplea.addons.data.ProfitFilter
import dev.triplea.addons.data.ProfitPeriod
import dev.triplea.addons.data.ProfitStore
import dev.triplea.addons.data.ProfitTotals
import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.dungeon.RewardChests
import dev.triplea.addons.event.ChestMissedEvent
import dev.triplea.addons.event.ChestOpenedEvent
import dev.triplea.addons.event.ChestRerollEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.RunEndEvent
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.gui.ProfitArt
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.DungeonState
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Catacombs profit: every chest you open with its drops and cost, the Kismet Feathers and chest keys you use, your
 * runs and the time you spend, saved in `config/tripleaddons/profit.jsonl`. This HUD shows the short version, the
 * details are in [dev.triplea.addons.gui.ProfitScreen] (/ta profit).
 */
object ProfitTracker : HudElement("profit", "Catacombs profit", 0.01f, 0.12f) {

    private const val SAVE_TIME_EVERY_MS = 5 * 60_000L

    // HUD sizes
    private const val PER_ROW = 5
    private const val CELL = 28
    private const val ROW_H = 32
    private const val INNER = PER_ROW * CELL - 3
    private const val PAD_IN = 6
    private const val GRAPH_H = 24
    private const val DELTA_MS = 7_000L
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val SOFT = 0xFFB4B7C2.toInt()

    val store by lazy { ProfitStore(FabricLoader.getInstance().configDir.resolve("tripleaddons").resolve("profit.jsonl")) }
    private val clock = ActiveClock()
    private val d get() = AddonsConfig.data

    fun init() {
        HudManager.register(this)
        Events.on<ChestOpenedEvent> { if (d.profitTracker) onChest(it.chest) }
        Events.on<ChestRerollEvent> { e -> if (d.profitTracker) save("reroll") { floor = e.floor; price = Prices.cost(ProfitTotals.KISMET) } }
        Events.on<ChestMissedEvent> { if (d.profitTracker) Chat.info("Couldn't read your ${it.type} Chest, so it isn't in the profit tracker.") }
        Events.on<RunEndEvent> { e ->
            if (d.profitTracker) save("run") { floor = e.record.floor; ms = e.record.durationMs; done = e.record.completed }
        }
        Events.on<TickEvent> { if (d.profitTracker) onTick(it.mc) }
        Events.on<WorldChangeEvent> { saveTime() }
        ClientLifecycleEvents.CLIENT_STOPPING.register {
            saveTime()
            store.flush()
        }
    }

    private inline fun save(kind: String, fill: ProfitEntry.() -> Unit) = store.add(ProfitEntry().also { it.kind = kind; it.fill() })

    private fun onChest(c: RewardChests.Chest) = save("chest") {
        floor = c.floor
        chest = c.type
        coins = c.coins
        key = c.key
        if (c.key) price = Prices.cost(ProfitTotals.KEY)
        DropIcons.remember(c.drops.map { it.id to it.stack })
        items = c.drops.map { ProfitEntry.Item(it.id, it.name, it.count, it.unitPrice, it.color) }.toMutableList()
    }

    // ───────────────────────── Time ─────────────────────────
    private var look = DoubleArray(7)

    private fun onTick(mc: Minecraft) {
        val p = mc.player ?: return
        val now = doubleArrayOf(p.x, p.y, p.z, p.yRot.toDouble(), p.xRot.toDouble(), mc.mouseHandler.xpos(), mc.mouseHandler.ypos())
        val moved = !now.contentEquals(look)
        look = now
        val here = DungeonState.inDungeon || DungeonState.inDungeonHub
        clock.tick(System.currentTimeMillis(), here, DungeonRun.running, moved)
        if (!clock.active) return
        Prices.ensureStarted() // so they are ready when the first chest is opened
        store.closeOldSession(clock.pending)
        if (clock.pending >= SAVE_TIME_EVERY_MS) saveTime()
    }

    private fun saveTime() {
        if (clock.pending >= 1000L) save("time") { ms = clock.take() }
    }

    // ───────────────────────── Numbers ─────────────────────────
    /** Time that isn't in the log yet. */
    fun pendingMs(filter: ProfitFilter): Long = when {
        filter.floor != null -> 0L
        !filter.onlyRunTime -> clock.pending
        DungeonRun.running -> DungeonRun.elapsedMs
        else -> 0L
    }

    val counting: Boolean get() = clock.active

    fun filter(floor: String? = null) = ProfitFilter(floor, d.profitEssence, d.profitKismets, d.profitKeys, d.profitOnlyRunTime)

    fun entries(period: ProfitPeriod): List<ProfitEntry> {
        val now = System.currentTimeMillis()
        return store.entries.filter { period.includes(it, store.session, now) }
    }

    fun totals(period: ProfitPeriod, floor: String? = null) = ProfitTotals(entries(period), filter(floor), ::livePrice)

    /** For what was saved before the prices had been downloaded. */
    private fun livePrice(id: String): Long? = if (id == ProfitTotals.KISMET || id == ProfitTotals.KEY) Prices.cost(id) else Prices.price(id)

    /** Changes when the totals have to be worked out again. */
    fun stateKey(): Any = listOf(
        store.revision, store.session, Prices.lastUpdate, System.currentTimeMillis() / 60_000L,
        d.profitEssence, d.profitKismets, d.profitKeys, d.profitOnlyRunTime, d.bazaarSellOffer,
    )

    fun reset() {
        clock.take()
        store.reset()
    }

    fun newSession() {
        saveTime()
        store.newSession()
    }

    // ───────────────────────── HUD ─────────────────────────
    override fun isEnabled() = d.profitTracker && d.profitHud

    val hudPeriod: ProfitPeriod get() = ProfitPeriod.entries[d.profitPeriod.coerceIn(0, ProfitPeriod.entries.size - 1)]

    private var cacheKey: Any? = null
    private var cacheView: Any? = null
    private var cached: ProfitTotals? = null

    private fun hudTotals(): ProfitTotals {
        val key = stateKey() to hudPeriod
        cached?.let { if (key == cacheKey) return it }
        val view = listOf(hudPeriod, store.session, d.profitEssence, d.profitKismets, d.profitKeys, d.bazaarSellOffer)
        return totals(hudPeriod).also {
            onNewTotals(cached, it, view == cacheView)
            cached = it
            cacheKey = key
            cacheView = view
        }
    }

    override fun shouldShow(): Boolean {
        if (!isEnabled()) return false
        if (!DungeonState.inDungeon && !DungeonState.inDungeonHub) return false
        if (DungeonRun.running && !d.profitHudInRun) return false
        return !hudTotals().isEmpty
    }

    // The panel is drawn by hand; "lines" only says if it is the preview of the editor
    override fun lines(example: Boolean): List<String> = listOf(if (example) "example" else "live")

    private val label: String get() = when (hudPeriod) {
        ProfitPeriod.SESSION -> "Session profit"
        ProfitPeriod.TODAY -> "Profit today"
        ProfitPeriod.WEEK -> "Profit, 7 days"
        ProfitPeriod.TOTAL -> "Total profit"
    }

    private val sample: ProfitTotals by lazy {
        fun chest(coins: Long, vararg items: ProfitEntry.Item) = ProfitEntry().also { it.kind = "chest"; it.coins = coins; it.items = items.toMutableList() }
        fun item(id: String, name: String, n: Int, price: Long, color: Int) = ProfitEntry.Item(id, name, n, price, color)
        fun run() = ProfitEntry().also { it.kind = "run"; it.done = true; it.ms = 370_000 }
        ProfitTotals(listOf(
            run(), chest(1_000_000, item("ENCHANTMENT_REJUVENATE_3", "Rejuvenate III", 1, 16_000, 0x5555FF)),
            run(), chest(2_000_000, item("FUMING_POTATO_BOOK", "Fuming Potato Book", 2, 1_200_000, 0xAA00AA), item("ENCHANTMENT_ULTIMATE_LEGION_1", "Legion I", 1, 2_070_000, 0xFF55FF)),
            ProfitEntry().also { it.kind = "reroll"; it.price = 1_530_000 },
            run(), chest(2_000_000, item("NECRON_HANDLE", "Necron's Handle", 1, 12_000_000, 0xFFAA00), item("ENCHANTMENT_ULTIMATE_WISE_2", "Ultimate Wise II", 1, 38_000, 0xFF55FF)),
            ProfitEntry().also { it.kind = "time"; it.ms = 1_560_000 },
        ))
    }

    fun plural(n: Int, what: String) = if (n == 1) "1 $what" else "$n ${what}s"

    /** "1h 05m", "12m". */
    fun time(ms: Long): String {
        val min = ms / 60_000
        return if (min >= 60) "${min / 60}h %02dm".format(min % 60) else "${min}m"
    }

    // ── What moves: the number counts up to the new profit and the last change shows next to it
    private var shown = 0.0
    private var lastFrame = 0L
    private var delta = 0L
    private var deltaAt = 0L

    private fun onNewTotals(old: ProfitTotals?, new: ProfitTotals, sameView: Boolean) {
        if (old == null || !sameView) {
            shown = new.profit.toDouble()
            deltaAt = 0L
        } else if (new.points.size > old.points.size) {
            delta = new.profit - old.profit
            deltaAt = System.currentTimeMillis()
        }
    }

    private fun countUp(target: Long): Long {
        val now = System.nanoTime()
        val dt = ((now - lastFrame) / 1e9).coerceIn(0.0, 0.1)
        lastFrame = now
        if (d.guiAnimations) shown += (target - shown) * (1 - exp(-dt * 7)) else shown = target.toDouble()
        if (abs(target - shown) < max(1000.0, abs(target) * 0.0005)) shown = target.toDouble()
        return shown.toLong()
    }

    private fun dropRows(t: ProfitTotals): Int = (min(t.drops.size, d.profitHudDrops.coerceIn(0, 15)) + PER_ROW - 1) / PER_ROW
    private fun spent(t: ProfitTotals) = d.profitHudCosts && (t.chestCoins > 0 || t.kismets > 0 || t.keys > 0)

    private fun totalsFor(lines: List<String>) = if (lines.firstOrNull() == "example") sample else hudTotals()

    private fun height(t: ProfitTotals): Int {
        var h = PAD_IN * 2 + 26 + 11 // label and number, rates
        if (d.profitHudGraph) h += GRAPH_H + 6
        val rows = dropRows(t)
        if (rows > 0) h += rows * ROW_H + 3
        if (spent(t)) h += 13
        return h
    }

    override fun bounds(lines: List<String>, screenW: Int, screenH: Int): FloatArray {
        val s = pos.scale
        val left = pos.px(screenW)
        val top = pos.py(screenH)
        return floatArrayOf(left, top, left + (INNER + PAD_IN * 2) * s, top + height(totalsFor(lines)) * s)
    }

    override fun draw(ctx: GuiGraphicsExtractor, lines: List<String>, screenW: Int, screenH: Int) {
        if (lines.isEmpty()) return
        val example = lines.first() == "example"
        val t = totalsFor(lines)
        val s = pos.scale
        val b = bounds(lines, screenW, screenH)
        ctx.pose().pushMatrix()
        ctx.pose().translate(b[0], b[1])
        ctx.pose().scale(s, s)
        val opacity = d.hudBgOpacity.coerceIn(0, 100) * 255 / 100
        if (background && opacity > 0) ctx.fill(0, 0, INNER + PAD_IN * 2, height(t), (opacity shl 24) or 0x0A0B0E)
        ctx.pose().translate(PAD_IN.toFloat(), PAD_IN.toFloat())
        drawPanel(ctx, t, example)
        ctx.pose().popMatrix()
    }

    private fun drawPanel(ctx: GuiGraphicsExtractor, t: ProfitTotals, example: Boolean) {
        val font = Minecraft.getInstance().font
        fun text(str: String, x: Int, y: Int, color: Int) = ctx.text(font, str, x, y, color, true)
        fun right(str: String, x: Int, y: Int, color: Int) = text(str, x - font.width(str), y, color)
        val extra = if (example) 0L else pendingMs(filter())
        val profit = if (example) t.profit else countUp(t.profit)

        text(label, 0, 0, SOFT)
        right(time(t.ms + extra), INNER, 0, SOFT)
        ctx.pose().pushMatrix()
        ctx.pose().translate(0f, 11f)
        ctx.pose().scale(2f, 2f)
        text(ChestDrops.fmt(profit), 0, 0, ProfitArt.sign(profit))
        ctx.pose().popMatrix()
        val age = System.currentTimeMillis() - deltaAt
        if (!example && age < DELTA_MS) {
            val a = ((DELTA_MS - age) / 1000f).coerceIn(0.1f, 1f)
            right((if (delta >= 0) "+" else "") + ChestDrops.fmt(delta), INNER, 17, ProfitArt.fade(ProfitArt.sign(delta), a))
        }
        var y = 30
        if (d.profitHudGraph) {
            ProfitArt.graph(ctx, t.points, 0, y, INNER, GRAPH_H, profit)
            y += GRAPH_H + 6
        }
        fun rate(value: Long?, unit: String, x: Int) {
            val number = value?.let { ChestDrops.fmt(it) } ?: "-"
            text(number, x, y, if (value != null && value < 0) ProfitArt.sign(value) else WHITE)
            text(unit, x + font.width(number), y, SOFT)
        }
        rate(t.perHour(extra), "/h", 0)
        val run = t.perRun()
        rate(run, "/run", INNER - font.width((run?.let { ChestDrops.fmt(it) } ?: "-") + "/run"))
        y += 12

        val rows = dropRows(t)
        if (rows > 0) {
            val list = t.drops.take(d.profitHudDrops.coerceIn(0, 15))
            y += 2
            fun x(i: Int) = i % PER_ROW * CELL
            fun top(i: Int) = y + i / PER_ROW * ROW_H
            list.forEachIndexed { i, drop -> ProfitArt.tile(ctx, drop, x(i) + (CELL - 3 - ProfitArt.TILE) / 2, top(i)) }
            ctx.nextStratum() // the items have their own layer, the texts go over it
            list.forEachIndexed { i, drop ->
                if (drop.count > 1) {
                    val n = if (drop.count > 999) ChestDrops.fmt(drop.count) else drop.count.toString()
                    right(n, x(i) + (CELL - 3 + ProfitArt.TILE) / 2 + 1, top(i) + ProfitArt.TILE - 9, WHITE)
                }
                val value = if (drop.value == 0L && drop.unpriced > 0) "?" else short(drop.value)
                text(value, x(i) + (CELL - 3 - font.width(value)) / 2 + 1, top(i) + ProfitArt.TILE + 2, if (drop.value > 0) ProfitArt.GOLD else SOFT)
            }
            y += rows * ROW_H + 1
        }
        if (spent(t)) {
            y += 1
            var x = 0
            fun cost(stack: net.minecraft.world.item.ItemStack, n: Int) {
                if (n == 0) return
                ProfitArt.small(ctx, stack, x, y - 1, 10)
                text(n.toString(), x + 12, y, SOFT)
                x += 12 + font.width(n.toString()) + 7
            }
            cost(DropIcons.CHEST, t.chests)
            cost(DropIcons.get(ProfitTotals.KISMET), t.kismets)
            cost(DropIcons.get(ProfitTotals.KEY), t.keys)
            right(ChestDrops.fmt(-t.spent), INNER, y, ProfitArt.sign(-1))
        }
    }

    /** Four characters at most, for under the icons: "408M", "9.9M", "114k". */
    internal fun short(v: Long): String = when {
        v >= 999_500_000 -> String.format(Locale.ROOT, "%.1fB", v / 1e9)
        v >= 9_950_000 -> String.format(Locale.ROOT, "%.0fM", v / 1e6)
        else -> ChestDrops.fmt(v)
    }

    /** `/ta profit debug` */
    fun debug(): List<String> {
        val last = store.entries.lastOrNull()
        return listOf(
            "tracker=${d.profitTracker} counting=$counting pending=${clock.pending / 1000}s hub=${DungeonState.inDungeonHub} dungeon=${DungeonState.inDungeon} floor=${DungeonState.dungeonFloor}",
            "entries=${store.entries.size} session=${store.session} last=${last?.kind} ${last?.floor} ${last?.chest ?: ""}",
            "prices ready=${Prices.ready} error=${Prices.lastError ?: "none"} feather=${Prices.cost(ProfitTotals.KISMET)} key=${Prices.cost(ProfitTotals.KEY)} handle=${Prices.price("NECRON_HANDLE")}",
        )
    }
}
