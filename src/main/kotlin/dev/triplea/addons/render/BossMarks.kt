package dev.triplea.addons.render

import com.mojang.blaze3d.vertex.PoseStack
import dev.triplea.addons.Edition
import dev.triplea.addons.Extras
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.WorldChangeEvent
import net.fabricmc.fabric.api.client.rendering.v1.SubmitRenderPhases
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.feature.CustomFeatureRenderer
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3
import org.joml.Vector3f
import kotlin.math.sqrt

/**
 * Outlines, boxes and lines on the entities of a boss fight. Each boss helper sets its [Mark]s once per tick, under its
 * own key, and this draws them. Only on your screen.
 */
object BossMarks {

    /** [outline] follows the shape of the entity, [box] is for things without one, [line] starts at your crosshair, [label] goes over the head. The legit version only draws a [mob] you can see. */
    class Mark(
        val entity: Entity, val rgb: Int,
        val outline: Boolean = true, val box: Boolean = false, val line: Boolean = false,
        val label: String? = null, val labelSize: Int = 100, val mob: Boolean = true,
    )

    /** Text at a place of the room. */
    class Label(val at: Vec3, val text: String, val rgb: Int, val size: Int)

    /** A block of the room: a box around it and, with [line], a line from your crosshair. */
    class Spot(val at: BlockPos, val rgb: Int, val line: Boolean)

    private const val LINE_WIDTH = 2.5f

    private val byOwner = HashMap<String, List<Mark>>()
    private val spots = HashMap<String, List<Spot>>()
    private val labels = ArrayList<() -> List<Label>>()
    private var outlines: Map<Int, Int> = emptyMap()
    private var hidden: Set<Int> = emptySet()
    private var broken = false

