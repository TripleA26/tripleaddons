/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/StarMobESP.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature

import com.mojang.blaze3d.vertex.PoseStack
import dev.triplea.addons.Edition
import dev.triplea.addons.Extras
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.render.AlwaysOnTop
import dev.triplea.addons.render.TracerRenderTypes
import dev.triplea.addons.util.DungeonState
import net.fabricmc.fabric.api.client.rendering.v1.SubmitRenderPhases
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.feature.CustomFeatureRenderer
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.Display
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.ExperienceOrb
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.phys.Vec3
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Starred mobs in dungeon clear (client side only: it reads the entities the server already sent, never sends anything).
 *
 * How a starred mob is found: SkyBlock puts the name over a mob in an
 * armor stand ("✯ Zombie Lord 1.2M❤"). The real mob is the entity spawned right before it (id - 1), or 3 before it
 * for Withermancers (the two in between are their skulls). If that fails, the mob standing under the name is used.
 *
 * Options: three kinds with their own color (starred, mini-boss, Fel), outline / box / both, optional
 * line to the nearest or to all of them, range, a white flash when a new one is found, an optional pulse, and a small HUD with how many are left near you.
 */
object StarMobs {

    enum class Kind { STAR, MINI, FEL }

    class Target(val id: Int, val kind: Kind, val since: Long, val label: String = "", val tagId: Int = -1)

    private val MINI_NAMES = setOf(
        "Shadow Assassin", "Lost Adventurer", "Diamond Guy", "King Midas", "Frozen Adventurer", "Angry Archaeologist",
    )

    /** Name armor stand id -> mob id (or -1 = looked at it and it is not a mob we want). */
    private val resolved = HashMap<Int, Int>()

    /** Text of the names that were not starred, to notice when it changes. */
    private val plainNames = HashMap<Int, String>()

    /** Mob id -> what it is and since when we know. Kept across ticks so the flash only happens once. */
    private val known = HashMap<Int, Target>()

    /** Shadow Assassins seen with no name: id -> first position. */
    private val saFirstPos = HashMap<Int, Vec3>()


    /** What is highlighted right now (read every frame by the mixins and the renderer). */
    @Volatile
    private var active: Map<Int, Target> = emptyMap()

    /** Nearest highlighted mob, for the "nearest" line. */
    @Volatile
    private var nearestId: Int = -1

    private var tick = 0
    private var broken = false

