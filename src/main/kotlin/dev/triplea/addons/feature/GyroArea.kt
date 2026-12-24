package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.skyblockId
import dev.triplea.addons.dungeon.BlockRay
import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.dungeon.GyroClock
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.render.BossMarks
import dev.triplea.addons.render.WorldShapes
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.stripCodes
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback
import net.fabricmc.fabric.api.event.player.UseItemCallback
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.InteractionResult
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** The area the Gyrokinetic Wand pulls from, on the floor where you aim, and its cooldown. Only on your screen. */
object GyroArea {

    const val RADIUS = 10.0
    private const val RANGE = 25.0
    private const val SIDES = 96
    private const val SOUND_PITCH = 0.61904764f

    /** How far up and down the floor is looked for, from the block you aim at. */
    private const val STEP = 3

    private val d get() = AddonsConfig.data
    private val clock = GyroClock()
    private var broken = false

    /** Where you aimed at the last click. */
    private var aimed: Vec3? = null
    private val seen = ArrayDeque<ClientboundLevelParticlesPacket>()
    private var last = "nothing yet"

    /** Height of the floor around the last block aimed at, for each column. */
    private val floors = HashMap<Long, Double>()
    private var floorsFor: BlockPos? = null
    private var floorsAt = 0L

    fun init() {
        Events.on<WorldChangeEvent> { clock.reset(); floorsFor = null; seen.clear() }
        ClientPreAttackCallback.EVENT.register { mc, player, clicks ->
            if (clicks > 0 && isWand(player.mainHandItem.skyblockId())) {
                aimed = target(mc)?.let { Vec3.atCenterOf(it) }
                clock.clicked(now())
            }
            false
        }
        UseItemCallback.EVENT.register { player, level, hand ->
            if (level.isClientSide && player === Minecraft.getInstance().player && isWand(player.getItemInHand(hand).skyblockId())) clock.otherClick()
            InteractionResult.PASS
        }
        BossMarks.labels(::labels)
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx ->
            if (!broken) try {
                render(ctx)
            } catch (t: Throwable) {
                broken = true
                System.err.println("[TripleAddons] Gyro area disabled because drawing it failed: $t")
            }
        }
    }

    private fun now() = System.nanoTime() / 1_000_000
    private fun isWand(id: String) = id == "GYROKINETIC_WAND"

    /**
     * The texts of the server, read before any other mod can hide or change them: the action bar when the wand is used,
     * and the chat when it is still on cooldown.
     */
    @JvmStatic
    fun onText(message: Component, actionBar: Boolean) {
        if (!Minecraft.getInstance().isSameThread) return
        val text = message.string.stripCodes()
        val before = clock.left(now())
        if (actionBar) {
            if ("Gravity Storm" in text && clock.bar(now(), cooldownMs())) log("used, says the action bar", before)
        } else {
            val seconds = GyroClock.secondsTold(text.trim()) ?: return
            if (clock.told(now(), seconds)) log("the server says ${seconds}s", before)
        }
    }

    @JvmStatic
    fun onSound(p: ClientboundSoundPacket) {
        val mc = Minecraft.getInstance()
        if (!mc.isSameThread || !clock.waiting(now()) || p.sound.value() != SoundEvents.ENDERMAN_TELEPORT || abs(p.pitch - SOUND_PITCH) > 0.001f) return
        val before = clock.left(now())
        if (clock.sound(now(), cooldownMs())) log("used, by its sound", before)
    }

    /** The rift is made of witch particles, in case the action bar doesn't say that the wand was used. */
    @JvmStatic
    fun onParticle(p: ClientboundLevelParticlesPacket) {
        val mc = Minecraft.getInstance()
        if (broken || !clock.waiting(now())) return
        // They can come on another thread, and then once more on this one
        if (!mc.isSameThread) { mc.execute { onParticle(p) }; return }
        try {
            if ((MageBeam.P.particle.invoke(p) as ParticleOptions).type != ParticleTypes.WITCH) return
            if (seen.any { it === p }) return
            seen.addLast(p)
            if (seen.size > 64) seen.removeFirst()
            val at = Vec3(MageBeam.P.x.invoke(p) as Double, MageBeam.P.y.invoke(p) as Double, MageBeam.P.z.invoke(p) as Double)
            // Not the ones of somebody else's wand, or of a potion
            if (at.distanceTo(aimed ?: return) > RADIUS + 5) return
            val before = clock.left(now())
            if (clock.particle(now(), at.y, cooldownMs())) log("used, by its particles", before)
        } catch (_: ReflectiveOperationException) {
            // Only the cooldown is lost
        }
    }

    private fun log(what: String, before: Long) {
        last = "$what: ${clock.left(now()) / 1000.0}s left (before: ${before / 1000.0}s)"
        println("[TripleAddons] gyro: $last")
    }

    private fun cooldownMs(): Long {
        if (!DungeonState.inDungeon) return GyroClock.COOLDOWN_MS
        // The others may have picked their class after you
        DungeonRun.refreshTeam()
        val level = GyroClock.roman(DungeonRun.levelOf(Minecraft.getInstance().user.name))
        return GyroClock.cooldown(DungeonRun.myClass() == "Mage", level, DungeonRun.countOf("Mage") <= 1)
    }

    /** The block in the middle of the area. */
    fun target(mc: Minecraft): BlockPos? {
        val player = mc.player ?: return null
        val level = mc.level ?: return null
        if (!isWand(player.mainHandItem.skyblockId())) return null
        val from = player.position().add(0.0, player.eyeHeight.toDouble(), 0.0)
        val to = from.add(player.lookAngle.scale(RANGE))
        val pos = BlockPos.MutableBlockPos()
        return BlockRay.first(from.x, from.y, from.z, to.x, to.y, to.z) { x, y, z ->
            if (level.getBlockState(pos.set(x, y, z)).isAir) null else pos.immutable()
        }
    }

    /** Top of the floor at a column: the closest one to the block you aim at with nothing over it. */
    private fun floorAt(level: ClientLevel, center: BlockPos, x: Double, z: Double): Double {
        val bx = floor(x).toInt()
        val bz = floor(z).toInt()
        return floors.getOrPut(BlockPos.asLong(bx, 0, bz)) {
            val pos = BlockPos.MutableBlockPos()
            fun top(y: Int): Double? {
                val shape = level.getBlockState(pos.set(bx, y, bz)).getCollisionShape(level, pos)
                if (shape.isEmpty || !level.getBlockState(pos.set(bx, y + 1, bz)).getCollisionShape(level, pos).isEmpty) return null
                return y + shape.max(Direction.Axis.Y)
            }
            (0..STEP).firstNotNullOfOrNull { top(center.y + it) ?: top(center.y - it) } ?: (center.y + 1.0)
        }
    }

    private fun render(ctx: LevelRenderContext) {
        if (!d.gyroArea) return
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return
        val center = target(mc) ?: return
        val now = now()
        // Doors and blocks change now and then
        if (center != floorsFor || now - floorsAt > 500) { floors.clear(); floorsFor = center; floorsAt = now }
        val color = if (d.gyroCooldown && clock.left(now) > 0) d.gyroCooldownColor else d.gyroColor
        val cx = center.x + 0.5
        val cz = center.z + 0.5
        val shapes = WorldShapes(ctx)

        fun height(x: Double, z: Double) = (if (d.gyroFollowFloor) floorAt(level, center, x, z) else center.y + 1.0) + 0.03
        val ring = (0..SIDES).map { i ->
            val a = 2 * PI * i / SIDES
            val x = cx + cos(a) * RADIUS
            val z = cz + sin(a) * RADIUS
            Vec3(x, height(x, z), z)
        }
        val wall = d.gyroWall.coerceIn(0, 40) / 10.0
        for (i in 0 until SIDES) {
            val a = ring[i]
            val b = ring[i + 1]
            shapes.line(a.x, a.y, a.z, b.x, b.y, b.z, color)
            if (wall > 0) {
                shapes.corner(a.x, a.y, a.z, color, 0.45)
                shapes.corner(b.x, b.y, b.z, color, 0.45)
                shapes.corner(b.x, b.y + wall, b.z, color, 0.0)
                shapes.corner(a.x, a.y + wall, a.z, color, 0.0)
            }
        }
        val fill = d.gyroFill.coerceIn(0, 100) / 100.0
        if (fill > 0) for (x in center.x - 10..center.x + 10) for (z in center.z - 10..center.z + 10) {
            val dx = x + 0.5 - cx
            val dz = z + 0.5 - cz
            if (dx * dx + dz * dz > RADIUS * RADIUS) continue
            val y = height(x + 0.5, z + 0.5)
            shapes.corner(x.toDouble(), y, z.toDouble(), color, fill)
            shapes.corner(x.toDouble(), y, z + 1.0, color, fill)
            shapes.corner(x + 1.0, y, z + 1.0, color, fill)
            shapes.corner(x + 1.0, y, z.toDouble(), color, fill)
        }
        if (d.gyroCenter) {
            val shape = level.getBlockState(center).getShape(level, center)
            shapes.edges((if (shape.isEmpty) AABB(center) else shape.bounds().move(center)).inflate(0.003), color)
        }
        shapes.submit(d.gyroWidth.coerceIn(1, 8).toFloat(), d.gyroThrough)
    }

    private fun labels(): List<BossMarks.Label> {
        if (!d.gyroArea || !d.gyroCooldown) return emptyList()
        val left = clock.left(now())
        if (left <= 0) return emptyList()
        val center = target(Minecraft.getInstance()) ?: return emptyList()
        val text = String.format(Locale.ROOT, "%.1f", left / 1000.0)
        return listOf(BossMarks.Label(Vec3(center.x + 0.5, center.y + 1.6, center.z + 0.5), text, d.gyroCooldownColor and 0xFFFFFF, 60))
    }

    /** `/ta gyro` */
    fun debug(): List<String> {
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return listOf("No world loaded.")
        return listOf(
            "Gyro: on=${d.gyroArea} item=\"${player.mainHandItem.skyblockId()}\" block=${target(mc)?.toShortString()}",
            "cooldown left=${clock.left(now()) / 1000.0}s of ${cooldownMs() / 1000.0}s",
            "last: $last",
        )
    }
}
