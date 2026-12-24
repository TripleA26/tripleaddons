package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.skyblockId
import dev.triplea.addons.dungeon.BlockRay
import dev.triplea.addons.dungeon.SpringCharge
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.render.BossMarks
import dev.triplea.addons.render.WorldShapes
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.Locale
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min

/**
 * Where a Spring Boots jump would take you with the charge you have, and whether that is enough for the ledge you look
 * at. It reads the notes of the boots; it never jumps for you.
 */
object SpringBoots : HudElement("spring_boots", "Spring Boots", 0.5f, 0.58f) {

    /** A place to land: the block under your feet there, and how far up it is. */
    private class Ledge(val block: BlockPos, val up: Double)

    private const val HALF = 0.3
    private const val TALL = 1.8
    private const val AIM_RANGE = 80.0

    private const val AIR_TICKS = 3

    /** What a normal jump already does. */
    private const val LOW = 1.25

    private val d get() = AddonsConfig.data
    private val charge = SpringCharge()
    private var broken = false

    private var sneaking = false

    /** Ticks since you last touched the floor. A step can take you off it for a moment. */
    private var inAir = 0
    private var ledge: Ledge? = null

    /** Height of the ceiling over you, or null when nothing stops the jump. */
    private var ceiling: Double? = null

    /** The mark goes up smoothly from one note to the next. */
    private var shown = 0.0
    private var shownAt = 0L
    private var lastNote = "none"

