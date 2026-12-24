package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.Prices
import dev.triplea.addons.data.ProfitTotals
import dev.triplea.addons.dungeon.RewardChests
import dev.triplea.addons.event.ChestOpenedEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.util.Chat
import net.minecraft.client.Minecraft
import java.util.Locale

/**
 * Good drops from the dungeon reward chests, posted to your Discord webhook and shown in your chat.
 *
 * When you open a chest (see [RewardChests]) and its profit is over your limit, or it has a rare drop and "Rare drops
 * always count" is on, one message goes to the webhook and a line to your chat.
 */
object ChestDrops {

    /** Always worth a message, whatever the price: the drops people care about in F7/M7 (and a few more). */
    val NOTABLE = setOf(
        "NECRON_HANDLE", "IMPLOSION_SCROLL", "SHADOW_WARP_SCROLL", "WITHER_SHIELD_SCROLL",
        "FIRST_MASTER_STAR", "SECOND_MASTER_STAR", "THIRD_MASTER_STAR", "FOURTH_MASTER_STAR", "FIFTH_MASTER_STAR",
        "DARK_CLAYMORE", "GIANTS_SWORD", "SHADOW_FURY", "SHADOW_ASSASSIN_CHESTPLATE",
        "NECRON_DYE", "LIVID_DYE", "DYE_NECRON", "DYE_LIVID", "MASTER_SKULL_TIER_5",
        "AUTO_RECOMBOBULATOR",
    )

    fun init() {
        Events.on<ChestOpenedEvent> { if (AddonsConfig.data.dropWebhook || AddonsConfig.data.dropChat) report(it.chest) }
    }

    private fun report(s: RewardChests.Chest) {
        val profit = s.drops.sumOf { it.value } - s.coins - (if (s.key) Prices.cost(ProfitTotals.KEY) ?: 0L else 0L)
        val d = AddonsConfig.data
        val notable = s.drops.filter { it.id in NOTABLE }
        val bigProfit = profit >= d.dropMinProfitM.coerceAtLeast(1) * 1_000_000L
        // Only the profit counts, unless you turned on "Rare drops always count"
        if (!bigProfit && !(d.dropRareAlways && notable.isNotEmpty())) return
        val floor = s.floor
        val best = s.drops.sortedByDescending { it.value }.filter { it.value >= 1_000_000 || it.id in NOTABLE }.take(4)
        val items = ((if (d.dropRareAlways) notable else emptyList()) + best).distinctBy { it.id }.joinToString(", ") { "${it.name}${if (it.value > 0) " (${fmt(it.value)})" else ""}" }
        val where = if (floor != null) " ($floor)" else ""
        val text = "${Minecraft.getInstance().user.name} opened a ${s.type} Chest$where: $items. Profit ${fmt(profit)}"
        if (d.dropChat) Chat.line("§6Drop! §f${s.type} Chest$where§7: §e$items §7· profit §a${fmt(profit)}")
        if (d.dropWebhook) Webhook.drop(text)
    }

    fun fmt(v: Long): String {
        val a = kotlin.math.abs(v)
        val sign = if (v < 0) "-" else ""
        return sign + when {
            a >= 999_950_000 -> String.format(Locale.ROOT, "%.2fB", a / 1e9)
            a >= 999_500 -> String.format(Locale.ROOT, "%.1fM", a / 1e6)
            a >= 1_000 -> String.format(Locale.ROOT, "%.0fk", a / 1e3)
            else -> a.toString()
        }
    }

    /** `/ta drops test`: pretends you opened a chest with a Handle, to try the webhook. */
    fun test() {
        Prices.ensureStarted()
        report(RewardChests.Chest("Bedrock", "M7", 4_000_000, false, listOf(RewardChests.Drop("Necron's Handle", "NECRON_HANDLE", 1))))
        if (!AddonsConfig.data.dropChat && !AddonsConfig.data.dropWebhook) Chat.info("Chest drops are off (Dungeons tab).")
        if (!Prices.ready) Chat.info("§7Prices are still downloading, the value may show as 0.")
    }
}
