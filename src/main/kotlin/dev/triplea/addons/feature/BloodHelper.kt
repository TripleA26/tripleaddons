package dev.triplea.addons.feature

import com.mojang.blaze3d.vertex.PoseStack
import dev.triplea.addons.Edition
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.BloodClock
import dev.triplea.addons.dungeon.map.DungeonMap
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.render.AlwaysOnTop
import dev.triplea.addons.render.TracerRenderTypes
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.ServerClock
import dev.triplea.addons.util.StyledText
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.SubmitNodeCollector
import net.fabricmc.fabric.api.client.rendering.v1.SubmitRenderPhases
import net.minecraft.client.renderer.feature.CustomFeatureRenderer
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.monster.zombie.Zombie
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.phys.Vec3
import java.util.Base64
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Tells you when to kill each blood mob. The heads the Watcher throws fly in a straight line at an even speed, so
 * where and when each one turns into a mob is known a moment after it starts. The first four have to wait for the
 * Watcher to move ([BloodClock]); the others die as soon as they appear. Only tells: every hit is yours.
 */
object BloodHelper {

    /** One head thrown by the Watcher. */
    class Mob(val order: Int, val entity: ArmorStand, val head: ItemStack, val from: Vec3, val startedAt: Int, val fast: Boolean) {
        var end: Vec3 = from
        var travelled = 0.0
        /** Tick when its position last changed, and how far behind the usual pace it was in the last ticks. */
        var movedAt = startedAt
        val pace = ArrayDeque<Float>()
        /** Tick when it stopped being a head. */
        var landedAt = -1
        var announced = false
        var announcedMs = 0L
        /** Ticks left the last time it was seen, for the log. */
        var lastLeft = 0
    }

    /** A head that hasn't moved yet. */
    private class Resting(val pos: Vec3, val since: Int)

    private const val WATCHER = "[BOSS] The Watcher: "
    private const val HANDLE_THIS = "Let's see how you can handle this."
    private const val CLEARED = "You have proven yourself. You may pass."
    /** Positions arrive every few ticks: the best of this many is the real pace. */
    private const val PACE_TICKS = 4
    private const val POPUP_MS = 1_200L
    /** How long a mob stays on screen after its moment. */
    private const val LINGER = 10

    private val d get() = AddonsConfig.data

    /** Server ticks since the Watcher's first line, -1 before it. */
    private var tick = -1
    private var handleAt = -1
    private var nearSince = -1
    /** You are in the blood room (the one the Watcher is in). */
    private var inside = false
    /** In the blood room or in one next to it: enough for the alert of the first four. */
    private var near = false
    private var watcherId = -1
    private var watcherPos: Vec3? = null
    /** Tick when he moved after his line, -1 before it. */
    private var watcherMovedAt = -1
    private var popupAt = 0L
    private var waveDone = false
    private var count = 0
    private val resting = HashMap<Int, Resting>()
    private val ignored = HashSet<Int>()

    @Volatile
    var mobs: List<Mob> = emptyList()
        private set

    private var broken = false

