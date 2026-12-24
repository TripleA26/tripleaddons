/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/floor7/dragons/WitherDragonEnum.kt
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/floor7/dragons/WitherDragons.kt
 *
 * Adapted from Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/boss/WitherDragonsEnum.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.util.ServerClock
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.StyledText
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.phys.AABB
import java.util.Locale

/**
 * M7 P5: countdown until each dragon spawns, so you can time your Ice Spray on the spawn.
 *
 * When a dragon starts spawning, Hypixel sends a burst of flame particles at its statue (x, z whole numbers, y = 19,
 * 20 particles, spread 2/3/2). From that first burst the dragon spawns 100 server ticks (5 s) later. We count server ticks (one ping packet per tick on Hypixel), so the
 * countdown stays right when the server lags; without ping packets it falls back to client ticks.
 *
 * The spray has to be cast a bit before the spawn: you see the particles late (half your ping), your click reaches
 * the server late (the other half) and the cast itself takes a moment. So it shows your spray message [leadMs] before the spawn
 * (250 ms by default, or your current ping) and can play a sound. Only shows
 * information: it never uses an item or presses a key for you.
 */
object DragonSpawnTimer : HudElement("dragon_spawn", "Dragon spawn", 0.45f, 0.40f) {

    override fun isEnabled() = AddonsConfig.data.dragonSpawnTimer


    /** Just the text over the game, no dark box. */
    override val background: Boolean get() = false

    private const val SPAWN_TICKS = 100

    /** After the spawn time, keep the spray line this long unless the dragon shows up first. */
    private const val AFTER_TICKS = 20

    enum class Dragon(val label: String, val code: String, val x: ClosedRange<Double>, val z: ClosedRange<Double>) {
        RED("Red", "§c", 24.0..30.0, 56.0..62.0),
        ORANGE("Orange", "§6", 82.0..88.0, 53.0..59.0),
        GREEN("Green", "§a", 23.0..29.0, 91.0..97.0),
        BLUE("Blue", "§b", 82.0..88.0, 91.0..97.0),
        PURPLE("Purple", "§5", 53.0..59.0, 122.0..128.0);

        val box = AABB(x.start - 12, 0.0, z.start - 12, x.endInclusive + 12, 50.0, z.endInclusive + 12)

        /** Middle of the statue, where the dragon appears. */
        val centerX get() = (x.start + x.endInclusive) / 2 + 0.5
        val centerZ get() = (z.start + z.endInclusive) / 2 + 0.5
    }

    /** One floating timer over a statue: where, and the text (with § codes). */
    class WorldTimer(val x: Double, val y: Double, val z: Double, val text: String)

    /**
     * The countdowns to draw over the statues, for every dragon that is spawning (everyone sees where every dragon
     * comes from). For your own dragon (Healer/Tank) it counts down to the moment to spray, then shows your spray
     * message. Counted in server ticks like the HUD, so lag slows it down together with the server.
     */
    fun worldTimers(): List<WorldTimer> {
        if (!AddonsConfig.data.dragonSpawnTimer || !AddonsConfig.data.dragonWorldTimer || spawning.isEmpty()) return emptyList()
        val lead = leadTicks()
        return spawning.entries.map { (dragon, ticks) ->
            val debuffer = isDebuffer() && isTarget(dragon)
            val text = when {
                debuffer && ticks <= lead -> sprayText()
                debuffer -> "${dragon.code}${String.format(Locale.ROOT, "%.1f", (ticks - lead) / 20.0)} §7spray"
                ticks <= 0 -> "${dragon.code}§lNOW"
                else -> "${dragon.code}${String.format(Locale.ROOT, "%.1f", ticks / 20.0)}"
            }
            WorldTimer(dragon.centerX, 23.0, dragon.centerZ, text)
        }
    }

    /** Healer/Tank: it is the moment to spray one of your dragons (until a second after it spawned). */
    fun sprayNow(): Boolean {
        if (!isDebuffer()) return false
        val lead = leadTicks()
        return spawning.any { (d, ticks) -> isTarget(d) && ticks <= lead }
    }

    fun sprayMessage(): String = sprayText()

    /** Server ticks left until each dragon spawns. */
    private val spawning = LinkedHashMap<Dragon, Int>()

