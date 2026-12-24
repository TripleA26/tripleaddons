/*
 * Positions of the ring of blocks from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/F4Features.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.BearClock
import dev.triplea.addons.dungeon.ThornHits
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.RunEndEvent
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.mixin.BossHealthOverlayAccessor
import dev.triplea.addons.render.BossMarks
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.ServerClock
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.monster.Ghast
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import java.util.Locale
import kotlin.math.max

/**
 * F4 / M4: kills left for the Spirit Bear, when it appears, and where the Spirit Bow is or who has it. Reads what the
 * server already sent and only changes what you see.
 */
object ThornHelper {

    private const val RING_Y = 77

    /** The ring that counts the kills, as x and z: 25 blocks in F4 and 30 in M4. */
    private val RING_F4 = ring(
        -3, 33, -9, 31, -16, 26, -20, 20, -23, 13, -24, 6, -24, 0, -22, -7, -18, -13, -12, -19, -5, -22, 1, -24, 8, -24,
        14, -23, 21, -19, 27, -14, 31, -8, 33, -1, 34, 5, 33, 12, 31, 19, 27, 25, 20, 30, 14, 33, 7, 34,
    )
    private val RING_M4 = ring(
        -2, 33, -7, 32, -13, 28, -17, 24, -21, 18, -23, 13, -24, 7, -24, 2, -23, -4, -21, -9, -17, -14, -12, -19, -6, -22,
        -1, -23, 5, -24, 10, -24, 16, -22, 21, -19, 27, -15, 30, -10, 32, -5, 34, 1, 34, 7, 33, 12, 31, 18, 28, 23, 23, 28,
        18, 31, 12, 33, 7, 34,
    )

    private fun ring(vararg xz: Int): List<BlockPos> = xz.toList().chunked(2).map { (x, z) -> BlockPos(x, RING_Y, z) }

    private val d get() = AddonsConfig.data
    private val clock = BearClock()

    private var serverTick = 0
    private var done = false

    /** Lanterns lit, or -1 when the ring isn't loaded. */
    private var lit = -1
    private var total = 25
    private var bears: List<Player> = emptyList()
    private val seenBears = HashSet<Int>()

    private val hits = ThornHits()
    private var bow: ArmorStand? = null
    private val seenBows = HashSet<Int>()
    private var holder: Player? = null

    fun init() {
        Events.on<WorldChangeEvent> { reset() }
        Events.on<RunEndEvent> { done = true; clear() }
        Events.on<TickEvent> { onTick(it.mc) }
        ServerClock.onTick { serverTick++ }
        HudManager.register(ThornHud)
    }

    private fun reset() {
        done = false
        clear()
        clock.reset()
        hits.reset()
        seenBears.clear()
        seenBows.clear()
    }

    private fun clear() {
        lit = -1
        bears = emptyList()
        bow = null
        holder = null
        BossMarks.set("thorn", emptyList())
    }

    private fun here() = DungeonState.inDungeon && DungeonState.floor == 4 && DungeonState.inBoss

    private fun onTick(mc: Minecraft) {
        val level = mc.level
        if (level == null || done || !d.thornHelper || !here()) {
            if (lit >= 0 || bears.isNotEmpty() || bow != null || holder != null) clear()
            return
        }
        readRing(level)

        var thorn: Ghast? = null
        var floorBow: ArmorStand? = null
        for (e in level.entitiesForRendering()) when (e) {
            is Ghast -> thorn = e
            is ArmorStand -> if (e.getItemBySlot(EquipmentSlot.MAINHAND).`is`(Items.BOW)) floorBow = e
        }
        val players = level.players()
        bears = players.filter { isBear(it) && !it.isRemoved && it.deathTime == 0 }
        holder = players.firstOrNull { !isBear(it) && hasBow(it, it === mc.player) }

        val newBear = bears.count { seenBears.add(it.id) } > 0
        clock.delay = d.thornBearTicks
        if (lit >= 0 && clock.update(serverTick, lit, total, newBear)) {
            d.thornBearTicks = clock.delay
            AddonsConfig.save()
        }
        bossBar(mc)?.let {
            if (hits.update(it, DungeonState.master) && d.thornLastBear) BossAlert.show("&d&lLast bear", d.thornSound)
        }

        bow = floorBow
        if (floorBow != null && seenBows.add(floorBow.id) && d.thornBowAlert) {
            BossAlert.show(d.thornBowText.ifBlank { "&b&lSpirit Bow" }, d.thornSound)
        }

        val marks = ArrayList<BossMarks.Mark>()
        if (d.thornOutline) thorn?.let { marks.add(BossMarks.Mark(it, d.thornColor and 0xFFFFFF)) }
        if (d.thornBears) bears.forEach { marks.add(BossMarks.Mark(it, d.thornBearColor and 0xFFFFFF)) }
        if (d.thornBow) floorBow?.let { marks.add(BossMarks.Mark(it, d.thornBowColor and 0xFFFFFF, outline = false, box = true, line = d.thornBowLine, mob = false)) }
        BossMarks.set("thorn", marks)
    }

