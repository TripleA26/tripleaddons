package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.render.WorldShapes
import dev.triplea.addons.util.DungeonState
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import kotlin.math.exp

/** Marks the block you are looking at with your own colors, in place of the outline of the game. */
object BlockOverlay {

    /** Farther than this it jumps to the new block instead of sliding. */
    private const val SLIDE_BLOCKS = 4.0
    private const val SLIDE_SECONDS = 0.035

    /** So the faces don't flicker against the ones of the block. */
    private const val GAP = 0.003

    private val d get() = AddonsConfig.data
    private var broken = false
    private var last: BlockPos? = null

    /** How far the drawing still is from the block. */
    private var offset = Vec3.ZERO
    private var lastFrame = 0L

    private fun active() = !broken && d.blockOverlay && (!d.blockOverlayDungeons || DungeonState.inDungeon)

    fun init() {
        LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register { _, _ -> !active() }
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx ->
            if (active()) try {
                render(ctx)
            } catch (t: Throwable) {
                broken = true
                System.err.println("[TripleAddons] Block overlay disabled because drawing it failed: $t")
            }
        }
    }

    /** What is left of [offset] after [seconds]. */
    fun slide(offset: Vec3, seconds: Double): Vec3 {
        val left = offset.scale(exp(-seconds / SLIDE_SECONDS))
        return if (left.lengthSqr() < 1e-5) Vec3.ZERO else left
    }

    /** Where the drawing starts when you go from one block to another. */
    fun jump(from: BlockPos?, to: BlockPos, offset: Vec3): Vec3 {
        if (from == null) return Vec3.ZERO
        val start = offset.add((from.x - to.x).toDouble(), (from.y - to.y).toDouble(), (from.z - to.z).toDouble())
        return if (start.lengthSqr() > SLIDE_BLOCKS * SLIDE_BLOCKS) Vec3.ZERO else start
    }

    private fun render(ctx: LevelRenderContext) {
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return
        val viewer = mc.cameraEntity ?: return
        val hit = mc.hitResult as? BlockHitResult
        val pos = hit?.blockPos
        if (hit == null || pos == null || hit.type != HitResult.Type.BLOCK || mc.gui.hud.isHidden || pos == EtherwarpGuide.marked) {
            last = null
            return
        }
        val state = level.getBlockState(pos)
        if (state.isAir || !level.worldBorder.isWithinBounds(pos)) {
            last = null
            return
        }

        val now = System.nanoTime()
        offset = if (!d.blockOverlaySlide) Vec3.ZERO
        else slide(if (pos == last) offset else jump(last, pos, offset), ((now - lastFrame) / 1e9).coerceIn(0.0, 0.1))
        lastFrame = now
        last = pos.immutable()

        val real = state.getShape(level, pos, CollisionContext.of(viewer))
        val shape = if (d.blockOverlayFullBlock || real.isEmpty) Shapes.block() else real
        val at = offset.add(pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble())
        val shapes = WorldShapes(ctx)
        if (d.blockOverlayStyle != 0) for (box in shape.toAabbs()) {
            shapes.faces(box.move(at).inflate(GAP), d.blockOverlayFillColor, d.blockOverlayOpacity.coerceIn(5, 100) / 100.0)
        }
        if (d.blockOverlayStyle != 1) shape.forAllEdges { x0, y0, z0, x1, y1, z1 ->
            shapes.line(at.x + x0, at.y + y0, at.z + z0, at.x + x1, at.y + y1, at.z + z1, d.blockOverlayColor)
        }
        shapes.submit(d.blockOverlayWidth.coerceIn(1, 8).toFloat(), d.blockOverlayThrough)
    }
}
