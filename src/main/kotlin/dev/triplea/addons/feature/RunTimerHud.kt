package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.util.DungeonState

/** Small HUD: floor (F/M), run time and what part of the run you are in. Movable with /ta hud. */
object RunTimerHud : HudElement("run_timer", "Run timer", 0.01f, 0.30f) {

    override fun isEnabled() = AddonsConfig.data.runTimerHud


    fun init() = HudManager.register(this)

    override fun shouldShow() = AddonsConfig.data.runTimerHud && DungeonState.inDungeon && DungeonRun.floor != null

    override fun lines(example: Boolean): List<String> {
        val floor = DungeonRun.floor
        if (floor == null || DungeonRun.state == DungeonRun.State.IDLE) {
            return if (example) listOf("§b§lM7 §f5:12.4", "§7Storm") else emptyList()
        }
        val color = if (floor.master) "§c" else "§b"
        val partial = if (DungeonRun.partial) " §8(late join)" else ""
        return listOf(
            "$color§l${floor.id} §f${DungeonRun.formatTime(DungeonRun.elapsedMs)}$partial",
            "§7${DungeonRun.currentLabel}",
        )
    }
}