    fun init() {
        Events.on<TickEvent> { onTick(it.mc) }
        Events.on<WorldChangeEvent> { reset() }
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx -> render(ctx) }
        HudManager.register(StarMobsHud)
    }

    private fun reset() {
        resolved.clear()
        plainNames.clear()
        known.clear()
        saFirstPos.clear()
        active = emptyMap()
        nearestId = -1
    }

    private fun enabledHere(): Boolean = AddonsConfig.data.starMobs && DungeonState.inDungeon && !DungeonState.inBoss

    private fun onTick(mc: Minecraft) {
        val level = mc.level
        val player = mc.player
        if (level == null || player == null || !enabledHere()) {
            if (active.isNotEmpty()) { active = emptyMap(); nearestId = -1 }
            return
        }
        val cfg = AddonsConfig.data
        val range = cfg.starMobsRange.coerceIn(8, 100).toDouble()
        // Names are looked at 12 blocks further than the range, so a mob is already known when it gets in range
        val box = player.boundingBox.inflate(range + 12)
        tick++

        // 1) Name tags. A name that was not starred is looked at again as soon as its text changes
        //    (Hypixel can fill a name in several steps), so a starred mob lights up the same tick its ✯ arrives.
        //    The name can be an armor stand, a text display, or the mob's own custom name.
        //    Every 2 ticks (0.1 s): fast enough to not notice, half the work. Already known names cost nothing.
        if (tick % 2 == 0) for (tag in level.getEntities(null as Entity?, box) { it is ArmorStand || it is Display.TextDisplay || it is LivingEntity }) {
            val done = resolved[tag.id]
            if (done != null && done >= 0) continue
            val name = nameOf(tag) ?: continue
            if (done != null && plainNames[tag.id] == name) continue
            if (!hasHealth(name)) continue // name not loaded yet (or not a mob), look again next tick
            if (!isStarred(name)) { resolved[tag.id] = -1; plainNames[tag.id] = name; continue }
            plainNames.remove(tag.id)
            val mob = if (tag is LivingEntity && tag !is ArmorStand) tag.takeIf { candidate(it, player) } else findMob(level, tag, name, player)
            if (mob == null) continue // the mob may arrive a tick later
            resolved[tag.id] = mob.id
            if (mob.id !in known) known[mob.id] = Target(mob.id, kindOf(mob, name), System.currentTimeMillis(), MINI_NAMES.firstOrNull { it in name } ?: "", tag.id)
        }

        // 2) Shadow Assassins are invisible and often have no name over them, so they are found by their player
        //    name. Decorative copies in some rooms never move or get hit, so one only counts once it does.
        if (tick % 5 == 0) {
            for (p in level.players()) {
                if (p === player || p.id in known || isRealPlayer(p) || p.gameProfile.name != "Shadow Assassin") continue
                val first = saFirstPos.getOrPut(p.id) { p.position() }
                if (p.position().distanceToSqr(first) > 1.0 || p.hurtTime > 0) {
                    known[p.id] = Target(p.id, Kind.MINI, System.currentTimeMillis(), "Shadow Assassin")
                }
            }
        }

        // 3) What is shown this tick.
        val maxSq = range * range
        val now = HashMap<Int, Target>()
        var best = -1
        var bestSq = Double.MAX_VALUE
        val dead = ArrayList<Int>()
        for (t in known.values) {
            val e = level.getEntity(t.id)
            // Hypixel hides the real health of many mobs (the client sees 0), so a mob is only gone when it or
            // its name is gone, or the name says 0❤.
            if (e == null || e.isRemoved || nameGone(level, t)) { dead.add(t.id); continue }
            if (t.kind == Kind.MINI && !cfg.starMobsMini) continue
            if (t.kind == Kind.FEL && !cfg.starMobsFel) continue
            val d = player.distanceToSqr(e)
            if (d > maxSq) continue
            if (!Edition.shows(e, Extras.Mob.STARRED)) continue
            now[t.id] = t
            if (d < bestSq) { bestSq = d; best = t.id }
        }
        dead.forEach { id -> saFirstPos.remove(id); known.remove(id)?.let { if (it.tagId >= 0) resolved.remove(it.tagId) } }
        if (resolved.size > 2000) { resolved.clear(); plainNames.clear() } // long runs: drop the old armor stands, they are looked at again
        active = now
        nearestId = best
    }

    private val ZERO_HP = Regex("(^|\\s)0❤")

    private fun nameGone(level: ClientLevel, t: Target): Boolean {
        if (t.tagId < 0 || t.tagId == t.id) return false
        val tag = level.getEntity(t.tagId) ?: return true
        if (tag.isRemoved) return true
        val n = nameOf(tag) ?: return false
        return ZERO_HP.containsMatchIn(n)
    }

    /** Only the star in front of the name counts (not stars elsewhere, like the mob's modifier icons). */
    private fun isStarred(name: String): Boolean = STARS.any { it in name }

    private val STARS = charArrayOf('✯', '✮', '★')

    /** Mob names end with their health and a heart. */
    private fun hasHealth(name: String): Boolean = '❤' in name || '♥' in name

    /** Is [e] a mob a starred name could belong to? */
    private fun candidate(e: Entity, player: Player): Boolean =
        e is LivingEntity && e !is ArmorStand && e !is WitherBoss && e !== player && !e.isRemoved &&
            (e !is Player || !isRealPlayer(e))

    /**
     * Many dungeon mobs (Crypt Dreadlord, Lost Adventurer, Shadow Assassin...) are fake players. A real player is
     * in the tab list with a normal (version 4) UUID; an NPC is not, so a teammate under a name never steals it.
     */
    private fun isRealPlayer(p: Player): Boolean =
        p.uuid.version() == 4 && Minecraft.getInstance().connection?.getPlayerInfo(p.uuid) != null

    private fun horizSq(a: Entity, b: Entity): Double {
        val dx = a.x - b.x
        val dz = a.z - b.z
        return dx * dx + dz * dz
    }

    /**
     * The name armor stand moves with its mob, right above it. So the mob found by id only counts if it is really
     * under the name (otherwise a mob next to it could steal the highlight), and if not, the closest mob under the
     * name is used. null = not there yet, looked at again next tick.
     */
    private fun findMob(level: ClientLevel, stand: Entity, name: String, player: Player): Entity? {
        // A name riding the mob (passenger) is the surest link
        stand.vehicle?.let { if (candidate(it, player)) return it }
        val offset = if (name.uppercase().contains("WITHERMANCER")) 3 else 1
        val byId = level.getEntity(stand.id - offset)
        if (byId != null && candidate(byId, player) && horizSq(byId, stand) < 2.25 && byId.y <= stand.y + 0.5 && stand.y - byId.y < 5.0) return byId
        val area = net.minecraft.world.phys.AABB(stand.x - 1.2, stand.y - 5.0, stand.z - 1.2, stand.x + 1.2, stand.y + 0.5, stand.z + 1.2)
        return level.getEntities(stand, area) { it !is ExperienceOrb && candidate(it, player) && it.id !in known }
            .minByOrNull { horizSq(it, stand) }
    }

    private var textBroken = false

    /** Display.TextDisplay.getText() is private; the render state can be empty until the display is drawn. */
    private val getTextMethod: java.lang.reflect.Method by lazy {
        Display.TextDisplay::class.java.getDeclaredMethod("getText").also { it.isAccessible = true }
    }

    /** The text over a mob: armor stand name, text display text, or the entity's own name. */
    private fun nameOf(e: Entity): String? {
        if (e is Display.TextDisplay) {
            if (textBroken) return null
            return try {
                e.textRenderState()?.text()?.string
                    ?: (getTextMethod.invoke(e) as? net.minecraft.network.chat.Component)?.string
            } catch (t: Throwable) {
                textBroken = true
                null
            }
        }
        return e.customName?.string
    }

    private fun kindOf(mob: Entity, name: String): Kind {
        if (EntityType.getKey(mob.type).path == "enderman") return Kind.FEL
        if (MINI_NAMES.any { it in name }) return Kind.MINI
        if (mob is Player && mob.gameProfile.name in MINI_NAMES) return Kind.MINI
        return Kind.STAR
    }

    // ── Colors ──

    private fun baseColor(kind: Kind): Int = when (kind) {
        Kind.STAR -> AddonsConfig.data.starMobsColor
        Kind.MINI -> AddonsConfig.data.starMobsMiniColor
        Kind.FEL -> AddonsConfig.data.starMobsFelColor
    } and 0xFFFFFF

    private const val FLASH_MS = 450L

    /** Color right now, with the flash (just found) and the pulse. 0xRRGGBB. */
    fun colorOf(t: Target, nowMs: Long = System.currentTimeMillis()): Int {
        val cfg = AddonsConfig.data
        var c = baseColor(t.kind)
        if (cfg.starMobsPulse) {
            val f = 0.72f + 0.28f * (0.5f + 0.5f * sin(nowMs / 1000.0 * 2.0 * PI / 1.4).toFloat())
            c = scale(c, f)
        }
        val age = nowMs - t.since
        if (cfg.starMobsFlash && age in 0 until FLASH_MS) c = mix(0xFFFFFF, c, age.toFloat() / FLASH_MS)
        return c
    }

    private fun scale(c: Int, f: Float): Int {
        val r = (((c shr 16) and 0xFF) * f).toInt().coerceIn(0, 255)
        val g = (((c shr 8) and 0xFF) * f).toInt().coerceIn(0, 255)
        val b = ((c and 0xFF) * f).toInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }

    /** a at t=0, b at t=1 (eased). */
    private fun mix(a: Int, b: Int, t: Float): Int {
        val e = 1f - (1f - t) * (1f - t)
        fun ch(s: Int) = (((a shr s) and 0xFF) + ((((b shr s) and 0xFF) - ((a shr s) and 0xFF)) * e)).toInt()
        return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun outlineOn() = AddonsConfig.data.starMobsStyle != 1
    private fun boxOn() = AddonsConfig.data.starMobsStyle != 0

    /** Called from MixinMinecraft / MixinEntity. */
    @JvmStatic
    fun shouldGlow(entity: Entity): Boolean {
        val a = active
        return a.isNotEmpty() && outlineOn() && entity.id in a
    }

    @JvmStatic
    fun glowColor(entity: Entity): Int = active[entity.id]?.let { colorOf(it) } ?: 0xFFFFFF

    // ── HUD data ──

    fun counts(): IntArray {
        val out = IntArray(3)
        for (t in active.values) out[t.kind.ordinal]++
        return out
    }

    /** Nearest mini-boss shown: name and distance. */
    fun nearestMini(): Pair<String, Int>? {
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return null
        val player = mc.player ?: return null
        return active.values.asSequence().filter { it.kind == Kind.MINI }
            .mapNotNull { t -> level.getEntity(t.id)?.let { t to it } }
            .minByOrNull { player.distanceToSqr(it.second) }
            ?.let { (t, e) -> t.label.ifEmpty { "Mini-boss" } to sqrt(player.distanceToSqr(e)).toInt() }
    }

    fun visibleNow(): Boolean = enabledHere()

    /** `/ta starred debug` */
    fun debugReport(): List<String> {
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return listOf("No world loaded.")
        val c = counts()
        val lines = ArrayList<String>()
        lines.add("on: ${AddonsConfig.data.starMobs}, in dungeon: ${DungeonState.inDungeon}, in boss: ${DungeonState.inBoss}")
        lines.add("known: ${known.size}, shown: ${active.size} (starred ${c[0]}, mini ${c[1]}, fel ${c[2]}), tags looked at: ${resolved.size}")
        val player = mc.player
        if (player != null) {
            val near = level.getEntities(null as Entity?, player.boundingBox.inflate(10.0)) { it !== player }
                .mapNotNull { e -> nameOf(e)?.takeIf { hasHealth(it) }?.let { e to it } }
                .sortedBy { player.distanceToSqr(it.first) }
            val npcs = level.players().filter { it !== player && !isRealPlayer(it) && it.distanceToSqr(player) < 400.0 }
            lines.add("NPC players within 20 blocks: " + npcs.take(5).joinToString { "${it.gameProfile.name}#${it.id}${if (it.isInvisible) " (invisible)" else ""}${if (it.id in known) " ✔" else ""}" })
            lines.add("names with ❤ within 10 blocks: ${near.size}")
            near.take(4).forEach { (e, n) ->
                val odd = n.filter { it.code > 127 }.map { "U+%04X".format(it.code) }.distinct().joinToString(" ")
                val under = level.getEntities(e, e.boundingBox.inflate(1.5, 5.0, 1.5)) { it !is ArmorStand }
                lines.add(
                    "  ${EntityType.getKey(e.type).path}#${e.id} '$n' starred=${isStarred(n)} mob=${resolved[e.id]} ride=${e.vehicle?.id} [$odd] under: " +
                        under.take(3).joinToString { "${EntityType.getKey(it.type).path}#${it.id}" },
                )
            }
        }
        active.values.take(6).forEach { t ->
            val e = level.getEntity(t.id)
            lines.add("  ${t.kind} #${t.id} ${e?.let { EntityType.getKey(it.type).path } ?: "?"}")
        }
        return lines
    }

    // ── World render: boxes and lines ──

    private class Seg(val a: Vector3f, val b: Vector3f, val n: Vector3f, val r: Float, val g: Float, val bl: Float, val alpha: Float)

    private fun render(ctx: LevelRenderContext) {
        if (broken) return
        val shown = active
        if (shown.isEmpty()) return
        val cfg = AddonsConfig.data
        if (!boxOn() && cfg.starMobsTracer == 0) return
        try {
            draw(ctx, shown)
        } catch (t: Throwable) {
            broken = true
            System.err.println("[TripleAddons] Starred mob boxes disabled because drawing them failed: $t")
        }
    }

    private fun draw(ctx: LevelRenderContext, shown: Map<Int, Target>) {
        val lineType = TracerRenderTypes.LINES ?: return
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return
        val cfg = AddonsConfig.data
        val camera = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState
        val partial = mc.deltaTracker.getGameTimeDeltaPartialTick(true)
        val cam = camera.pos
        val crosshair = cam.add(Vec3.directionFromRotation(camera.xRot, camera.yRot))
        val nowMs = System.currentTimeMillis()

        val stack = ctx.poseStack()
        stack.pushPose()
        stack.translate(-cam.x, -cam.y, -cam.z)
        val pose = stack.last()
        fun view(x: Double, y: Double, z: Double) = pose.pose().transformPosition(x.toFloat(), y.toFloat(), z.toFloat(), Vector3f())
        fun normal(dx: Float, dy: Float, dz: Float): Vector3f {
            val l = sqrt(dx * dx + dy * dy + dz * dz).takeIf { it > 0f } ?: 1f
            return pose.normal().transform(Vector3f(dx / l, dy / l, dz / l))
        }

        val segs = ArrayList<Seg>()
        val boxAlpha = cfg.starMobsBoxOpacity.coerceIn(10, 100) / 100f
        for (t in shown.values) {
            val e = level.getEntity(t.id) ?: continue
            val c = colorOf(t, nowMs)
            val r = ((c shr 16) and 0xFF) / 255f
            val g = ((c shr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            val ex = e.xo + (e.x - e.xo) * partial
            val ey = e.yo + (e.y - e.yo) * partial
            val ez = e.zo + (e.z - e.zo) * partial

            if (boxOn()) {
                val hw = e.bbWidth / 2.0 + 0.05
                val h = e.bbHeight + 0.05
                val xs = doubleArrayOf(ex - hw, ex + hw)
                val ys = doubleArrayOf(ey - 0.02, ey + h)
                val zs = doubleArrayOf(ez - hw, ez + hw)
                // 12 edges: 4 along each axis
                for (i in 0..1) for (j in 0..1) {
                    segs.add(Seg(view(xs[0], ys[i], zs[j]), view(xs[1], ys[i], zs[j]), normal(1f, 0f, 0f), r, g, b, boxAlpha))
                    segs.add(Seg(view(xs[i], ys[0], zs[j]), view(xs[i], ys[1], zs[j]), normal(0f, 1f, 0f), r, g, b, boxAlpha))
                    segs.add(Seg(view(xs[i], ys[j], zs[0]), view(xs[i], ys[j], zs[1]), normal(0f, 0f, 1f), r, g, b, boxAlpha))
                }
            }

            val tracer = cfg.starMobsTracer == 2 || (cfg.starMobsTracer == 1 && t.id == nearestId)
            if (tracer) {
                val ty = ey + e.bbHeight / 2.0
                segs.add(
                    Seg(
                        view(crosshair.x, crosshair.y, crosshair.z), view(ex, ty, ez),
                        normal((ex - crosshair.x).toFloat(), (ty - crosshair.y).toFloat(), (ez - crosshair.z).toFloat()),
                        r, g, b, 1f,
                    ),
                )
            }
        }
        stack.popPose()
        if (segs.isEmpty()) return
        AlwaysOnTop.requested = true

        val width = cfg.starMobsLineWidth.coerceIn(1, 5).toFloat()
        val identity = PoseStack().last().copy()
        ctx.submitNodeCollector().submitCustom(
            SubmitRenderPhases.ALWAYS_ON_TOP,
            CustomFeatureRenderer.Submit(
                identity,
                lineType,
                SubmitNodeCollector.CustomGeometryRenderer { _, consumer ->
                    for (s in segs) {
                        consumer.addVertex(s.a.x, s.a.y, s.a.z)
                        consumer.setColor(s.r, s.g, s.bl, s.alpha)
                        consumer.setNormal(s.n.x, s.n.y, s.n.z)
                        consumer.setLineWidth(width)
                        consumer.addVertex(s.b.x, s.b.y, s.b.z)
                        consumer.setColor(s.r, s.g, s.bl, s.alpha)
                        consumer.setNormal(s.n.x, s.n.y, s.n.z)
                        consumer.setLineWidth(width)
                    }
                },
            ),
        )
    }
}

/**
 * How many starred mobs are left near you, and the nearest mini-boss. Movable in /ta hud.
 * Drawn by hand so the numbers use your exact colors (chat codes only have 16).
 */
object StarMobsHud : HudElement("star_mobs", "Starred mobs", 0.02f, 0.42f) {

    override fun isEnabled() = AddonsConfig.data.starMobs && AddonsConfig.data.starMobsHud


    private const val GRAY = 0xFFAAAAAA.toInt()

    override fun shouldShow() = AddonsConfig.data.starMobs && AddonsConfig.data.starMobsHud && StarMobs.visibleNow()

    /** One line = pieces of (text, ARGB). */
    private fun rows(example: Boolean): List<List<Pair<String, Int>>> {
        val cfg = AddonsConfig.data
        val c = if (example) intArrayOf(4, 1, 1) else StarMobs.counts()
        fun argb(rgb: Int) = (rgb and 0xFFFFFF) or (0xFF shl 24)
        if (!example && c.sum() == 0) return listOf(listOf("Starred " to GRAY, (if (Edition.cheater) "none near" else "none in sight") to 0xFF55FF55.toInt()))
        val first = ArrayList<Pair<String, Int>>()
        first.add("Starred " to GRAY)
        first.add("${c[0]}" to argb(cfg.starMobsColor))
        if (cfg.starMobsFel && c[2] > 0) { first.add("  Fel " to GRAY); first.add("${c[2]}" to argb(cfg.starMobsFelColor)) }
        val out = arrayListOf<List<Pair<String, Int>>>(first)
        val mini = if (example) "Lost Adventurer" to 14 else StarMobs.nearestMini()
        if (cfg.starMobsMini && mini != null) out.add(listOf(mini.first to argb(cfg.starMobsMiniColor), " ${mini.second}m" to GRAY))
        return out
    }

    /** draw() gets only the strings, so it remembers which kind of lines were asked for last. */
    private var lastExample = false

    override fun lines(example: Boolean): List<String> {
        lastExample = example
        return rows(example).map { r -> r.joinToString("") { it.first } }
    }

    override fun draw(ctx: net.minecraft.client.gui.GuiGraphicsExtractor, lines: List<String>, screenW: Int, screenH: Int) {
        if (lines.isEmpty()) return
        val font = Minecraft.getInstance().font
        val rows = rows(lastExample)
        val p = pos
        val b = bounds(lines, screenW, screenH)
        if (background && AddonsConfig.data.hudBgOpacity > 0) {
            ctx.fill(b[0].toInt(), b[1].toInt(), b[2].toInt(), b[3].toInt(), (AddonsConfig.data.hudBgOpacity.coerceIn(0, 100) * 255 / 100) shl 24)
        }
        val rightAlign = (b[0] + b[2]) / 2f > screenW / 2f + 2f
        val innerW = (b[2] - b[0]) / p.scale - PAD * 2
        ctx.pose().pushMatrix()
        ctx.pose().translate(b[0] + PAD * p.scale, b[1] + PAD * p.scale)
        ctx.pose().scale(p.scale, p.scale)
        rows.forEachIndexed { i, row ->
            val total = row.sumOf { font.width(it.first) }
            var x = if (rightAlign) (innerW - total).toInt() else 0
            for ((text, color) in row) {
                ctx.text(font, text, x, (i * LINE).toInt(), color, true)
                x += font.width(text)
            }
        }
        ctx.pose().popMatrix()
    }
}
