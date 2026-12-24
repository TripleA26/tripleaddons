/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/handlers/HotbarMapScanner.kt
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/handlers/DungeonScanner.kt
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/utils/ScanUtils.kt
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/utils/MapUtils.kt
 *
 * Ideas for the map from IllegalMap
 * Copyright (c) 2024 UnclaimedBloom6
 * under the MIT license https://github.com/UnclaimedBloom6/IllegalMap/blob/e7f96e8fe2674043c08951b4f0f46baff8621419/LICENSE
 * https://github.com/UnclaimedBloom6/IllegalMap/tree/e7f96e8fe2674043c08951b4f0f46baff8621419
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.dungeon.map

import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.Edition
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.event.ActionBarEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.util.DungeonState
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes
import net.minecraft.world.level.saveddata.maps.MapId
import net.minecraft.world.level.saveddata.maps.MapItemSavedData
import java.util.IdentityHashMap
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Dungeon map model. Two sources, merged:
 *
 *  - Hypixel's map in your hotbar (what every player has): which rooms and doors are known, their colour (type) and
 *    checkmark (white, green, failed). With the full map off, only this is shown.
 *  - Full map (optional): the rooms in the chunks your game already loaded are read block by block and recognised by
 *    their "core" hash, so the whole layout shows from the start: names,
 *    secrets, crypts, wither doors and the Mimic's room. Only reads blocks the server already sent, sends nothing.
 *
 * Grid: 11×11 cells over the 6×6 rooms; even/even = room, odd between two rooms = door or the join of a big room.
 * World: room (0,0) is centred on -185,-185, every room is 32 blocks.
 *
 * With the full map on, unexplored rooms are darkened. The info lines under the map
 * (found-remaining-total secrets, crypts, Mimic, secrets for 300, deaths, score) take the found secrets of each room from the
 * action bar.
 */
object DungeonMap {

    const val START = -185
    const val ROOM = 32

    enum class Kind { ROOM, DOOR, JOIN }

    /** One grid cell as we show it. */
    class Cell(val kind: Kind) {
        var roomType: RoomType? = null
        var doorType: DoorType? = null
        var state: RoomState = RoomState.UNDISCOVERED
        /** Seen on the hotbar map (false = only known from the scan). */
        var onMap = false
        var data: RoomData? = null
        var key: String? = null
        var doorOpen = false
    }

    /** One room (all its cells). */
    class Room(val key: String) {
        val cells = ArrayList<Int>()
        var data: RoomData? = null
        var type: RoomType = RoomType.NORMAL
        var state: RoomState = RoomState.UNDISCOVERED
        var onMap = false
        var foundSecrets = -1
        var totalSecrets = 0
        var mimic = false
    }

    // From the scan
    private class Scanned(val kind: Kind, val data: RoomData?, val doorType: DoorType?, val x: Int, val z: Int)
    private val scanned = arrayOfNulls<Scanned>(121)
    /** Every room of the dungeon is known (the scan stops). */
    var fullyScanned = false
        private set
    private var lastScan = 0L
    /** Room cells whose blocks are not in the room list, with their core (for /ta map). */
    private val unknownCores = LinkedHashMap<Int, Int>()

    // From the hotbar map
    private class MapCell(val kind: Kind, val roomType: RoomType?, val doorType: DoorType?, val state: RoomState)
    private val fromMap = arrayOfNulls<MapCell>(121)
    private var calibrated = false
    /** Last map seen in the hotbar: the slot can hold something else for a while (arrows while you hold a bow). */
    private var mapId: MapId? = null
    private var lastFit = 0L
    private var mapRoomSize = 16
    private var cornerX = 5
    private var cornerZ = 5
    private var coordMul = 0.625

    /** What the HUD draws, rebuilt a few times per second. */
    @Volatile var cells: Array<Cell?> = arrayOfNulls(121)
        private set
    @Volatile var rooms: Map<String, Room> = emptyMap()
        private set
    /** A teammate's arrow on the hotbar map, in world x/z. [name] is null when we can't tell whose it is. */
    class Marker(val name: String?, val index: Int, val x: Double, val z: Double, val yaw: Float) {
        val key: String get() = name ?: "#$index"
    }

    @Volatile var mapMarkers: List<Marker> = emptyList()
        private set

    /** Who cleared each room. */
    var credits = RoomCredits()
        private set

