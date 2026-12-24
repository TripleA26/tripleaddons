package dev.triplea.addons.feature.puzzle

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.render.WorldShapes
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/** What the solvers draw with. Everything has the look chosen in the menu. */
class PuzzleDraw(ctx: LevelRenderContext) {

    private val d = AddonsConfig.data
    private val shapes = WorldShapes(ctx)
    private val camera = Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.cameraRenderState
    private val fill = d.puzzleOpacity.coerceIn(0, 100) / 100.0

    fun box(b: AABB, rgb: Int, solid: Double = 1.0) {
        if (fill > 0 && solid > 0) shapes.faces(b, rgb, fill * solid)
        shapes.edges(b, rgb)
    }

    /** The real shape of a block, or the whole block when it has none. */
    fun block(pos: BlockPos, rgb: Int, solid: Double = 1.0) {
        val level = Minecraft.getInstance().level ?: return
        val shape = level.getBlockState(pos).getShape(level, pos)
        box((if (shape.isEmpty) AABB(pos) else shape.bounds().move(pos)).inflate(0.004), rgb, solid)
    }

    fun line(a: Vec3, b: Vec3, rgb: Int) = shapes.line(a.x, a.y, a.z, b.x, b.y, b.z, rgb)

    /**
     * A flat band on the floor through these points, which go straight from one to the next, with a softer and wider one
     * under it. The part between two points has the color of [rgb], from 0.
     */
    fun path(points: List<Vec3>, rgb: (Int) -> Int) {
        val half = d.puzzleWidth.coerceIn(1, 8) * 0.025
        for (i in points.size - 2 downTo 0) {
            band(points, i, half * 2.6, -0.02, rgb(i), 0.25)
            band(points, i, half, 0.0, rgb(i), 0.95)
        }
    }

    /** Each part takes the corner at its end and leaves the one at its start to the part before. */
    private fun band(points: List<Vec3>, i: Int, half: Double, up: Double, rgb: Int, alpha: Double) {
        val a = points[i]
        val b = points[i + 1]
        val long = b.subtract(a).horizontalDistance()
        if (long < 1e-6) return
        val way = Vec3((b.x - a.x) / long, 0.0, (b.z - a.z) / long).scale(half)
        val side = Vec3(-way.z, 0.0, way.x)
        val from = if (i == 0) a.subtract(way) else a.add(way)
        val to = b.add(way)
        for (c in listOf(from.add(side), to.add(side), to.subtract(side), from.subtract(side))) shapes.corner(c.x, c.y + up, c.z, rgb, alpha)
    }

    /** From your crosshair. The Water Board has its own switch. */
    fun tracer(to: Vec3, rgb: Int, on: Boolean = d.puzzleLines) {
        if (!on) return
        line(camera.pos.add(Vec3.directionFromRotation(camera.xRot, camera.yRot)), to, rgb)
    }

    fun submit() = shapes.submit(d.puzzleWidth.coerceIn(1, 8).toFloat(), d.puzzleThrough)
}
