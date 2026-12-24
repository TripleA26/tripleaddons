/*
 * Dragon areas from Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/boss/WitherDragonsEnum.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature

import net.minecraft.client.renderer.feature.CustomFeatureRenderer
import net.minecraft.client.renderer.SubmitNodeCollector
import net.fabricmc.fabric.api.client.rendering.v1.SubmitRenderPhases
import dev.triplea.addons.render.TracerRenderTypes
import dev.triplea.addons.render.AlwaysOnTop
import com.mojang.blaze3d.vertex.PoseStack
import dev.triplea.addons.Edition
import dev.triplea.addons.Extras
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.util.DungeonState
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.phys.AABB
import kotlin.math.sqrt

/**
 * M7 P5 visuals (client-side only, nothing is sent):
 *  - the spawn countdown floating over each statue ([DragonSpawnTimer.worldTimers]), seen through walls;
 *  - the outline (glow) around each dragon in its own color;
 *  - the box each dragon has to die in to count, its health over it, and an optional
 *    tracer line in its color.
 */
object DragonVisuals {

    private val ARENA = AABB(0.0, 0.0, 40.0, 112.0, 60.0, 145.0)

    /** Outline colors (0xRRGGBB) by spawn statue. */
    private fun rgb(c: IceSprayTimer.Color) = when (c) {
        IceSprayTimer.Color.RED -> 0xFF4040
        IceSprayTimer.Color.ORANGE -> 0xFFA020
        IceSprayTimer.Color.GREEN -> 0x40FF40
        IceSprayTimer.Color.BLUE -> 0x40E0FF
        IceSprayTimer.Color.PURPLE -> 0xC040FF
    }

    /**
     * Where each dragon has to die for it to count, by statue.
     */
    private val KILL_BOX = mapOf(
        IceSprayTimer.Color.RED to AABB(14.5, 13.0, 45.5, 39.5, 28.0, 70.5),
        IceSprayTimer.Color.ORANGE to AABB(72.0, 8.0, 47.0, 102.0, 28.0, 77.0),
        IceSprayTimer.Color.GREEN to AABB(7.0, 8.0, 80.0, 37.0, 28.0, 110.0),
        IceSprayTimer.Color.BLUE to AABB(71.5, 13.0, 82.5, 96.5, 26.0, 107.5),
        IceSprayTimer.Color.PURPLE to AABB(45.5, 13.0, 113.5, 68.5, 23.0, 136.5),
    )

    /** Where each dragon appears (for the tracer while it is spawning). */
    private val SPAWN_POS = mapOf(
        IceSprayTimer.Color.RED to doubleArrayOf(27.5, 18.0, 59.5),
        IceSprayTimer.Color.ORANGE to doubleArrayOf(85.5, 18.0, 56.5),
        IceSprayTimer.Color.GREEN to doubleArrayOf(27.5, 18.0, 94.5),
        IceSprayTimer.Color.BLUE to doubleArrayOf(84.5, 18.0, 94.5),
        IceSprayTimer.Color.PURPLE to doubleArrayOf(56.5, 18.0, 125.5),
    )

    /** Dragons alive right now, with their statue color (filled every tick). */
    @Volatile
    private var alive: List<Pair<EnderDragon, IceSprayTimer.Color>> = emptyList()
    /** The ones that can be marked. */
    @Volatile
    private var shown: List<Pair<EnderDragon, IceSprayTimer.Color>> = emptyList()
    private val statueById = HashMap<Int, IceSprayTimer.Color>()

    /** Dragon entity id -> outline color. The color is the statue where we first saw it (they fly around later). */
    private val colorById = HashMap<Int, Int>()

    @Volatile
    private var glowing: Map<Int, Int> = emptyMap()

    /** The real health of a dragon, now and the highest seen. */
    private class Health(var now: Float, var top: Float)

    /**
     * From the packets, not from the entity: the game has a limit of 1024 health on your side and cuts the health of the
     * entity to it from time to time, so 800M would turn into 1k until the next hit.
     */
    private val health = HashMap<Int, Health>()

    private var broken = false