    fun init() {
        Events.on<WorldChangeEvent> { byOwner.clear(); spots.clear(); outlines = emptyMap(); hidden = emptySet() }
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx ->
            if (!broken) try {
                render(ctx)
            } catch (t: Throwable) {
                broken = true
                System.err.println("[TripleAddons] Boss lines disabled because drawing them failed: $t")
            }
        }
    }

    fun set(owner: String, all: List<Mark>) {
        val marks = all.filter { !it.mob || Edition.shows(it.entity, Extras.Mob.BOSS) }
        if (marks.isEmpty() && owner !in byOwner) return
        if (marks.isEmpty()) byOwner.remove(owner) else byOwner[owner] = marks
        outlines = byOwner.values.flatten().filter { it.outline }.associate { it.entity.id to it.rgb }
    }

    fun setSpots(owner: String, list: List<Spot>) {
        if (list.isEmpty()) spots.remove(owner) else spots[owner] = list
    }

    /** Texts that change every frame, like countdowns. [source] says which ones there are right now. */
    fun labels(source: () -> List<Label>) { labels.add(source) }

    /** Entities that aren't drawn. */
    fun hide(ids: Set<Int>) { hidden = ids }

    @JvmStatic
    fun isHidden(entity: Entity): Boolean = hidden.isNotEmpty() && entity.id in hidden

    @JvmStatic
    fun shouldGlow(entity: Entity): Boolean = outlines.isNotEmpty() && entity.id in outlines

    @JvmStatic
    fun glowColor(entity: Entity): Int = outlines[entity.id] ?: 0xFFFFFF

    private class Seg(val a: Vector3f, val b: Vector3f, val rgb: Int)

    /** Grows with the distance, so it can be read across the room. */
    private fun drawLabel(ctx: LevelRenderContext, text: Component, dx: Double, dy: Double, dz: Double, size: Int) {
        val mc = Minecraft.getInstance()
        val camera = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState
        val dist = sqrt(dx * dx + dy * dy + dz * dz).toFloat()
        val s = 0.025f * (dist * 0.2f).coerceIn(2f, 9f) * (size.coerceIn(50, 400) / 100f)
        val line = text.visualOrderText
        val stack = ctx.poseStack()
        stack.pushPose()
        stack.translate(dx, dy + 9 * s, dz)
        stack.rotateAround(camera.orientation, 0f, 0f, 0f) // same name in 26.2 and 26.3
        stack.scale(s, -s, s)
        ctx.submitNodeCollector().submitText(stack, -mc.font.width(line) / 2f, 0f, line, true, Font.DisplayMode.SEE_THROUGH, 0xF000F0, -1, 0, 0)
        stack.popPose()
    }

    private fun render(ctx: LevelRenderContext) {
        val mc = Minecraft.getInstance()
        val camera = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState
        val cam = camera.pos
        for (source in labels) for (l in source()) {
            drawLabel(ctx, Component.literal(l.text).withColor(l.rgb), l.at.x - cam.x, l.at.y - cam.y, l.at.z - cam.z, l.size)
        }
        if (byOwner.isEmpty() && spots.isEmpty()) return
        val type = TracerRenderTypes.LINES ?: return
        val partial = mc.deltaTracker.getGameTimeDeltaPartialTick(true)
        val pose = ctx.poseStack().last().pose()
        fun view(x: Double, y: Double, z: Double) = pose.transformPosition((x - cam.x).toFloat(), (y - cam.y).toFloat(), (z - cam.z).toFloat(), Vector3f())

        val segs = ArrayList<Seg>()
        fun box(x1: Double, y1: Double, z1: Double, x2: Double, y2: Double, z2: Double, rgb: Int) {
            val xs = doubleArrayOf(x1, x2)
            val ys = doubleArrayOf(y1, y2)
            val zs = doubleArrayOf(z1, z2)
            for (i in 0..1) for (j in 0..1) {
                segs.add(Seg(view(xs[0], ys[i], zs[j]), view(xs[1], ys[i], zs[j]), rgb))
                segs.add(Seg(view(xs[i], ys[0], zs[j]), view(xs[i], ys[1], zs[j]), rgb))
                segs.add(Seg(view(xs[i], ys[j], zs[0]), view(xs[i], ys[j], zs[1]), rgb))
            }
        }
        fun lineTo(x: Double, y: Double, z: Double, rgb: Int) {
            val from = cam.add(Vec3.directionFromRotation(camera.xRot, camera.yRot))
            segs.add(Seg(view(from.x, from.y, from.z), view(x, y, z), rgb))
        }
        for (m in byOwner.values.flatten()) {
            val e = m.entity
            if (e.isRemoved) continue
            val at = e.getPosition(partial)
            if (m.box) {
                val r = e.bbWidth / 2.0 + 0.1
                box(at.x - r, at.y, at.z - r, at.x + r, at.y + e.bbHeight, at.z + r, m.rgb)
            }
            m.label?.let { drawLabel(ctx, Component.literal(it), at.x - cam.x, at.y + e.bbHeight + 0.6 - cam.y, at.z - cam.z, m.labelSize) }
            if (m.line) lineTo(at.x, at.y + e.bbHeight / 2.0, at.z, m.rgb)
        }
        for (s in spots.values.flatten()) {
            val (x, y, z) = Triple(s.at.x.toDouble(), s.at.y.toDouble(), s.at.z.toDouble())
            box(x, y, z, x + 1, y + 1, z + 1, s.rgb)
            if (s.line) lineTo(x + 0.5, y + 0.5, z + 0.5, s.rgb)
        }
        if (segs.isEmpty()) return
        AlwaysOnTop.requested = true
        ctx.submitNodeCollector().submitCustom(
            SubmitRenderPhases.ALWAYS_ON_TOP,
            CustomFeatureRenderer.Submit(PoseStack().last().copy(), type, SubmitNodeCollector.CustomGeometryRenderer { _, out ->
                for (s in segs) {
                    val n = Vector3f(s.b).sub(s.a)
                    if (n.lengthSquared() < 1e-8f) continue
                    n.normalize()
                    val r = ((s.rgb shr 16) and 0xFF) / 255f
                    val g = ((s.rgb shr 8) and 0xFF) / 255f
                    val b = (s.rgb and 0xFF) / 255f
                    for (p in arrayOf(s.a, s.b)) {
                        out.addVertex(p.x, p.y, p.z)
                        out.setColor(r, g, b, 1f)
                        out.setNormal(n.x, n.y, n.z)
                        out.setLineWidth(LINE_WIDTH)
                    }
                }
            }),
        )
    }
}
