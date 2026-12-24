package dev.triplea.addons.gui

import dev.triplea.addons.Edition
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.MelodyMessage
import dev.triplea.addons.dungeon.TermItem
import dev.triplea.addons.dungeon.TerminalSession
import dev.triplea.addons.dungeon.TerminalSimulator
import dev.triplea.addons.dungeon.TerminalType
import dev.triplea.addons.dungeon.Terminals
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.util.CommandQueue
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.InputCompat
import dev.triplea.addons.util.stripCodes
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import kotlin.math.min
import kotlin.random.Random

/**
 * Our menu for the terminals of floor 7. The real one stays open underneath: it only shows what to click, and one
 * click of yours is one click on that slot.
 */
object TerminalMenu {

    val SOUNDS = arrayOf("None", "Pling", "Tick", "Pop", "Wood", "Orb")

    /** Until the items arrive nothing is drawn; after this long without them, the vanilla menu comes back. */
    private const val FILL_MS = 1_500L
    /** The server opens the menu again after some clicks: it's the same terminal if it takes less than this. */
    private const val SAME_MS = 400L
    private const val RESULT_MS = 1_400L

    private val activated = Regex("^(\\w{1,16}) activated a terminal! \\(\\d+/\\d+\\)(?: \\(\\d+\\))?$")

    private val d get() = AddonsConfig.data

    private var screen: Screen? = null
    private var session: TerminalSession? = null
    private var closedAt = 0L
    private var failed = false
    /** The items of this menu arrived once. */
    private var filled = false
    private var stateId = -1
    /** Rows of Melody the party already knows about. */
    private val told = HashSet<Int>()

    private var resultAt = 0L
    private var resultTook = 0f
    private var resultBest: Float? = null

    fun init() {
        Events.on<TickEvent> { e ->
            if (screen != null && e.mc.gui.screen() !== screen) {
                screen = null
                closedAt = System.currentTimeMillis()
            }
        }
        Events.on<WorldChangeEvent> { session = null; screen = null; resultAt = 0L }
        Events.on<ChatEvent> { e ->
            if (activated.matchEntire(e.text)?.groupValues?.get(1) == Minecraft.getInstance().user.name) finished()
        }
        ScreenEvents.AFTER_INIT.register { _, opened, _, _ ->
            if (opened !is ContainerScreen || Terminals.identify(titleOf(opened)) == null) return@register
            ScreenMouseEvents.allowMouseClick(opened).register { s, click ->
                if (s is TerminalPractice && s.clickBar(click.x.toInt(), click.y.toInt(), click.button())) return@register false
                if (!replaces(s)) return@register true
                press(s as ContainerScreen, click.x, click.y, click.button() == InputCompat.MOUSE_BUTTON_RIGHT)
                false
            }
            ScreenMouseEvents.allowMouseRelease(opened).register { s, _ -> !replaces(s) }
            ScreenMouseEvents.allowMouseDrag(opened).register { s, _, _, _ -> !replaces(s) }
        }
    }

    private fun titleOf(s: Screen) = s.title.string.stripCodes()

    // ───────────────────────── The terminal that is open ─────────────────────────

    /** Our menu is drawn for this screen. */
    @JvmStatic
    fun replaces(s: Screen): Boolean {
        if (!d.terminalMenu || failed || s !is ContainerScreen) return false
        return try {
            refresh(s)
        } catch (t: Throwable) {
            fail(t)
            false
        }
    }

    private fun fail(t: Throwable) {
        failed = true
        System.err.println("[TripleAddons] Terminal menu turned off because it failed: $t")
        t.printStackTrace()
    }

    private fun refresh(s: ContainerScreen): Boolean {
        val now = System.currentTimeMillis()
        if (s !== screen) {
            val match = Terminals.identify(titleOf(s)) ?: return false
            val old = session
            val same = s !is TerminalPractice && old != null && old.match == match && old.doneAt == 0L && (screen != null || now - closedAt < SAME_MS)
            if (!same) { session = TerminalSession(match, now); told.clear() }
            screen = s
            filled = false
            stateId = -1
        }
        val t = session ?: return false
        val slots = s.menu.slots
        val chest = (slots.size - 36).coerceAtLeast(0)
        val view = Terminals.read(t.match, List(chest) { i -> slots[i].item.takeIf { !it.isEmpty }?.let(::itemOf) }, t.view?.goal ?: -1)
        val state = s.menu.stateId
        val again = view != null && (!filled || state != stateId)
        if (view != null) { filled = true; stateId = state }
        t.update(view, now, again) { i -> t.view?.let { v -> alwaysShines(slots[v.slot(i)].item) } == true }
        if (t.type == TerminalType.MELODY && t.view != null && s !is TerminalPractice && DungeonState.inBoss) tell(t.done, t.view!!.rows)
        return t.view != null || now - t.openedAt < FILL_MS
    }

