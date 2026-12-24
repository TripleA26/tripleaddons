package dev.triplea.addons.feature

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.DungeonState
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.world.phys.Vec3
import org.joml.Vector3f
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The mage beam in your own style. Hypixel draws it with a line of firework particles; [BeamFinder] puts them together
 * and a beam with your color, shape and size is drawn in their place. Only what you see changes.
 */
object MageBeam {

    private class Shot(val from: Vec3, var to: Vec3, val born: Long, val mine: Boolean, val seed: Int)

    private val d get() = AddonsConfig.data
    private val finder = BeamFinder<ClientboundLevelParticlesPacket>()
    private val lock = Any()

    private val shots = ArrayList<Shot>()
    private val shotOf = IdentityHashMap<BeamFinder.Beam<*>, Shot>()

    /** Particles that turned out not to be a beam and go back to the game. */
    private val back = Collections.newSetFromMap(IdentityHashMap<ClientboundLevelParticlesPacket, Boolean>())
    private var lastSeen: ClientboundLevelParticlesPacket? = null
    private var broken = false

    /** /ta beamdebug: the kinds of particles near you, in case Hypixel changes the one of the beam. */
    @Volatile
    var debug = false
    private val debugCounts = HashMap<String, Int>()
    private var debugAt = 0L

    fun init() {
        Events.on<TickEvent> { tick() }
        Events.on<WorldChangeEvent> { synchronized(lock) { finder.clear(); shots.clear(); shotOf.clear(); back.clear() } }
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx -> render(ctx) }
    }

    /** Names changed between versions (getX in 26.2, x in 26.3), so they are looked up once. */
    internal object P {
        private val c = ClientboundLevelParticlesPacket::class.java
        private fun m(vararg names: String) = names.firstNotNullOf { n -> runCatching { c.getMethod(n) }.getOrNull() }
        val particle = m("getParticle", "particle")
        val x = m("getX", "x"); val y = m("getY", "y"); val z = m("getZ", "z")
    }

    /** True when the particle is held back. May come from any thread, and twice for the same packet. */
    @JvmStatic
    fun onParticle(p: ClientboundLevelParticlesPacket): Boolean {
        if (broken || (!d.mageBeam && !debug)) return false
        try {
            val type = (P.particle.invoke(p) as ParticleOptions).type
            val at = Vec3(P.x.invoke(p) as Double, P.y.invoke(p) as Double, P.z.invoke(p) as Double)
            if (debug) count(type, at)
            if (!d.mageBeam || !DungeonState.inDungeon || type != ParticleTypes.FIREWORK) return false
            synchronized(lock) {
                if (back.remove(p)) return false
                if (lastSeen === p) return false
                lastSeen = p
                val now = System.currentTimeMillis()
                val hide = d.beamHideParticles
                val beam = finder.add(at.x, at.y, at.z, now, if (hide) p else null)
                val shot = shotOf[beam]
                if (shot != null) shot.to = at
                else if (beam.found) {
                    val from = Vec3(beam.x, beam.y, beam.z)
                    val eye = Minecraft.getInstance().player?.eyePosition
                    val mine = eye != null && eye.distanceTo(from) < 3.0
                    if (mine || d.beamWhose == 0) Shot(from, at, now, mine, now.toInt()).let { shotOf[beam] = it; shots.add(it) }
                }
                return hide
            }
        } catch (t: Throwable) {
            fail(t)
            return false
        }
    }

    private fun tick() {
        if (debug) sayDebug()
        val again = ArrayList<ClientboundLevelParticlesPacket>()
        synchronized(lock) {
            val now = System.currentTimeMillis()
            for (b in finder.finished(now)) {
                // Not a beam, or one you chose to see as always
                if (shotOf.remove(b) == null) { again.addAll(b.held); back.addAll(b.held) }
            }
            shots.removeAll { now - it.born > life() }
        }
        val connection = Minecraft.getInstance().connection ?: return
        for (p in again) connection.handleParticleEvent(p)
        synchronized(lock) { back.removeAll(again.toSet()) }
    }

    private fun life() = d.beamTimeMs.coerceIn(100, 3000).toLong()

    /** A beam from where you are looking from, to see your style. */
    fun test() {
        val player = Minecraft.getInstance().player ?: return
        val from = player.eyePosition
        val to = from.add(player.lookAngle.scale(18.0))
        synchronized(lock) { shots.add(Shot(from, to, System.currentTimeMillis(), true, System.currentTimeMillis().toInt())) }
    }

    // ───────────────────────── Style ─────────────────────────

    /** Color of a part of the beam, [p] from 0 (you) to 1 (the end). */
    fun colorAt(p: Double, seconds: Double): Int {
        val spec = NameColors.Spec(
            d.beamMode, d.beamColor, listOf(d.beamColor, d.beamColor2), false,
            DungeonMapHud.classColor("Mage") and 0xFFFFFF, d.beamMove, d.beamSpeed.coerceIn(25, 300),
        )
        return NameColors.at((p * PARTS).toInt(), PARTS + 1, seconds, spec)
    }

    private const val PARTS = 32

    /** How far to the side (x) and up (y) the beam goes at [p], in blocks, for a beam [length] long. */
    fun offset(p: Double, length: Double, seconds: Double, seed: Int): Pair<Double, Double> = when (d.beamShape) {
        1 -> {
            val a = p * length * 2.2 - seconds * 9
            val r = (0.06 + d.beamWidth / 100.0) * min(1.0, p * 6)
            cos(a) * r to sin(a) * r
        }
        2 -> {
            val step = (seconds * 18).toInt() + seed
            val i = (p * PARTS).toInt()
            val r = (0.10 + d.beamWidth / 100.0) * min(1.0, min(p, 1 - p) * 8)
            noise(i, step) * r to noise(i + 977, step) * r
        }
        else -> 0.0 to 0.0
    }

    private fun noise(i: Int, step: Int): Double {
        var h = i * 374761393 + step * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xFFFF) / 32767.5 - 1.0
    }

    /** Pulses: bright pieces that travel along the beam. */
    fun strength(p: Double, length: Double, seconds: Double): Double =
        if (d.beamShape != 3) 1.0 else { val v = 0.5 + 0.5 * cos(2 * PI * (p * length / 2.2 - seconds * 3)); 0.12 + 0.88 * v * v }

    // ───────────────────────── Drawing ─────────────────────────

    private fun render(ctx: LevelRenderContext) {
        if (broken || !d.mageBeam && shots.isEmpty()) return
        val list = synchronized(lock) { shots.toList() }
        if (list.isEmpty()) return
        try {
            for (s in list) draw(ctx, s)
        } catch (t: Throwable) {
            fail(t)
        }
    }

    private class Point(val at: Vec3, val color: Int, val strength: Double, val thin: Double)

    private fun draw(ctx: LevelRenderContext, s: Shot) {
        val mc = Minecraft.getInstance()
        val age = (System.currentTimeMillis() - s.born) / life().toDouble()
        if (age !in 0.0..1.0) return
        val camera = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState
        val cam = camera.pos

        // From your hand instead of the middle of your eyes, where you would only see a dot
        var from = s.from
        val fromHand = s.mine && mc.options.cameraType.isFirstPerson
        if (fromHand) {
            val look = Vec3.directionFromRotation(camera.xRot, camera.yRot)
            val right = Vec3.directionFromRotation(0f, camera.yRot + 90f)
            from = cam.add(look.scale(0.9)).add(right.scale(0.38)).add(0.0, -0.32, 0.0)
        }
        val along = s.to.subtract(from)
        val length = along.length()
        if (length < 0.5) return
        val dir = along.scale(1 / length)
        val side = dir.cross(if (kotlin.math.abs(dir.y) > 0.95) Vec3(1.0, 0.0, 0.0) else Vec3(0.0, 1.0, 0.0)).normalize()
        val up = side.cross(dir)

        val left = 1 - age
        // The last part of its life is when it goes away
        val going = min(1.0, left / 0.6)
        val alpha = if (d.beamEnd == 0) going else 1.0
        val thin = if (d.beamEnd == 1) going else 1.0
        val start = if (d.beamEnd == 2) 1 - going else 0.0

        val seconds = System.nanoTime() / 1e9
        val n = if (d.beamShape == 1) min(160, max(PARTS, (length * 6).toInt())) else PARTS
        val points = (0..n).map { i ->
            val p = start + (1 - start) * i / n
            val (a, b) = offset(p, length, seconds, s.seed)
            Point(from.add(dir.scale(p * length)).add(side.scale(a)).add(up.scale(b)).subtract(cam), colorAt(p, seconds), strength(p, length, seconds),
                if (fromHand) min(1.0, 0.2 + p * length / 5) else 1.0) // thinner at your hand, where it's very close to the camera
        }

        val stack = ctx.poseStack()
        val pose = stack.last().pose()
        val half = d.beamWidth.coerceIn(1, 60) / 200.0 * thin
        val opacity = d.beamOpacity.coerceIn(10, 100) / 100.0 * alpha
        val glow = d.beamGlow.coerceIn(0, 100) / 100.0

        // Each layer of light is a bit further away than the one inside it, or they would flicker on each other
        fun ribbon(out: VertexConsumer, width: Double, strength: Double, layer: Int) {
            val away = 1 + layer * 0.004
            // Mostly the way the whole beam goes: looking along a spiral or a lightning, its own way turns around all the time
            val axis = points.last().at.subtract(points.first().at).normalize()
            fun corner(p: Point, next: Vec3): Pair<Vector3f, Vector3f> {
                // Turned to the camera, so it looks round from everywhere
                val across = next.normalize().scale(0.5).add(axis).cross(p.at).normalize().scale(width * p.thin)
                fun v(q: Vec3) = pose.transformPosition((q.x * away).toFloat(), (q.y * away).toFloat(), (q.z * away).toFloat(), Vector3f())
                return v(p.at.add(across)) to v(p.at.subtract(across))
            }
            for (i in 0 until points.size - 1) {
                val a = points[i]; val b = points[i + 1]
                val dirA = (if (i > 0) b.at.subtract(points[i - 1].at) else b.at.subtract(a.at))
                val dirB = (if (i + 2 < points.size) points[i + 2].at.subtract(a.at) else b.at.subtract(a.at))
                val (a1, a2) = corner(a, dirA)
                val (b1, b2) = corner(b, dirB)
                fun put(v: Vector3f, p: Point) {
                    val al = (strength * p.strength * 255).toInt().coerceIn(0, 255)
                    out.addVertex(v.x, v.y, v.z).setColor(p.color shr 16 and 0xFF, p.color shr 8 and 0xFF, p.color and 0xFF, al)
                }
                put(a1, a); put(a2, a); put(b2, b); put(b1, b)
                // The other way round too: this kind of drawing hides the back of things
                put(b1, b); put(b2, b); put(a2, a); put(a1, a)
            }
            if (d.beamHit && age < 0.7) ring(out, points.last(), width, strength * (1 - age / 0.7), age, side, up, pose)
        }

        val identity = PoseStack()
        ctx.submitNodeCollector().submitCustomGeometry(identity, RenderTypes.debugQuads(), SubmitNodeCollector.CustomGeometryRenderer { _, out -> ribbon(out, half, opacity, 0) })
        if (glow > 0) ctx.submitNodeCollector().submitCustomGeometry(identity, RenderTypes.lightning(), SubmitNodeCollector.CustomGeometryRenderer { _, out ->
            for (layer in 1..3) ribbon(out, half * (1 + layer * 1.1) + 0.01 * layer, opacity * glow * 0.42 / layer, layer)
        })
    }

    /** A ring that opens where the beam ends. */
    private fun ring(out: VertexConsumer, end: Point, width: Double, strength: Double, age: Double, side: Vec3, up: Vec3, pose: org.joml.Matrix4f) {
        val r = 0.15 + age * 0.9
        val sides = 20
        fun at(i: Int, radius: Double): Vector3f {
            val a = 2 * PI * i / sides
            val q = end.at.add(side.scale(cos(a) * radius)).add(up.scale(sin(a) * radius))
            return pose.transformPosition(q.x.toFloat(), q.y.toFloat(), q.z.toFloat(), Vector3f())
        }
        val al = (strength * 255).toInt().coerceIn(0, 255)
        fun put(v: Vector3f) { out.addVertex(v.x, v.y, v.z).setColor(end.color shr 16 and 0xFF, end.color shr 8 and 0xFF, end.color and 0xFF, al) }
        for (i in 0 until sides) {
            val a = at(i, r); val b = at(i + 1, r); val c = at(i + 1, r + width * 1.5); val e = at(i, r + width * 1.5)
            put(a); put(b); put(c); put(e)
            put(e); put(c); put(b); put(a)
        }
    }

    private fun fail(t: Throwable) {
        broken = true
        System.err.println("[TripleAddons] Mage beam turned off because it failed: $t")
    }

    // ───────────────────────── Debug ─────────────────────────

    private fun count(type: Any, at: Vec3) {
        val eye = Minecraft.getInstance().player?.eyePosition ?: return
        if (eye.distanceTo(at) > 6) return
        @Suppress("UNCHECKED_CAST")
        val name = BuiltInRegistries.PARTICLE_TYPE.getKey(type as net.minecraft.core.particles.ParticleType<*>)?.path ?: "?"
        synchronized(debugCounts) { debugCounts.merge(name, 1, Int::plus) }
    }

    private fun sayDebug() {
        val now = System.currentTimeMillis()
        if (now - debugAt < 1000) return
        debugAt = now
        val line = synchronized(debugCounts) { debugCounts.entries.joinToString(", ") { "${it.key} x${it.value}" }.also { debugCounts.clear() } }
        if (line.isNotEmpty()) Chat.info("Particles near you: §f$line§7 (in dungeon: ${DungeonState.inDungeon}, beams: ${shots.size})")
    }
}
