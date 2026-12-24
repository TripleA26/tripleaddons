/*
 * Secret items and skulls from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/DungeonUtils.kt
 *
 * Secret items and skulls also in Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/utils/skyblock/dungeon/DungeonUtils.kt
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/events/EventDispatcher.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.map.DungeonMap
import dev.triplea.addons.event.ActionBarEvent
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.stripCodes
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents
import net.fabricmc.fabric.api.event.player.UseBlockCallback
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.SkullBlockEntity

/**
 * Which moments sound, without the game so it can be tested.
 *
 * What you do sounds at once and leaves a credit; when the counter of the room goes up later because of it, the
 * credit pays for it and nothing sounds twice.
 */
class SecretLedger {

    private val clicked = HashMap<Long, Long>()
    private val credits = ArrayDeque<Long>()
    private var lastBlock: Long? = null
    private var lastFound = -1
    private var lastTotal = -1

    fun reset() {
        clicked.clear(); credits.clear(); lastBlock = null
        lastFound = -1; lastTotal = -1
    }

    /** You clicked a secret block. True the first time. [counts] = the counter of the room goes up with it. */
    fun click(pos: Long, now: Long, counts: Boolean): Boolean {
        if (clicked.putIfAbsent(pos, now) != null) return false
        lastBlock = pos
        if (counts) credits.addLast(now)
        return true
    }

    /** The chest was locked: it can sound again when it opens. */
    fun locked(now: Long) {
        val pos = lastBlock ?: return
        val at = clicked[pos] ?: return
        if (now - at > LOCKED_MS) return
        clicked.remove(pos)
        credits.remove(at)
        lastBlock = null
    }

    /** An item you took or a bat. */
    fun got(now: Long) { credits.addLast(now) }

    /** The counter of the action bar. True when it went up and nothing had sounded for it. */
    fun counter(found: Int, total: Int, now: Long): Boolean {
        while (credits.isNotEmpty() && now - credits.first() > CREDIT_MS) credits.removeFirst()
        // Same room (same total) and more secrets. A new room only sets the starting point.
        val more = if (total == lastTotal && lastFound >= 0) found - lastFound else 0
        lastFound = found; lastTotal = total
        var unpaid = false
        repeat(more.coerceAtLeast(0)) { if (credits.removeFirstOrNull() == null) unpaid = true }
        return unpaid
    }

    private companion object {
        const val LOCKED_MS = 2_000L
        const val CREDIT_MS = 5_000L
    }
}

/** A sound when you get a secret: at the click for chests, levers and essence, and when you take an item or a bat dies. */
object SecretSound {

    private val counter = Regex("(\\d+)/(\\d+) Secrets")

    /** Owners of the heads: wither essence, and the redstone key (which isn't in the counter). */
    private val ESSENCE = setOf("2865274b-3097-394e-8149-ec629c72d850", "e0f3e929-869e-3dca-9504-54c666ee6f23")
    private const val REDSTONE_KEY = "fed95410-aba1-39df-9b95-1d4f361eb66e"

    private val ITEMS = Regex(
        "(?:Healing|Health Potion|Healing Potion) (?:VIII|8) Splash Potion|Decoy|Inflatable Jerry|Spirit Leap|Trap|" +
            "Training Weights|Defuse Kit|Dungeon Chest Key|Treasure Talisman|Revive Stone|Architect's First Draft|Secret Dye|Candycomb",
    )

    private val ledger = SecretLedger()
    private var batAt = 0L

    fun init() {
        Events.on<WorldChangeEvent> { ledger.reset() }
        Events.on<ActionBarEvent> { onActionBar(it.text) }
        Events.on<ChatEvent> { if (it.text == "That chest is locked!") ledger.locked(now()) }
        UseBlockCallback.EVENT.register { _, level, _, hit ->
            guarded { if (level.isClientSide && on()) onClick(level, hit.blockPos) }
            InteractionResult.PASS
        }
        ClientEntityEvents.ENTITY_UNLOAD.register { entity, level -> guarded { if (on()) onGone(entity, level) } }
    }

    private fun on() = AddonsConfig.data.secretChime && DungeonState.inDungeon && !DungeonState.inBoss
    private fun now() = System.currentTimeMillis()
    private fun play() = DungeonQol.playChime()

    private inline fun guarded(run: () -> Unit) {
        try {
            run()
        } catch (t: Throwable) {
            System.err.println("[TripleAddons] Secret sound: $t")
        }
    }

    private fun roomName(pos: BlockPos): String? =
        DungeonMap.roomKeyAt(pos.x + 0.5, pos.z + 0.5)?.let { DungeonMap.rooms[it]?.data?.name }

    private fun onClick(level: Level, pos: BlockPos) {
        val counts = when (level.getBlockState(pos).block) {
            Blocks.CHEST, Blocks.TRAPPED_CHEST -> if (roomName(pos) == "Three Weirdos") return else true
            Blocks.LEVER -> if (roomName(pos) == "Water Board") return else false
            Blocks.PLAYER_HEAD, Blocks.PLAYER_WALL_HEAD -> {
                val owner = (level.getBlockEntity(pos) as? SkullBlockEntity)?.ownerProfile?.partialProfile()?.id?.toString()
                if (owner in ESSENCE) true else if (owner == REDSTONE_KEY) false else return
            }
            else -> return
        }
        if (ledger.click(pos.asLong(), now(), counts)) play()
    }

    /** Called from MixinClientPacketListener, before the game empties the item that was taken. */
    @JvmStatic
    fun onTake(packet: ClientboundTakeItemEntityPacket) {
        val mc = Minecraft.getInstance()
        if (!mc.isSameThread) return
        guarded {
            if (!on() || packet.playerId != mc.player?.id) return
            val level = mc.level ?: return
            onItem(level.getEntity(packet.itemId) as? ItemEntity ?: return, level)
        }
    }

    /** An item near you disappeared without the packet that says who took it. If there was one, it's empty by now. */
    private fun onGone(entity: Entity, level: Level) {
        if (entity is ItemEntity && entity.removalReason == Entity.RemovalReason.DISCARDED) onItem(entity, level)
    }

    private fun onItem(entity: ItemEntity, level: Level) {
        val me = Minecraft.getInstance().player ?: return
        if (entity.distanceToSqr(me) > 36 || !isSecretItem(entity.item.hoverName.string)) return
        // The item that floats out of a chest you opened: the chest has already sounded
        val at = entity.blockPosition()
        for (p in BlockPos.betweenClosed(at.offset(-1, -2, -1), at.offset(1, 1, 1))) {
            val block = level.getBlockState(p).block
            if (block == Blocks.CHEST || block == Blocks.TRAPPED_CHEST) return
        }
        ledger.got(now())
        play()
    }

    fun isSecretItem(name: String): Boolean = ITEMS.matches(name.stripCodes().trim())

    /** Called from MixinClientPacketListener. */
    @JvmStatic
    fun onSound(packet: ClientboundSoundPacket) {
        if (!Minecraft.getInstance().isSameThread) return
        guarded {
            if (!on() || packet.sound.value() != SoundEvents.BAT_DEATH) return
            val now = now()
            if (now - batAt < 100) return
            batAt = now
            ledger.got(now)
            play()
        }
    }

    private fun onActionBar(text: String) {
        if (!on()) return
        val m = counter.find(text) ?: return
        val unpaid = ledger.counter(m.groupValues[1].toInt(), m.groupValues[2].toInt(), now())
        if (unpaid && AddonsConfig.data.secretChimeTeam) play()
    }
}
