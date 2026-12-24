package dev.triplea.addons.dungeon

import com.google.gson.JsonParser
import dev.triplea.addons.data.Prices
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.ChestMissedEvent
import dev.triplea.addons.event.ChestOpenedEvent
import dev.triplea.addons.event.ChestRerollEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.util.DungeonState
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.item.component.ItemLore
import java.util.Locale

/**
 * Dungeon reward chests: what each one has and costs, and when you really open it.
 *
 * The menu says what is inside and the price, but clicking the button isn't enough to know it was opened (not enough
 * coins, already claimed...). Hypixel prints "OBSIDIAN CHEST REWARDS" only when you get it, so the chest you had in
 * front of you is posted as a [ChestOpenedEvent] at that moment. Only reads the screen you have open and the chat.
 */
object RewardChests {

    class Drop(
        val name: String,
        val id: String,
        val count: Int,
        /** RGB of the name, -1 = none. */
        val color: Int = -1,
        /** The item in the chest, for its icon. */
        val stack: ItemStack = ItemStack.EMPTY,
    ) {
        val unitPrice: Long? get() = Prices.price(id)
        val value: Long get() = (unitPrice ?: 0L) * count
    }

    class Chest(val type: String, val floor: String?, val coins: Long, val key: Boolean, val drops: List<Drop>) {
        fun sameAs(o: Chest) = type == o.type && floor == o.floor && drops.map { it.id to it.count } == o.drops.map { it.id to it.count }
    }

    private class Seen(val containerId: Int, val chest: Chest, var at: Long)

    private val COLOR = Regex("§.")
    const val OPEN_SLOT = 31

    /** From this slot on it's the bottom row: close, reroll... */
    const val BUTTONS = 45
    private const val MAX_WAIT_MS = 15_000L
    private const val CURSOR_MS = 3_000L

    /** The chest on screen (or the last one that was). */
    private var last: Seen? = null

    /** Chests whose button you clicked and Hypixel hasn't confirmed yet. */
    private val clicked = ArrayList<Seen>()
    private var croesusFloor: String? = null

    /** The last one Hypixel confirmed: its menu can stay on screen for a moment, and it's already counted. */
    private var opened: Seen? = null
    private var lastClick = 0L

    fun init() {
        Events.on<TickEvent> { read(it.mc) }
        Events.on<ChatEvent> { onChat(it.text) }
    }

    fun title(screen: AbstractContainerScreen<*>) = COLOR.replace(screen.title.string, "").trim()

    private fun read(mc: Minecraft) {
        val screen = mc.gui.screen() as? AbstractContainerScreen<*> ?: return
        val title = title(screen)
        ChestText.runTitleFloor(title)?.let { croesusFloor = it; return }
        val type = ChestText.chestTitle(title) ?: return
        Prices.ensureStarted()

        val menu = screen.menu as? ChestMenu ?: return
        val now = System.currentTimeMillis()
        if (opened?.let { it.containerId == menu.containerId && now - it.at < MAX_WAIT_MS } == true) return
        // After a click the game shows that item on the cursor until the server puts it back, so it's missing from the menu
        if (!menu.carried.isEmpty && last?.containerId == menu.containerId && now - lastClick < CURSOR_MS) return
        last = Seen(menu.containerId, chestIn(menu, type) ?: return, now)
    }

    /** The reward chest of an open menu, or null while it isn't filled in or once it is opened. */
    fun chestIn(menu: ChestMenu, type: String): Chest? {
        val slots = menu.slots.filter { it.container !is Inventory }
        val cost = ChestText.cost(lore(slots.getOrNull(OPEN_SLOT)?.item ?: return null)) ?: return null
        val drops = slots.take(BUTTONS).filterIndexed { i, _ -> i != OPEN_SLOT }.mapNotNull { drop(it.item.copy()) }
        return if (drops.isEmpty()) null else Chest(type, floor, cost.coins, cost.key, drops)
    }

    /** What is left to see in a chest without a price, because you opened it already. */
    fun openedIn(menu: ChestMenu, type: String): Chest? {
        val slots = menu.slots.filter { it.container !is Inventory }
        val drops = slots.take(BUTTONS).filterIndexed { i, _ -> i != OPEN_SLOT }.mapNotNull { drop(it.item.copy()) }
        return if (drops.isEmpty()) null else Chest(type, floor, 0L, false, drops)
    }

    /** Floor of the chests you are looking at. */
    val floor: String? get() = if (DungeonState.inDungeon) DungeonState.dungeonFloor?.id else croesusFloor