    /** Names (RED, ORANGE...) of the dragons that are spawning right now. */
    fun spawningNames(): Set<String> = spawning.keys.mapTo(HashSet()) { it.name }

    /** Ticks each countdown started with, and the dragons whose real spawn delay was already measured. */
    private val started = HashMap<Dragon, Int>()
    private val measured = HashSet<Dragon>()

    /** Extra ticks after the 100 until the dragon really appears on your screen, learned from earlier spawns. */
    fun learnedExtra(): Int = AddonsConfig.data.dragonSpawnExtraTicks.let { kotlin.math.round(it).toInt() }.coerceIn(-10, 40)
    private val alerted = HashSet<Dragon>()

    /** Dragons spawned so far in this P5 (1 = first dragon of the phase), and the number of each one spawning now. */
    private var spawnCount = 0
    private val spawnIndex = HashMap<Dragon, Int>()

    private var announced = false

    fun init() {
        HudManager.register(this)
        ServerClock.onTick { step() }
        Events.on<TickEvent> { onClientTick(it.mc) }
        Events.on<WorldChangeEvent> { spawning.clear(); alerted.clear(); spawnIndex.clear(); spawnCount = 0 }
    }

    private fun enabled() = AddonsConfig.data.dragonSpawnTimer && DungeonState.inDungeon

    /**
     * The particle packet changed between versions: 26.2 has getters (getX, getCount, getMaxSpeed...) and 26.3 made it
     * a record (x(), count(), xMaxSpeed()...). The jar is compiled against 26.2, so calling the getters directly
     * crashes on 26.3 (NoSuchMethodError). The accessors are looked up by name once, for the running version.
     */
    private object P {
        private val c = ClientboundLevelParticlesPacket::class.java
        private fun m(vararg names: String) = names.firstNotNullOfOrNull { n -> runCatching { c.getMethod(n) }.getOrNull() }
        val particle = m("getParticle", "particle")
        val x = m("getX", "x"); val y = m("getY", "y"); val z = m("getZ", "z")
        val xDist = m("getXDist", "xDist"); val yDist = m("getYDist", "yDist"); val zDist = m("getZDist", "zDist")
        val speed = m("getMaxSpeed", "xMaxSpeed")
        val count = m("getCount", "count")
        val ok = listOf(particle, x, y, z, xDist, yDist, zDist, speed, count).all { it != null }
    }

    /** Called from MixinClientPacketListener on the client thread. Never throws: a mod error must not crash the game. */
    @JvmStatic
    fun onParticle(p: ClientboundLevelParticlesPacket) {
        val mc = Minecraft.getInstance()
        // Particle packets can be handled off the client thread: bring them back to it.
        // (In vanilla the packet comes twice, network thread then client thread; the second one is just ignored.)
        if (!mc.isSameThread) {
            mc.execute { onParticle(p) }
            return
        }
        try {
            readParticle(p)
        } catch (e: Throwable) {
            lastError = e.toString()
            if (!particleErrorLogged) {
                particleErrorLogged = true
                System.err.println("[TripleAddons] Dragon spawn timer: could not read a particle packet: $e")
            }
        }
    }

    private var particleErrorLogged = false
    private var lastError: String? = null

    /** /ta dragondebug: prints the flame particles near the statues and every detection to your chat. */
    var debug = false
    private var flamesSeen = 0
    private var lastDebugLine = 0L

    fun status(): List<String> = listOf(
        "inDungeon=${DungeonState.inDungeon} floor=${DungeonState.dungeonFloor} enabled=${enabled()} accessors=${P.ok}",
        "learned spawn delay +${"%.1f".format(AddonsConfig.data.dragonSpawnExtraTicks)} ticks (${AddonsConfig.data.dragonSpawnSamples} spawns), class=${DungeonRun.myClass()} debuffer=${isDebuffer()} count=$spawnCount spawning=${spawning.entries.joinToString { "${it.key.label}#${spawnIndex[it.key]}:${it.value}" }}",
        "flames seen=$flamesSeen serverTicks=${ServerClock.meter.live} tps=${ServerClock.tps()} error=${lastError ?: "none"}",
    )