    private val foundSecrets = HashMap<String, Int>()
    /** Hypixel's own secret count of a room (action bar), better than the room list when they differ. */
    private val totalFromBar = HashMap<String, Int>()
    private var mimicKey: String? = null
    private var tick = 0
    private var mimicTick = 0
    private var enteredRoomAt = 0L
    private var currentKey: String? = null

    /** Totals of the scan. The legit version only counts the rooms the hotbar map already shows. */
    val scannedSecrets: Int get() = counted().sumOf { it.secrets }
    val scannedCrypts: Int get() = counted().sumOf { it.crypts }

    /** The totals above are the ones of the whole dungeon. */
    val totalsKnown: Boolean get() = fullyScanned && (Edition.cheater || fromMap.withIndex().none { (i, m) -> m == null && scanned[i] != null })

    private fun counted(): List<RoomData> =
        scanned.filterIndexed { i, _ -> Edition.cheater || fromMap[i] != null }.mapNotNull { it?.data }.distinctBy { it.name }

    fun init() {
        RoomDatabase.load()
        Events.on<TickEvent> { onTick(it.mc) }
        Events.on<WorldChangeEvent> { reset() }
        Events.on<ActionBarEvent> { onActionBar(it.text) }
    }

    private fun reset() {
        scanned.fill(null)
        unknownCores.clear()
        fromMap.fill(null)
        fullyScanned = false
        calibrated = false
        mapId = null
        lastFit = 0L
        TeammateMotion.reset()
        mapRoomSize = 16; cornerX = 5; cornerZ = 5; coordMul = 0.625
        cells = arrayOfNulls(121)
        rooms = emptyMap()
        credits = RoomCredits()
        mapMarkers = emptyList()
        foundSecrets.clear()
        totalFromBar.clear()
        mimicKey = null
        currentKey = null
    }

    fun active() = DungeonState.inDungeon && !DungeonState.inBoss

    private fun onTick(mc: Minecraft) {
        val d = AddonsConfig.data
        if ((!d.dungeonMap && !d.roomClear && !d.puzzles && !d.runRecap) || !active()) return
        val now = System.currentTimeMillis()
        // The scan also runs with the full map off: it only names the rooms the hotbar map already shows
        if (!fullyScanned && now - lastScan >= 250) {
            lastScan = now
            scan(mc)
        }
        readMarkers(mc)
        if (tick-- > 0) return
        tick = 4
        readHotbarMap(mc)
        val before = rooms
        rebuild()
        RoomClear.update(before, rooms, mc.player?.let { cellAt(it.x, it.z) }, now)
        credits.update(before.values, rooms.values, whoIsWhere(mc), now)
        if (Edition.fullMap && (DungeonState.floor ?: 0) >= 6 && mimicTick-- <= 0) {
            mimicTick = 4
            findMimic(mc)
        }
        trackCurrentRoom(mc, now)
    }

    /** Room cell of everyone alive. The ones too far away to be loaded, from their arrow. */
    private fun whoIsWhere(mc: Minecraft): Map<String, Int> {
        val out = HashMap<String, Int>()
        val alive = DungeonRun.aliveTeammates().toSet()
        for (m in mapMarkers) if (m.name in alive) cellAt(m.x, m.z)?.let { out[m.name!!] = it }
        for (p in mc.level?.players().orEmpty()) {
            val name = p.name.string
            if (if (p === mc.player) !DungeonRun.amAlive() else name !in alive) continue
            // Somebody loaded but out of the grid is in no room, whatever their arrow says
            cellAt(p.x, p.z)?.let { out[if (p === mc.player) mc.user.name else name] = it } ?: out.remove(name)
        }
        return out
    }

    // ───────────────────────── Scan ─────────────────────────

    private val ignoredCore = setOf(
        "minecraft:chest", "minecraft:trapped_chest", "minecraft:piston_head", "minecraft:moving_piston",
        "minecraft:water", "minecraft:lava", "minecraft:fire", "minecraft:soul_fire",
    )
    private val coreToken = IdentityHashMap<Block, Int>()
    private val pos = BlockPos.MutableBlockPos()

