package dev.triplea.addons.gui

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.feature.CustomName
import dev.triplea.addons.util.ColorUtil
import dev.triplea.addons.util.InputCompat
import dev.triplea.addons.util.Keybinds
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.Slot
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Links between hotbar and inventory slots: shift click on one swaps it with the other. One click of yours is one
 * swap, the same one the game does when you press a number over a slot.
 */
object SlotLinks {

    private val d get() = AddonsConfig.data

    // Slots of the player's inventory: 5-8 armor, 9-35 the inside, 36-44 the hotbar
    private const val HOTBAR = 36
    private fun isHotbar(i: Int) = i in HOTBAR..44
    private fun isInside(i: Int) = i in 5..35

    /** The key is down and nothing else happens with the clicks. */
    private var linking = false
    private var from: Int? = null
    private var eatRelease = false

    // As they were drawn last
    private var hovered: Slot? = null

    /** The inventory slot each hotbar slot was swapped with last, when it has several. */
    private val lastPair = HashMap<Int, Int>()

    fun setName(): String = if (d.slotLinkByClass) CustomName.currentClass() else d.slotLinkSet.coerceIn(1, 5).toString()

    fun links(): MutableMap<Int, Int> = d.slotLinkSets.getOrPut(setName()) { mutableMapOf() }

    fun clear() { links().clear(); AddonsConfig.save() }

