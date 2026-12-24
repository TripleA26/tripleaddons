/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/TerracottaTimer.kt
 *
 * Adapted from Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/boss/TerracottaTimer.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.ReviveTimers
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.RunEndEvent
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.render.BossMarks
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.ServerClock
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.FlowerPotBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import java.util.Locale

/** F6 / M6: the time until each dead terracotta comes back, over the place where it died. Only on your screen. */
object TerracottaTimer {

    private const val PHASE_END = "[BOSS] Sadan: ENOUGH!"
    private const val SOON_TICKS = 60

    private val d get() = AddonsConfig.data
    private val timers = ReviveTimers<BlockPos>()
    private var serverTick = 0
    private var over = false
    private var lastTook = -1

    fun init() {
        Events.on<WorldChangeEvent> { over = false; lastTook = -1; timers.clear() }
        Events.on<RunEndEvent> { finish() }
        Events.on<ChatEvent> { if (it.text == PHASE_END && DungeonState.floor == 6) finish() }
        ServerClock.onTick { serverTick++; timers.dropLate(serverTick, reviveTicks()) }
        Events.on<TickEvent> { if (timers.pots.isNotEmpty()) logRevived(it.mc) }
        BossMarks.labels(::labels)
    }

    /** Something that has just appeared over a pot is the terracotta coming back: written down to check the time. */
    private fun logRevived(mc: Minecraft) {
        val level = mc.level ?: return
        for (p in level.players()) {
            if (p === mc.player || p.tickCount != 1) continue
            val pot = timers.pots.firstOrNull { it.distToCenterSqr(p.x, p.y, p.z) < 4 } ?: continue
            val waited = (reviveTicks() - timers.left(pot, serverTick, reviveTicks())).toInt()
            if (waited > 20) log("\"${p.gameProfile.name}\" appeared at ${pot.toShortString()} after $waited ticks")
        }
    }

    private fun log(line: String) = println("[TripleAddons] terracotta: $line")

    private fun finish() {
        over = true
        timers.clear()
    }

    private fun here() = DungeonState.inDungeon && DungeonState.floor == 6 && DungeonState.inBoss

    private fun usual() = if (DungeonState.master) ReviveTimers.MASTER else ReviveTimers.FLOOR

    private fun reviveTicks(): Float =
        ReviveTimers.known(if (DungeonState.master) d.terracottaTicksMaster else d.terracottaTicks, usual())

    /** Called from MixinClientLevel, before the block changes. */
    @JvmStatic
    fun onBlockUpdate(pos: BlockPos, state: BlockState) {
        if (over || !here() || !Minecraft.getInstance().isSameThread) return
        if (state.block is FlowerPotBlock) {
            if (timers.died(pos.immutable(), serverTick, reviveTicks())) log("pot at ${pos.toShortString()}")
            return
        }
        val known = reviveTicks()
        val took = timers.potGone(pos, serverTick, known) ?: return
        lastTook = took
        log("pot at ${pos.toShortString()} gone after $took ticks (expected ${known.toInt()})")
        val now = ReviveTimers.learn(known, took, usual())
        if (now == known) return
        if (DungeonState.master) d.terracottaTicksMaster = now else d.terracottaTicks = now
        AddonsConfig.save()
    }

    private fun labels(): List<BossMarks.Label> {
        if (!d.terracottaTimer || timers.pots.isEmpty() || !here()) return emptyList()
        val total = reviveTicks()
        val ahead = ServerClock.ahead()
        return timers.pots.mapNotNull { pot ->
            val left = timers.left(pot, serverTick, total) - ahead
            if (left <= 0) return@mapNotNull null
            val rgb = if (left <= SOON_TICKS) d.terracottaSoonColor else d.terracottaColor
            BossMarks.Label(Vec3(pot.x + 0.5, pot.y + 0.8, pot.z + 0.5), String.format(Locale.ROOT, "%.1f", left / 20), rgb and 0xFFFFFF, d.terracottaSize)
        }
    }

    /** `/ta terracotta` */
    fun debug(): List<String> = listOf(
        "Terracotta: on=${d.terracottaTimer} F6 boss=${here()} over=$over waiting=${timers.pots.size}",
        "revive time=${reviveTicks()} ticks, last one took $lastTook, learned F6=${d.terracottaTicks} M6=${d.terracottaTicksMaster}",
    )
}
