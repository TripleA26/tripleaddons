package dev.triplea.addons.feature

import com.mojang.blaze3d.vertex.PoseStack
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.render.SkyRenderType
import dev.triplea.addons.render.SkyTexture
import dev.triplea.addons.util.DungeonState
import net.fabricmc.fabric.api.client.rendering.v1.SubmitRenderPhases
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.feature.CustomFeatureRenderer
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Inside a dungeon the astral sky is only for the F7/M7 boss room: [option] 0 = never, 1 = phase 2, 2 = every phase.
 * [f7Phase] is null anywhere else in a dungeon. Outside dungeons (Dungeon Hub included) it always shows.
 */
internal fun astralAllowed(inDungeon: Boolean, f7Phase: Int?, option: Int): Boolean = when {
    !inDungeon -> true
    f7Phase == null -> false
    else -> option == 2 || option == 1 && f7Phase == 2
}

/**
 * Replaces the sky with a procedural starry nebula sky (see [AstralSkyModel]), only on your screen.
 *
 * How it is drawn: a sphere around the camera is submitted with a plain colored-quads render type (depth tested). It
 * is far away (behind all terrain, which never reaches past the render distance), so terrain, entities and everything
 * else hide it normally and it only shows where you would really see the sky: open roofs, gaps, the F7/M7 boss room.
 * Nothing is painted over walls or ceilings. Vanilla's own sky stays underneath.
 *
 * Inside the Dungeon Hub and dungeons there is a roof, so that far sphere would never show. There the sky is cut at
 * the height of the building instead (like the shader look): the roof height is measured around you (ignoring low
 * ceilings, corridors and walls) and the upper half of the sphere is flattened into a horizontal plane just below it.
 * Every point keeps the sky color of its direction, so it still reads as an infinitely far sky, and with depth testing
 * everything below the plane (pillars, arches, walls) stays in front while the roof above it disappears behind the
 * sky. A few see-through haze layers under the plane (denser at grazing angles) make the tops of pillars and walls
 * fade into mist instead of being cut sharply.
 *
 * Inside a dungeon it only draws in the boss room of F7/M7 (by position) and only in the phases chosen by `astralBoss` (default: F7/M7 phase 2 only, so not in Maxor's phase 1). Once the plane
 * is placed it stays exactly where it is: it does not follow your height, it does not glide and it is never measured
 * again. The height is measured once per place (the Dungeon Hub, or a boss room phase) and remembered for the whole
 * session, so every time you come back the sky is at the same height. Everywhere else, the Dungeon Hub included, it
 * always draws (it does not use `/ta sky scope`, which is only for the night sky).
 */
object AstralSky {

    val PALETTE_NAMES = listOf("Teal", "Blue", "Purple", "Aurora", "Storm", "Galaxy", "Nebula")

    fun paletteName(index: Int) = PALETTE_NAMES[index.coerceIn(0, PALETTE_NAMES.size - 1)]

    private var model: AstralSkyModel? = null
    private var modelKey = -1

    /** Set when drawing throws (a Minecraft version that differs): the sky is then turned off for this session. */
    private var broken = false
    private var lastError: String? = null

    // Buffers the vertices are collected in before they are handed to the game
    private var xs = FloatArray(1 shl 16)
    private var ys = FloatArray(1 shl 16)
    private var zs = FloatArray(1 shl 16)
    private var cs = IntArray(1 shl 16)
    private var count = 0

    private var lastRadius = 0f
    private var lastVertices = 0
    private var lastBuildMs = 0L

    private val sink = AstralSkyModel.Sink { x, y, z, argb ->
        if (count == xs.size) {
            val n = count * 2
            xs = xs.copyOf(n); ys = ys.copyOf(n); zs = zs.copyOf(n); cs = cs.copyOf(n)
        }
        xs[count] = x; ys[count] = y; zs[count] = z; cs[count] = argb
        count++
    }