    private fun readParticle(p: ClientboundLevelParticlesPacket) {
        if (!enabled() || !P.ok) return
        val particle = P.particle!!.invoke(p) as ParticleOptions
        if (particle.type != ParticleTypes.FLAME) return
        val x = P.x!!.invoke(p) as Double
        val y = P.y!!.invoke(p) as Double
        val z = P.z!!.invoke(p) as Double
        if (y in 15.0..25.0) {
            flamesSeen++
            val now = System.currentTimeMillis()
            if (debug && now - lastDebugLine > 300) {
                lastDebugLine = now
                Chat.info("flame x=$x y=$y z=$z n=${P.count!!.invoke(p)} d=${P.xDist!!.invoke(p)}/${P.yDist!!.invoke(p)}/${P.zDist!!.invoke(p)} s=${P.speed!!.invoke(p)}")
            }
        }
        if (P.count!!.invoke(p) as Int != 20 || y != 19.0 || x % 1 != 0.0 || z % 1 != 0.0) return
        if (P.xDist!!.invoke(p) as Float != 2f || P.yDist!!.invoke(p) as Float != 3f || P.zDist!!.invoke(p) as Float != 2f) return
        if (P.speed!!.invoke(p) as Float != 0f) return
        val dragon = Dragon.entries.firstOrNull { x in it.x && z in it.z } ?: return
        if (dragon !in spawning) {
            // 100 server ticks, plus the delay we measured between that and the dragon really showing up
            val extra = learnedExtra()
            spawning[dragon] = SPAWN_TICKS + extra
            started[dragon] = SPAWN_TICKS + extra
            measured.remove(dragon)
            spawnIndex[dragon] = ++spawnCount
            alerted.remove(dragon)
            announced = false
            if (debug) Chat.info("detected ${dragon.label} spawning (#$spawnCount)")
        }
    }

    private fun onClientTick(mc: Minecraft) {
        if (!enabled()) {
            spawning.clear()
            return
        }
        val level = mc.level ?: return
        // Learn how late the dragon really appears compared with the 100 ticks (the "Spawning" wait)
        for ((d, left) in spawning) {
            if (d in measured || left > 10) continue
            if (level.getEntitiesOfClass(EnderDragon::class.java, d.box) { it.isAlive }.isEmpty()) continue
            measured.add(d)
            val start = started[d] ?: continue
            val elapsed = start - left
            val extra = (elapsed - SPAWN_TICKS).coerceIn(-10, 40)
            val d0 = AddonsConfig.data
            d0.dragonSpawnExtraTicks = if (d0.dragonSpawnSamples == 0) extra.toFloat() else d0.dragonSpawnExtraTicks * 0.7f + extra * 0.3f
            d0.dragonSpawnSamples++
            AddonsConfig.save()
            if (debug) Chat.info("${d.label} appeared ${elapsed} ticks after the particles (extra $extra, learned ${"%.1f".format(d0.dragonSpawnExtraTicks)})")
        }
        // The dragon is there: no need to keep counting
        spawning.keys.removeIf { d ->
            (spawning[d] ?: 0) <= 0 && level.getEntitiesOfClass(EnderDragon::class.java, d.box) { it.isAlive }.isNotEmpty()
        }
    }