    fun init() {
        HudManager.register(BloodLane)
        HudManager.register(BloodAlert)
        Events.on<WorldChangeEvent> { reset() }
        Events.on<ChatEvent> { onChat(it.text) }
        ServerClock.onTick { guarded { step() } }
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx -> render(ctx) }
    }

    private fun reset() {
        tick = -1; handleAt = -1; nearSince = -1; near = false; inside = false
        watcherId = -1; watcherPos = null; watcherMovedAt = -1
        popupAt = 0L; waveDone = false; count = 0
        resting.clear(); ignored.clear(); mobs = emptyList()
    }

    private fun log(text: String) = println("[TripleAddons] blood: $text")

    private fun onChat(line: String) {
        if (!DungeonState.inDungeon || !line.startsWith(WATCHER)) return
        val said = line.removePrefix(WATCHER)
        if (said == CLEARED) {
            if (tick >= 0) log("cleared at ${secs(tick)}")
            reset()
            return
        }
        if (tick < 0) {
            tick = 0
            log("open, floor ${DungeonState.dungeonFloor}, first wave expected at ${secs(BloodClock.base(floor()))}")
        }
        if (said == HANDLE_THIS && handleAt < 0) {
            handleAt = tick
            log("handle this at ${secs(tick)}, so the first wave dies at ${secs(waveAt())}")
        } else log("${secs(tick)} \"$said\"")
    }

    // ───────────────────────── Clock ─────────────────────────

    private inline fun guarded(run: () -> Unit) {
        try {
            run()
        } catch (t: Throwable) {
            if (!broken) System.err.println("[TripleAddons] Blood helper turned off because it failed: $t")
            broken = true
        }
    }

    private fun floor(): Int = DungeonState.dungeonFloor?.toString()?.filter { it.isDigit() }?.toIntOrNull() ?: 0

    /** Tick when the Watcher moves and the first four can die. */
    private fun waveAt(): Int {
        val expected = BloodClock.firstWave(floor(), handleAt, tick) + d.bloodOffsetMs / 50
        return if (watcherMovedAt in 0 until expected) watcherMovedAt else expected
    }

    private fun flight(fast: Boolean): Float = if (fast) d.bloodTicksFast else d.bloodTicksSlow
    private fun length(fast: Boolean): Double = if (fast) BloodClock.LENGTH_FAST else BloodClock.LENGTH_SLOW

    private fun step() {
        if (tick < 0 || broken) return
        tick++
        if (!d.bloodHelper) return
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return
        val me = mc.player ?: return

        val stands = ArrayList<ArmorStand>()
        var watcher: Entity? = null
        for (e in level.entitiesForRendering()) {
            when (e) {
                is ArmorStand -> if (e.id !in ignored) stands.add(e)
                is Zombie -> if (e.id == watcherId || watcher == null && skinOf(e) in BloodClock.WATCHER_SKINS) watcher = e
            }
        }
        watcher?.let { followWatcher(it) }
        val anchor = watcherPos ?: mobs.firstOrNull()?.from
        val mine = DungeonMap.cellAt(me.x, me.z)
        val blood = anchor?.let { DungeonMap.cellAt(it.x, it.z) }
        inside = mine != null && mine == blood
        near = mine != null && blood != null && abs(mine / 22 - blood / 22) <= 1 && abs(mine % 22 - blood % 22) <= 2
        if (!near) nearSince = -1 else if (nearSince < 0) nearSince = tick

        val flying = mobs.associateBy { it.entity.id }
        for (stand in stands) {
            val pos = stand.positionCodec.base
            val mob = flying[stand.id]
            if (mob != null) {
                follow(mob, pos)
                continue
            }
            val rest = resting[stand.id]
            if (rest == null) {
                // Names and other stands never change into a head
                if (skinOf(stand) !in BloodClock.MOB_SKINS) { if (stand.tickCount > 10) ignored.add(stand.id); continue }
                resting[stand.id] = Resting(pos, tick)
                continue
            }
            if (hypot(pos.x - rest.pos.x, pos.z - rest.pos.z) < 0.05) continue
            resting.remove(stand.id)
            // Seen for the first time in the middle of its flight: there is no way to know where it lands
            val known = tick - rest.since >= 3 || nearSince in 0..(tick - 40)
            val w = watcherPos
            if (!known || w != null && w.distanceTo(rest.pos) > 25) { ignored.add(stand.id); continue }
            val m = Mob(++count, stand, stand.getItemBySlot(EquipmentSlot.HEAD).copy(), rest.pos, tick - 1, handleAt >= 0)
            follow(m, pos)
            mobs = mobs + m
        }
        advance()
    }

    private fun followWatcher(w: Entity) {
        val pos = w.positionCodec.base
        val before = watcherPos
        if (watcherId != w.id) { watcherId = w.id; watcherPos = pos; return }
        if (before != null && handleAt >= 0 && watcherMovedAt < 0 && before.distanceTo(pos) > 0.5) {
            log("the Watcher moved at ${secs(tick)} (expected ${secs(waveAt())})")
            watcherMovedAt = tick
        }
        if (handleAt < 0 || watcherMovedAt >= 0) watcherPos = pos
    }

    /** The longer it has flown, the better the direction is known. */
    private fun follow(m: Mob, pos: Vec3) {
        val dx = pos.x - m.from.x; val dy = pos.y - m.from.y; val dz = pos.z - m.from.z
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 0.05) return
        if (abs(len - m.travelled) > 0.01) m.movedAt = tick
        m.travelled = len
        // Standing still with the server alive says nothing about its pace: it is out of sight
        if (tick - m.movedAt <= PACE_TICKS) {
            m.pace.addLast(BloodClock.behind(flight(m.fast), length(m.fast), (tick - m.startedAt).toFloat(), len))
            if (m.pace.size > PACE_TICKS) m.pace.removeFirst()
        }
        m.lastLeft = landsIn(m).toInt()
        val far = max(length(m.fast), len) / len
        m.end = Vec3(m.from.x + dx * far, m.from.y + dy * far, m.from.z + dz * far)
    }

    private fun landsIn(m: Mob) =
        BloodClock.landsIn(flight(m.fast), (tick - m.startedAt).toFloat(), m.pace.minOrNull() ?: 0f)

    private fun advance() {
        val ping = DragonSpawnTimer.currentPing().coerceIn(0, 400)
        for (m in mobs) {
            if (m.landedAt < 0 && m.entity.isRemoved) {
                m.landedAt = tick
                val took = tick - m.startedAt
                log("mob ${m.order} appeared at ${secs(tick)} after $took ticks and ${String.format(Locale.ROOT, "%.1f", m.travelled)} blocks (expected ${flight(m.fast).toInt()}, off by ${m.lastLeft}, fast=${m.fast})")
                learn(m, took)
            }
            if (m.announced || killInMs(m) > ping) continue
            m.announced = true
            m.announcedMs = ServerClock.now()
            if (!near) continue
            if (isFirstWave(m)) {
                if (!waveDone) { waveDone = true; popupAt = System.currentTimeMillis(); if (d.bloodSound > 0) ding(true) }
            } else if (inside && d.bloodSound == 2) ding(false)
        }
        if (mobs.any { killInMs(it) < -LINGER * 50 }) mobs = mobs.filter { killInMs(it) >= -LINGER * 50 }
    }

    private fun learn(m: Mob, took: Int) {
        val seed = if (m.fast) BloodClock.FLIGHT_FAST else BloodClock.FLIGHT_SLOW
        if (!near || m.travelled < length(m.fast) * 0.9 || abs(took - seed) > 6) return
        val now = flight(m.fast) * 0.8f + took * 0.2f
        if (m.fast) d.bloodTicksFast = now else d.bloodTicksSlow = now
        AddonsConfig.save()
    }

    /** The first four all start before "handle this": if you arrive late, the first one you see isn't one of them. */
    private fun isFirstWave(m: Mob) = !m.fast

    /** The first four that are still flying or waiting. */
    fun firstWave(): List<Mob> = mobs.filter { isFirstWave(it) }

    /** Milliseconds until this mob should die: when it appears, or when the Watcher moves for the first four. */
    fun killInMs(m: Mob): Long {
        val lands = if (m.landedAt >= 0) m.landedAt.toFloat()
        else tick + landsIn(m)
        val at = if (isFirstWave(m)) max(lands, waveAt().toFloat()) else lands
        return ((at - tick - ServerClock.ahead()) * 50).toLong()
    }

    /** First four: it's late and the Watcher hasn't said his line yet, so the time isn't known. */
    private fun unknown(m: Mob) = isFirstWave(m) && handleAt < 0 && waveAt() > BloodClock.base(floor()) + d.bloodOffsetMs / 50

    private fun ding(big: Boolean) {
        val sound = if (big) SoundEvents.NOTE_BLOCK_BELL.value() else SoundEvents.NOTE_BLOCK_HAT.value()
        Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(sound, if (big) 1.6f else 1.3f, 1f))
    }

    private fun secs(ticks: Int) = String.format(Locale.ROOT, "%.1fs", ticks / 20f)
    fun time(ms: Long): String = String.format(Locale.ROOT, "%.1f", max(0L, ms) / 1000f)

    /** The texture of a player head on this entity, as the last part of its URL. */
    private fun skinOf(e: LivingEntity): String? {
        val head = e.getItemBySlot(EquipmentSlot.HEAD)
        if (head.isEmpty || !head.`is`(Items.PLAYER_HEAD)) return null
        val texture = head.get(DataComponents.PROFILE)?.partialProfile()?.properties()?.get("textures")?.firstOrNull()?.value() ?: return null
        return skins.getOrPut(texture) {
            runCatching { String(Base64.getDecoder().decode(texture)).substringAfter("/texture/").substringBefore('"') }.getOrDefault("")
        }
    }

    private val skins = HashMap<String, String>()

    // ───────────────────────── On screen ─────────────────────────

    fun showing() = d.bloodHelper && !broken && tick >= 0 && inside && DungeonState.inDungeon && !DungeonState.inBoss

    /** What to do with the first four: "Kill", "Hold 2.1", or "Lag" while the time is stopped. */
    class Now(val word: String, val time: String, val kill: Boolean, val lag: Boolean = false)

    private const val LAG_COLOR = 0x9A9DA6
    fun color(now: Now): Int = (if (now.lag) LAG_COLOR else if (now.kill) d.bloodKillColor else d.bloodWaitColor) and 0xFFFFFF

    fun now(): Now? {
        val ping = DragonSpawnTimer.currentPing().coerceIn(0, 400)
        // Real time here: during lag the ticks stop, and "Kill" would stay for a mob that has been there for a while
        val next = firstWave().filterNot { it.landedAt >= 0 && it.announced && ServerClock.now() - it.announcedMs > LINGER * 50 + ping }
            .minByOrNull { killInMs(it) } ?: return null
        val ms = killInMs(next)
        return when {
            next.landedAt < 0 && ServerClock.stalledMs() > 0 -> Now("Lag", if (unknown(next)) "" else time(ms), false, lag = true)
            unknown(next) -> Now("Hold", "", false)
            ms <= ping -> Now("Kill", "", true)
            else -> Now("Hold", time(ms), false)
        }
    }

    fun popup() = d.bloodHelper && d.bloodPopup && near && !broken && !DungeonState.inBoss && System.currentTimeMillis() - popupAt < POPUP_MS

    private class Seg(val a: org.joml.Vector3f, val b: org.joml.Vector3f, val rgb: Int, val alpha: Float)

    /**
     * Where each mob appears: a small cube, and a frame that closes on it at the moment to hit.
     * After the first four, the time can fly with the head instead of waiting at the cube.
     */
    private fun render(ctx: LevelRenderContext) {
        if (!showing() || !d.bloodMarkers && !d.bloodHeadTimer) return
        guarded {
            // On the ground it is a normal mob: nothing left to mark up there
            val list = mobs.filter { it.landedAt < 0 }.sortedBy { killInMs(it) }
            if (list.isEmpty()) return
            val type = TracerRenderTypes.LINES ?: return
            val mc = Minecraft.getInstance()
            val camera = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState
            val cam = camera.pos
            val ping = DragonSpawnTimer.currentPing().coerceIn(0, 400)
            val pose = ctx.poseStack().last().pose()
            val segs = ArrayList<Seg>()
            fun point(x: Double, y: Double, z: Double) =
                org.joml.Vector3f().also { pose.transformPosition((x - cam.x).toFloat(), (y - cam.y).toFloat(), (z - cam.z).toFloat(), it) }
            fun square(c: Vec3, y: Double, r: Double, rgb: Int, alpha: Float) {
                val p = listOf(point(c.x - r, y, c.z - r), point(c.x + r, y, c.z - r), point(c.x + r, y, c.z + r), point(c.x - r, y, c.z + r))
                for (i in 0..3) segs.add(Seg(p[i], p[(i + 1) % 4], rgb, alpha))
            }
            val stack = ctx.poseStack()
            val partial = mc.deltaTracker.getGameTimeDeltaPartialTick(true)
            val lag = ServerClock.stalledMs() > 0
            list.forEachIndexed { i, m ->
                val ms = killInMs(m)
                val kill = ms <= ping && !unknown(m) && !lag
                val rgb = (if (lag) LAG_COLOR else if (kill) d.bloodKillColor else d.bloodWaitColor) and 0xFFFFFF
                val alpha = if (kill || i == 0) 1f else 0.45f
                val c = m.end
                val y = c.y + 1.4
                val onHead = d.bloodHeadTimer && !isFirstWave(m) && (Edition.cheater || Edition.inSight(m.entity))
                if (d.bloodMarkers) {
                    square(c, y, 0.45, rgb, alpha)
                    square(c, y + 1.2, 0.45, rgb, alpha)
                    for (sx in intArrayOf(-1, 1)) for (sz in intArrayOf(-1, 1))
                        segs.add(Seg(point(c.x + 0.45 * sx, y, c.z + 0.45 * sz), point(c.x + 0.45 * sx, y + 1.2, c.z + 0.45 * sz), rgb, alpha))
                    if (!kill) square(c, y + 0.6, 0.45 + 1.5 * ((ms - ping) / 2500.0).coerceIn(0.0, 1.0), rgb, alpha)
                } else if (!onHead) return@forEachIndexed

                val text = when {
                    lag -> "Lag"
                    kill -> "Kill"
                    unknown(m) -> "Hold"
                    isFirstWave(m) && waveAt() > m.startedAt + flight(m.fast) -> "Hold ${time(ms)}"
                    else -> time(ms)
                }
                val at = if (onHead) m.entity.getPosition(partial).add(0.0, 2.2, 0.0) else Vec3(c.x, y + 1.75, c.z)
                val dx = at.x - cam.x; val dy = at.y - cam.y; val dz = at.z - cam.z
                val dist = sqrt(dx * dx + dy * dy + dz * dz).toFloat()
                val s = 0.025f * (dist * 0.12f).coerceIn(1f, 4f) * (if (i == 0) 1.35f else 1f) * (if (onHead) 1.6f else 1f)
                val seq = Component.literal(text).withColor(rgb).visualOrderText
                stack.pushPose()
                stack.translate(dx, if (onHead) dy + 9 * s else dy, dz) // on the head it grows upwards
                stack.rotateAround(camera.orientation, 0f, 0f, 0f) // same name in 26.2 and 26.3
                stack.scale(s, -s, s)
                ctx.submitNodeCollector().submitText(stack, -mc.font.width(seq) / 2f, 0f, seq, true, Font.DisplayMode.SEE_THROUGH, 0xF000F0, -1, 0, 0)
                stack.popPose()
            }
            if (segs.isEmpty()) return
            AlwaysOnTop.requested = true
            ctx.submitNodeCollector().submitCustom(
                SubmitRenderPhases.ALWAYS_ON_TOP,
                CustomFeatureRenderer.Submit(PoseStack().last().copy(), type, SubmitNodeCollector.CustomGeometryRenderer { _, out ->
                    for (s in segs) {
                        val n = org.joml.Vector3f(s.b).sub(s.a)
                        if (n.lengthSquared() < 1e-8f) continue
                        n.normalize()
                        val r = ((s.rgb shr 16) and 0xFF) / 255f; val g = ((s.rgb shr 8) and 0xFF) / 255f; val b = (s.rgb and 0xFF) / 255f
                        for (p in arrayOf(s.a, s.b)) {
                            out.addVertex(p.x, p.y, p.z); out.setColor(r, g, b, s.alpha); out.setNormal(n.x, n.y, n.z); out.setLineWidth(2.5f)
                        }
                    }
                }),
            )
        }
    }
}