    fun init() {
        SkyImages.ensureFolder()
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx -> render(ctx) }
    }

    private fun allowedHere(): Boolean = astralAllowed(DungeonState.inDungeon, DungeonState.f7Phase(), AddonsConfig.data.astralBoss)

    fun shouldApply(): Boolean = AddonsConfig.data.astralEnabled

    private fun render(ctx: LevelRenderContext) {
        if (broken || !AddonsConfig.data.astralEnabled) return
        val type = SkyRenderType.QUADS ?: return
        if (!allowedHere()) {
            if (!lockedY.isNaN() || scanning) unlockPlane()
            return
        }
        try {
            draw(ctx, type)
        } catch (t: Throwable) {
            broken = true
            lastError = t.toString()
            System.err.println("[TripleAddons] Astral sky disabled because drawing it failed: $t")
        }
    }

    // ── Indoor sky plane (Dungeon Hub / dungeons) ──
    private const val SCAN_R = 36
    private const val SCAN_STEP = 3
    private const val SCAN_SIDE = 2 * SCAN_R / SCAN_STEP + 1
    private const val SCAN_UP = 96
    private const val SCAN_PER_FRAME = 160
    private const val SCAN_PAUSE_MS = 250L
    /** Ceilings lower than this above the eyes (corridors, balconies, the inside of walls) are ignored. */
    private const val MIN_ROOF = 6
    /** The plane goes this far below the measured roof. */
    private const val PLANE_BELOW_ROOF = 1.5
    /** No plane when it would be closer than this above the camera. */
    private const val MIN_ABOVE_CAMERA = 3.0
    private const val HAZE_LAYERS = 8
    private const val HAZE_SPACING = 1.5f
    private const val HAZE_ALPHA = 0.045f

    private val roofHeights = IntArray(SCAN_SIDE * SCAN_SIDE)
    private val roofSorted = IntArray(SCAN_SIDE * SCAN_SIDE)
    private var scanning = false
    private var scanIndex = 0
    private var scanX = 0
    private var scanZ = 0
    private var scanEye = 0
    private var lastScanEnd = 0L
    private var scanLevel: Any? = null
    private val scanPos = BlockPos.MutableBlockPos()
    /** Last measured plane height (world y), NaN = no roof. */
    private var roofTarget = Double.NaN
    /** Height the plane is locked to (world y), NaN = none. */
    private var lockedY = Double.NaN
    private var planeY = Double.NaN
    /** Plane height already measured for each place ("hub", "boss7p2"...), reused every time you come back. */
    private val rememberedY = HashMap<String, Double>()
    private var lastPlaneRel = Float.NaN
    private var lastHigh = 0
    private var lastOpen = 0
    private var lastKnown = 0
    private const val UNKNOWN = Int.MIN_VALUE
    private const val FAST_SCANS = 12
    /** Boss rooms: structures lower than this above the eyes (side balconies, platforms) do not lower the plane. */
    private const val BOSS_MIN_ROOF = 10
    private const val BOSS_MIN_HITS = 3
    private var lastP10 = 0
    private var lastP30 = 0
    private var fastScans = 0
    private var lastHazeQuads = 0
    /** Place the running scan started in. */
    private var scanKey = ""
    /** F7/M7 phase 2: fixed scan origin (middle of the Storm arena, eyes at floor height). */
    private const val P2_CENTER_X = 63
    private const val P2_CENTER_Z = 70
    private const val P2_EYE_Y = 171

    // Buffers of the haze layers (second render type, alpha blended)
    private var hxs = FloatArray(1 shl 14)
    private var hys = FloatArray(1 shl 14)
    private var hzs = FloatArray(1 shl 14)
    private var hcs = IntArray(1 shl 14)
    private var hcount = 0

    private val hazeSink = AstralSkyModel.Sink { x, y, z, argb ->
        if (hcount == hxs.size) {
            val n = hcount * 2
            hxs = hxs.copyOf(n); hys = hys.copyOf(n); hzs = hzs.copyOf(n); hcs = hcs.copyOf(n)
        }
        hxs[hcount] = x; hys[hcount] = y; hzs[hcount] = z; hcs[hcount] = argb
        hcount++
    }

    /**
     * Measures the roof a few columns per frame: a 25x25 grid of columns every 3 blocks around you, each one scanned
     * up to 96 blocks above your eyes for the first solid block. Low ones (< [MIN_ROOF]) are walls, corridors or
     * balconies and are ignored; if enough columns have a high roof and most are not open to the sky, the plane goes
     * [PLANE_BELOW_ROOF] under the 30th percentile of the roof heights (so most of the roof structure is above it).
     */
    private fun updateRoof(mc: Minecraft, now: Long) {
        val p = mc.player ?: return
        val level = mc.level ?: return
        if (level !== scanLevel) {
            scanLevel = level
            unlockPlane()
        }
        // Once the plane is placed it never moves: no more scans, no relocking, whatever your height or position
        if (!lockedY.isNaN()) {
            scanning = false
            return
        }
        // A height measured before for this place is used right away (same height every time you come back)
        rememberedY[placeKey()]?.let {
            lockedY = it
            scanning = false
            return
        }
        // Fast (whole grid at once, no pause) only for the first scans after entering a place without a plane yet,
        // so a place with no roof does not keep scanning every frame
        val waiting = lockedY.isNaN() && fastScans < FAST_SCANS
        if (!scanning) {
            // No pause while there is no plane yet: the sky should appear right away
            if (!waiting && now - lastScanEnd < SCAN_PAUSE_MS) return
            scanKey = placeKey()
            if (DungeonState.floor == 7 && DungeonState.f7Phase() == 2) {
                // F7/M7 phase 2 (Storm): always measured from the same spot, the middle of the arena at floor
                // height, so the sky sits at the same height every run wherever you are (or were falling) when
                // the phase starts.
                scanX = P2_CENTER_X
                scanZ = P2_CENTER_Z
                scanEye = P2_EYE_Y
            } else {
                scanX = floor(p.x).toInt()
                scanZ = floor(p.z).toInt()
                scanEye = floor(p.eyeY).toInt()
            }
            scanIndex = 0
            scanning = true
        }
        val total = roofHeights.size
        // Without a plane the whole grid is read in this frame (a few ms once); afterwards a bit per frame
        val budget = if (waiting) total else SCAN_PER_FRAME
        var done = 0
        while (done < budget && scanIndex < total) {
            val wx = scanX - SCAN_R + (scanIndex % SCAN_SIDE) * SCAN_STEP
            val wz = scanZ - SCAN_R + (scanIndex / SCAN_SIDE) * SCAN_STEP
            var h = -1
            if (!level.hasChunk(wx shr 4, wz shr 4)) {
                // Not loaded yet (just teleported): unknown, not "open to the sky"
                roofHeights[scanIndex] = UNKNOWN
                scanIndex++
                done++
                continue
            }
            for (d in 1..SCAN_UP) {
                scanPos.set(wx, scanEye + d, wz)
                // Any solid block (stairs and slabs too: beams are often made of them), not only full opaque cubes
                if (level.getBlockState(scanPos).isSolid) {
                    h = d
                    break
                }
            }
            roofHeights[scanIndex] = h
            scanIndex++
            done++
        }
        if (scanIndex < total) return
        scanning = false
        lastScanEnd = now
        if (lockedY.isNaN()) fastScans++

        var open = 0
        var high = 0
        var known = 0
        for (h in roofHeights) {
            if (h == UNKNOWN) continue
            known++
            if (h < 0) open++ else if (h >= MIN_ROOF) roofSorted[high++] = h
        }
        lastHigh = high
        lastOpen = open
        lastKnown = known
        roofTarget = if (known < total / 3 || high < known / 5 || open > known / 2) {
            Double.NaN
        } else {
            java.util.Arrays.sort(roofSorted, 0, high)
            lastP10 = roofSorted[(high * 0.1).toInt().coerceIn(0, high - 1)]
            lastP30 = roofSorted[(high * 0.3).toInt().coerceIn(0, high - 1)]
            val roof = if (DungeonState.floor == 7 && DungeonState.f7Phase() == 2) {
                // F7/M7 phase 2: the real ceiling is the underside of Maxor's floor, high above. Storm's pillars and
                // crushers are lower structures, so going under the lowest one put the sky far too low: use the
                // high roofs (90th percentile) instead, the sky sits right under the ceiling
                roofSorted[(high * 0.9).toInt().coerceIn(0, high - 1)]
            } else if (DungeonState.f7Phase() != null) {
                // Boss rooms have beams / bridges crossing high up: go under the lowest structure above
                // BOSS_MIN_ROOF that at least BOSS_MIN_HITS columns touch, so nothing hangs in front of the sky
                var k = 0
                while (k < high && roofSorted[k] < BOSS_MIN_ROOF) k++
                if (k + BOSS_MIN_HITS - 1 < high) roofSorted[k + BOSS_MIN_HITS - 1] else lastP30
            } else {
                lastP30
            }
            scanEye + roof - PLANE_BELOW_ROOF
        }

        // The first good measurement of this place becomes its height for good. If you changed place while it was
        // measuring (falling from phase 1 into phase 2...), the result belongs to the old place: throw it away.
        val target = roofTarget
        if (scanKey != placeKey()) return
        if (!target.isNaN()) {
            lockedY = target
            rememberedY[placeKey()] = target
        }
    }

    /** Which place the plane belongs to: the Dungeon Hub, or the boss room of a floor (F7/M7 also per phase). */
    private fun placeKey(): String =
        if (DungeonState.inDungeonHub) "hub" else "boss${DungeonState.floor ?: 0}p${DungeonState.f7Phase() ?: 0}"

    /** `/ta astral relock`: forgets the remembered heights so they are measured again. */
    fun forgetLocks() {
        rememberedY.clear()
        unlockPlane()
    }

    private fun unlockPlane() {
        roofTarget = Double.NaN
        lockedY = Double.NaN
        planeY = Double.NaN
        scanning = false
        fastScans = 0
    }

    private fun currentModel(): AstralSkyModel {
        val d = AddonsConfig.data
        val key = d.astralPalette.coerceIn(0, PALETTE_NAMES.size - 1) * 1_000_000 + d.astralNebula.coerceIn(0, 100) * 1_000 +
            d.astralStars.coerceIn(0, 100) + (if (d.astralPlanet) 100_000_000 else 0)
        var m = model
        if (m == null || key != modelKey) {
            val t0 = System.nanoTime()
            m = AstralSkyModel(d.astralPalette, d.astralNebula, d.astralStars, d.astralPlanet)
            lastBuildMs = (System.nanoTime() - t0) / 1_000_000
            model = m
            modelKey = key
        }
        return m
    }

    private fun draw(ctx: LevelRenderContext, type: net.minecraft.client.renderer.rendertype.RenderType) {
        val mc = Minecraft.getInstance()
        val config = AddonsConfig.data
        val m = currentModel()

        val camera = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState
        val look = Vec3.directionFromRotation(camera.xRot, camera.yRot)

        // Far enough to be behind all terrain (which never reaches past the render distance) but inside the far plane
        val viewBlocks = mc.options.renderDistance().get() * 16f
        val radius = (viewBlocks * 1.3f).coerceIn(160f, 900f)
        lastRadius = radius

        // Which part of the sphere is on screen (generous: the FOV changes while sprinting, etc.)
        val fov = mc.options.fov().get().toFloat()
        val aspect = mc.window.width.toFloat() / mc.window.height.coerceAtLeast(1).toFloat()
        val tanV = tan(Math.toRadians(fov / 2.0)).toFloat()
        val tanH = tanV * aspect
        val cut = (atan(sqrt(tanV * tanV + tanH * tanH)) + 0.20f).coerceAtMost(PI.toFloat())
        val cosCut = if (cut >= PI.toFloat() - 0.01f) -1f else cos(cut)

        // Vertices go camera-relative; the game applies the view rotation itself, so normally this is the identity.
        // If the pose does carry the rotation, it is applied here instead.
        val pose = ctx.poseStack().last().pose()
        val tmp = Vector3f()
        val rot = FloatArray(9)
        pose.transformDirection(1f, 0f, 0f, tmp); rot[0] = tmp.x; rot[1] = tmp.y; rot[2] = tmp.z
        pose.transformDirection(0f, 1f, 0f, tmp); rot[3] = tmp.x; rot[4] = tmp.y; rot[5] = tmp.z
        pose.transformDirection(0f, 0f, 1f, tmp); rot[6] = tmp.x; rot[7] = tmp.y; rot[8] = tmp.z

        // For culling, the look direction has to be in the same space as the dome directions (world space)
        val timeSec = ((System.nanoTime() / 1_000_000L) % 1_000_000L) / 1000f

        // Indoors: where the sky plane goes (measured once, then fixed)
        val nowMs = System.nanoTime() / 1_000_000L
        if (DungeonState.inDungeon || DungeonState.inDungeonHub) {
            updateRoof(mc, nowMs)
        } else if (!lockedY.isNaN() || scanning) {
            unlockPlane()
        }
        // Fixed height (plus your own /ta astral plane offset): it never glides or follows you
        planeY = if (lockedY.isNaN()) Double.NaN else lockedY + AddonsConfig.data.astralPlaneOffset
        val camY = camera.pos.y
        val planeRel = if (!planeY.isNaN() && planeY - camY >= MIN_ABOVE_CAMERA) (planeY - camY).toFloat() else Float.NaN
        lastPlaneRel = planeRel

        // The sky: a far sphere, or (indoors) flattened into the plane under the roof above the horizon.
        // Normally the dome is the baked full-resolution picture (procedural or your own); until it is ready, the
        // colored dome (one color per vertex) is drawn instead.
        val texKey = wantedTextureKey(m)
        val textured = SkyRenderType.TEXTURED
        val useTexture = textured != null && texKey != null && SkyTexture.ready(texKey)
        val image = texKey != null && texKey.startsWith("img:")
        lastTextured = useTexture
        val fx = look.x.toFloat(); val fy = look.y.toFloat(); val fz = look.z.toFloat()
        if (useTexture) {
            ucount = 0
            m.emitDomeUv(uvSink, rot, radius, fx, fy, fz, cosCut, planeRel)
            if (ucount > 0) submitUv(ctx, textured!!, ucount)
        }
        // A picture of your own has its own stars (the mod's go on top only if you ask for it)
        val stars = !image || config.astralImageStars
        count = 0
        m.emit(sink, rot, radius, fx, fy, fz, cosCut, timeSec, config.astralTwinkle, -2f, planeRel, dome = !useTexture, stars = stars && (useTexture || !image))
        lastVertices = count + ucount
        if (count > 0) submit(ctx, type, xs, ys, zs, cs, count)

        // Haze layers under the plane, highest first (back to front seen from below)
        lastHazeQuads = 0
        if (planeRel.isNaN()) return
        val hazeType = SkyRenderType.HAZE ?: return
        hcount = 0
        for (k in 1..HAZE_LAYERS) {
            val h = planeRel - k * HAZE_SPACING
            if (h < 1.5f) break
            lastHazeQuads += m.emitHaze(hazeSink, rot, h, radius, fx, fy, fz, cosCut, HAZE_ALPHA, if (useTexture) SkyTexture.haze else m.hazeRgb)
        }
        if (hcount > 0) submit(ctx, hazeType, hxs, hys, hzs, hcs, hcount)
    }

    // ── Baked sky picture ──
    private const val BAKE_W = 2048
    private var lastTextured = false

    private var uxs = FloatArray(1 shl 15)
    private var uys = FloatArray(1 shl 15)
    private var uzs = FloatArray(1 shl 15)
    private var uus = FloatArray(1 shl 15)
    private var uvs = FloatArray(1 shl 15)
    private var ucount = 0

    private val uvSink = AstralSkyModel.UvSink { x, y, z, u, v ->
        if (ucount == uxs.size) {
            val n = ucount * 2
            uxs = uxs.copyOf(n); uys = uys.copyOf(n); uzs = uzs.copyOf(n); uus = uus.copyOf(n); uvs = uvs.copyOf(n)
        }
        uxs[ucount] = x; uys[ucount] = y; uzs[ucount] = z; uus[ucount] = u; uvs[ucount] = v
        ucount++
    }

    /**
     * Key of the sky picture for the current settings, asking for it to be baked when it changes. Null = no picture
     * (the chosen file is gone and nothing else to show is the procedural one, which always has a key).
     */
    private fun wantedTextureKey(m: AstralSkyModel): String? {
        if (SkyRenderType.TEXTURED == null) return null
        val d = AddonsConfig.data
        val file = if (d.astralImage.isNotBlank()) SkyImages.file(d.astralImage) else null
        if (file != null) {
            val key = "img:${file.name}:${file.lastModified()}:${file.length()}:${d.astralImageFit}:${d.astralImageBright}:${d.astralImageRotate}"
            SkyTexture.request(key) { cancelled -> SkyImages.bake(file, d.astralImageFit, d.astralImageBright, d.astralImageRotate, cancelled) }
            return key
        }
        val key = "proc:$modelKey"
        SkyTexture.request(key) { cancelled ->
            val px = m.bake(BAKE_W, BAKE_W / 2, cancelled) ?: return@request null
            SkyTexture.Baked(BAKE_W, BAKE_W / 2, px, SkyImages.hazeOf(px, BAKE_W, BAKE_W / 2))
        }
        return key
    }

    private fun submitUv(ctx: LevelRenderContext, type: net.minecraft.client.renderer.rendertype.RenderType, n: Int) {
        val identity = PoseStack().last().copy()
        val bx = uxs; val by = uys; val bz = uzs; val bu = uus; val bv = uvs
        ctx.submitNodeCollector().submitCustom(
            SubmitRenderPhases.AFTER_TERRAIN,
            CustomFeatureRenderer.Submit(
                identity,
                type,
                SubmitNodeCollector.CustomGeometryRenderer { _, consumer ->
                    for (i in 0 until n) {
                        consumer.addVertex(bx[i], by[i], bz[i])
                        consumer.setUv(bu[i], bv[i])
                        consumer.setColor(-1)
                    }
                },
            ),
        )
    }

    private fun submit(
        ctx: LevelRenderContext,
        type: net.minecraft.client.renderer.rendertype.RenderType,
        bx: FloatArray, by: FloatArray, bz: FloatArray, bc: IntArray,
        n: Int,
    ) {
        val identity = PoseStack().last().copy()
        ctx.submitNodeCollector().submitCustom(
            SubmitRenderPhases.AFTER_TERRAIN,
            CustomFeatureRenderer.Submit(
                identity,
                type,
                SubmitNodeCollector.CustomGeometryRenderer { _, consumer ->
                    for (i in 0 until n) {
                        consumer.addVertex(bx[i], by[i], bz[i])
                        consumer.setColor(bc[i])
                    }
                },
            ),
        )
    }

    /** `/ta astral debug` */
    fun debugReport(): List<String> {
        val d = AddonsConfig.data
        return listOf(
            "enabled: ${d.astralEnabled}, palette: ${paletteName(d.astralPalette)}, nebula: ${d.astralNebula}%, stars: ${d.astralStars}%, twinkle: ${d.astralTwinkle}",
            "inDungeon ${DungeonState.inDungeon} (f7 phase ${DungeonState.f7Phase()}, boss option ${d.astralBoss}, drawn here ${allowedHere()}), dungeonHub ${DungeonState.inDungeonHub}, render type ready: ${SkyRenderType.QUADS != null}, haze: ${SkyRenderType.hazeInfo}",
            "indoor plane: ${if (lastPlaneRel.isNaN()) "off" else "%.1f blocks above the camera".format(lastPlaneRel)} (locked at y ${if (lockedY.isNaN()) "none" else "%.1f".format(lockedY)}, last measured ${if (roofTarget.isNaN()) "none" else "%.1f".format(roofTarget)}), " +
                "last scan: $lastHigh/$lastKnown loaded columns (of ${roofHeights.size}) with a high roof (>= $MIN_ROOF), $lastOpen open to the sky, roof p10 $lastP10 p30 $lastP30 above eyes, offset ${AddonsConfig.data.astralPlaneOffset}, haze $lastHazeQuads quads",
            "render type error: ${SkyRenderType.error ?: "none"}",
            "drawing error: ${lastError ?: "none"}${if (broken) " (sky turned off for this session, restart the game)" else ""}",
            "last frame: $lastVertices vertices, dome radius ${lastRadius.toInt()}, model built in ${lastBuildMs} ms, ${model?.activeStars ?: 0} stars",
            "picture: ${if (lastTextured) "on" else "off (colored dome)"}, textured type ${SkyRenderType.texturedInfo}, ${SkyTexture.info}, image '${d.astralImage}'",
        )
    }
}