    private fun itemOf(stack: ItemStack) = TermItem(
        BuiltInRegistries.ITEM.getKey(stack.item).path, stack.hoverName.string.stripCodes().trim(), stack.count,
        glint = stack.hasFoil() && !alwaysShines(stack),
    )

    private val shiny = HashMap<Item, Boolean>()
    private fun alwaysShines(stack: ItemStack) = shiny.getOrPut(stack.item) { ItemStack(stack.item).hasFoil() }

    /** The names of every item of the game, for the simulator. */
    val catalog: List<TermItem> by lazy {
        BuiltInRegistries.ITEM.map { TermItem(BuiltInRegistries.ITEM.getKey(it).path, ItemStack(it).hoverName.string) }
            .filter { it.id != "air" && !it.id.endsWith("stained_glass_pane") }
    }

    private fun press(s: ContainerScreen, x: Double, y: Double, right: Boolean) {
        val t = session ?: return
        val v = t.view ?: return
        val scale = Minecraft.getInstance().window.guiScale
        val i = layout(t).at(x * scale, y * scale)
        if (i < 0 || !t.click(i, right, System.currentTimeMillis(), Edition.stopsWrongClicks)) return
        val turned = right && t.type == TerminalType.SAME_COLOR
        val slot = if (t.type == TerminalType.MELODY) (v.active + 1) * 9 + 7 else v.slot(i)
        sound(TerminalLook.current, t)
        if (s is TerminalPractice) { s.press(slot, turned); return }
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return
        // A middle click does the same as a left one here, without taking the item with the mouse
        if (turned) mc.gameMode?.handleContainerInput(s.menu.containerId, slot, 1, ContainerInput.PICKUP, player)
        else mc.gameMode?.handleContainerInput(s.menu.containerId, slot, 2, ContainerInput.CLONE, player)
    }

    // ───────────────────────── Done, and the message of Melody ─────────────────────────

    private fun finished() {
        val now = System.currentTimeMillis()
        val t = session ?: return
        if (t.doneAt > 0 || screen == null && now - closedAt > 3_000 || screen is TerminalPractice) return
        t.finish(now)
        if (t.type == TerminalType.MELODY && DungeonState.inBoss) t.view?.let { tell(it.rows, it.rows) }
        val best = d.terminalBest[t.type.name]?.let { it / 1000f }
        resultAt = now; resultTook = t.took; resultBest = best
        if (best == null || t.took < best) { d.terminalBest[t.type.name] = (t.took * 1000).toInt(); AddonsConfig.save() }
    }

    private fun tell(done: Int, rows: Int) {
        if (!told.add(done) || !d.melodyMessage) return
        if (d.melodyWhen[if (done >= rows) 3 else min(done, 2)]) MelodyMessage.fill(d.melodyText, done, rows).let { if (it.isNotEmpty()) CommandQueue.add("pc $it") }
    }

    // ───────────────────────── Sound ─────────────────────────

    /** The pitch goes up as you get to the end. */
    private fun sound(look: TerminalLook, t: TerminalSession) =
        play(look.sound, look.volume, if (t.total > 1) 1f - t.left / t.total.toFloat() else 1f)