/** Only for the first four: the others carry their time over the head. The heads slide to the mark on the left and get there at the moment to hit them. */
object BloodLane : HudElement("blood_lane", "Blood helper", 0.5f, 0.62f) {

    private const val W = 150
    private const val H = 27
    private const val MARK = 44
    private const val WINDOW_MS = 4_000f
    private const val HEAD = 12

    override val centerAnchored: Boolean get() = true
    override fun isEnabled() = AddonsConfig.data.bloodHelper && AddonsConfig.data.bloodLane
    override fun shouldShow() = isEnabled() && BloodHelper.showing() && BloodHelper.now() != null
    override fun lines(example: Boolean): List<String> = listOf(if (example) "example" else "live")

    override fun moveTo(left: Float, top: Float, screenW: Int, screenH: Int) = pos.place(left + W * pos.scale / 2f, top, screenW, screenH)

    override fun bounds(lines: List<String>, screenW: Int, screenH: Int): FloatArray {
        val p = pos
        val left = p.px(screenW) - W * p.scale / 2f
        val top = p.py(screenH)
        return floatArrayOf(left, top, left + W * p.scale, top + H * p.scale)
    }

    override fun draw(ctx: GuiGraphicsExtractor, lines: List<String>, screenW: Int, screenH: Int) {
        val d = AddonsConfig.data
        val font = Minecraft.getInstance().font
        val example = lines.firstOrNull() == "example"
        val now = (if (example) BloodHelper.Now("Hold", "2.1", false) else BloodHelper.now()) ?: return
        val color = 0xFF000000.toInt() or BloodHelper.color(now)
        val b = bounds(lines, screenW, screenH)
        ctx.pose().pushMatrix()
        ctx.pose().translate(b[0], b[1])
        ctx.pose().scale(pos.scale, pos.scale)

        // The word over the time, and only the word, bigger, when it's now
        if (now.time.isEmpty()) big(ctx, now.word, 0, 6, color, 1.6f)
        else {
            ctx.text(font, now.word, 0, 0, 0xFFD5D7DD.toInt(), true)
            big(ctx, now.time, 0, 11, color, 1.8f)
        }

        // Track
        val y = 20
        ctx.fill(MARK, y, W, y + 1, 0x90FFFFFF.toInt())
        ctx.fill(MARK, y - 16, MARK + 2, y + 4, color)
        val heads: List<Pair<ItemStack, Float>> =
            if (example) listOf(900f, 1700f, 2900f).map { ItemStack(Items.PLAYER_HEAD) to it }
            else BloodHelper.firstWave().map { it.head to BloodHelper.killInMs(it).toFloat() }.sortedBy { it.second }
        var free = MARK - HEAD / 2f + 1
        for ((stack, ms) in heads) {
            val x = max(free, MARK + 1 - HEAD / 2f + (W - MARK - HEAD / 2f) * (ms / WINDOW_MS).coerceAtLeast(0f))
            if (x > W - HEAD) break
            free = x + HEAD - 1
            ctx.pose().pushMatrix()
            ctx.pose().translate(x, y - HEAD - 1f)
            ctx.pose().scale(HEAD / 16f, HEAD / 16f)
            ctx.fakeItem(stack, 0, 0)
            ctx.pose().popMatrix()
        }
        ctx.pose().popMatrix()
    }

    private fun big(ctx: GuiGraphicsExtractor, t: String, x: Int, y: Int, color: Int, zoom: Float) {
        ctx.pose().pushMatrix()
        ctx.pose().translate(x.toFloat(), y.toFloat())
        ctx.pose().scale(zoom, zoom)
        ctx.text(Minecraft.getInstance().font, t, 0, 0, color, true)
        ctx.pose().popMatrix()
    }
}

/** Popup when the first four mobs can die. */
object BloodAlert : HudElement("blood_popup", "Blood kill alert", 0.5f, 0.34f) {
    override val centerAnchored: Boolean get() = true
    override val background: Boolean get() = false
    override val defaultScale: Float get() = 3f
    override fun isEnabled() = AddonsConfig.data.bloodHelper && AddonsConfig.data.bloodPopup
    override fun shouldShow() = BloodHelper.popup()
    override fun lines(example: Boolean): List<String> = listOf(StyledText.render(AddonsConfig.data.bloodText.ifBlank { "&a&lKill" }))
}
