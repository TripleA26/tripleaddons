package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.stripCodes
import net.minecraft.client.Minecraft
import net.minecraft.network.protocol.game.ClientboundTabListPacket

/**
 * Dungeon blessings (Power, Life, Wisdom, Stone, Time) from the tab list footer, where Hypixel lists them as
 * "Blessing of Power XI". HUD movable in /ta hud.
 */
object Blessings : HudElement("blessings", "Blessings", 0.01f, 0.52f) {

    override fun isEnabled() = AddonsConfig.data.blessingsHud


    enum class Kind(val label: String, val color: String) {
        POWER("Power", "§c"), TIME("Time", "§e"), LIFE("Life", "§a"), WISDOM("Wisdom", "§b"), STONE("Stone", "§7")
    }

    private val levels = IntArray(Kind.entries.size)
    private val re = Regex("Blessing of (Power|Life|Wisdom|Stone|Time) ([IVXLC]+)")

    fun init() {
        HudManager.register(this)
        Events.on<WorldChangeEvent> { levels.fill(0) }
    }

    @JvmStatic
    fun onTabList(packet: ClientboundTabListPacket) {
        if (!Minecraft.getInstance().isSameThread) return
        if (!DungeonState.inDungeon) return
        val text = packet.footer().string.stripCodes()
        val seen = IntArray(levels.size)
        for (m in re.findAll(text)) {
            val k = Kind.entries.firstOrNull { it.label == m.groupValues[1] } ?: continue
            seen[k.ordinal] = roman(m.groupValues[2])
        }
        // The footer always lists every blessing you have; an empty footer (between packets) keeps the last values
        if (seen.any { it > 0 }) seen.copyInto(levels)
    }

    private fun roman(s: String): Int {
        val v = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100)
        var total = 0
        for (i in s.indices) {
            val cur = v[s[i]] ?: 0
            val next = if (i + 1 < s.length) v[s[i + 1]] ?: 0 else 0
            total += if (cur < next) -cur else cur
        }
        return total
    }

    override fun shouldShow() = AddonsConfig.data.blessingsHud && DungeonState.inDungeon && levels.any { it > 0 }

    override fun lines(example: Boolean): List<String> {
        val vals = if (example) intArrayOf(11, 5, 7, 4, 3) else levels
        val parts = Kind.entries.filter { vals[it.ordinal] > 0 }.map { "§7${it.label} ${it.color}${vals[it.ordinal]}" }
        if (parts.isEmpty()) return emptyList()
        return if (AddonsConfig.data.blessingsCompact) listOf(parts.joinToString("  ")) else parts
    }
}