    /** From the mixin: you clicked a slot of a container. */
    @JvmStatic
    fun onSlotClick(containerId: Int, slot: Int) {
        val mc = Minecraft.getInstance()
        val screen = mc.gui.screen() as? AbstractContainerScreen<*> ?: return
        if (screen.menu.containerId != containerId) return
        if (ChestText.isCroesus(title(screen))) {
            val stack = screen.menu.slots.getOrNull(slot)?.item ?: return
            // Forget the floor of the run before, even if this one can't be read
            if (!stack.isEmpty && "Catacombs" in stack.hoverName.string) {
                croesusFloor = ChestText.runItemFloor(plainName(stack), lore(stack))
                Croesus.forget()
            }
            return
        }
        if (ChestText.chestTitle(title(screen)) == null) return
        read(mc) // what is on screen this very moment, not what it was at the last tick
        lastClick = System.currentTimeMillis()
        if (slot != OPEN_SLOT) return
        val seen = last ?: return
        if (seen.containerId != containerId) return
        seen.at = System.currentTimeMillis()
        // Clicking again on the same chest (not enough coins the first time...) is still one chest
        clicked.removeAll { it.containerId == containerId || it.chest.sameAs(seen.chest) }
        clicked.add(seen)
    }

    private fun onChat(line: String) {
        val now = System.currentTimeMillis()
        if (ChestText.usedKismet(line)) {
            // The same message shows up outside the Catacombs, so there has to be a dungeon chest on screen
            val seen = last?.takeIf { now - it.at <= MAX_WAIT_MS } ?: return
            clicked.clear() // what they had is gone
            Events.post(ChestRerollEvent(seen.chest.floor))
            return
        }
        val type = ChestText.openedChest(line) ?: return
        clicked.removeAll { now - it.at > MAX_WAIT_MS }
        val seen = clicked.firstOrNull { it.chest.type == type }
            ?: last?.takeIf { it.chest.type == type && now - it.at <= MAX_WAIT_MS }
        if (seen == null) {
            Events.post(ChestMissedEvent(type))
            return
        }
        clicked.remove(seen)
        seen.at = now
        opened = seen
        if (last?.containerId == seen.containerId) last = null
        Events.post(ChestOpenedEvent(seen.chest))
    }

    // ───────────────────────── Items ─────────────────────────
    fun plainName(stack: ItemStack) = COLOR.replace(stack.hoverName.string, "").trim()

    fun lore(stack: ItemStack): List<String> =
        stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().map { COLOR.replace(it.string, "") }

    /** One reward of the chest, or null for the glass panes and buttons. */
    fun drop(stack: ItemStack): Drop? {
        if (stack.isEmpty) return null
        val name = plainName(stack)
        ChestText.essence(name)?.let { (id, n) -> return Drop(name.substringBefore(" x"), id, n, 0xFF55FF, stack) }
        val id = skyblockId(stack)
        if (id.isEmpty() || id == "ATTRIBUTE_SHARD") {
            val (shard, n) = ChestText.shard(name) ?: return null
            return Drop(name.substringBefore(" x"), shard, n * stack.count, color(stack), stack)
        }
        if (id.startsWith("ENCHANTMENT_")) {
            return Drop(ChestText.bookName(id, lore(stack)), id, stack.count, if ("ULTIMATE_" in id) 0xFF55FF else 0x5555FF, stack)
        }
        return Drop(name, id, stack.count, color(stack), stack)
    }

    /** Color of the item name (its rarity), from the text style or from an old color code. */
    private fun color(stack: ItemStack): Int {
        var found = -1
        stack.hoverName.visit({ style, text ->
            if (found < 0 && text.isNotBlank()) {
                val c = style.color
                if (c != null) found = c.value
            }
            java.util.Optional.empty<Unit>()
        }, net.minecraft.network.chat.Style.EMPTY)
        if (found < 0) {
            val code = Regex("§([0-9a-f])").find(stack.hoverName.string)?.groupValues?.get(1)
            found = dev.triplea.addons.util.StyledText.COLORS.firstOrNull { it.first.toString() == code }?.second ?: -1
        }
        return if (found < 0) -1 else found and 0xFFFFFF
    }

    /**
     * SkyBlock id from the item data, written so [Prices] knows it: ENCHANTMENT_NAME_LEVEL for books and
     * PET-TYPE-TIER for pets.
     */
    fun skyblockId(stack: ItemStack): String {
        val tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag()
        val id = tag.getStringOr("id", "").replace(':', '-')
        if (id == "ENCHANTED_BOOK") {
            val ench = tag.getCompound("enchantments").orElse(null)
            val key = ench?.keySet()?.singleOrNull()
            val lvl = if (key != null) ench.getIntOr(key, 0) else 0
            if (key != null && lvl > 0) return "ENCHANTMENT_${key.uppercase(Locale.ROOT)}_$lvl"
        }
        if (id == "PET") {
            try {
                val pet = JsonParser.parseString(tag.getStringOr("petInfo", "")).asJsonObject
                return "PET-${pet["type"].asString}-${pet["tier"].asString}"
            } catch (e: Exception) {
                return id
            }
        }
        return id.removePrefix("STARRED_")
    }
}
