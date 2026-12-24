/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/render/world/batches/LineBatch.kt
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/StarMobESP.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature

import com.mojang.blaze3d.vertex.PoseStack
import dev.triplea.addons.Edition
import dev.triplea.addons.Extras
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.render.AlwaysOnTop
import dev.triplea.addons.render.TracerRenderTypes
import dev.triplea.addons.util.DungeonState
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.rendering.v1.SubmitRenderPhases
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.feature.CustomFeatureRenderer
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.ambient.Bat
import net.minecraft.world.phys.Vec3
import org.joml.Vector3f
import kotlin.math.sqrt

/**
 * Draws a line from your crosshair to the dungeon bats that are close to you.
 * Bats behind walls are only for the cheater version, see [Edition].
 * Dungeon bats are recognised by their health: a Bat with 100/200/400/800 max health.
 */
object BatTracer {

    private val BAT_HEALTHS = setOf(100f, 200f, 400f, 800f)

    private const val LINE_WIDTH = 2.0f

    /** Bats that passed the range + line-of-sight check on the last tick. */
    private var visible: List<Bat> = emptyList()

    /** Entity ids that must glow (read by the mixins every frame). */
    @Volatile
    private var glowing: Set<Int> = emptySet()

    /** Called from MixinMinecraft / MixinEntity. */
    @JvmStatic
    fun shouldGlow(entity: Entity): Boolean = glowing.isNotEmpty() && entity.id in glowing

    /** Called from MixinEntity: outline color, 0xRRGGBB. */
    @JvmStatic
    fun glowColor(): Int = AddonsConfig.data.batColor and 0xFFFFFF

    private class Segment(
        val x1: Float, val y1: Float, val z1: Float,
        val x2: Float, val y2: Float, val z2: Float,
        val nx: Float, val ny: Float, val nz: Float,
    )

