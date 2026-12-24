package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.Relic
import dev.triplea.addons.dungeon.RelicRace
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.RunEndEvent
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.render.BossMarks
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.ServerClock
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.phys.Vec3
import java.util.Locale

/**
 * M7: when the relics appear, where they are, the cauldron of the one you carry and how long you took to place it.
 * It only shows things: picking up, turning and placing are yours.
 */
object KingRelic {

    private const val NECRON_HURT = "[BOSS] Necron: ARGH!"

    private val d get() = AddonsConfig.data
    private val race = RelicRace()
    private var necronHurt = false
    private var spawned = false
    private var held: Relic? = null
    private val logged = HashSet<Relic>()

    fun init() {
        Events.on<WorldChangeEvent> { reset() }
        Events.on<RunEndEvent> { reset() }
        Events.on<ChatEvent> { onChat(it.text) }
        Events.on<TickEvent> { onTick(it.mc) }
        BossMarks.labels(::labels)
    }

    private fun reset() {
        race.reset()
        necronHurt = false
        spawned = false
        logged.clear()
        clearMarks()
    }

    private fun clearMarks() {
        held = null
        BossMarks.set("relic", emptyList())
        BossMarks.setSpots("relic", emptyList())
    }

    private fun here() = DungeonState.inDungeon && DungeonState.floor == 7 && DungeonState.master && DungeonState.inBoss

    private fun now() = ServerClock.world.count

    private fun onChat(line: String) {
        if (!here()) return
        if (line == NECRON_HURT) necronHurt = true
        race.chat(line, now())
    }

    /** Called from MixinClientPacketListener. Necron's death has its own sound, a moment before he talks. */
    @JvmStatic
    fun onSound(packet: ClientboundSoundPacket) {
        if (!necronHurt || race.spawnAt >= 0 || !Minecraft.getInstance().isSameThread) return
        if (packet.sound.value() != SoundEvents.WITHER_HURT || packet.volume != 15f || packet.pitch != 1f) return
        race.necronDied(now())
        println("[TripleAddons] relics: Necron died, relics in ${RelicRace.SPAWN_TICKS} ticks")
    }

    private fun onTick(mc: Minecraft) {
        val level = mc.level
        val player = mc.player
        if (!d.kingRelic || !necronHurt || race.done || level == null || player == null || !here()) {
            clearMarks()
            return
        }
        if (!spawned && race.spawnAt >= 0 && now() >= race.spawnAt) {
            spawned = true
            if (d.relicSpawnChat) Chat.info("§dRelics are out")
            if (d.relicSound) DungeonQol.playSound(1, 100)
        }
        held = (0..8).firstNotNullOfOrNull { Relic.of(player.inventory.getItem(it).hoverName.string) }

        val marks = ArrayList<BossMarks.Mark>()
        for (e in level.entitiesForRendering()) {
            if (e !is ArmorStand) continue
            val relic = Relic.of(e.getItemBySlot(EquipmentSlot.HEAD).hoverName.string) ?: continue
            if (relic.atCauldron(e.x, e.z)) {
                race.placed(relic, now())?.let(::onPlaced)
                continue
            }
            if (race.picked(relic)) continue
            if (logged.add(relic)) println("[TripleAddons] relics: ${relic.label} at ${e.blockPosition().toShortString()}")
            if (d.relicPlaces && held == null) marks.add(BossMarks.Mark(e, relic.rgb, outline = false, box = true, mob = false))
        }
        BossMarks.set("relic", marks)

        val spots = ArrayList<BossMarks.Spot>()
        val h = held
        if (h != null && d.relicCauldron) spots.add(BossMarks.Spot(pos(h.cauldron), h.rgb, d.relicLine))
        BossMarks.setSpots("relic", spots)
    }

    private fun pos(p: Triple<Int, Int, Int>) = BlockPos(p.first, p.second, p.third)

    private fun onPlaced(e: RelicRace.Entry) {
        val name = "§${e.relic.code}${e.relic.label}"
        if (e.player == Minecraft.getInstance().user.name) {
            val best = d.relicBest[e.relic.name]
            val record = best == null || e.took < best
            if (record) {
                d.relicBest[e.relic.name] = e.took
                AddonsConfig.save()
            }
            if (d.relicChat) {
                val pickup = race.pickupDelay(e)?.let { " §8· §7picked up after §f${secs(it)}" } ?: ""
                val pb = if (record) " §8· §d§lPB" + (if (best != null) " §7(before ${secs(best)})" else "") else " §8· §7PB ${secs(best)}"
                Chat.info("$name §7relic placed in §f${secs(e.took)}$pickup$pb")
            }
        }
        if (race.done && d.relicTeam) {
            Chat.info("§lRelics")
            race.all.forEach { Chat.line("§${it.relic.code}${it.relic.label} §f${it.player} §7${secs(it.took)}") }
        }
    }

    private fun secs(ticks: Int) = String.format(Locale.ROOT, "%.2fs", ticks / 20.0)

    /** The name over your cauldron. */
    private fun labels(): List<BossMarks.Label> {
        val h = held
        if (!d.kingRelic || h == null || !d.relicCauldron) return emptyList()
        val (x, y, z) = h.cauldron
        return listOf(BossMarks.Label(Vec3(x + 0.5, y + 1.2, z + 0.5), h.label, h.rgb, 100))
    }

    /** `/ta relic` */
    fun debug(): List<String> {
        val out = arrayListOf(
            "Relics: on=${d.kingRelic} M7 boss=${here()} necron hurt=$necronHurt spawn at=${race.spawnAt} now=${now()} holding=${held?.label}",
            "picked: " + race.all.joinToString { "${it.relic.label} ${it.player}" + if (it.placedAt >= 0) " ${secs(it.took)}" else "" }.ifEmpty { "none" },
            "PB: " + Relic.entries.mapNotNull { r -> d.relicBest[r.name]?.let { "${r.label} ${secs(it)}" } }.joinToString().ifEmpty { "none" },
        )
        Minecraft.getInstance().level?.entitiesForRendering()?.filterIsInstance<ArmorStand>()
            ?.filter { "Relic" in it.getItemBySlot(EquipmentSlot.HEAD).hoverName.string }?.take(6)
            ?.forEach { out.add("\"${it.getItemBySlot(EquipmentSlot.HEAD).hoverName.string}\" ${it.blockPosition().toShortString()}") }
        return out
    }
}