    /** How full Thorn's boss bar is, from 0 to 1. */
    private fun bossBar(mc: Minecraft): Float? =
        (mc.gui.hud.bossOverlay as BossHealthOverlayAccessor).`tripleAddons$events`().values
            .firstOrNull { "Thorn" in it.name.string }?.progress

    private fun readRing(level: ClientLevel) {
        val ring = if (DungeonState.master) RING_M4 else RING_F4
        total = ring.size
        var lanterns = 0
        var coal = 0
        for (pos in ring) when (level.getBlockState(pos).block) {
            Blocks.SEA_LANTERN -> lanterns++
            Blocks.COAL_BLOCK -> coal++
        }
        // Part of it isn't loaded: a wrong count would look like the bear is far
        lit = if (lanterns + coal == total) lanterns else -1
    }

    private fun isBear(p: Player) = p.gameProfile.name.startsWith("Spirit Bear", ignoreCase = true)
    private fun isBow(stack: ItemStack) = stack.`is`(Items.BOW) && "Spirit Bow" in stack.hoverName.string

    /** Yours counts from any slot of the hotbar; of the others you only see what they hold. */
    private fun hasBow(p: Player, you: Boolean) =
        if (you) (0..8).any { isBow(p.inventory.getItem(it)) } else isBow(p.mainHandItem)

    fun status(): List<String> {
        if (!d.thornHelper || !here() || done) return emptyList()
        val me = Minecraft.getInstance().player ?: return emptyList()
        fun away(e: Entity) = "§7${me.distanceTo(e).toInt()}m"
        val left = clock.left(serverTick)
        val out = ArrayList<String>()
        when {
            bears.isNotEmpty() -> out.add((if (bears.size > 1) "§d${bears.size} bears " else "§dBear ") + away(bears.minBy { me.distanceToSqr(it) }))
            left != null -> out.add("§dBear §f" + String.format(Locale.ROOT, "%.1f", max(0.0, left - ServerClock.ahead()) / 20))
            lit >= 0 -> out.add("§7Bear §f$lit§7/$total")
        }
        val h = holder
        val b = bow
        if (h != null) out.add("§bBow §f" + if (h === me) "You" else h.gameProfile.name)
        else if (b != null) out.add("§bBow " + away(b))
        return out
    }

    /** `/ta thorn` */
    fun debug(): List<String> {
        val level = Minecraft.getInstance().level ?: return listOf("No world loaded.")
        val out = arrayListOf(
            "Thorn: on=${d.thornHelper} F4 boss=${here()} done=$done ring=$lit/$total bears=${bears.size} left=${clock.left(serverTick)} delay=${d.thornBearTicks}",
            "boss bar=${bossBar(Minecraft.getInstance())} hits left=${hits.left}",
            "bow on the floor=${bow != null} holder=${holder?.gameProfile?.name}",
        )
        val ring = if (DungeonState.master) RING_M4 else RING_F4
        out.add("ring blocks: " + ring.groupingBy { level.getBlockState(it).block.name.string }.eachCount())
        level.entitiesForRendering().filterIsInstance<ArmorStand>().filter { !it.mainHandItem.isEmpty }.take(5)
            .forEach { out.add("armor stand with \"${it.mainHandItem.hoverName.string}\" ${it.blockPosition().toShortString()}") }
        level.players().filter { it.uuid.version() != 4 }.take(8).forEach { out.add("npc \"${it.gameProfile.name}\"") }
        return out
    }
}

/** Kills or time left for the bear, and the Spirit Bow. */
object ThornHud : HudElement("thorn", "Thorn", 0.5f, 0.6f) {
    override val centerAnchored: Boolean get() = true
    override fun isEnabled() = AddonsConfig.data.thornHelper && AddonsConfig.data.thornHud
    override fun shouldShow() = isEnabled() && ThornHelper.status().isNotEmpty()
    override fun lines(example: Boolean) = if (example) listOf("§7Bear §f18§7/25", "§bBow §712m") else ThornHelper.status()
}