    /** On the client thread, after the game has read it. */
    @JvmStatic
    fun onEntityData(packet: ClientboundSetEntityDataPacket) {
        if (!DungeonState.inDungeon) return
        // The health is the only decimal number a dragon has
        val hp = packet.packedItems().firstNotNullOfOrNull { it.value() as? Float } ?: return
        if (Minecraft.getInstance().level?.getEntity(packet.id()) !is EnderDragon) return
        val h = health.getOrPut(packet.id()) { Health(hp, hp) }
        h.now = hp
        if (hp > h.top) h.top = hp
    }

    /** The name the server puts over a dragon: the dragon's own or an armor stand's. */
    @JvmStatic
    fun hidesName(entity: Entity, name: Component): Boolean {
        val d = AddonsConfig.data
        if (!d.dragonHealth || !d.dragonHideName || alive.isEmpty()) return false
        val named = when {
            entity is EnderDragon -> entity
            entity is ArmorStand && ARENA.contains(entity.position()) && "Dragon" in name.string -> alive.minByOrNull { it.first.distanceToSqr(entity) }?.first
            else -> null
        }
        // Without our health over it, the name of the server is the only one
        return named != null && shown.any { it.first === named }
    }

    fun init() {
        Events.on<TickEvent> { onTick(it.mc) }
        Events.on<WorldChangeEvent> { colorById.clear(); statueById.clear(); health.clear(); glowing = emptyMap(); alive = emptyList(); shown = emptyList() }
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx -> render(ctx) }
    }

    private fun onTick(mc: Minecraft) {
        val level = mc.level
        if (level == null || !DungeonState.inDungeon) {
            if (glowing.isNotEmpty()) glowing = emptyMap()
            alive = emptyList()
            shown = emptyList()
            return
        }
        val dragons = level.getEntitiesOfClass(EnderDragon::class.java, ARENA) { !it.isRemoved && it.isAlive && it.health > 0f }
        alive = dragons.map { it to statueById.getOrPut(it.id) { IceSprayTimer.Color.nearest(it.x, it.z) } }
        shown = alive.filter { Edition.shows(it.first, Extras.Mob.BOSS) }
        if (shown.isEmpty() || !AddonsConfig.data.dragonEsp) {
            if (glowing.isNotEmpty()) glowing = emptyMap()
            return
        }
        val map = HashMap<Int, Int>()
        for ((d, c) in shown) map[d.id] = colorById.getOrPut(d.id) { rgb(c) }
        glowing = map
    }

    /** Called from MixinMinecraft / MixinEntity. */
    @JvmStatic
    fun shouldGlow(entity: Entity): Boolean = glowing.isNotEmpty() && entity.id in glowing

    @JvmStatic
    fun glowColor(entity: Entity): Int = glowing[entity.id] ?: 0xFFFFFF

    // ── Floating timers over the statues ──

    private fun render(ctx: LevelRenderContext) {
        if (broken) return
        try {
            val timers = DragonSpawnTimer.worldTimers()
            if (timers.isNotEmpty()) drawTimers(ctx, timers)
            if (DungeonState.inDungeon) {
                drawLines(ctx)
                if (AddonsConfig.data.dragonHealth) drawHealth(ctx)
            }
        } catch (t: Throwable) {
            broken = true
            System.err.println("[TripleAddons] Dragon visuals disabled because drawing them failed: $t")
        }
    }

    private class Seg(val x1: Float, val y1: Float, val z1: Float, val x2: Float, val y2: Float, val z2: Float, val rgb: Int)

    /** Kill boxes and tracers, through walls, in the always-on-top phase like the bat tracer. */
    private fun drawLines(ctx: LevelRenderContext) {
        val d = AddonsConfig.data
        if (!d.dragonBoxes && !d.dragonTracer) return
        val lineType = TracerRenderTypes.LINES ?: return
        val spawningNames = DragonSpawnTimer.spawningNames()
        val now = alive
        if (spawningNames.isEmpty() && now.isEmpty()) return

        val mc = Minecraft.getInstance()
        val camera = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState
        val cam = camera.pos
        val partial = mc.deltaTracker.getGameTimeDeltaPartialTick(true)
        val segs = ArrayList<Seg>()
        // Same as the bat tracer: camera-relative, through the level pose, then submitted with an identity pose
        val pose = ctx.poseStack().last().pose()
        val a = org.joml.Vector3f()
        val b = org.joml.Vector3f()
        fun seg(ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double, c: Int) {
            pose.transformPosition((ax - cam.x).toFloat(), (ay - cam.y).toFloat(), (az - cam.z).toFloat(), a)
            pose.transformPosition((bx - cam.x).toFloat(), (by - cam.y).toFloat(), (bz - cam.z).toFloat(), b)
            segs.add(Seg(a.x, a.y, a.z, b.x, b.y, b.z, c))
        }

        if (d.dragonBoxes) {
            for ((color, box) in KILL_BOX) {
                val active = color.name in spawningNames || now.any { it.second == color }
                if (!active) continue
                val c = rgb(color)
                val x0 = box.minX; val y0 = box.minY; val z0 = box.minZ
                val x1 = box.maxX; val y1 = box.maxY; val z1 = box.maxZ
                // 12 edges
                seg(x0, y0, z0, x1, y0, z0, c); seg(x0, y0, z1, x1, y0, z1, c); seg(x0, y1, z0, x1, y1, z0, c); seg(x0, y1, z1, x1, y1, z1, c)
                seg(x0, y0, z0, x0, y0, z1, c); seg(x1, y0, z0, x1, y0, z1, c); seg(x0, y1, z0, x0, y1, z1, c); seg(x1, y1, z0, x1, y1, z1, c)
                seg(x0, y0, z0, x0, y1, z0, c); seg(x1, y0, z0, x1, y1, z0, c); seg(x0, y0, z1, x0, y1, z1, c); seg(x1, y0, z1, x1, y1, z1, c)
            }
        }
        if (d.dragonTracer) {
            // From one block in front of the camera (the crosshair)
            val start = cam.add(net.minecraft.world.phys.Vec3.directionFromRotation(camera.xRot, camera.yRot))
            for ((dragon, color) in shown) {
                val ex = dragon.xo + (dragon.x - dragon.xo) * partial
                val ey = dragon.yo + (dragon.y - dragon.yo) * partial + dragon.bbHeight / 2.0
                val ez = dragon.zo + (dragon.z - dragon.zo) * partial
                seg(start.x, start.y, start.z, ex, ey, ez, rgb(color))
            }
            // Where the next one appears, only while there is no dragon to follow: two lines are confusing
            if (now.isEmpty()) for (name in spawningNames) {
                val color = IceSprayTimer.Color.entries.firstOrNull { it.name == name } ?: continue
                val p = SPAWN_POS[color] ?: continue
                seg(start.x, start.y, start.z, p[0], p[1], p[2], rgb(color))
            }
        }
        if (segs.isEmpty()) return
        AlwaysOnTop.requested = true

        val identity = PoseStack().last().copy()
        ctx.submitNodeCollector().submitCustom(
            SubmitRenderPhases.ALWAYS_ON_TOP,
            CustomFeatureRenderer.Submit(
                identity,
                lineType,
                SubmitNodeCollector.CustomGeometryRenderer { _, consumer ->
                    for (s in segs) {
                        var nx = s.x2 - s.x1; var ny = s.y2 - s.y1; var nz = s.z2 - s.z1
                        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
                        nx /= len; ny /= len; nz /= len
                        val r = ((s.rgb shr 16) and 0xFF) / 255f
                        val g = ((s.rgb shr 8) and 0xFF) / 255f
                        val b = (s.rgb and 0xFF) / 255f
                        consumer.addVertex(s.x1, s.y1, s.z1); consumer.setColor(r, g, b, 1f); consumer.setNormal(nx, ny, nz); consumer.setLineWidth(2f)
                        consumer.addVertex(s.x2, s.y2, s.z2); consumer.setColor(r, g, b, 1f); consumer.setNormal(nx, ny, nz); consumer.setLineWidth(2f)
                    }
                },
            ),
        )
    }

    /** Health over each dragon, colored by how much is left (green > yellow > gold > red). */
    private fun drawHealth(ctx: LevelRenderContext) {
        val now = shown
        if (now.isEmpty()) return
        val mc = Minecraft.getInstance()
        val font = mc.font
        val camera = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState
        val cam = camera.pos
        val partial = mc.deltaTracker.getGameTimeDeltaPartialTick(true)
        val stack = ctx.poseStack()
        for ((dragon, color) in now) {
            val known = health[dragon.id]
            val hp = known?.now ?: dragon.health
            val frac = hp / (known?.top ?: dragon.maxHealth).coerceAtLeast(1f)
            val code = when {
                frac >= 0.75f -> "§a"
                frac >= 0.5f -> "§e"
                frac >= 0.25f -> "§6"
                else -> "§c"
            }
            val text = if (AddonsConfig.data.dragonHealthName) "${color.code}${color.label} $code${shortHp(hp)}" else "$code${shortHp(hp)}"
            val dx = dragon.xo + (dragon.x - dragon.xo) * partial - cam.x
            val dy = dragon.yo + (dragon.y - dragon.yo) * partial + dragon.bbHeight + 1.0 - cam.y
            val dz = dragon.zo + (dragon.z - dragon.zo) * partial - cam.z
            val dist = sqrt(dx * dx + dy * dy + dz * dz).toFloat()
            val s = 0.025f * (dist * 0.12f).coerceIn(1.6f, 9f) * (AddonsConfig.data.dragonHealthSize.coerceIn(50, 600) / 100f)
            val seq = Component.literal(text).visualOrderText
            val w = font.width(seq)
            stack.pushPose()
            stack.translate(dx, dy, dz)
            stack.rotateAround(camera.orientation, 0f, 0f, 0f) // same name in 26.2 and 26.3
            stack.scale(s, -s, s)
            ctx.submitNodeCollector().submitText(stack, -w / 2f, 0f, seq, true, Font.DisplayMode.SEE_THROUGH, 0xF000F0, -1, 0, 0)
            stack.popPose()
        }
    }

    private fun shortHp(h: Float): String = when {
        h >= 1e9f -> String.format(java.util.Locale.ROOT, "%.2fB", h / 1e9f)
        h >= 1e8f -> String.format(java.util.Locale.ROOT, "%.0fM", h / 1e6f)
        h >= 1e6f -> String.format(java.util.Locale.ROOT, "%.1fM", h / 1e6f)
        h >= 1e3f -> String.format(java.util.Locale.ROOT, "%.0fk", h / 1e3f)
        else -> h.toInt().toString()
    }

    private fun drawTimers(ctx: LevelRenderContext, timers: List<DragonSpawnTimer.WorldTimer>) {
        val mc = Minecraft.getInstance()
        val font = mc.font
        val camera = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState
        val cam = camera.pos
        val stack = ctx.poseStack()
        for (t in timers) {
            val dx = t.x - cam.x
            val dy = t.y - cam.y
            val dz = t.z - cam.z
            val dist = sqrt(dx * dx + dy * dy + dz * dz).toFloat()
            // Grows with distance so it stays readable across the arena
            val s = 0.025f * (dist * 0.12f).coerceIn(1.6f, 9f) * (AddonsConfig.data.dragonWorldTimerSize.coerceIn(50, 400) / 100f)
            val seq = Component.literal(t.text).visualOrderText
            val w = font.width(seq)
            stack.pushPose()
            stack.translate(dx, dy, dz)
            stack.rotateAround(camera.orientation, 0f, 0f, 0f) // same name in 26.2 and 26.3
            stack.scale(s, -s, s)
            ctx.submitNodeCollector().submitText(
                stack, -w / 2f, 0f, seq, true, Font.DisplayMode.SEE_THROUGH, 0xF000F0, -1, 0, 0,
            )
            stack.popPose()
        }
    }
}

/** Healer/Tank: your spray message, big on the screen, at the moment to spray. Movable in the HUD editor. */
object SprayAlert : HudElement("spray_popup", "Spray alert", 0.5f, 0.30f) {
    override val centerAnchored: Boolean get() = true

    override fun isEnabled() = AddonsConfig.data.sprayAlert && AddonsConfig.data.dragonSpawnTimer


    override val background: Boolean get() = false
    override val defaultScale: Float get() = 3f

    fun init() {
        HudManager.register(this)
    }

    override fun shouldShow() = AddonsConfig.data.sprayAlert && AddonsConfig.data.dragonSpawnTimer && DragonSpawnTimer.sprayNow()

    override fun lines(example: Boolean): List<String> = listOf(DragonSpawnTimer.sprayMessage())
}
