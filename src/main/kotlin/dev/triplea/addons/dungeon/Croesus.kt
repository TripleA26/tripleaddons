package dev.triplea.addons.dungeon

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.DropIcons
import dev.triplea.addons.data.Prices
import dev.triplea.addons.data.ProfitTotals
import dev.triplea.addons.data.SkyblockItems
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.WorldChangeEvent
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemLore
import java.util.Optional

/**
 * What the Croesus menus say: your runs, and the chests of one run with everything inside and their profit before you
 * open them. Only reads the menu you have open.
 */
object Croesus {

    /** One run of the list. */
    class Run(val slot: Int, val stack: ItemStack, val name: String, val floor: String?, val state: ChestText.RunState, val opened: String?, val rerolled: Boolean)

    /** One chest of a run. [slot] = where it is in the menu, -1 if you saw it somewhere else. */
    class Offer(val slot: Int, val stack: ItemStack, val chest: RewardChests.Chest, val opened: Boolean) {
        val type: String get() = chest.type
        val profit: Long get() = profit(chest)
    }

    /** The chests of the run you are looking at, by type. At the end of a run it fills up as you look into them. */
    private val seen = LinkedHashMap<String, Offer>()
    val offers: List<Offer> get() = seen.values.sortedWith(compareBy<Offer> { it.opened }.thenByDescending { it.profit })

    fun init() {
        Events.on<WorldChangeEvent> { seen.clear() }
    }

    /** What counts in the profit of a chest, with the same options as the tracker. */
    fun counts(drop: RewardChests.Drop) = AddonsConfig.data.profitEssence || !drop.id.startsWith("ESSENCE_")
    fun keyCost(chest: RewardChests.Chest): Long = if (chest.key && AddonsConfig.data.profitKeys) Prices.cost(ProfitTotals.KEY) ?: 0L else 0L
    fun profit(chest: RewardChests.Chest): Long = chest.drops.filter(::counts).sumOf { it.value } - chest.coins - keyCost(chest)

    private fun items(menu: ChestMenu) = menu.slots.filter { it.container !is Inventory }.mapIndexedNotNull { i, s -> s.item.takeIf { !it.isEmpty }?.let { i to it } }

    fun runs(menu: ChestMenu): List<Run> = items(menu).mapNotNull { (slot, stack) ->
        val lore = RewardChests.lore(stack)
        val state = ChestText.runState(lore) ?: return@mapNotNull null
        val name = RewardChests.plainName(stack)
        Run(slot, stack, name, ChestText.runItemFloor(name, lore), state, ChestText.openedType(lore), rerolled(stack))
    }

    /** The menu crosses out the feather once it is used. */
    private fun rerolled(stack: ItemStack): Boolean = styledLore(stack).any { line ->
        "Kismet Feather" in line.string && line.visit({ style, text -> if (style.isStrikethrough && text.isNotBlank()) Optional.of(true) else Optional.empty() }, Style.EMPTY).isPresent
    }

    private fun styledLore(stack: ItemStack): List<Component> = stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()

    /** The chests of the open run, read again from the menu. */
    fun readRun(menu: ChestMenu): List<Offer> {
        val found = items(menu).mapNotNull { (slot, stack) ->
            val type = ChestText.chestTitle(RewardChests.plainName(stack)) ?: return@mapNotNull null
            val lore = RewardChests.lore(stack)
            val lines = ChestText.contents(lore)
            val done = ChestText.isOpened(lore)
            // Once it's opened it may not say what it had
            if (done) known(type)?.let { return@mapNotNull Offer(slot, stack, it.chest, true) }
            if (lines.isEmpty()) {
                return@mapNotNull if (done) Offer(slot, stack, RewardChests.Chest(type, RewardChests.floor, 0L, false, emptyList()), true) else null
            }
            val styled = styledLore(stack)
            val drops = lines.map { line ->
                val source = styled.firstOrNull { line in it.string.replace(CODE, "") }
                val color = source?.let { nameColor(it) } ?: -1
                val r = ChestText.reward(line, color, SkyblockItems::idOf, Prices::inBazaar)
                RewardChests.Drop(r.name, r.id, r.count, color)
            }
            val cost = ChestText.cost(lore)
            Offer(slot, stack, RewardChests.Chest(type, RewardChests.floor, cost?.coins ?: 0L, cost?.key ?: false, drops), done)
        }
        // Still loading: the ones you saw before are from another run
        if (found.isEmpty()) return emptyList()
        seen.clear()
        found.forEach { seen[it.type] = it }
        return offers
    }

    /** What this chest had, if you saw it in this same run. */
    fun known(type: String): Offer? = seen[type]?.takeIf { it.chest.drops.isNotEmpty() }

    /** You are going into another run. */
    fun forget() = seen.clear()

    /** You are looking into this chest: at the end of a run that's how the others get known. */
    fun look(chest: RewardChests.Chest) {
        DropIcons.remember(chest.drops.map { it.id to it.stack })
        val before = seen[chest.type]
        seen[chest.type] = Offer(before?.slot ?: -1, before?.stack ?: ItemStack.EMPTY, chest, false)
    }

    fun opened(type: String) {
        val o = seen[type] ?: return
        seen[type] = Offer(o.slot, o.stack, o.chest, true)
    }

    private val CODE = Regex("§.")
    private val CODES = Regex("§([0-9a-f])")

    /** Color of a reward: the last one before its name, so "Enchanted Book (" and "[Lvl 1]" don't count. */
    private fun nameColor(line: Component): Int {
        var found = -1
        line.visit({ style, text ->
            if (found < 0 && text.any { it.isLetterOrDigit() } && !NOT_NAME.matches(text.trim())) found = style.color?.value ?: -1
            Optional.empty<Unit>()
        }, Style.EMPTY)
        if (found >= 0) return found
        val text = line.string.substringAfter("(").substringAfter("] ")
        val code = CODES.find(text)?.groupValues?.get(1) ?: return -1
        return dev.triplea.addons.util.StyledText.COLORS.firstOrNull { it.first.toString() == code }?.second ?: -1
    }

    private val NOT_NAME = Regex("Enchanted Book \\(?|\\[Lvl \\d+]|x[\\d,]+")
}