    fun init() {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is InventoryScreen) return@register
            linking = false
            from = null
            eatRelease = false
            ScreenKeyboardEvents.allowKeyPress(screen).register { _, e ->
                if (!d.slotLinks || !Keybinds.linkSlots.matches(e)) return@register true
                linking = true
                false
            }
            ScreenKeyboardEvents.allowKeyRelease(screen).register { _, e ->
                if (linking && Keybinds.linkSlots.matches(e)) { linking = false; from = null }
                true
            }
            ScreenMouseEvents.allowMouseClick(screen).register { s, click ->
                val eat = d.slotLinks && clicked(s as InventoryScreen, click.button())
                eatRelease = eat
                !eat
            }
            ScreenMouseEvents.allowMouseDrag(screen).register { _, _, _, _ -> !eatRelease }
            ScreenMouseEvents.allowMouseRelease(screen).register { _, _ ->
                val eat = eatRelease
                eatRelease = false
                from?.let { a -> hovered?.index?.let { b -> link(a, b) } }
                from = null
                !eat
            }
        }
    }

    private fun clicked(screen: InventoryScreen, button: Int): Boolean {
        val slot = hovered?.index
        if (linking) {
            when {
                slot == null || (!isHotbar(slot) && !isInside(slot)) -> {}
                button == InputCompat.MOUSE_BUTTON_LEFT -> from = slot
                button == InputCompat.MOUSE_BUTTON_RIGHT -> unlink(slot)
            }
            return true
        }
        if (slot == null || button != InputCompat.MOUSE_BUTTON_LEFT || !Minecraft.getInstance().hasShiftDown()) return false
        val inside = pairOf(slot) ?: return false
        val hotbar = links()[inside] ?: return false
        val mc = Minecraft.getInstance()
        val menu = screen.menu
        if (!menu.carried.isEmpty) return false
        if (!menu.getSlot(inside).hasItem() && !menu.getSlot(HOTBAR + hotbar).hasItem()) return true
        val player = mc.player ?: return false
        lastPair[hotbar] = inside
        mc.gameMode?.handleContainerInput(menu.containerId, inside, hotbar, ContainerInput.SWAP, player)
        if (d.slotLinkSound) mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.ITEM_PICKUP, 1.4f, 0.4f))
        return true
    }

    /** The inventory slot that is swapped when [slot] is clicked. */
    private fun pairOf(slot: Int): Int? {
        val links = links()
        if (!isHotbar(slot)) return slot.takeIf { it in links }
        val hotbar = slot - HOTBAR
        return lastPair[hotbar]?.takeIf { links[it] == hotbar } ?: links.entries.firstOrNull { it.value == hotbar }?.key
    }

    private fun link(a: Int, b: Int) {
        val hotbar = listOf(a, b).firstOrNull(::isHotbar) ?: return
        val inside = listOf(a, b).firstOrNull(::isInside) ?: return
        links()[inside] = hotbar - HOTBAR
        lastPair[hotbar - HOTBAR] = inside
        AddonsConfig.save()
    }

    private fun unlink(slot: Int) {
        if (isHotbar(slot)) links().values.removeAll { it == slot - HOTBAR } else links().remove(slot)
        AddonsConfig.save()
    }

    private fun color(hotbar: Int): Int =
        ColorUtil.opaque(if (d.slotLinkColors) ColorUtil.hsvToRgb(hotbar / 9f, 0.62f, 1f) else d.slotLinkColor)

    // ───────────────────────── Drawing ─────────────────────────

    /** Called by the screen after its slots. */
    @JvmStatic
    fun draw(screen: AbstractContainerScreen<*>, ctx: GuiGraphicsExtractor, hover: Slot?, left: Int, top: Int, mouseX: Int, mouseY: Int) {
        if (!d.slotLinks || screen !is InventoryScreen) return
        hovered = hover
        val menu = screen.menu
        fun x(i: Int) = left + menu.getSlot(i).x + 8
        fun y(i: Int) = top + menu.getSlot(i).y + 8
        val all = linking || d.slotLinkShow == 2 || (d.slotLinkShow == 1 && Minecraft.getInstance().hasShiftDown())
        for ((inside, hotbar) in links()) {
            if (!isInside(inside) || hotbar !in 0..8) continue
            val under = hover != null && (hover.index == inside || hover.index == HOTBAR + hotbar)
            if (!all && !under) continue
            val c = color(hotbar)
            if (d.slotLinkFrames) for (s in listOf(inside, HOTBAR + hotbar)) frame(ctx, x(s) - 8, y(s) - 8, c)
            line(ctx, x(inside), y(inside), x(HOTBAR + hotbar), y(HOTBAR + hotbar), c)
        }
        if (!linking) return
        from?.let { a -> line(ctx, x(a), y(a), mouseX, mouseY, 0xFFFFFFFF.toInt()); frame(ctx, x(a) - 8, y(a) - 8, 0xFFFFFFFF.toInt()) }
        val font = Minecraft.getInstance().font
        val text = "Set ${setName()}: drag from a hotbar slot to another slot. Right click removes"
        val w = font.width(text)
        val tx = (left + 88 - w / 2).coerceIn(4, maxOf(4, screen.width - w - 4))
        ctx.fill(tx - 4, top - 16, tx + w + 4, top - 3, 0xE0101418.toInt())
        ctx.text(font, text, tx, top - 13, 0xFFFFFFFF.toInt(), false)
    }

    private fun frame(ctx: GuiGraphicsExtractor, x: Int, y: Int, c: Int) {
        ctx.fill(x - 1, y - 1, x + 17, y, c); ctx.fill(x - 1, y + 16, x + 17, y + 17, c)
        ctx.fill(x - 1, y, x, y + 16, c); ctx.fill(x + 16, y, x + 17, y + 16, c)
    }

    private fun line(ctx: GuiGraphicsExtractor, x0: Int, y0: Int, x1: Int, y1: Int, c: Int) {
        val dx = (x1 - x0).toFloat(); val dy = (y1 - y0).toFloat()
        val length = hypot(dx, dy)
        if (length < 1f) return
        val pose = ctx.pose()
        pose.pushMatrix()
        pose.translate(x0.toFloat(), y0.toFloat())
        pose.rotate(atan2(dy, dx))
        // Half pixels: the thinnest one is thinner than the pixels of the menu
        pose.scale(length / 100f, d.slotLinkWidth.coerceIn(1, 6) / 4f)
        ctx.fill(0, -1, 100, 1, c)
        pose.popMatrix()
    }
}
