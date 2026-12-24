package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.DungeonState
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.item.Items
import net.minecraft.world.phys.AABB
import java.util.Locale

/**
 * M7 P5: how long the Ice Spray debuff lasts on each dragon.
 *
 * Ice Spray freezes a mob for 5 seconds and makes it take 10% more damage (wiki). While a mob is frozen Hypixel puts
 * armor stands with packed ice around its head, so that is what we look for: a packed ice armor stand next to a dragon
 * = the dragon was sprayed.
 *
 *  - new ice stand next to the dragon -> the debuff starts (or restarts, if someone sprays again) with 5 s.
 *  - all ice stands gone -> the debuff is over, even if the 5 s have not run out yet.
 *
 * Only shown to Healer and Tank, the classes that debuff. Only reads entities the client already sees. Nothing is sent to the server.
 */
object IceSprayTimer : HudElement("ice_spray", "Dragon debuff", 0.40f, 0.62f) {

    override fun isEnabled() = AddonsConfig.data.iceSprayTimer


    /** Just the text over the game, no dark box (like the dragon spawn timer). */
    override val background: Boolean get() = false

    /** Freeze / +10% damage duration of Ice Spray, in ticks. */
    private const val DEBUFF_TICKS = 100

    /** An ice stand counts for a dragon up to this far away (blocks). */
    private const val ICE_RANGE = 8.0

    /** Right after a spray the stands may take a moment to show up: don't end the debuff before this. */
    private const val GRACE_TICKS = 10

    /** The dragon area of the M7 boss room, with some margin. */
    private val ARENA = AABB(0.0, 0.0, 40.0, 112.0, 60.0, 145.0)

    enum class Color(val label: String, val code: String, val x: Double, val z: Double) {
        RED("Red", "§c", 27.0, 59.0),
        ORANGE("Orange", "§6", 85.0, 56.0),
        GREEN("Green", "§a", 27.0, 94.0),
        BLUE("Blue", "§b", 84.0, 94.0),
        PURPLE("Purple", "§5", 56.0, 125.0);

        companion object {
            /** The dragon's color is the statue it spawned at: the closest spawn point when we first see it. */
            fun nearest(x: Double, z: Double): Color =
                entries.minBy { (it.x - x) * (it.x - x) + (it.z - z) * (it.z - z) }
        }
    }

    private class Tracked(val color: Color, val seenAt: Long) {
        /** Ticks after the dragon appeared when it was first sprayed. */
        var firstSprayAfter: Long? = null
        var sprays = 0
        var lastSprayAt = 0L
        var debuffEnd = 0L
        val seenIce = HashSet<Int>()
    }

    private val dragons = LinkedHashMap<Int, Tracked>()
    private var now = 0L

    fun init() {
        HudManager.register(this)
        Events.on<TickEvent> { onTick(it) }
        Events.on<WorldChangeEvent> { dragons.clear() }
    }

    private fun onTick(e: TickEvent) {
        now++
        val level = e.mc.level
        val wanted = AddonsConfig.data.iceSprayTimer || AddonsConfig.data.iceSprayChat
        if (level == null || !wanted || !DungeonState.inDungeon) {
            dragons.clear()
            return
        }
        update(level)
    }

    private fun update(level: ClientLevel) {
        val alive = level.getEntitiesOfClass(EnderDragon::class.java, ARENA) { !it.isRemoved && it.isAlive && it.health > 0f }
        dragons.keys.retainAll(alive.mapTo(HashSet()) { it.id })
        if (alive.isEmpty()) return

        for (dragon in alive) {
            dragons.getOrPut(dragon.id) { Tracked(Color.nearest(dragon.x, dragon.z), now) }
        }

        // Every ice stand goes to the closest dragon only, so two dragons next to each other don't share a spray
        val search = alive.fold(alive.first().boundingBox) { box, d -> box.minmax(d.boundingBox) }.inflate(ICE_RANGE)
        val iceByDragon = HashMap<Int, MutableList<ArmorStand>>()
        for (stand in level.getEntitiesOfClass(ArmorStand::class.java, search) { !it.isRemoved && hasPackedIce(it) }) {
            val closest = alive.minBy { it.distanceToSqr(stand) }
            if (closest.distanceTo(stand) <= ICE_RANGE) iceByDragon.getOrPut(closest.id) { ArrayList() }.add(stand)
        }

        for (dragon in alive) {
            val t = dragons[dragon.id] ?: continue
            val ice = iceByDragon[dragon.id].orEmpty()
            val fresh = ice.filter { it.id !in t.seenIce }
            if (fresh.isNotEmpty()) {
                fresh.forEach { t.seenIce.add(it.id) }
                // Several stands appear for one spray: only count it as a new spray once the previous one is a bit old
                if (now - t.lastSprayAt > GRACE_TICKS || t.sprays == 0) onSpray(t)
            } else if (ice.isEmpty() && t.debuffEnd > now && now - t.lastSprayAt > GRACE_TICKS) {
                t.debuffEnd = now // the ice is gone: so is the freeze
            }
        }
    }

    private fun onSpray(t: Tracked) {
        t.sprays++
        t.lastSprayAt = now
        t.debuffEnd = now + DEBUFF_TICKS
        if (t.firstSprayAfter == null) {
            val after = now - t.seenAt
            t.firstSprayAfter = after
            if (AddonsConfig.data.iceSprayChat && DragonSpawnTimer.isDebuffer()) {
                Chat.line("${t.color.code}${t.color.label} dragon §bsprayed §f${seconds(after)}s §7after spawning.")
            }
        }
    }

    private fun hasPackedIce(stand: ArmorStand) =
        EquipmentSlot.entries.any { stand.getItemBySlot(it).`is`(Items.PACKED_ICE) }

    private fun seconds(ticks: Long) = String.format(Locale.ROOT, "%.2f", ticks / 20.0)

    // ---- HUD ----

    /** Only while a debuff is running: once it is over the dragon leaves the HUD. */
    override fun shouldShow() = AddonsConfig.data.iceSprayTimer && DragonSpawnTimer.isDebuffer() && dragons.values.any { it.debuffEnd > now }

    override fun lines(example: Boolean): List<String> {
        val active = dragons.values.filter { it.debuffEnd > now }
        if (active.isEmpty()) return if (example) listOf("§5Purple §b❄ 3.4s") else emptyList()
        return active.map { t ->
            val left = t.debuffEnd - now
            "${t.color.code}${t.color.label} ${timeColor(left)}❄ ${String.format(Locale.ROOT, "%.1f", left / 20.0)}s"
        }
    }

    private fun timeColor(left: Long) = when {
        left > 60 -> "§b"
        left > 20 -> "§e"
        else -> "§c"
    }
}
