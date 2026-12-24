package dev.triplea.addons.gui

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.MelodyMessage
import dev.triplea.addons.dungeon.TermItem
import dev.triplea.addons.dungeon.TerminalSimulator
import dev.triplea.addons.dungeon.TerminalType
import dev.triplea.addons.dungeon.Terminals
import dev.triplea.addons.gui.AddonsScreen.C
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.InputCompat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.SimpleContainer
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.MenuType
import net.minecraft.world.item.ItemStack
import kotlin.random.Random

/**
 * Terminals to practice, one after another. It is a chest like the real one, only on your computer: nothing is sent.
 * With our menu turned off you practice with the vanilla one.
 */
class TerminalPractice private constructor(private val back: Screen?, private val sim: TerminalSimulator) : LocalChestScreen(
    ChestMenu(
        when (sim.type.chestRows) { 4 -> MenuType.GENERIC_9x4; 5 -> MenuType.GENERIC_9x5; else -> MenuType.GENERIC_9x6 },
        0, Minecraft.getInstance().player!!.inventory, SimpleContainer(sim.type.chestRows * 9), sim.type.chestRows,
    ),
    Minecraft.getInstance().player!!.inventory,
    Component.literal(Terminals.titleOf(sim.match)),
) {
    private class Press(val slot: Int, val right: Boolean, val due: Long)

    private val d get() = AddonsConfig.data
    private val fnt get() = Minecraft.getInstance().font
    private val openedAt = System.currentTimeMillis()
    private val queue = ArrayDeque<Press>()
    private val sent = arrayOfNulls<TermItem>(sim.items.size)
    private var ticks = 0
    private var doneAt = 0L
    private var took = 0f
    private var best: Float? = null

    init { sync() }

    private fun sync() {
        for ((i, item) in sim.items.withIndex()) if (sent[i] !== item) {
            sent[i] = item
            menu.setItem(i, menu.incrementStateId(), stack(item))
        }
    }

    private fun stack(item: TermItem) = ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(item.id)), item.count).apply {
        set(DataComponents.CUSTOM_NAME, Component.literal("§r" + item.name))
        if (item.glint) set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true)
    }

    /** A click on a slot of the chest. It takes as long as your ping to do something. */
    fun press(slot: Int, right: Boolean) { queue.addLast(Press(slot, right, System.currentTimeMillis() + d.practicePing.coerceIn(0, MAX_PING))) }

    private fun step() {
        val now = System.currentTimeMillis()
        while (queue.isNotEmpty() && queue.first().due <= now) {
            val p = queue.removeFirst()
            if (!sim.click(p.slot, p.right)) continue
            sync()
            if (sim.type == TerminalType.MELODY) tell()
        }
        if (sim.solved && doneAt == 0L) {
            doneAt = now
            took = (now - openedAt) / 1000f
            TerminalMenu.practiceDone(now)
            best = d.practiceBest[sim.type.name]?.let { it / 1000f }
            if (best == null || took < best!!) { d.practiceBest[sim.type.name] = (took * 1000).toInt(); AddonsConfig.save() }
        }
    }

    /** What your party would read. */
    private fun tell() {
        val rows = sim.type.rows
        val done = if (sim.solved) rows else (Terminals.read(sim.match, sim.items.asList())?.active ?: return)
        if (d.melodyMessage && d.melodyWhen[if (done == rows) 3 else done.coerceAtMost(2)]) Chat.raw("§8(practice) §9Party §8> §b${Minecraft.getInstance().user.name}§f: ${MelodyMessage.fill(d.melodyText, done, rows)}")
    }

    override fun containerTick() {
        if (doneAt == 0L && ++ticks % 10 == 0 && sim.type == TerminalType.MELODY) { sim.beat(); sync() }
        if (doneAt > 0 && System.currentTimeMillis() - doneAt > 1_300) open(back)
    }

    override fun chestClicked(index: Int, button: Int, input: ContainerInput) {
        if (index in sim.items.indices && (input == ContainerInput.PICKUP || input == ContainerInput.CLONE)) press(index, button == 1)
    }

    override fun extractRenderState(ctx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        step()
        super.extractRenderState(ctx, mouseX, mouseY, delta)
        if (doneAt > 0) {
            val win = Minecraft.getInstance().window
            ctx.pose().pushMatrix()
            ctx.pose().scale(1f / win.guiScale, 1f / win.guiScale)
            TerminalArt.result(ctx, took, best, TerminalLook.current, win.width / 2, win.height / 2 - win.height / 60, win.height / 360f)
            ctx.pose().popMatrix()
        }
        bar(ctx, mouseX, mouseY)
    }

    // ───────────────────────── The bar at the bottom ─────────────────────────

    private class Cell(val text: String, val on: Boolean, val x: Int, val w: Int, val click: (Boolean) -> Unit)

    private fun cells(): List<Cell> {
        val out = ArrayList<Cell>()
        var x = 0
        fun add(text: String, on: Boolean, gap: Int = 0, click: (Boolean) -> Unit) {
            val w = fnt.width(text) + 12
            out.add(Cell(text, on, x + gap, w, click))
            x += w + gap
        }
        add("Random", d.practiceType.isEmpty()) { choose("") }
        for (t in TerminalType.entries) add(t.label, d.practiceType == t.name) { choose(t.name) }
        add("Ping ${d.practicePing}", false, 8) { right ->
            d.practicePing = Math.floorMod(d.practicePing + (if (right) -PING_STEP else PING_STEP), MAX_PING + PING_STEP)
            AddonsConfig.save()
        }
        return out
    }

    private fun choose(type: String) { d.practiceType = type; AddonsConfig.save(); open(back) }

    private fun barX(cells: List<Cell>) = (width - cells.last().let { it.x + it.w }) / 2
    private val barY get() = height - 22

    private fun bar(ctx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val cells = cells()
        val x0 = barX(cells)
        for (c in cells) {
            val x = x0 + c.x
            val over = mouseX >= x && mouseX < x + c.w && mouseY >= barY && mouseY < barY + 16
            ctx.fill(x, barY, x + c.w, barY + 16, C.LINE)
            ctx.fill(x + 1, barY + 1, x + c.w - 1, barY + 15, if (c.on) C.ACCENT else C.BOX)
            ctx.text(fnt, c.text, x + 6, barY + 4, if (c.on) C.ON_TEXT else if (over) C.WHITE else C.MUTED, false)
        }
    }

    fun clickBar(mx: Int, my: Int, button: Int): Boolean {
        if (my < barY || my >= barY + 16) return false
        val cells = cells()
        val x0 = barX(cells)
        val c = cells.firstOrNull { mx >= x0 + it.x && mx < x0 + it.x + it.w } ?: return false
        c.click(button == InputCompat.MOUSE_BUTTON_RIGHT)
        return true
    }

    override fun isPauseScreen() = false

    /** It was never open for the server, so there is nothing to tell it. */
    override fun onClose() = Minecraft.getInstance().gui.setScreen(back)

    companion object {
        const val MAX_PING = 500
        private const val PING_STEP = 50

        fun open(back: Screen?) {
            val mc = Minecraft.getInstance()
            if (mc.player == null) return
            val type = TerminalType.entries.firstOrNull { it.name == AddonsConfig.data.practiceType } ?: TerminalType.entries.random()
            mc.gui.setScreen(TerminalPractice(back, TerminalSimulator(TerminalSimulator.random(type), Random, TerminalMenu.catalog)))
        }
    }
}