    fun init() {
        HudManager.register(this)
        Events.on<WorldChangeEvent> { stop() }
        Events.on<TickEvent> { onTick(it.mc) }
        BossMarks.labels(::labels)
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx ->
            if (!broken) try {
                render(ctx)
            } catch (t: Throwable) {
                broken = true
                System.err.println("[TripleAddons] Spring Boots mark disabled because drawing it failed: $t")
            }
        }
    }

    private fun wears(player: LocalPlayer) = player.getItemBySlot(EquipmentSlot.FEET).skyblockId() == "SPRING_BOOTS"

    @JvmStatic
    fun onSound(p: ClientboundSoundPacket) {
        val mc = Minecraft.getInstance()
        if (!d.springBoots || !mc.isSameThread) return
        val player = mc.player ?: return
        val sound = p.sound.value()
        if (sound == SoundEvents.NOTE_BLOCK_PLING.value()) {
            if (!player.isShiftKeyDown || !wears(player)) return
            if (charge.note(p.pitch)) lastNote = "pitch ${p.pitch} = ${charge.height} blocks"
        } else if (sound == SoundEvents.FIREWORK_ROCKET_LAUNCH && charge.height > 0 && wears(player)) charge.reset()
    }

    private fun stop() {
        charge.reset()
        sneaking = false
        ledge = null
        ceiling = null
        shown = 0.0
    }

    private fun onTick(mc: Minecraft) {
        val player = mc.player
        val level = mc.level
        if (!d.springBoots || player == null || level == null || !player.isShiftKeyDown || !wears(player)) return stop()
        inAir = if (player.onGround()) 0 else inAir + 1
        if (inAir > AIR_TICKS) return stop()
        sneaking = true
        ceiling = ceiling(level, player)
        ledge = if (d.springLedge) ledge(level, player) else null
    }

    /** How far up your feet get before your head hits something. */
    private fun ceiling(level: ClientLevel, player: LocalPlayer): Double? {
        val feet = player.position()
        val column = AABB(feet.x - HALF, feet.y + 1.5, feet.z - HALF, feet.x + HALF, feet.y + TALL + SpringCharge.MAX, feet.z + HALF)
        var lowest: Double? = null
        for (shape in level.getBlockCollisions(player, column)) for (box in shape.toAabbs()) {
            if (box.intersects(column) && box.minY < (lowest ?: Double.MAX_VALUE)) lowest = box.minY
        }
        return lowest?.let { (it - TALL - feet.y).coerceAtLeast(0.0) }
    }

    /** Top of what you look at: aiming at a wall gives the place to stand over it. */
    private fun ledge(level: ClientLevel, player: LocalPlayer): Ledge? {
        val from = player.eyePosition
        val to = from.add(player.lookAngle.scale(AIM_RANGE))
        val pos = BlockPos.MutableBlockPos()
        fun solid(x: Int, y: Int, z: Int) = !level.getBlockState(pos.set(x, y, z)).getCollisionShape(level, pos).isEmpty
        val hit = BlockRay.first(from.x, from.y, from.z, to.x, to.y, to.z) { x, y, z -> if (solid(x, y, z)) BlockPos(x, y, z) else null } ?: return null
        // The ceiling right over you isn't a place to land
        if (hit.x == floor(from.x).toInt() && hit.z == floor(from.z).toInt()) return null
        val feet = player.y
        var y = hit.y
        while (y - feet <= SpringCharge.MAX) {
            if (solid(hit.x, y, hit.z) && !solid(hit.x, y + 1, hit.z) && !solid(hit.x, y + 2, hit.z)) {
                pos.set(hit.x, y, hit.z)
                val up = y + level.getBlockState(pos).getCollisionShape(level, pos).max(Direction.Axis.Y) - feet
                return if (up > LOW && up <= SpringCharge.MAX) Ledge(pos.immutable(), up) else null
            }
            y++
        }
        return null
    }

    private fun blocked() = ceiling?.let { it < charge.height } == true
    private fun reach() = min(charge.height, ceiling ?: Double.MAX_VALUE)
    private fun reaches(l: Ledge) = reach() >= l.up

    private fun color() = if (blocked()) d.springBlockedColor else d.springColor

    private fun render(ctx: LevelRenderContext) {
        if (!sneaking || !d.springMark) return
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return
        val shapes = WorldShapes(ctx)
        val now = System.nanoTime()
        val passed = ((now - shownAt) / 1e9).coerceIn(0.0, 0.1)
        shownAt = now
        shown += (reach() - shown) * (1 - exp(-passed * 14))
        val fill = d.springOpacity.coerceIn(0, 100) / 100.0
        if (charge.height > 0) {
            val at = player.getPosition(mc.deltaTracker.getGameTimeDeltaPartialTick(true)).add(0.0, shown, 0.0)
            val box = AABB(at.x - HALF, at.y, at.z - HALF, at.x + HALF, at.y + TALL, at.z + HALF)
            if (fill > 0) shapes.faces(box, color(), fill)
            shapes.edges(box, color())
        }
        ledge?.let { l ->
            val state = player.level().getBlockState(l.block)
            val shape = state.getCollisionShape(player.level(), l.block)
            if (shape.isEmpty) return@let
            val box = shape.bounds().move(l.block).inflate(0.003)
            val rgb = if (reaches(l)) d.springReachColor else d.springBlockedColor
            if (fill > 0) shapes.faces(box, rgb, fill)
            shapes.edges(box, rgb)
        }
        shapes.submit(d.springWidth.coerceIn(1, 8).toFloat(), d.springThrough)
    }

    private fun labels(): List<BossMarks.Label> {
        if (!sneaking || !d.springMark || broken) return emptyList()
        val player = Minecraft.getInstance().player ?: return emptyList()
        val out = ArrayList<BossMarks.Label>(2)
        if (charge.height > 0) {
            val at = player.getPosition(Minecraft.getInstance().deltaTracker.getGameTimeDeltaPartialTick(true))
            out.add(BossMarks.Label(at.add(0.0, shown + TALL + 0.3, 0.0), blocks(reach()), color(), 60))
        }
        ledge?.let {
            val at = Vec3(it.block.x + 0.5, player.y + it.up + 1.0, it.block.z + 0.5)
            out.add(BossMarks.Label(at, blocks(it.up), if (reaches(it)) d.springReachColor else d.springBlockedColor, 60))
        }
        return out
    }

    /** "17" or "22.5" */
    private fun blocks(n: Double): String = String.format(Locale.ROOT, "%.1f", n).removeSuffix(".0")

    override val centerAnchored: Boolean get() = true
    override fun isEnabled() = d.springBoots && d.springHud
    override fun shouldShow() = isEnabled() && sneaking && (charge.height > 0 || ledge != null)

    override fun lines(example: Boolean): List<String> {
        if (example) return listOf("§7Jump §b18", "§7Ledge §a15.5")
        val out = ArrayList<String>(2)
        if (charge.height > 0) out.add(
            if (blocked()) "§7Jump §c${blocks(reach())} §7(ceiling)"
            else "§7Jump §b${blocks(charge.height)}${if (charge.full) " §7(max)" else ""}"
        )
        ledge?.let { out.add("§7Ledge ${if (reaches(it)) "§a" else "§c"}${blocks(it.up)}") }
        return out
    }

    /** `/ta spring` */
    fun debug(): List<String> {
        val player = Minecraft.getInstance().player ?: return listOf("No world loaded.")
        return listOf(
            "Spring Boots: on=${d.springBoots} boots=\"${player.getItemBySlot(EquipmentSlot.FEET).skyblockId()}\" sneaking=${player.isShiftKeyDown} on ground=${player.onGround()}",
            "charge=${charge.height} ceiling=${ceiling?.let(::blocks)} ledge=${ledge?.let { "${blocks(it.up)} at ${it.block.toShortString()}" }}",
            "last note: $lastNote",
        )
    }
}