    fun init() {
        ClientTickEvents.END_CLIENT_TICK.register { mc -> onTick(mc) }
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx -> render(ctx) }
    }

    private fun onTick(mc: Minecraft) {
        val level = mc.level
        val player = mc.player
        val config = AddonsConfig.data
        if (level == null || player == null || !config.batTracer || !DungeonState.inDungeon) {
            visible = emptyList()
            glowing = emptySet()
            return
        }

        val range = config.batTracerRange.coerceIn(5, 100).toDouble()
        val maxDistSq = range * range

        visible = level.getEntitiesOfClass(Bat::class.java, player.boundingBox.inflate(range))
            .filter { bat ->
                !bat.isRemoved && bat.isAlive &&
                    bat.maxHealth in BAT_HEALTHS &&
                    player.distanceToSqr(bat) <= maxDistSq &&
                    Edition.shows(bat, Extras.Mob.BAT)
            }
        glowing = if (config.batHighlight) visible.mapTo(HashSet()) { it.id } else emptySet()
    }

    /** `/ta bats debug`: why a bat is (not) being drawn. */
    fun debugReport(): List<String> {
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return listOf("No world loaded.")
        val player = mc.player ?: return listOf("No player.")
        val config = AddonsConfig.data
        val range = config.batTracerRange.coerceIn(5, 100).toDouble()
        val bats = level.getEntitiesOfClass(Bat::class.java, player.boundingBox.inflate(range))
        val lines = ArrayList<String>()
        lines.add("in dungeon: ${DungeonState.inDungeon} (floor ${DungeonState.floor}), tracer on: ${config.batTracer}, through walls: ${Edition.extras?.throughWalls(Extras.Mob.BAT) == true}, range: ${range.toInt()}")
        lines.add("bats in range: ${bats.size}, drawn right now: ${visible.size}")
        bats.take(6).forEach { bat ->
            lines.add(
                "  bat hp=${bat.maxHealth} dist=${"%.1f".format(sqrt(player.distanceToSqr(bat)))} " +
                    "healthOk=${bat.maxHealth in BAT_HEALTHS} los=${Edition.inSight(bat)}",
            )
        }
        return lines
    }

    /** Set to true if drawing the line ever throws (different Minecraft version): the line is then turned off. */
    private var lineBroken = false

    private fun render(ctx: LevelRenderContext) {
        AlwaysOnTop.requested = false // set again below only while there is something to draw
        if (lineBroken) return
        try {
            renderLines(ctx)
        } catch (t: Throwable) {
            lineBroken = true
            AlwaysOnTop.requested = false
            System.err.println("[TripleAddons] Bat line disabled because drawing it failed: $t")
        }
    }

    private fun renderLines(ctx: LevelRenderContext) {
        val lineType = TracerRenderTypes.LINES ?: return
        val bats = visible
        if (bats.isEmpty()) return
        val config = AddonsConfig.data
        if (!config.batTracerLine) return

        val mc = Minecraft.getInstance()
        val camera = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState
        val partial = mc.deltaTracker.getGameTimeDeltaPartialTick(true)
        val camPos = camera.pos
        // The line starts one block in front of the camera (the crosshair)
        val start = camPos.add(Vec3.directionFromRotation(camera.xRot, camera.yRot))

        val color = config.batColor
        val cr = ((color shr 16) and 0xFF) / 255f
        val cg = ((color shr 8) and 0xFF) / 255f
        val cb = (color and 0xFF) / 255f

        val stack = ctx.poseStack()
        stack.pushPose()
        stack.translate(-camPos.x, -camPos.y, -camPos.z)
        val pose = stack.last()

        val tmpPos = Vector3f()
        val tmpDir = Vector3f()
        val segments = ArrayList<Segment>(bats.size)

        for (bat in bats) {
            if (bat.isRemoved) continue
            val ex = bat.xo + (bat.x - bat.xo) * partial
            val ey = bat.yo + (bat.y - bat.yo) * partial + bat.bbHeight / 2.0
            val ez = bat.zo + (bat.z - bat.zo) * partial

            var dx = (ex - start.x).toFloat()
            var dy = (ey - start.y).toFloat()
            var dz = (ez - start.z).toFloat()
            val lenSq = dx * dx + dy * dy + dz * dz
            if (lenSq > 0f) {
                val inv = 1f / sqrt(lenSq)
                dx *= inv; dy *= inv; dz *= inv
            }

            pose.pose().transformPosition(start.x.toFloat(), start.y.toFloat(), start.z.toFloat(), tmpPos)
            val x1 = tmpPos.x; val y1 = tmpPos.y; val z1 = tmpPos.z
            pose.pose().transformPosition(ex.toFloat(), ey.toFloat(), ez.toFloat(), tmpPos)
            val x2 = tmpPos.x; val y2 = tmpPos.y; val z2 = tmpPos.z
            pose.normal().transform(tmpDir.set(dx, dy, dz))

            segments.add(Segment(x1, y1, z1, x2, y2, z2, tmpDir.x, tmpDir.y, tmpDir.z))
        }
        stack.popPose()
        if (segments.isEmpty()) return
        AlwaysOnTop.requested = true // 26.3: makes vanilla run the always-on-top phase this frame

        // Vertices are already in view space, so they are submitted with an identity pose
        val identity = PoseStack().last().copy()
        ctx.submitNodeCollector().submitCustom(
            SubmitRenderPhases.ALWAYS_ON_TOP,
            CustomFeatureRenderer.Submit(
                identity,
                lineType,
                SubmitNodeCollector.CustomGeometryRenderer { _, consumer ->
                    for (s in segments) {
                        consumer.addVertex(s.x1, s.y1, s.z1)
                        consumer.setColor(cr, cg, cb, 1f)
                        consumer.setNormal(s.nx, s.ny, s.nz)
                        consumer.setLineWidth(LINE_WIDTH)

                        consumer.addVertex(s.x2, s.y2, s.z2)
                        consumer.setColor(cr, cg, cb, 1f)
                        consumer.setNormal(s.nx, s.ny, s.nz)
                        consumer.setLineWidth(LINE_WIDTH)
                    }
                },
            ),
        )
    }
}
