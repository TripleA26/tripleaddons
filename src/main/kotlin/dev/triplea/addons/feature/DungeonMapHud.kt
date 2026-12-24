package dev.triplea.addons.feature

import dev.triplea.addons.Edition
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.dungeon.map.DoorType
import dev.triplea.addons.dungeon.map.DungeonMap
import dev.triplea.addons.dungeon.map.RoomState
import dev.triplea.addons.dungeon.map.RoomType
import dev.triplea.addons.dungeon.map.TeammateMotion
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.util.DungeonState
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.PlayerFaceExtractor
import net.minecraft.world.entity.player.PlayerSkin
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The dungeon map HUD (movable and scalable in /ta hud).
 *
 * TripleAddons style (default): rooms are small bevelled tiles (light top-left edge, shaded bottom-right) joined by
 * thin door connectors, the room state is a badge in the room's corner (so it shows next to the text), heads stay
 * upright inside a ring of the player's class colour with a dot that points where they look, and the info under the
 * map is two rows of small spaced labels like the /ta menu. Classic style: flat rooms, checkmarks, turning heads.
 */
object DungeonMapHud : HudElement("dungeon_map", "Dungeon map", 0.005f, 0.02f) {

    override fun isEnabled() = AddonsConfig.data.dungeonMap

    private const val MAP = 116          // 6 rooms × 16 + 5 gaps × 4
    private const val PADDING = 5
    private const val INFO_ROW = 8f
    private const val PANEL = 0x0D0F12

    override val background: Boolean get() = false

    fun init() = HudManager.register(this)

    override fun shouldShow(): Boolean {
        val d = AddonsConfig.data
        return d.dungeonMap && DungeonState.inDungeon && !DungeonState.inBoss
    }

    override fun lines(example: Boolean): List<String> = listOf(if (example) "example" else "map")

    private fun classic() = AddonsConfig.data.dungeonMapStyle == 1
    private fun infoRows() = if (AddonsConfig.data.dungeonMapInfo) 2 else 0

    private fun size(): Pair<Float, Float> {
        val w = MAP + PADDING * 2f
        val h = MAP + PADDING * 2f + infoRows() * INFO_ROW + (if (infoRows() > 0) 3f else 0f)
        return w to h
    }

    override fun bounds(lines: List<String>, screenW: Int, screenH: Int): FloatArray {
        val (w, h) = size()
        val p = pos
        val left = p.px(screenW)
        val top = p.py(screenH)
        return floatArrayOf(left, top, left + w * p.scale, top + h * p.scale)
    }

    // ───────────────────────── Colours ─────────────────────────

    /** Room colours you can change in /ta > Map: key -> (label, default RGB). */
    val COLOR_KEYS = linkedMapOf(
        "NORMAL" to ("Normal room" to 0x7A4A22),
        "PUZZLE" to ("Puzzle" to 0x9A5AD0),
        "CHAMPION" to ("Miniboss" to 0xD9C43A),
        "FAIRY" to ("Fairy" to 0xEE86B0),
        "BLOOD" to ("Blood" to 0xC93434),
        "TRAP" to ("Trap" to 0xD8843C),
        "RARE" to ("Rare" to 0xA8B0B8),
        "ENTRANCE" to ("Entrance" to 0x2E9A4E),
        "UNOPENED" to ("Unopened" to 0x3E4246),
        "WITHER" to ("Wither door" to 0x141416),
        "MIMIC" to ("Mimic outline" to 0xFF3B3B),
    )

    /** Class colours, for the leap menu and the ring around the heads: class -> default RGB. */
    val CLASS_COLORS = linkedMapOf("Archer" to 0xE8514A, "Berserk" to 0xF0A63A, "Healer" to 0xE27BEA, "Mage" to 0x55C8F0, "Tank" to 0x4CC25A)

    fun color(key: String): Int = AddonsConfig.data.dungeonMapColors[key] ?: COLOR_KEYS[key]?.second ?: CLASS_COLORS[key] ?: 0x7A4A22
    fun setColor(key: String, rgb: Int) { AddonsConfig.data.dungeonMapColors[key] = rgb and 0xFFFFFF }