    private fun step() {
        if (spawning.isEmpty()) return
        val lead = leadTicks()
        val it = spawning.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            e.setValue(e.value - 1)
            if (e.value <= lead && isDebuffer() && isTarget(e.key) && alerted.add(e.key) && AddonsConfig.data.dragonSpawnSound) ding()
            if (e.value <= -AFTER_TICKS) it.remove()
        }
    }

    /** Your ping from the tablist, or -1 if unknown. */
    fun currentPing(): Int {
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return -1
        return mc.connection?.getPlayerInfo(player.uuid)?.latency ?: -1
    }

    /** How many ms before the spawn the spray message shows. */
    fun leadMs(): Int {
        val ping = currentPing()
        return if (AddonsConfig.data.sprayLeadUsePing && ping > 0) ping else AddonsConfig.data.sprayLeadTimeMs
    }

    private fun sprayText() = StyledText.render(AddonsConfig.data.sprayText.ifBlank { "&bSpray" })

    private fun leadTicks() = ((leadMs() + 25) / 50).coerceIn(0, SPAWN_TICKS)

    private fun ding() {
        Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.5f))
    }

    // ---- HUD ----

    // ---- Which dragon is yours ----

    /** Tie-break when two dragons start spawning on the same tick. */
    private val ORDER = listOf(Dragon.RED, Dragon.ORANGE, Dragon.BLUE, Dragon.PURPLE, Dragon.GREEN)

    /** Healer and Tank are the ones who debuff with Ice Spray: only they get the spray message and sound. */
    fun isDebuffer(): Boolean = DungeonRun.myClass().let { it == "Healer" || it == "Tank" }

    /**
     * Dragons a debuffer sprays: from their first one on, every dragon. Healer starts with the 1st dragon of the phase,
     * Tank with the 2nd.
     */
    private fun sprayTargets(): Set<Int> = when (DungeonRun.myClass()) {
        "Healer" -> (1..10).toSet()
        "Tank" -> (2..10).toSet()
        else -> emptySet()
    }

    private fun isTarget(d: Dragon) = (spawnIndex[d] ?: 0) in sprayTargets()

    /**
     * Dragons to show, in spawn order. "First" and "second" are the 1st and 2nd dragon of the whole phase, in the
     * order the game starts spawning them:
     *  - Tank: the 2nd dragon. Healer: the 1st and the 2nd (debuffs the first, then leaps to the second).
     *  - Mage, Berserk, Archer: every dragon, just as information. Healer/Tank also see the later dragons this way.
     * With "Only my dragon" off everyone sees every dragon.
     */
    private fun mine(): List<Dragon> {
        if (spawning.isEmpty()) return emptyList()
        val all = spawning.entries.sortedWith(compareBy({ it.value }, { ORDER.indexOf(it.key) })).map { it.key }
        if (!AddonsConfig.data.dragonSplit || !isDebuffer()) return all
        // While one of your dragons is coming, show only it; otherwise the rest as information
        val targets = all.filter { isTarget(it) }
        if (targets.isNotEmpty()) return targets
        // (Tank, 1st dragon) not yours: shown anyway, as information
        return all
    }

    private fun announce(dragons: List<Dragon>) {
        if (announced || !AddonsConfig.data.dragonSplit || dragons.none { isTarget(it) }) return
        announced = true
        val clazz = DungeonRun.myClass() ?: "?"
        val names = dragons.joinToString(" §7then ") { "${it.code}${it.label}" }
        Chat.line("$names §7${if (dragons.size > 1) "are your dragons" else "is your dragon"} §8($clazz)")
    }

    // ---- HUD ----

    override fun shouldShow() = AddonsConfig.data.dragonSpawnTimer && spawning.isNotEmpty()

    override fun lines(example: Boolean): List<String> {
        val dragons = mine()
        if (dragons.isEmpty()) return if (example) listOf(if (AddonsConfig.data.dragonWorldTimer) "§5§lPurple §f1.20s" else "§5§lPurple §f1.20s §8spawn 1.45s") else emptyList()
        announce(dragons)
        return dragons.mapIndexedNotNull { i, dragon ->
            val ticks = spawning[dragon] ?: return@mapIndexedNotNull null
            val debuffer = isDebuffer() && isTarget(dragon)
            val lead = if (debuffer) leadTicks() else 0
            val name = when {
                i == 0 -> "${dragon.code}§l${dragon.label}"
                debuffer && spawnIndex[dragon] == 2 -> "§72nd ${dragon.code}${dragon.label}"
                else -> "${dragon.code}${dragon.label}"
            }
            val spawnIn = String.format(Locale.ROOT, "%.2f", ticks.coerceAtLeast(0) / 20.0)
            val color = if (i == 0) "§f" else "§7"
            val sprayIn = String.format(Locale.ROOT, "%.2f", (ticks - lead) / 20.0)
            // Short: the spawn time itself floats over the statue (unless that is turned off)
            val showSpawn = !AddonsConfig.data.dragonWorldTimer
            when {
                debuffer && ticks <= lead -> "$name §r${sprayText()}" + if (showSpawn) " §8spawn ${spawnIn}s" else ""
                // Countdown to the moment to spray, so it never pops up without warning
                debuffer -> "$name $color${sprayIn}s" + if (showSpawn) " §8spawn ${spawnIn}s" else ""
                ticks <= 0 -> "$name §7spawning"
                else -> "$name $color${spawnIn}s"
            }
        }
    }
}
