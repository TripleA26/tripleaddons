/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/solvers/LividSolver.kt
 *
 * Adapted from Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/boss/LividSolver.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature

import dev.triplea.addons.Edition
import dev.triplea.addons.Extras
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.LividColor
import dev.triplea.addons.dungeon.LividPicker
import dev.triplea.addons.dungeon.LividShield
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.RunEndEvent
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.render.BossMarks
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.ServerClock
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks

/**
 * F5 / M5: which Livid is the real one. The wool of the ceiling has its color. Reads what the server already sent and
 * only changes what you see.
 */
object LividSolver {

    private val END = Regex("^\\[BOSS] \\w+ Livid: Impossible! How did you figure out which one I was\\?!$")

    /** Several blocks of the ceiling, in case one of them is broken or not loaded. */
    private val CEILING = listOf(BlockPos(5, 108, 40), BlockPos(5, 108, 43), BlockPos(6, 109, 43))

    private val WOOL: Map<Block, LividColor> by lazy {
        mapOf(
            Blocks.WOOL.white() to LividColor.WHITE, Blocks.WOOL.magenta() to LividColor.MAGENTA,
            Blocks.WOOL.red() to LividColor.RED, Blocks.WOOL.gray() to LividColor.GRAY,
            Blocks.WOOL.green() to LividColor.GREEN, Blocks.WOOL.lime() to LividColor.LIME,
            Blocks.WOOL.blue() to LividColor.BLUE, Blocks.WOOL.purple() to LividColor.PURPLE,
            Blocks.WOOL.yellow() to LividColor.YELLOW,
        )
    }

    private val d get() = AddonsConfig.data
    private val picker = LividPicker()
    private val shield = LividShield()

    private var done = false
    private var color: LividColor? = null
    private var real: Player? = null
    private var health: String? = null

    fun init() {
        Events.on<WorldChangeEvent> { reset() }
        Events.on<RunEndEvent> { finish() }
        Events.on<ChatEvent> { onChat(it.text) }
        Events.on<TickEvent> { onTick(it.mc) }
        HudManager.register(LividTimerHud)
    }

    private fun reset() {
        finish()
        done = false
        picker.reset()
    }

    /** The fight is over: everything looks normal again. */
    private fun finish() {
        done = true
        shield.reset()
        color = null
        real = null
        health = null
        BossMarks.set("livid", emptyList())
        BossMarks.hide(emptySet())
    }

    private fun here() = DungeonState.inDungeon && DungeonState.floor == 5 && DungeonState.inBoss

    private fun onChat(line: String) {
        if (!DungeonState.inDungeon || DungeonState.floor != 5) return
        shield.chat(line, ServerClock.time())
        if (END.matches(line)) finish()
    }

    private fun onTick(mc: Minecraft) {
        val level = mc.level
        if (level == null || done || !d.lividSolver || !here()) {
            if (real != null) { real = null; color = null; health = null; BossMarks.set("livid", emptyList()); BossMarks.hide(emptySet()) }
            return
        }
        val livids = level.players().filter { LividColor.ofEntity(it.gameProfile.name) != null }
        val now = picker.pick(ceiling(level), livids.size)
        val found = now?.let { c -> livids.firstOrNull { it.gameProfile.name == c.entityName && !it.isRemoved } }
        if (found != null) color = now
        real = found
        health = null
        if (found == null) {
            BossMarks.set("livid", emptyList())
            BossMarks.hide(emptySet())
            return
        }

        val hide = HashSet<Int>()
        var nameTag = -1
        for (e in level.entitiesForRendering()) {
            if (e !is ArmorStand) continue
            val name = e.customName ?: continue
            val text = name.string
            if ("Livid" !in text) continue
            val rgb = colorOf(name) ?: continue
            if (rgb == now.rgb) LividColor.healthIn(text)?.let { health = it; nameTag = e.id }
            else if (LividColor.entries.any { it.rgb == rgb }) hide.add(e.id)
        }
        livids.forEach { if (it !== found) hide.add(it.id) }
        if (!d.lividHideWrong) hide.clear()
        val label = health?.takeIf { d.lividHealth }?.let { "§${now.code}§l$it§c❤" }
        if (label != null && Edition.shows(found, Extras.Mob.BOSS)) hide.add(nameTag) // it says the same, smaller
        BossMarks.hide(hide)
        BossMarks.set("livid", listOf(BossMarks.Mark(found, now.rgb, outline = d.lividOutline, line = d.lividLine, label = label, labelSize = d.lividHealthSize)))
    }

    /** Ticks until he can be hurt, or null. */
    fun invincible(): Double? = if (here()) shield.left(ServerClock.time()) else null

    private fun ceiling(level: ClientLevel): LividColor? = CEILING.firstNotNullOfOrNull { WOOL[level.getBlockState(it).block] }

    private val CODES = Regex("§([0-9a-fA-F])[^§]*(?:§[lLrR])*Livid")

    /** Color of the word "Livid" in a name tag. */
    private fun colorOf(name: Component): Int? {
        CODES.find(name.string)?.let { m -> return LividColor.entries.firstOrNull { it.code == m.groupValues[1][0].lowercaseChar() }?.rgb }
        return name.toFlatList().firstOrNull { "Livid" in it.string }?.style?.color?.value
    }

    /** `/ta livid` */
    fun debug(): List<String> {
        val level = Minecraft.getInstance().level ?: return listOf("No world loaded.")
        val out = arrayListOf("Livid: on=${d.lividSolver} F5 boss=${here()} done=$done color=$color invincible=${invincible()?.toInt()} real=${real?.gameProfile?.name}")
        CEILING.forEach { out.add("ceiling ${it.x} ${it.y} ${it.z}: ${level.getBlockState(it).block.name.string}") }
        level.players().filter { "Livid" in it.gameProfile.name }.forEach { out.add("player \"${it.gameProfile.name}\" ${it.blockPosition().toShortString()}") }
        level.entitiesForRendering().filter { it is ArmorStand && "Livid" in (it.customName?.string ?: "") }
            .forEach { e: Entity -> out.add("name \"${e.customName?.string}\" color=${e.customName?.let(::colorOf)?.let { Integer.toHexString(it) }}") }
        return out
    }
}

/** The time until Livid can be hurt. It goes away when he can. */
object LividTimerHud : HudElement("livid_timer", "Livid invincibility", 0.5f, 0.55f) {

    private const val SOON = 60.0

    override val centerAnchored: Boolean get() = true
    override val background: Boolean get() = false
    override val defaultScale: Float get() = 1.5f

    override fun isEnabled() = AddonsConfig.data.lividTimer
    override fun shouldShow() = isEnabled() && LividSolver.invincible() != null

    override fun lines(example: Boolean): List<String> {
        val left = LividSolver.invincible() ?: if (example) 124.0 else return emptyList()
        return listOf("§7Livid " + (if (left <= SOON) "§a" else "§f") + BossTimers.format(left))
    }
}