    private fun argb(rgb: Int) = 0xFF000000.toInt() or (rgb and 0xFFFFFF)
    private fun roomColor(type: RoomType) = argb(color(type.name))

    private fun shade(c: Int, f: Float): Int {
        val r = (((c shr 16) and 0xFF) * f).roundToInt().coerceIn(0, 255)
        val g = (((c shr 8) and 0xFF) * f).roundToInt().coerceIn(0, 255)
        val b = ((c and 0xFF) * f).roundToInt().coerceIn(0, 255)
        return (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
    }

    fun classColor(clazz: String?): Int = argb(if (clazz in CLASS_COLORS) color(clazz!!) else 0xB8BCC2)

    /** Map units of a grid index: rooms 16, gaps 4. */
    private fun off(i: Int) = (i / 2) * 20 + (if (i % 2 == 1) 16 else 0)
    private fun len(i: Int) = if (i % 2 == 0) 16 else 4

    /** World x/z to map units. */
    private fun toMap(w: Double) = (8 + (w - DungeonMap.START) * 20.0 / DungeonMap.ROOM).toFloat().coerceIn(0f, MAP.toFloat())

    // ───────────────────────── Drawing ─────────────────────────

    override fun draw(ctx: GuiGraphicsExtractor, lines: List<String>, screenW: Int, screenH: Int) {
        val b = bounds(lines, screenW, screenH)
        val p = pos
        val d = AddonsConfig.data
        val (w, h) = size()
        val wi = w.toInt()
        val hi = h.toInt()
        ctx.pose().pushMatrix()
        ctx.pose().translate(b[0], b[1])
        ctx.pose().scale(p.scale, p.scale)
        val bg = ((d.dungeonMapBg.coerceIn(0, 100) * 255 / 100) shl 24) or PANEL
        if (classic()) {
            ctx.fill(0, 0, wi, hi, bg)
        } else {
            // Panel with cut corners
            ctx.fill(1, 0, wi - 1, hi, bg)
            ctx.fill(0, 1, 1, hi - 1, bg)
            ctx.fill(wi - 1, 1, wi, hi - 1, bg)
        }
        if (d.dungeonMapBorder) {
            val c = argb(d.uiColor)
            ctx.fill(1, 0, wi - 1, 1, c); ctx.fill(1, hi - 1, wi - 1, hi, c)
            ctx.fill(0, 1, 1, hi - 1, c); ctx.fill(wi - 1, 1, wi, hi - 1, c)
        }
        ctx.pose().pushMatrix()
        ctx.pose().translate(PADDING.toFloat(), PADDING.toFloat())
        if (lines.firstOrNull() == "example" && DungeonMap.rooms.isEmpty()) drawMap(ctx, example.first, example.second, false) else {
            // Floors smaller than 6x6 go in the middle of the panel
            val (cols, rows) = DungeonMap.gridSize()
            ctx.pose().translate((6 - cols) * 10f, (6 - rows) * 10f)
            drawMap(ctx, DungeonMap.cells, DungeonMap.rooms, true)
        }
        ctx.pose().popMatrix()
        if (infoRows() > 0) drawInfo(ctx, w, MAP + PADDING * 2f)
        ctx.pose().popMatrix()
    }

    private fun drawMap(ctx: GuiGraphicsExtractor, cells: Array<DungeonMap.Cell?>, rooms: Map<String, DungeonMap.Room>, live: Boolean) {
        val d = AddonsConfig.data
        val scan = Edition.fullMap
        val classic = classic()

        if (!classic) { drawTiles(ctx, cells, rooms, scan) } else
        // Rooms and joins first, doors on top
        for (pass in 0..1) for (i in 0 until 121) {
            val c = cells[i] ?: continue
            val isDoor = c.kind == DungeonMap.Kind.DOOR
            if ((pass == 0) == isDoor) continue
            val gx = i % 11
            val gz = i / 11
            var x = off(gx)
            var z = off(gz)
            var cw = len(gx)
            var ch = len(gz)
            val room = c.key?.let { rooms[it] }
            val unopened = !c.onMap || c.state == RoomState.UNOPENED || room?.state == RoomState.UNOPENED

            if (isDoor) {
                val closedWither = c.doorType == DoorType.WITHER && !c.doorOpen
                val col = when {
                    c.doorType == DoorType.BLOOD -> roomColor(RoomType.BLOOD)
                    c.doorType == DoorType.ENTRANCE -> roomColor(RoomType.ENTRANCE)
                    closedWither -> argb(color("WITHER"))
                    c.state == RoomState.UNOPENED && !scan -> argb(color("UNOPENED"))
                    else -> shade(roomColor(RoomType.NORMAL), 0.85f)
                }
                val inset = 5
                if (gx % 2 == 1) { z += inset; ch = 6 } else { x += inset; cw = 6 }
                ctx.fill(x, z, x + cw, z + ch, col)
                if (scan && !c.onMap) ctx.fill(x, z, x + cw, z + ch, 0x80000000.toInt())
                continue
            }

            val base = if (unopened && !scan) argb(color("UNOPENED")) else roomColor(room?.type ?: c.roomType ?: RoomType.NORMAL)
            ctx.fill(x, z, x + cw, z + ch, base)
            // Full map: rooms nobody opened yet are darker
            if (scan && unopened) ctx.fill(x, z, x + cw, z + ch, 0x80000000.toInt())
        }

        // Mimic room: outline around the whole room
        if (!live || !DungeonScore.mimicDead) for (r in rooms.values) {
            if (!r.mimic) continue
            val alpha = if (classic) 255 else (170 + 85 * sin(System.currentTimeMillis() / 180.0)).toInt()
            roomOutline(ctx, r, (alpha shl 24) or (color("MIMIC") and 0xFFFFFF))
        }

        for (r in rooms.values) drawRoomLabel(ctx, r)
        if (live) drawPlayers(ctx)
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(sh: Int) = (((a shr sh) and 0xFF) + ((((b shr sh) and 0xFF) - ((a shr sh) and 0xFF)) * t)).roundToInt().coerceIn(0, 255)
        return 0xFF000000.toInt() or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun stateColor(s: RoomState?) = when (s) {
        RoomState.GREEN -> 0xFF60E26E.toInt()
        RoomState.CLEARED -> 0xFFF0F0F0.toInt()
        RoomState.FAILED -> 0xFFEB5050.toInt()
        RoomState.UNOPENED, RoomState.UNDISCOVERED, null -> 0xFF464B52.toInt()
        else -> 0xFF969CA4.toInt()
    }

    /**
     * TripleAddons style: a tactical plan. The fill says what the room is (its colour, brighter once cleared),
     * the outline says how it's going (gray opened, white cleared, green all secrets, red failed, dark
     * gray = not opened). Doors are openings through the outlines; a closed wither door is a black block between them.
     */
    private fun drawTiles(ctx: GuiGraphicsExtractor, cells: Array<DungeonMap.Cell?>, rooms: Map<*, DungeonMap.Room>, scan: Boolean) {
        val d = AddonsConfig.data
        val empty = 0xFF000000.toInt() or PANEL
        val closed = shade(argb(color("UNOPENED")), 0.55f)
        fun unopened(c: DungeonMap.Cell, r: DungeonMap.Room?) = !c.onMap || c.state == RoomState.UNOPENED || r?.state == RoomState.UNOPENED
        fun fillOf(c: DungeonMap.Cell): Int {
            val r = c.key?.let { rooms[it] }
            val type = r?.type ?: c.roomType ?: RoomType.NORMAL
            if (unopened(c, r)) return if (scan) mix(empty, roomColor(type), 0.3f) else closed
            val done = r?.state == RoomState.CLEARED || r?.state == RoomState.GREEN
            return mix(empty, roomColor(type), if (done) 0.72f else 0.5f)
        }
        fun sameRoom(i: Int, j: Int, ok: Boolean) = ok && cells.getOrNull(j)?.let { it.kind != DungeonMap.Kind.DOOR && it.key == cells[i]?.key } == true

        // Fill, and an outline only on the outside of each room. The outer corner pixels are left out (soft corners)
        for (i in 0 until 121) {
            val c = cells[i] ?: continue
            if (c.kind == DungeonMap.Kind.DOOR) continue
            val r = c.key?.let { rooms[it] }
            val un = unopened(c, r)
            val oc = if (!d.dungeonMapCheckmarks && !un) 0xFF969CA4.toInt() else stateColor(if (un) RoomState.UNOPENED else r?.state ?: c.state)
            val gx = i % 11; val gz = i / 11
            val x = off(gx); val z = off(gz); val w = len(gx); val h = len(gz)
            val up = !sameRoom(i, i - 11, i >= 11)
            val down = !sameRoom(i, i + 11, i + 11 < 121)
            val left = !sameRoom(i, i - 1, gx > 0)
            val right = !sameRoom(i, i + 1, gx < 10)
            val fc = fillOf(c)
            for (row in 0 until h) {
                val top = up && row == 0
                val bottom = down && row == h - 1
                val x0 = if (left && (top || bottom)) x + 1 else x
                val x1 = if (right && (top || bottom)) x + w - 1 else x + w
                ctx.fill(x0, z + row, x1, z + row + 1, if (top || bottom) oc else fc)
            }
            val z0 = if (up) z + 1 else z
            val z1 = if (down) z + h - 1 else z + h
            if (left) ctx.fill(x, z0, x + 1, z1, oc)
            if (right) ctx.fill(x + w - 1, z0, x + w, z1, oc)
        }
        // Doors: an opening that cuts through both outlines
        for (i in 0 until 121) {
            val c = cells[i] ?: continue
            if (c.kind != DungeonMap.Kind.DOOR) continue
            val gx = i % 11; val gz = i / 11
            val x = off(gx); val z = off(gz)
            val closedWither = c.doorType == DoorType.WITHER && !c.doorOpen
            val col = when {
                closedWither -> argb(color("WITHER"))
                c.doorType == DoorType.BLOOD -> mix(empty, roomColor(RoomType.BLOOD), 0.8f)
                c.doorType == DoorType.ENTRANCE -> mix(empty, roomColor(RoomType.ENTRANCE), 0.6f)
                (c.state == RoomState.UNOPENED || !c.onMap) && !scan -> closed
                else -> mix(empty, roomColor(RoomType.NORMAL), 0.5f)
            }
            if (gx % 2 == 1) { // between left and right rooms
                if (closedWither) ctx.fill(x, z + 5, x + 4, z + 11, col) else ctx.fill(x - 1, z + 5, x + 5, z + 11, col)
            } else {
                if (closedWither) ctx.fill(x + 5, z, x + 11, z + 4, col) else ctx.fill(x + 5, z - 1, x + 11, z + 5, col)
            }
        }
    }

    private fun roomOutline(ctx: GuiGraphicsExtractor, r: DungeonMap.Room, c: Int) {
        val set = r.cells.toHashSet()
        for (i in r.cells) {
            val gx = i % 11
            val x = off(gx); val z = off(i / 11); val w = len(gx); val h = len(i / 11)
            if (i - 11 !in set) ctx.fill(x, z, x + w, z + 1, c)
            if (i + 11 !in set) ctx.fill(x, z + h - 1, x + w, z + h, c)
            if (gx == 0 || i - 1 !in set) ctx.fill(x, z, x + 1, z + h, c)
            if (gx == 10 || i + 1 !in set) ctx.fill(x + w - 1, z, x + w, z + h, c)
        }
    }

    private fun drawRoomLabel(ctx: GuiGraphicsExtractor, r: DungeonMap.Room) {
        val d = AddonsConfig.data
        val font = Minecraft.getInstance().font
        val roomCells = r.cells.filter { (it % 11) % 2 == 0 && (it / 11) % 2 == 0 }
        if (roomCells.isEmpty()) return
        val first = roomCells.first()
        val xs = roomCells.map { it % 11 }
        val zs = roomCells.map { it / 11 }
        val rect = (xs.max() - xs.min() + 2) / 2 * ((zs.max() - zs.min() + 2) / 2) == roomCells.size
        val cx: Float
        val cz: Float
        if (rect) {
            cx = (off(xs.min()) + off(xs.max()) + 16) / 2f
            cz = (off(zs.min()) + off(zs.max()) + 16) / 2f
        } else {
            cx = off(first % 11) + 8f
            cz = off(first / 11) + 8f
        }
        val legitHidden = !Edition.fullMap && r.state == RoomState.UNOPENED
        val mode = d.dungeonMapText
        val data = r.data
        val stateColor = when (r.state) {
            RoomState.GREEN -> 0xFF6BF07A.toInt()
            RoomState.CLEARED -> 0xFFFFFFFF.toInt()
            RoomState.FAILED -> 0xFFFF6B6B.toInt()
            else -> 0xFFC8CCD0.toInt()
        }

        val text = ArrayList<String>()
        if (!legitHidden && data != null && r.type != RoomType.ENTRANCE) {
            val showName = mode == 2 || mode == 3 || (mode == 1 && r.type == RoomType.PUZZLE)
            val showSecrets = (mode == 1 || mode == 3) && r.totalSecrets > 0
            if (showName) text.addAll(shortName(data.name))
            if (showSecrets) text.add(if (r.foundSecrets >= 0) "${r.foundSecrets}/${r.totalSecrets}" else "${r.totalSecrets}")
        }

        // TripleAddons style: the state is a badge in the corner, so it shows together with the text

        if (text.isNotEmpty()) {
            val maxW = text.maxOf { font.width(it) }.toFloat()
            val avail = if (rect) ((xs.max() - xs.min()) / 2 * 20 + 14).toFloat() else 14f
            val s = min(0.55f, avail / max(1f, maxW))
            val total = text.size * 9 * s
            text.forEachIndexed { k, t ->
                ctx.pose().pushMatrix()
                ctx.pose().translate(cx - font.width(t) * s / 2f, cz - total / 2f + k * 9 * s + 0.5f)
                ctx.pose().scale(s, s)
                ctx.text(font, t, 0, 0, if (classic()) stateColor else 0xFFF2F2F2.toInt(), true)
                ctx.pose().popMatrix()
            }
            return
        }
        if (!classic() || !d.dungeonMapCheckmarks) return
        val mark = when (r.state) {
            RoomState.GREEN -> "✔" to 0xFF55FF55.toInt()
            RoomState.CLEARED -> "✔" to 0xFFFFFFFF.toInt()
            RoomState.FAILED -> "✖" to 0xFFFF5555.toInt()
            RoomState.UNOPENED -> "?" to 0xFF8A8A8A.toInt()
            else -> return
        }
        val mx = off(first % 11) + 8f
        val mz = off(first / 11) + 8f
        ctx.pose().pushMatrix()
        ctx.pose().translate(mx - font.width(mark.first) * 0.8f / 2f, mz - 3.6f)
        ctx.pose().scale(0.8f, 0.8f)
        ctx.text(font, mark.first, 0, 0, mark.second, true)
        ctx.pose().popMatrix()
    }

    /** "Three Weirdos" -> ["Three", "Weirdos"]. */
    private fun shortName(name: String): List<String> {
        val parts = name.split(' ')
        if (parts.size <= 1) return listOf(name)
        val mid = (parts.size + 1) / 2
        return listOf(parts.take(mid).joinToString(" "), parts.drop(mid).joinToString(" "))
    }

    private fun drawPlayers(ctx: GuiGraphicsExtractor) {
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return
        val me = mc.player ?: return
        val conn = mc.connection ?: return
        val partial = mc.deltaTracker.getGameTimeDeltaPartialTick(true)
        val drawn = ArrayList<FloatArray>()
        val names = HashSet<String>()
        val now = System.nanoTime() / 1e6

        // Everyone loaded on your client, at their real position (you last, on top)
        for (pl in level.players().sortedBy { it === me }) {
            val name = pl.name.string
            val teammate = pl === me || DungeonRun.classOf(name) != null
            if (!teammate && (pl.uuid.version() != 4 || conn.getPlayerInfo(pl.uuid) == null)) continue
            val x = pl.xo + (pl.x - pl.xo) * partial
            val z = pl.zo + (pl.z - pl.zo) * partial
            if (x < -200 || x > -10 || z < -200 || z > -10) continue
            if (pl !== me) { names.add(name); drawn.add(floatArrayOf(toMap(x), toMap(z))) }
            var pose = TeammateMotion.Pose(x, z, pl.getViewYRot(partial))
            if (pl !== me) pose = TeammateMotion.settle(name, pose, true, now)
            drawPlayer(ctx, name, conn.getPlayerInfo(pl.uuid)?.skin, toMap(pose.x), toMap(pose.z), pose.yaw, pl === me)
        }

        // Teammates too far away to be loaded: the arrows of Hypixel's map
        for (m in DungeonMap.mapMarkers) {
            if (m.name != null && m.name in names) continue
            val pose = TeammateMotion.settle(m.key, TeammateMotion.arrow(m.key, now) ?: TeammateMotion.Pose(m.x, m.z, m.yaw), false, now)
            val mx = toMap(pose.x)
            val mz = toMap(pose.z)
            if (m.name == null) {
                // Unknown arrow: skip it only if it belongs to a teammate already drawn (each one takes a single arrow)
                val same = drawn.filter { abs(it[0] - mx) < 5 && abs(it[1] - mz) < 5 }.minByOrNull { abs(it[0] - mx) + abs(it[1] - mz) }
                if (same != null) { drawn.remove(same); continue }
            }
            drawPlayer(ctx, m.name, m.name?.let { conn.getPlayerInfo(it)?.skin }, mx, mz, pose.yaw, false)
        }
    }

    private fun drawPlayer(ctx: GuiGraphicsExtractor, name: String?, skin: PlayerSkin?, mx: Float, mz: Float, yaw: Float, self: Boolean) {
        val d = AddonsConfig.data
        val size = d.dungeonMapHeadSize.coerceIn(4, 12)
        val ring = when {
            self -> argb(d.uiColor)
            name == null -> 0xFFE8E8E8.toInt()
            d.dungeonMapClassRing -> classColor(DungeonRun.classOf(name))
            else -> 0xFF101214.toInt()
        }
        val o = -(size / 2)

        if (classic() || !d.dungeonMapHeads || skin == null) {
            ctx.pose().pushMatrix()
            ctx.pose().translate(mx, mz)
            ctx.pose().rotate(Math.toRadians(yaw + 180.0).toFloat())
            if (d.dungeonMapHeads && skin != null) {
                ctx.fill(o - 1, o - 1, o + size + 1, o + size + 1, ring)
                PlayerFaceExtractor.extractRenderState(ctx, skin, o, o, size)
            } else arrow(ctx, ring)
            ctx.pose().popMatrix()
            return
        }

        // TripleAddons: upright head in a class-coloured ring, with a dot that points where they look
        val rad = Math.toRadians(yaw.toDouble())
        val reach = size / 2f + 2.5f
        ctx.pose().pushMatrix()
        ctx.pose().translate(mx, mz)
        ctx.pose().pushMatrix()
        ctx.pose().translate((-sin(rad) * reach).toFloat(), (cos(rad) * reach).toFloat())
        ctx.fill(-1, -1, 1, 1, ring)
        ctx.pose().popMatrix()
        ctx.fill(o - 1, o - 1, o + size + 1, o + size + 1, ring)
        PlayerFaceExtractor.extractRenderState(ctx, skin, o, o, size)
        ctx.pose().popMatrix()
    }

    /** Small arrow pointing up (the pose is already rotated). */
    private fun arrow(ctx: GuiGraphicsExtractor, color: Int) {
        ctx.fill(-1, -4, 1, 3, 0xFF000000.toInt())
        ctx.fill(-3, -1, 3, 3, 0xFF000000.toInt())
        ctx.fill(0, -3, 1, 2, color)
        ctx.fill(-1, -3, 0, 2, color)
        ctx.fill(-2, 0, 2, 2, color)
    }

    // ───────────────────────── Info under the map ─────────────────────────

    private fun drawInfo(ctx: GuiGraphicsExtractor, w: Float, top: Float) {
        val font = Minecraft.getInstance().font
        val d = AddonsConfig.data
        val found = DungeonScore.found
        val total = DungeonScore.totalSecrets.takeIf { it > 0 } ?: DungeonMap.scannedSecrets
        val partial = DungeonScore.totalSecrets <= 0 && !DungeonMap.totalsKnown
        val plus = if (partial && total > 0) "+" else ""
        val crypts = DungeonScore.cryptCount
        val cryptsCol = if (crypts >= 5) "§a" else if (crypts > 0) "§e" else "§c"
        val need = DungeonScore.secretsFor300()
        val partialNeed = DungeonScore.secretsFor300(partialTotal = true)
        val min = when {
            need >= 0 -> "§e${found + need}"
            need == -1 -> "§c+bonus"
            total > 0 && partialNeed >= 0 -> "§e${found + partialNeed}+"
            else -> "§7?"
        }
        val loss = DungeonScore.deathLoss
        val score = DungeonScore.score
        val paul = if (DungeonScore.isPaul) "§b★" else ""

        val rows: List<List<Pair<String, String>>> = if (classic()) {
            val remaining = if (total > 0) (total - found).coerceAtLeast(0).toString() + plus else "?"
            val cryptsTotal = if (Edition.fullMap && DungeonMap.scannedCrypts > 0) " §8(${DungeonMap.scannedCrypts})" else ""
            val mimic = if (DungeonScore.mimicFloorNow) "  §7Mimic ${if (DungeonScore.mimicDead) "§a✔" else "§c✖"}" else ""
            listOf(
                listOf("" to "§7Secrets §b$found§8-§e$remaining§8-§c${if (total > 0) "$total$plus" else "?"}  §7Crypts $cryptsCol$crypts$cryptsTotal$mimic"),
                listOf("" to "§7Min §f$min  §7Deaths ${if (loss > 0) "§c-$loss" else "§a0"}  §7Score ${DungeonScore.color(score)}$score$paul"),
            )
        } else {
            val r1 = listOf(
                "SECRETS" to "§f$found§8/§7${if (total > 0) "$total$plus" else "?"}",
                "MIN" to min,
                "CRYPTS" to "$cryptsCol$crypts§8/5",
            )
            val r2 = ArrayList<Pair<String, String>>()
            if (DungeonScore.mimicFloorNow) r2.add("MIMIC" to if (DungeonScore.mimicDead) "§a✔" else "§c✖")
            r2.add("DEATHS" to if (loss > 0) "§c-$loss" else "§a0")
            r2.add("SCORE" to "${DungeonScore.color(score)}$score$paul")
            listOf(r1, r2)
        }

        val labelS = 0.5f
        val valueS = if (classic()) 0.75f else 0.7f
        val gap = 7f
        rows.forEachIndexed { k, row ->
            fun pieceW(p: Pair<String, String>) =
                (if (p.first.isEmpty()) 0f else font.width(p.first) * labelS + 2.5f) + font.width(p.second) * valueS
            var total = row.sumOf { pieceW(it).toDouble() }.toFloat() + gap * (row.size - 1)
            val fit = min(1f, (w - 6f) / max(1f, total))
            total *= fit
            var x = (w - total) / 2f
            val y = top - 1f + k * INFO_ROW
            for (piece in row) {
                ctx.pose().pushMatrix()
                ctx.pose().translate(x, y)
                ctx.pose().scale(fit, fit)
                var px = 0f
                if (piece.first.isNotEmpty()) {
                    ctx.pose().pushMatrix()
                    ctx.pose().translate(0f, 1.8f)
                    ctx.pose().scale(labelS, labelS)
                    ctx.text(font, piece.first, 0, 0, 0xFF8C9096.toInt(), false)
                    ctx.pose().popMatrix()
                    px = font.width(piece.first) * labelS + 2.5f
                }
                ctx.pose().pushMatrix()
                ctx.pose().translate(px, 0f)
                ctx.pose().scale(valueS, valueS)
                ctx.text(font, piece.second, 0, 0, 0xFFFFFFFF.toInt(), true)
                ctx.pose().popMatrix()
                ctx.pose().popMatrix()
                x += (pieceW(piece) + gap) * fit
            }
        }
    }

    /** Small fake layout for the HUD editor. */
    /** A small made-up dungeon for the HUD editor, drawn with your style and colours. */
    private val example: Pair<Array<DungeonMap.Cell?>, Map<String, DungeonMap.Room>> by lazy {
        val cells = arrayOfNulls<DungeonMap.Cell>(121)
        val rooms = LinkedHashMap<String, DungeonMap.Room>()
        fun room(key: String, type: RoomType, state: RoomState, vararg rc: Pair<Int, Int>, mimic: Boolean = false) {
            val r = DungeonMap.Room(key).apply { this.type = type; this.state = state; onMap = true; this.mimic = mimic }
            val set = rc.toSet()
            fun put(i: Int, kind: DungeonMap.Kind) {
                cells[i] = DungeonMap.Cell(kind).apply { roomType = type; this.state = state; onMap = true; this.key = key }
                r.cells.add(i)
            }
            for ((x, z) in rc) {
                put(z * 2 * 11 + x * 2, DungeonMap.Kind.ROOM)
                if (x + 1 to z in set) put(z * 2 * 11 + x * 2 + 1, DungeonMap.Kind.JOIN)
                if (x to z + 1 in set) put((z * 2 + 1) * 11 + x * 2, DungeonMap.Kind.JOIN)
                if (x + 1 to z in set && x to z + 1 in set && x + 1 to z + 1 in set) put((z * 2 + 1) * 11 + x * 2 + 1, DungeonMap.Kind.JOIN)
            }
            rooms[key] = r
        }
        fun door(a: Pair<Int, Int>, b: Pair<Int, Int>, type: DoorType = DoorType.NORMAL, open: Boolean = true) {
            val i = (a.second + b.second) * 11 + (a.first + b.first)
            cells[i] = DungeonMap.Cell(DungeonMap.Kind.DOOR).apply { doorType = type; doorOpen = open; state = RoomState.DISCOVERED; onMap = true }
        }
        room("e", RoomType.ENTRANCE, RoomState.CLEARED, 2 to 5)
        room("a", RoomType.NORMAL, RoomState.GREEN, 0 to 5, 1 to 5)
        room("b", RoomType.NORMAL, RoomState.CLEARED, 2 to 3, 2 to 4)
        room("c", RoomType.PUZZLE, RoomState.CLEARED, 3 to 4)
        room("d", RoomType.NORMAL, RoomState.DISCOVERED, 3 to 2, 4 to 2, 3 to 3, 4 to 3)
        room("f", RoomType.CHAMPION, RoomState.CLEARED, 1 to 3)
        room("g", RoomType.FAIRY, RoomState.DISCOVERED, 1 to 2)
        room("m", RoomType.NORMAL, RoomState.CLEARED, 0 to 3, 0 to 4)
        room("k", RoomType.NORMAL, RoomState.DISCOVERED, 4 to 4, 5 to 4, 5 to 5, mimic = true)
        room("n", RoomType.TRAP, RoomState.DISCOVERED, 3 to 1)
        room("j", RoomType.BLOOD, RoomState.UNOPENED, 3 to 0)
        room("l", RoomType.NORMAL, RoomState.UNOPENED, 5 to 2)
        door(2 to 5, 2 to 4); door(2 to 5, 1 to 5); door(2 to 4, 3 to 4); door(2 to 3, 3 to 3, DoorType.WITHER, true)
        door(2 to 3, 1 to 3); door(1 to 3, 1 to 2); door(1 to 3, 0 to 3); door(3 to 2, 3 to 1); door(3 to 4, 4 to 4)
        door(3 to 1, 3 to 0, DoorType.BLOOD); door(4 to 2, 5 to 2, DoorType.WITHER, false)
        cells to rooms
    }
}