    fun play(which: Int, volume: Int, progress: Float = 0.5f) {
        val sound = when (which) {
            1 -> SoundEvents.NOTE_BLOCK_PLING.value()
            2 -> SoundEvents.UI_BUTTON_CLICK.value()
            3 -> SoundEvents.CHICKEN_EGG
            4 -> SoundEvents.WOOD_HIT
            5 -> SoundEvents.EXPERIENCE_ORB_PICKUP
            else -> return
        }
        if (volume <= 0) return
        Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(sound, 0.9f + 0.7f * progress.coerceIn(0f, 1f), volume.coerceIn(0, 100) / 100f))
    }

    // ───────────────────────── Drawing ─────────────────────────

    /** The size doesn't depend on the GUI scale of the game. */
    private fun layout(t: TerminalSession): TerminalLayout {
        val win = Minecraft.getInstance().window
        val u = win.height / 360f * 1.25f * d.terminalSize.coerceIn(50, 200) / 100f
        return fit(t, TerminalLook.current, win.width / 2, win.height / 2, u, win.width, (win.height * 0.94f).toInt())
    }

    /** As big as [u] says, or less if it doesn't fit. */
    fun fit(t: TerminalSession, look: TerminalLook, cx: Int, cy: Int, u: Float, maxW: Int, maxH: Int): TerminalLayout {
        val l = TerminalLayout(t, look, cx, cy, u)
        val over = maxOf((l.w + l.pad * 2) / maxW.toFloat(), l.boxH / maxH.toFloat())
        return if (over <= 1f) l else TerminalLayout(t, look, cx, cy, u / over * 0.99f)
    }

    @JvmStatic
    fun draw(s: Screen, ctx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int): Boolean {
        if (!replaces(s)) return false
        val t = session ?: return true
        if (t.view == null) return true
        try {
            val mc = Minecraft.getInstance()
            val scale = mc.window.guiScale
            // The exact place of the mouse, not the rounded one
            val mx = mc.mouseHandler.xpos() * mc.window.width / mc.window.screenWidth.coerceAtLeast(1)
            val my = mc.mouseHandler.ypos() * mc.window.height / mc.window.screenHeight.coerceAtLeast(1)
            ctx.pose().pushMatrix()
            ctx.pose().scale(1f / scale, 1f / scale)
            val l = layout(t)
            TerminalArt.draw(ctx, t, TerminalLook.current, l, mx, my, System.currentTimeMillis())
            ctx.pose().popMatrix()
        } catch (e: Throwable) {
            fail(e)
        }
        return true
    }

    /** Called from MixinHud. */
    @JvmStatic
    fun renderResult(ctx: GuiGraphicsExtractor) {
        if (resultAt == 0L || !d.terminalMenu || !d.terminalResult) return
        if (System.currentTimeMillis() - resultAt > RESULT_MS) { resultAt = 0L; return }
        val win = Minecraft.getInstance().window
        ctx.pose().pushMatrix()
        ctx.pose().scale(1f / win.guiScale, 1f / win.guiScale)
        TerminalArt.result(ctx, resultTook, resultBest, TerminalLook.current, win.width / 2, win.height * 2 / 5, win.height / 360f)
        ctx.pose().popMatrix()
    }

    /** The finished one of the simulator. */
    fun practiceDone(now: Long) { session?.finish(now) }

    /** A small terminal that works, for the menu of the mod. */
    class Demo(val type: TerminalType) {
        private var sim = make()
        private var session = TerminalSession(sim.match, System.currentTimeMillis())
        private var beatAt = 0L

        private fun make() = TerminalSimulator(TerminalSimulator.random(type), Random, catalog)

        private fun update(now: Long) {
            if (session.doneAt > 0 && now - session.doneAt > 1_200) {
                sim = make()
                session = TerminalSession(sim.match, now)
            }
            if (now - beatAt >= 500) { beatAt = now; sim.beat() }
            session.update(Terminals.read(sim.match, sim.items.asList(), session.view?.goal ?: -1), now)
        }

        /** [unit] = the size it would like. Everything in pixels of the window. */
        fun draw(ctx: GuiGraphicsExtractor, look: TerminalLook, cx: Int, cy: Int, unit: Float, maxW: Int, maxH: Int, mx: Double, my: Double) {
            val now = System.currentTimeMillis()
            update(now)
            last = fit(session, look, cx, cy, unit, maxW, maxH).also { TerminalArt.draw(ctx, session, look, it, mx, my, now) }
        }

        private var last: TerminalLayout? = null
        val done get() = session.done

        fun click(mx: Double, my: Double, right: Boolean): Boolean {
            val i = last?.at(mx, my) ?: return false
            val v = session.view ?: return false
            if (i < 0) return false
            val now = System.currentTimeMillis()
            if (session.click(i, right, now, Edition.stopsWrongClicks)) {
                sound(TerminalLook.current, session)
                sim.click(if (type == TerminalType.MELODY) (v.active + 1) * 9 + 7 else v.slot(i), right && type == TerminalType.SAME_COLOR)
                if (sim.solved) session.finish(now)
            }
            return true
        }
    }
}
