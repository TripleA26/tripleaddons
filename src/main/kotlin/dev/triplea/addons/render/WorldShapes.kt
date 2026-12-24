package dev.triplea.addons.render

import com.mojang.blaze3d.vertex.PoseStack
import net.fabricmc.fabric.api.client.rendering.v1.SubmitRenderPhases
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.feature.CustomFeatureRenderer
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.world.phys.AABB
import org.joml.Vector3f

/** Lines and see-through faces at places of the world. Add them in world coordinates and call [submit] once. */
class WorldShapes(private val ctx: LevelRenderContext) {

    private class Line(val a: Vector3f, val b: Vector3f, val rgb: Int)
    private class Corner(val at: Vector3f, val argb: Int)

    private val cam = Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.cameraRenderState.pos
    private val pose = ctx.poseStack().last().pose()
    private val lines = ArrayList<Line>()
    private val corners = ArrayList<Corner>()

    private fun view(x: Double, y: Double, z: Double) =
        pose.transformPosition((x - cam.x).toFloat(), (y - cam.y).toFloat(), (z - cam.z).toFloat(), Vector3f())

    fun line(x0: Double, y0: Double, z0: Double, x1: Double, y1: Double, z1: Double, rgb: Int) {
        lines.add(Line(view(x0, y0, z0), view(x1, y1, z1), rgb))
    }

    fun corner(x: Double, y: Double, z: Double, rgb: Int, alpha: Double) {
        corners.add(Corner(view(x, y, z), ((alpha * 255).toInt().coerceIn(0, 255) shl 24) or (rgb and 0xFFFFFF)))
    }

    fun edges(b: AABB, rgb: Int) {
        val xs = doubleArrayOf(b.minX, b.maxX); val ys = doubleArrayOf(b.minY, b.maxY); val zs = doubleArrayOf(b.minZ, b.maxZ)
        for (i in 0..1) for (j in 0..1) {
            line(xs[0], ys[i], zs[j], xs[1], ys[i], zs[j], rgb)
            line(xs[i], ys[0], zs[j], xs[i], ys[1], zs[j], rgb)
            line(xs[i], ys[j], zs[0], xs[i], ys[j], zs[1], rgb)
        }
    }

    fun faces(b: AABB, rgb: Int, alpha: Double) {
        fun face(vararg v: Double) { for (i in 0 until 12 step 3) corner(v[i], v[i + 1], v[i + 2], rgb, alpha) }
        for (y in doubleArrayOf(b.minY, b.maxY)) face(b.minX, y, b.minZ, b.minX, y, b.maxZ, b.maxX, y, b.maxZ, b.maxX, y, b.minZ)
        for (x in doubleArrayOf(b.minX, b.maxX)) face(x, b.minY, b.minZ, x, b.maxY, b.minZ, x, b.maxY, b.maxZ, x, b.minY, b.maxZ)
        for (z in doubleArrayOf(b.minZ, b.maxZ)) face(b.minX, b.minY, z, b.minX, b.maxY, z, b.maxX, b.maxY, z, b.maxX, b.minY, z)
    }

    /** [through] draws the lines over the blocks in front of them. The faces always stay behind. */
    fun submit(width: Float, through: Boolean) {
        if (corners.isNotEmpty()) {
            // After the ice and the water, which would be drawn over the faces
            ctx.submitNodeCollector().submitCustom(SubmitRenderPhases.AFTER_TERRAIN, CustomFeatureRenderer.Submit(PoseStack().last().copy(), RenderTypes.debugQuads(), SubmitNodeCollector.CustomGeometryRenderer { _, out ->
                fun put(c: Corner) {
                    out.addVertex(c.at.x, c.at.y, c.at.z)
                        .setColor(c.argb shr 16 and 0xFF, c.argb shr 8 and 0xFF, c.argb and 0xFF, c.argb ushr 24)
                }
                for (i in 0 until corners.size - 3 step 4) {
                    for (k in 0..3) put(corners[i + k])
                    // The other way round too: this kind of drawing hides the back of things
                    for (k in 3 downTo 0) put(corners[i + k])
                }
            }))
        }
        if (lines.isEmpty()) return
        val draw = SubmitNodeCollector.CustomGeometryRenderer { _, out ->
            for (l in lines) {
                val n = Vector3f(l.b).sub(l.a)
                if (n.lengthSquared() < 1e-8f) continue
                n.normalize()
                for (p in arrayOf(l.a, l.b)) {
                    out.addVertex(p.x, p.y, p.z)
                    out.setColor(l.rgb shr 16 and 0xFF, l.rgb shr 8 and 0xFF, l.rgb and 0xFF, 255)
                    out.setNormal(n.x, n.y, n.z)
                    out.setLineWidth(width)
                }
            }
        }
        val onTop = TracerRenderTypes.LINES
        if (through && onTop != null) {
            AlwaysOnTop.requested = true
            ctx.submitNodeCollector().submitCustom(SubmitRenderPhases.ALWAYS_ON_TOP, CustomFeatureRenderer.Submit(PoseStack().last().copy(), onTop, draw))
        } else {
            ctx.submitNodeCollector().submitCustomGeometry(PoseStack(), RenderTypes.lines(), draw)
        }
    }
}