    private fun scan(mc: Minecraft) {
        val level = mc.level ?: return
        var all = true
        val unknown = LinkedHashSet<Int>()
        val joined = HashSet<Int>()
        for (x in 0..10) for (z in 0..10) {
            val idx = x + z * 11
            scanned[idx]?.let {
                if (it.kind == Kind.JOIN) joined.add(idx)
                continue
            }
            val wx = START + x * (ROOM / 2)
            val wz = START + z * (ROOM / 2)
            if (!level.hasChunk(wx shr 4, wz shr 4)) { all = false; continue }
            val roof = highestY(level, wx, wz)
            if (roof <= 0) {
                // Nothing there yet: maybe a chunk the server has not filled. Rooms keep being looked for; small
                // floors simply never fill the whole grid, which only costs a cheap re-check
                if (x % 2 == 0 && z % 2 == 0) all = false
                continue
            }
            val rowEven = z % 2 == 0
            val colEven = x % 2 == 0
            val tile: Scanned? = when {
                rowEven && colEven -> {
                    val core = core(level, wx, wz)
                    val data = RoomDatabase.byCore(core)
                    if (data == null) { unknown.add(idx); unknownCores[idx] = core } else unknownCores.remove(idx)
                    data?.let { Scanned(Kind.ROOM, it, null, wx, wz) }
                }
                !rowEven && !colEven -> scanned[(x - 1) + (z - 1) * 11]?.takeIf { it.kind == Kind.ROOM }?.let { Scanned(Kind.JOIN, it.data, null, wx, wz) }
                roof == 73 || roof == 74 || roof == 81 || roof == 82 -> {
                    pos.set(wx, 69, wz)
                    val name = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).block).path
                    val type = when (name) {
                        "red_terracotta" -> DoorType.BLOOD
                        "coal_block" -> DoorType.WITHER
                        "infested_chiseled_stone_bricks" -> DoorType.ENTRANCE
                        else -> DoorType.NORMAL
                    }
                    Scanned(Kind.DOOR, null, type, wx, wz)
                }
                else -> {
                    joined.add(idx)
                    val neighbour = scanned[if (rowEven) idx - 1 else idx - 11]
                    when {
                        neighbour == null || neighbour.kind != Kind.ROOM -> null
                        neighbour.data?.type == RoomType.ENTRANCE -> Scanned(Kind.DOOR, null, DoorType.ENTRANCE, wx, wz)
                        else -> Scanned(Kind.JOIN, neighbour.data, null, wx, wz)
                    }
                }
            }
            if (tile != null) scanned[idx] = tile else if (rowEven && colEven) all = false
        }
        if (unknown.isNotEmpty()) {
            // The joins of these cells are filled in the next scan
            val known = HashMap<Int, RoomData>()
            scanned.forEachIndexed { i, s -> if (s?.kind == Kind.ROOM && s.data != null) known[i] = s.data }
            for ((i, data) in RoomParts.complete(known, unknown, joined)) {
                scanned[i] = Scanned(Kind.ROOM, data, null, START + i % 11 * (ROOM / 2), START + i / 11 * (ROOM / 2))
            }
        }
        if (all) fullyScanned = true
    }

    private fun core(level: net.minecraft.world.level.Level, x: Int, z: Int): Int {
        var hash = 1
        for (y in 140 downTo 12) {
            pos.set(x, y, z)
            val block = level.getBlockState(pos).block
            val token = coreToken.getOrPut(block) {
                val name = BuiltInRegistries.BLOCK.getKey(block).toString()
                (if (name in ignoredCore || name.endsWith("_planks")) "minecraft:air" else name).hashCode()
            }
            hash = hash * 31 + token
        }
        return hash
    }

    /** The highest block of a column, 0 if there is none. */
    fun roofAt(level: net.minecraft.world.level.Level, x: Int, z: Int): Int = highestY(level, x, z)

    private fun highestY(level: net.minecraft.world.level.Level, x: Int, z: Int): Int {
        for (y in 256 downTo 0) {
            pos.set(x, y, z)
            val st = level.getBlockState(pos)
            if (st.isAir || st.`is`(Blocks.GOLD_BLOCK)) continue
            return y
        }
        return 0
    }

    /** The Mimic hides in a trapped chest: a room with more trapped chests than it normally has. */
    private fun findMimic(mc: Minecraft) {
        if (mimicKey != null) return
        val level = mc.level ?: return
        val counts = HashMap<String, Int>()
        val player = mc.player ?: return
        val pcx = player.blockX shr 4
        val pcz = player.blockZ shr 4
        for (cx in pcx - 8..pcx + 8) for (cz in pcz - 8..pcz + 8) {
            val chunk = level.chunkSource.getChunk(cx, cz, false) ?: continue
            for (bp in chunk.blockEntities.keys) {
                if (!level.getBlockState(bp).`is`(Blocks.TRAPPED_CHEST)) continue
                val key = roomKeyAt(bp.x.toDouble(), bp.z.toDouble()) ?: continue
                val n = (counts[key] ?: 0) + 1
                counts[key] = n
                val room = rooms[key] ?: continue
                val data = room.data ?: continue
                // Trap rooms have trapped chests of their own (and the room list misses some of them): never the Mimic
                if (data.type == RoomType.TRAP) continue
                if (n > data.trappedChests) {
                    mimicKey = key
                    return
                }
            }
        }
    }

    // ───────────────────────── Hotbar map ─────────────────────────

    private fun mapData(mc: Minecraft): MapItemSavedData? {
        val player = mc.player ?: return null
        val level = mc.level ?: return null
        val stack = player.inventory.getItem(8)
        val id = stack.get(DataComponents.MAP_ID)?.also { mapId = it } ?: mapId ?: return null
        return level.getMapData(id)
    }

    private fun readHotbarMap(mc: Minecraft) {
        val data = mapData(mc) ?: return
        val colors = data.colors
        if (colors.size < 128 * 128) return
        if (!calibrated && !calibrate(colors)) return

        val halfRoom = mapRoomSize / 2
        val halfTile = halfRoom + 2
        val sx = cornerX + halfRoom
        val sy = cornerZ + halfRoom
        for (x in 0..10) for (y in 0..10) {
            val mx = sx + x * halfTile
            val my = sy + y * halfTile
            if (mx >= 128 || my >= 128) continue
            val center = colors[my * 128 + mx].toInt() and 0xFF
            val sideIdx = if (x % 2 == 0 && y % 2 == 0) (my - halfRoom) * 128 + (mx - halfRoom)
            else if (y % 2 == 1) my * 128 + mx - 4 else (my - 4) * 128 + mx
            val side = colors.getOrNull(sideIdx)?.toInt()?.and(0xFF) ?: 0
            fromMap[y * 11 + x] = decode(x, y, center, side)
        }
    }

    /** Every tick, so no movement is missed. */
    private fun readMarkers(mc: Minecraft) {
        val data = mapData(mc) ?: return
        if (!calibrated) return
        // Other players' arrows (yours is drawn from your real position)
        val markers = ArrayList<Marker>()
        for (d in data.decorations) {
            if (d.type().value() == MapDecorationTypes.FRAME.value()) continue // you
            val mapX = ((d.x().toInt() + 128) shr 1).toFloat()
            val mapZ = ((d.y().toInt() + 128) shr 1).toFloat()
            val wx = (mapX - cornerX) / coordMul + START - 15
            val wz = (mapZ - cornerZ) / coordMul + START - 15
            markers.add(Marker(null, markers.size, wx, wz, d.rot() * 22.5f))
        }
        mapMarkers = nameMarkers(mc, markers)
        val now = System.nanoTime() / 1e6
        for (m in mapMarkers) TeammateMotion.push(m.key, m.x, m.z, m.yaw, now)
    }

    /**
     * The arrows come in tab list order, without the dead. They only get a name if there is one per living teammate and
     * the teammates we can see are where their arrow says (the arrows lag behind, so up to a room and a half away).
     */
    private fun nameMarkers(mc: Minecraft, markers: List<Marker>): List<Marker> {
        val names = DungeonRun.aliveTeammates()
        if (names.size != markers.size) return markers
        val named = markers.mapIndexed { i, m -> Marker(names[i], i, m.x, m.z, m.yaw) }
        val players = mc.level?.players() ?: return markers
        val fits = named.all { m ->
            val p = players.firstOrNull { it.name.string == m.name } ?: return@all true
            hypot(p.x - m.x, p.z - m.z) < ROOM * 1.5
        }
        // Someone who just teleported doesn't fit for a moment
        val now = System.currentTimeMillis()
        if (fits) lastFit = now
        return if (now - lastFit < 1500) named else markers
    }

    private fun decode(x: Int, y: Int, center: Int, side: Int): MapCell? {
        if (center == 0) return null
        if (x % 2 == 0 && y % 2 == 0) {
            val type = RoomType.fromMapColor(side) ?: return null
            val state = when (center) {
                18 -> when (type) { RoomType.BLOOD -> RoomState.DISCOVERED; RoomType.PUZZLE -> RoomState.FAILED; else -> RoomState.DISCOVERED }
                30 -> if (type == RoomType.ENTRANCE) RoomState.DISCOVERED else RoomState.GREEN
                34 -> RoomState.CLEARED
                85, 119 -> RoomState.UNOPENED
                else -> RoomState.DISCOVERED
            }
            return MapCell(Kind.ROOM, type, null, state)
        }
        if (side == 0) {
            val type = DoorType.fromMapColor(center) ?: return null
            return MapCell(Kind.DOOR, null, type, if (center == 85) RoomState.UNOPENED else RoomState.DISCOVERED)
        }
        val type = RoomType.fromMapColor(side) ?: return null
        return MapCell(Kind.JOIN, type, null, RoomState.DISCOVERED)
    }

    /** Finds the entrance (green) on the map to know where the grid starts and how big the rooms are. */
    private fun calibrate(colors: ByteArray): Boolean {
        var len = 0
        var start = 0
        var foundStart = -1
        var foundLen = 0
        for (i in colors.indices) {
            if (colors[i].toInt() == 30) {
                if (len == 0) start = i
                len++
            } else {
                if (len >= 16) { foundStart = start; foundLen = len; break }
                len = 0
            }
        }
        if (foundStart < 0 || (foundLen != 16 && foundLen != 18)) return false
        mapRoomSize = foundLen
        when (DungeonState.floor) {
            0 -> { cornerX = 22; cornerZ = 22 }
            1 -> { cornerX = 22; cornerZ = 11 }
            2, 3 -> { cornerX = 11; cornerZ = 11 }
            else -> {
                cornerX = (foundStart and 127) % (mapRoomSize + 4)
                cornerZ = (foundStart shr 7) % (mapRoomSize + 4)
            }
        }
        coordMul = (mapRoomSize + 4.0) / ROOM
        calibrated = true
        return true
    }

    // ───────────────────────── Merge ─────────────────────────

    private fun rebuild() {
        val scan = Edition.fullMap
        val out = arrayOfNulls<Cell>(121)
        for (i in 0 until 121) {
            val s = scanned[i]
            val m = fromMap[i]
            if (m == null && (!scan || s == null)) continue
            val kind = s?.kind ?: m!!.kind
            val c = Cell(kind)
            c.onMap = m != null
            c.state = m?.state ?: RoomState.UNDISCOVERED
            when (kind) {
                Kind.DOOR -> {
                    c.doorType = when {
                        m?.doorType == DoorType.WITHER -> DoorType.WITHER
                        s?.doorType != null -> s.doorType
                        else -> m?.doorType ?: DoorType.NORMAL
                    }
                    c.doorOpen = m != null && m.doorType != DoorType.WITHER && c.doorType != DoorType.WITHER
                    if (s != null && (c.doorType == DoorType.WITHER || c.doorType == DoorType.BLOOD)) {
                        val level = Minecraft.getInstance().level
                        if (level != null && level.hasChunk(s.x shr 4, s.z shr 4)) {
                            pos.set(s.x, 69, s.z)
                            val st = level.getBlockState(pos)
                            c.doorOpen = st.isAir || st.`is`(Blocks.BARRIER)
                        }
                    }
                }
                else -> {
                    // Full map off: a room nobody opened yet shows only what Hypixel's map shows (grey, no name)
                    val hidden = !scan && m != null && m.state == RoomState.UNOPENED
                    c.data = if (hidden) null else s?.data
                    c.roomType = (if (hidden) null else s?.data?.type) ?: m?.roomType ?: RoomType.NORMAL
                }
            }
            out[i] = c
        }

        RoomParts.fill(out)

        // Group cells into rooms: by name when known, otherwise by touching cells
        val built = LinkedHashMap<String, Room>()
        var unnamed = 0
        for (i in 0 until 121) {
            val c = out[i] ?: continue
            if (c.kind == Kind.DOOR || c.key != null) continue
            val name = c.data?.name
            if (name != null) {
                c.key = name
            } else {
                val key = "?${unnamed++}"
                val queue = ArrayDeque<Int>()
                queue.add(i)
                c.key = key
                while (queue.isNotEmpty()) {
                    val j = queue.removeFirst()
                    val jx = j % 11
                    for (n in intArrayOf(j - 1, j + 1, j - 11, j + 11)) {
                        if (n !in 0 until 121) continue
                        if ((n == j - 1 && jx == 0) || (n == j + 1 && jx == 10)) continue
                        val nc = out[n] ?: continue
                        if (nc.kind == Kind.DOOR || nc.key != null || nc.data != null) continue
                        nc.key = key
                        queue.add(n)
                    }
                }
            }
        }
        for (i in 0 until 121) {
            val c = out[i] ?: continue
            val key = c.key ?: continue
            val r = built.getOrPut(key) { Room(key) }
            r.cells.add(i)
            if (c.data != null) r.data = c.data
            r.type = c.roomType ?: r.type
            if (c.onMap) {
                r.onMap = true
                if (c.state.ordinal < r.state.ordinal || r.state == RoomState.UNDISCOVERED) r.state = c.state
            }
        }
        for (r in built.values) {
            if (!r.onMap) r.state = RoomState.UNDISCOVERED
            r.totalSecrets = totalFromBar[r.key] ?: r.data?.secrets ?: 0
            r.foundSecrets = foundSecrets[r.key] ?: if (r.state == RoomState.GREEN) r.totalSecrets.takeIf { it > 0 } ?: -1 else -1
            r.mimic = r.key == mimicKey
            r.cells.sort()
        }
        cells = out
        rooms = built
    }

    /**
     * Columns and rows of rooms on this floor. Known from the floor, not from the rooms seen so far, so the map doesn't
     * shift while rooms are being discovered.
     */
    fun gridSize(): Pair<Int, Int> {
        var (cols, rows) = when (DungeonState.floor) {
            0 -> 4 to 4
            1 -> 4 to 5
            2, 3 -> 5 to 5
            4 -> 6 to 5
            else -> 6 to 6
        }
        cells.forEachIndexed { i, c ->
            if (c != null) {
                cols = maxOf(cols, (i % 11 + 1) / 2 + 1)
                rows = maxOf(rows, (i / 11 + 1) / 2 + 1)
            }
        }
        return cols.coerceAtMost(6) to rows.coerceAtMost(6)
    }

    // ───────────────────────── Position helpers ─────────────────────────

    /** Grid cell of a world position (rooms only). */
    fun cellAt(x: Double, z: Double): Int? {
        val cx = ((x - START) / ROOM).roundToInt()
        val cz = ((z - START) / ROOM).roundToInt()
        if (cx !in 0..5 || cz !in 0..5) return null
        return cz * 2 * 11 + cx * 2
    }

    /** Rooms of a type whose blocks were recognized, with their center in the world. */
    fun found(type: RoomType): List<Triple<RoomData, Int, Int>> =
        scanned.mapNotNull { s -> s?.data?.takeIf { s.kind == Kind.ROOM && it.type == type }?.let { Triple(it, s.x, s.z) } }

    fun roomKeyAt(x: Double, z: Double): String? = cellAt(x, z)?.let { cells[it]?.key }

    private fun trackCurrentRoom(mc: Minecraft, now: Long) {
        val p = mc.player ?: return
        val key = roomKeyAt(p.x, p.z)
        if (key != currentKey) {
            currentKey = key
            enteredRoomAt = now
        }
    }

    private val secretsRe = Regex("(\\d+)/(\\d+) Secrets")

    private fun onActionBar(text: String) {
        if (!active()) return
        val m = secretsRe.find(text) ?: return
        val key = currentKey ?: return
        if (System.currentTimeMillis() - enteredRoomAt < 1500) return
        val found = m.groupValues[1].toIntOrNull() ?: return
        val total = m.groupValues[2].toIntOrNull() ?: return
        if (total <= 0) return
        foundSecrets[key] = found
        totalFromBar[key] = total
    }

    fun debug(): List<String> = listOf(
        "players: ${mapMarkers.size} arrows (${mapMarkers.joinToString { it.name ?: "?" }}), alive in tab: ${DungeonRun.aliveTeammates().joinToString()}",
        "map: calibrated=$calibrated room=$mapRoomSize corner=$cornerX,$cornerZ, ${fromMap.count { it != null }} cells from the hotbar map",
        "scan: ${scanned.count { it != null }} cells, fully=$fullyScanned, ${rooms.size} rooms (${rooms.values.count { it.data != null }} named), secrets $scannedSecrets, crypts $scannedCrypts, mimic room ${mimicKey ?: "-"}",
    ) + unknownCores.map { (i, core) -> "not in the room list: ${scanned[i]?.data?.name ?: "?"}, cell ${i % 11 / 2},${i / 11 / 2}, core $core" }
}
