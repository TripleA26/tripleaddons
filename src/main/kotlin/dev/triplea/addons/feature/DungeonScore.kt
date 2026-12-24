/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/handlers/ScoreTracker.kt
 *
 * Adapted from Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/utils/skyblock/dungeon/DungeonListener.kt
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/utils/skyblock/dungeon/DungeonUtils.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature

import com.google.gson.JsonParser
import com.mojang.blaze3d.vertex.PoseStack
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.render.AlwaysOnTop
import dev.triplea.addons.render.TracerRenderTypes
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.stripCodes
import net.fabricmc.fabric.api.client.rendering.v1.SubmitRenderPhases
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.feature.CustomFeatureRenderer
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.monster.zombie.Zombie
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.LevelChunk
import net.minecraft.world.level.chunk.status.ChunkStatus
import net.minecraft.world.phys.AABB
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Live dungeon score (300 = S+), the same maths Hypixel uses, read from the tab list:
 *
 *  - Skill   = 20 + rooms/total·80 − 10 per puzzle not done − deaths (first one −1 with a Spirit pet, then −2), 20..100
 *  - Explore = rooms/total·60 + secrets% / needed%·40 (needed% depends on the floor: F1 30% ... F7 and Master 100%)
 *  - Speed   = 100 until the floor's time limit, then the stepped penalty
 *  - Bonus   = crypts (max 5) + Mimic 2 (F6/F7/M6/M7) + Prince 1 + bat 1 + Paul's EZPZ 10
 *
 * Corrections:
 *  - total rooms from "Completed Rooms" and "Cleared: X%" (+0.4 rounding), 36 until known;
 *  - the blood room and the boss room count before they are done (Hypixel counts them at the end);
 *  - the blood room only counts as done after the Watcher, when "Cleared %" moves;
 *  - Mimic from the baby zombie death packet, Hypixel's "+2 Bonus Score" message and teammates' party messages
 *    (all the usual wordings); Prince and bat the same way;
 *  - Paul from the election API (mayor and minister perks), or forced in the menu.
 *
 * Also: secrets still needed for 300 if the rest of the run is cleared (not only the current score), and the
 * blood room portal to the boss changes colour at 300 so the team knows it can go.
 */
object DungeonScore {

    // ── Tab list / sidebar state ──
    private var secretsFound = 0
    private var secretPercent = 0.0
    private var crypts = 0
    private var completedRooms = 0
    private var clearedPercent = 0
    private var puzzleCount = 0
    private var puzzlesDone = 0
    private var puzzlesFailed = 0
    /** Puzzles of the tab list by their name in lower case: ✔ done, ✖ failed, ✦ not yet. */
    var puzzleStates: Map<String, Char> = emptyMap()
        private set
    private var tabDeaths = 0
    private var chatDeaths = 0
    private var expectingBlood = false
    private var bloodDone = false
    private var mimic = false
    private var prince = false
    private val bats = HashSet<String>()

    /** Current score, 0 outside a dungeon. */
    var score = 0
        private set
    private var skill = 0
    private var explore = 0
    private var speed = 0
    private var bonus = 0
    private var highest = 0
    private var reached300At = 0L
    private var reached270At = 0L

    private var tick = 0

    fun init() {
        Events.on<TickEvent> { onTick(it.mc) }
        Events.on<ChatEvent> { onChat(it.text) }
        Events.on<WorldChangeEvent> { reset() }
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx -> renderPortal(ctx) }
        HudManager.register(ScoreHud)
        HudManager.register(ScoreAlert)
    }

    private fun reset() {
        secretsFound = 0; secretPercent = 0.0; crypts = 0; completedRooms = 0; clearedPercent = 0
        puzzleCount = 0; puzzlesDone = 0; puzzlesFailed = 0; puzzleStates = emptyMap(); tabDeaths = 0; chatDeaths = 0
        expectingBlood = false; bloodDone = false; mimic = false; prince = false; bats.clear()
        score = 0; skill = 0; explore = 0; speed = 0; bonus = 0; highest = 0
        reached300At = 0L; reached270At = 0L
        portal = emptyList()
        portalScan = 0
    }

    // ── Reading ──

    private val secretsCountRe = Regex("^Secrets Found: (\\d+)$")
    private val secretsPctRe = Regex("^Secrets Found: ([\\d.]+)%$")
    private val cryptsRe = Regex("^Crypts: (\\d+)$")
    private val roomsRe = Regex("^Completed Rooms: (\\d+)$")
    private val puzzlesRe = Regex("^Puzzles: \\((\\d+)\\)$")
    private val deathsRe = Regex("^Team Deaths: (\\d+)$")
    private val puzzleRe = Regex("^(\\w+(?: \\w+)*|\\?\\?\\?): \\[([✖✔✦])]")
    private val clearedRe = Regex("^Cleared: (\\d+)% ?\\(\\d+\\)$")

    private fun onTick(mc: Minecraft) {
        if (!DungeonState.inDungeon) return
        if (tick-- > 0) { scanPortal(mc); return }
        tick = 5
        readTab(mc)
        readSidebar(mc)
        recalc()
        ElectionCheck.ensure()
        scanPortal(mc)
    }

    private fun readTab(mc: Minecraft) {
        val conn = mc.connection ?: return
        var done = 0
        var failed = 0
        var listed = 0
        val states = HashMap<String, Char>()
        try {
            for (info in conn.onlinePlayers) {
                val t = info.tabListDisplayName?.string?.stripCodes()?.trim() ?: continue
                if (t.isEmpty()) continue
                secretsPctRe.matchEntire(t)?.let { secretPercent = it.groupValues[1].toDoubleOrNull() ?: secretPercent; continue }
                secretsCountRe.matchEntire(t)?.let { secretsFound = it.groupValues[1].toIntOrNull() ?: secretsFound; continue }
                cryptsRe.matchEntire(t)?.let { crypts = it.groupValues[1].toIntOrNull() ?: crypts; continue }
                roomsRe.matchEntire(t)?.let { completedRooms = it.groupValues[1].toIntOrNull() ?: completedRooms; continue }
                puzzlesRe.matchEntire(t)?.let { puzzleCount = it.groupValues[1].toIntOrNull() ?: puzzleCount; continue }
                deathsRe.matchEntire(t)?.let { tabDeaths = it.groupValues[1].toIntOrNull() ?: tabDeaths; continue }
                puzzleRe.find(t)?.let {
                    listed++
                    states[it.groupValues[1].lowercase()] = it.groupValues[2][0]
                    when (it.groupValues[2]) {
                        "✔" -> done++
                        "✖" -> failed++
                    }
                }
            }
        } catch (_: Exception) {
            return // the tab list changed while reading, next time
        }
        if (listed > 0) {
            puzzlesDone = done
            puzzlesFailed = failed
            puzzleStates = states
        }
    }

    private fun readSidebar(mc: Minecraft) {
        for (line in DungeonState.scoreboardLines(mc)) {
            val m = clearedRe.matchEntire(line.trim()) ?: continue
            val pct = m.groupValues[1].toIntOrNull() ?: continue
            if (pct != clearedPercent && expectingBlood) bloodDone = true
            clearedPercent = pct
            break
        }
    }

    private val partyRe = Regex("^Party > (?:\\[[^]]+] )*(\\w{1,16}): (.+)$")
    private val deathRe = Regex("^☠ (\\w{1,16}) .* and became a ghost\\.$")
    private val mimicWords = setOf(
        "mimic dead", "mimic dead!", "mimic killed", "mimic killed!", "mimic slain", "\$skytils-dungeon-score-mimic\$",
        "child destroyed!", "mimic obliterated!", "mimic exorcised!", "mimic destroyed!", "mimic annhilated!",
        "breefing killed", "breefing dead",
    )
    private val princeWords = setOf("prince dead", "prince dead!", "prince killed", "prince killed!", "prince slain", "\$skytils-dungeon-score-prince\$")
    private val batWords = setOf("bat dead", "bat dead!", "bat killed", "bat killed!", "bat slain", "\$skytils-dungeon-score-bat\$")
    private const val MAX_BATS = 1

    private fun mimicFloor() = (DungeonState.floor ?: 0) >= 6

    private fun onChat(text: String) {
        if (!DungeonState.inDungeon) return
        val lower = text.lowercase()
        if (text.startsWith("[BOSS] The Watcher: You have proven yourself. You may pass")) expectingBlood = true
        if (deathRe.matches(text) && "reconnected" !in lower) chatDeaths++

        val party = partyRe.matchEntire(text)
        if (party != null) {
            val who = party.groupValues[1]
            val msg = party.groupValues[2].lowercase().trim()
            when {
                msg in mimicWords && mimicFloor() && !DungeonState.inBoss -> mimic = true
                msg in princeWords -> prince = true
                msg in batWords && bats.size < MAX_BATS -> bats.add(who.lowercase())
            }
            return
        }
        // Hypixel's own messages (only you see them)
        if ("bonus score" in lower) {
            when {
                "mimic" in lower && mimicFloor() -> mimicKilled()
                "prince" in lower -> prince = true
                "bat" in lower && bats.size < MAX_BATS -> bats.add(Minecraft.getInstance().user.name.lowercase())
            }
        }
        if (mimicFloor() && "mimic" in lower && lower.startsWith("charm ") && "charmed a mimic" in lower) mimicKilled()
    }

    /** Seen by us (not told by a teammate): count it and, if on, tell the party once with your own text. */
    private fun mimicKilled() {
        if (mimic) return
        mimic = true
        val d = AddonsConfig.data
        if (!d.mimicMessage) return
        val text = d.mimicMessageText.trim()
        if (text.isNotEmpty()) Chat.sendCommand("pc $text")
    }

    /** The Mimic is the only baby zombie in a dungeon: its death event (id 3) means it is dead. */
    @JvmStatic
    fun onEntityEvent(packet: ClientboundEntityEventPacket) {
        val mc = Minecraft.getInstance()
        if (!mc.isSameThread) return
        if (mimic || packet.eventId.toInt() != 3) return
        if (!DungeonState.inDungeon || DungeonState.inBoss || !mimicFloor()) return
        val level = mc.level ?: return
        val e = try { packet.getEntity(level) } catch (_: Exception) { null } ?: return
        if (e is Zombie && e.isBaby) mimicKilled()
    }

    // ── Maths ──

    /** Secrets % needed for full secret score, per floor (Hypixel wiki). */
    fun requiredSecretPct() = requiredSecrets()

    private fun requiredSecrets(): Double {
        val f = DungeonState.dungeonFloor ?: return 1.0
        if (f.master) return 1.0
        return when (f.number) {
            0, 1 -> 0.3
            2 -> 0.4
            3 -> 0.5
            4 -> 0.6
            5 -> 0.7
            6 -> 0.85
            else -> 1.0
        }
    }

    /** Time limit in seconds before the speed score drops. */
    private fun timeLimit(): Int {
        val f = DungeonState.dungeonFloor ?: return 600
        if (f.master) return when (f.number) { 6 -> 600; 7 -> 840; else -> 480 }
        return when (f.number) { 4, 6 -> 720; 7 -> 840; else -> 600 }
    }

    private fun speedScore(seconds: Int): Int {
        val limit = timeLimit()
        if (seconds <= limit) return 100
        var over = (seconds - limit) * 100f / limit
        var cut = 0f
        fun step(cap: Float, div: Float) {
            if (over <= 0) return
            cut += min(over, cap) / div
            over -= cap
        }
        step(20f, 2f); step(20f, 3.5f); step(10f, 4f); step(10f, 5f)
        if (over > 0) cut += over / 6f
        return (100 - cut).toInt().coerceAtLeast(0)
    }

    private fun deaths() = max(tabDeaths, chatDeaths)

    private fun deathPenalty(d: Int) =
        if (AddonsConfig.data.scoreSpiritFirstDeath) (d * 2 - 1).coerceAtLeast(0) else d * 2

    private fun totalRooms(): Double =
        if (clearedPercent > 0 && completedRooms > 0) floor(completedRooms / (clearedPercent / 100.0) + 0.4) else 36.0

    private fun paul() = AddonsConfig.data.scoreForcePaul || ElectionCheck.ezpz

    private fun bonusScore(): Int {
        var b = min(crypts, 5)
        if (mimic && mimicFloor()) b += 2
        if (prince) b += 1
        b += min(bats.size, MAX_BATS)
        if (paul()) b += 10
        return b
    }

    private fun secretScore() = floor(secretPercent / requiredSecrets() / 100.0 * 40.0).coerceIn(0.0, 40.0).toInt()

    private fun recalc() {
        val total = totalRooms()
        val rooms = completedRooms + (if (!bloodDone) 1 else 0) + (if (!DungeonState.inBoss) 1 else 0)
        val roomPart = (rooms / total).coerceIn(0.0, 1.0)
        val puzzlePenalty = (puzzleCount - puzzlesDone).coerceAtLeast(0) * 10
        skill = (20 + floor(roomPart * 80).toInt() - puzzlePenalty - deathPenalty(deaths())).coerceIn(20, 100)
        explore = floor(roomPart * 60).toInt().coerceIn(0, 60) + secretScore()
        speed = speedScore(DungeonState.sidebarElapsedSeconds ?: 0)
        bonus = bonusScore()
        score = skill + explore + speed + bonus

        if (score > highest) {
            val old = highest
            highest = score
            if (old in 1 until 270 && score >= 270) milestone(270)
            if (old in 1 until 300 && score >= 300) milestone(300)
        }
    }

    private fun milestone(at: Int) {
        val d = AddonsConfig.data
        val now = System.currentTimeMillis()
        if (at == 300) reached300At = now else reached270At = now
        val time = DungeonState.sidebarElapsedSeconds?.let { "%d:%02d".format(it / 60, it % 60) } ?: "?"
        if (at == 300) time300 = time else time270 = time
        if (if (at == 300) d.score300Chat else d.score270Chat) {
            Chat.line("${if (at == 300) "§a" else "§e"}§l$at §7score reached in §f$time")
        }
        if (if (at == 300) d.score300Party else d.score270Party) {
            val msg = (if (at == 300) d.score300Message else d.score270Message).replace("{time}", time).trim()
            if (msg.isNotEmpty()) Chat.sendCommand("pc ${Chat.PARTY_PREFIX} $msg")
        }
        if (at == 300 && !d.scoreAlert) return
        if (at == 270 && !d.score270Alert) return
        val sm = Minecraft.getInstance().soundManager
        sm.play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, if (at == 300) 1.2f else 0.9f, 0.7f))
    }

    /**
     * Secrets you still need for 300 if the rest is cleared: all rooms, every puzzle not failed done, the same
     * deaths, crypts, Mimic and time as now. -1 = 300 is not possible with secrets alone (more bonus needed).
     */
    fun secretsFor300(partialTotal: Boolean = false): Int {
        if (score >= 300) return 0
        val failedPenalty = puzzlesFailed * 10
        val skillMax = (100 - failedPenalty - deathPenalty(deaths())).coerceIn(20, 100)
        val other = skillMax + 60 + speed + bonus
        val wantSecretScore = 300 - other
        if (wantSecretScore > 40) return -1
        if (wantSecretScore <= 0) return 0
        val total = when {
            secretPercent > 0 && secretsFound > 0 -> floor(100.0 / secretPercent * secretsFound + 0.5)
            // Nothing found yet: the room list of the scan knows the total once the whole dungeon is loaded
            (partialTotal || dev.triplea.addons.dungeon.map.DungeonMap.totalsKnown) && dev.triplea.addons.dungeon.map.DungeonMap.scannedSecrets > 0 ->
                dev.triplea.addons.dungeon.map.DungeonMap.scannedSecrets.toDouble()
            else -> return -2
        }
        val needed = ceil(total * requiredSecrets())
        val found = ceil(wantSecretScore / 40.0 * needed).toInt()
        return (found - secretsFound).coerceAtLeast(0)
    }

    /** Missing points that only bonus can give (crypts, Mimic...), for the HUD. */
    fun bonusShort(): Int {
        val skillMax = (100 - puzzlesFailed * 10 - deathPenalty(deaths())).coerceIn(20, 100)
        return (300 - (skillMax + 100 + speed + bonus)).coerceAtLeast(0)
    }

    // For the map's info lines
    val found get() = secretsFound
    val totalSecrets: Int get() = if (secretPercent > 0 && secretsFound > 0) floor(100.0 / secretPercent * secretsFound + 0.5).toInt() else 0
    val cryptCount get() = crypts
    val mimicDead get() = mimic
    val mimicFloorNow get() = mimicFloor()
    val deathLoss get() = deathPenalty(deaths())
    val isPaul get() = paul()

    fun active() = DungeonState.inDungeon && (DungeonState.sidebarElapsedSeconds != null || score > 0)

    fun color(s: Int) = when {
        s >= 300 -> "§a"
        s >= 270 -> "§e"
        s >= 230 -> "§6"
        else -> "§c"
    }

    fun rank(s: Int) = when {
        s >= 300 -> "S+"
        s >= 270 -> "S"
        s >= 230 -> "A"
        s >= 160 -> "B"
        s >= 100 -> "C"
        else -> "D"
    }

    fun hudLines(example: Boolean): List<String> {
        if (example) return buildList {
            add("§7Score §a§l300 §8S+")
            if (AddonsConfig.data.scoreHudDetail) {
                add("§8Skill §f100 §8Explore §f100")
                add("§8Speed §f100 §8Bonus §f8")
                add("§8Crypts §f5§8/5  Mimic §a✔ §8Prince §a✔")
            }
        }
        val out = ArrayList<String>()
        out.add("§7Score ${color(score)}§l$score §8${rank(score)}")
        if (score < 300 && !DungeonState.inBoss) {
            val need = secretsFor300()
            when {
                need > 0 -> out.add("§7Secrets for 300 §f$need")
                need == -1 -> out.add("§7Need §f${bonusShort()} §7more bonus")
            }
        }
        if (AddonsConfig.data.scoreHudDetail) {
            out.add("§8Skill §f$skill §8Explore §f$explore")
            out.add("§8Speed §f$speed §8Bonus §f$bonus")
            val m = if (!mimicFloor()) "" else "  Mimic ${if (mimic) "§a✔" else "§c✖"}§8"
            out.add("§8Crypts §f${min(crypts, 5)}§8/5$m Prince ${if (prince) "§a✔" else "§c✖"}")
        }
        return out
    }

    fun debug(): List<String> = listOf(
        "score=$score (skill $skill, explore $explore, speed $speed, bonus $bonus) highest=$highest",
        "secrets $secretsFound / ${"%.1f".format(secretPercent)}% (need ${(requiredSecrets() * 100).toInt()}%), crypts $crypts",
        "rooms $completedRooms, cleared $clearedPercent% -> total ${totalRooms().toInt()}, bloodDone=$bloodDone inBoss=${DungeonState.inBoss}",
        "puzzles $puzzleCount (done $puzzlesDone, failed $puzzlesFailed), deaths tab $tabDeaths chat $chatDeaths",
        "mimic=$mimic prince=$prince bats=${bats.size} paul=${paul()} (api ${ElectionCheck.state})",
        "time ${DungeonState.sidebarElapsedSeconds}s / limit ${timeLimit()}s, portal blocks ${portal.size}",
    )

    // ── Blood room portal ──

    private var portal: List<Pair<BlockPos, AABB>> = emptyList()
    private var portalScan = 0
    private const val SCAN_CHUNKS = 4

    private fun isPortal(s: BlockState) = s.`is`(Blocks.END_PORTAL) || s.`is`(Blocks.NETHER_PORTAL)

    private fun scanPortal(mc: Minecraft) {
        if (!AddonsConfig.data.scorePortal) { portal = emptyList(); return }
        if (DungeonState.inBoss) { portal = emptyList(); return }
        if (portalScan-- > 0) return
        portalScan = 20
        val level = mc.level ?: return
        val player = mc.player ?: return
        val pcx = player.blockX shr 4
        val pcz = player.blockZ shr 4
        val found = ArrayList<Pair<BlockPos, AABB>>()
        val minSection = level.minSectionY
        for (cx in pcx - SCAN_CHUNKS..pcx + SCAN_CHUNKS) for (cz in pcz - SCAN_CHUNKS..pcz + SCAN_CHUNKS) {
            val chunk = level.chunkSource.getChunk(cx, cz, ChunkStatus.FULL, false) as? LevelChunk ?: continue
            val sections = chunk.sections
            for (i in sections.indices) {
                val sec = sections[i]
                if (sec.hasOnlyAir() || !sec.maybeHas { isPortal(it) }) continue
                val baseY = (minSection + i) shl 4
                for (y in 0..15) for (z in 0..15) for (x in 0..15) {
                    val st = sec.getBlockState(x, y, z)
                    if (!isPortal(st)) continue
                    val pos = BlockPos((cx shl 4) + x, baseY + y, (cz shl 4) + z)
                    val shape = st.getShape(level, pos)
                    val box = if (shape.isEmpty) AABB(pos) else shape.bounds().move(pos)
                    found.add(pos to box)
                    if (found.size > 400) break
                }
            }
        }
        portal = found
    }

    private fun renderPortal(ctx: LevelRenderContext) {
        val d = AddonsConfig.data
        if (!d.scorePortal || portal.isEmpty() || !DungeonState.inDungeon) return
        val ready = score >= 300
        if (!ready && !d.scorePortalBefore) return
        try {
            drawPortal(ctx, ready)
        } catch (t: Throwable) {
            System.err.println("[TripleAddons] Could not draw the blood portal: $t")
            portal = emptyList()
        }
    }

    private fun drawPortal(ctx: LevelRenderContext, ready: Boolean) {
        val mc = Minecraft.getInstance()
        val cam = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.pos
        val pose = ctx.poseStack().last().pose()
        val rgb = if (ready) AddonsConfig.data.scorePortalColor else 0xE04848
        val r = ((rgb shr 16) and 0xFF) / 255f
        val g = ((rgb shr 8) and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f
        val pulse = if (ready) 0.55f + 0.25f * sin(System.currentTimeMillis() / 220.0).toFloat() else 0.45f

        val quads = ArrayList<FloatArray>(portal.size * 6)
        fun p(x: Double, y: Double, z: Double): org.joml.Vector3f =
            pose.transformPosition((x - cam.x).toFloat(), (y - cam.y).toFloat(), (z - cam.z).toFloat(), org.joml.Vector3f())
        var minX = Double.MAX_VALUE; var minY = Double.MAX_VALUE; var minZ = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE; var maxY = -Double.MAX_VALUE; var maxZ = -Double.MAX_VALUE
        for ((_, raw) in portal) {
            val box = raw.inflate(0.003)
            minX = min(minX, box.minX); minY = min(minY, box.minY); minZ = min(minZ, box.minZ)
            maxX = max(maxX, box.maxX); maxY = max(maxY, box.maxY); maxZ = max(maxZ, box.maxZ)
            val x0 = box.minX; val y0 = box.minY; val z0 = box.minZ
            val x1 = box.maxX; val y1 = box.maxY; val z1 = box.maxZ
            fun face(a: org.joml.Vector3f, b2: org.joml.Vector3f, c: org.joml.Vector3f, d2: org.joml.Vector3f) {
                quads.add(floatArrayOf(a.x, a.y, a.z, b2.x, b2.y, b2.z, c.x, c.y, c.z, d2.x, d2.y, d2.z))
            }
            face(p(x0, y1, z0), p(x0, y1, z1), p(x1, y1, z1), p(x1, y1, z0)) // top
            face(p(x0, y0, z0), p(x1, y0, z0), p(x1, y0, z1), p(x0, y0, z1)) // bottom
            face(p(x0, y0, z0), p(x0, y1, z0), p(x1, y1, z0), p(x1, y0, z0))
            face(p(x0, y0, z1), p(x1, y0, z1), p(x1, y1, z1), p(x0, y1, z1))
            face(p(x0, y0, z0), p(x0, y0, z1), p(x0, y1, z1), p(x0, y1, z0))
            face(p(x1, y0, z0), p(x1, y1, z0), p(x1, y1, z1), p(x1, y0, z1))
        }

        val identity = PoseStack().last().copy()
        ctx.submitNodeCollector().submitCustom(
            SubmitRenderPhases.AFTER_TERRAIN,
            CustomFeatureRenderer.Submit(
                identity,
                RenderTypes.debugQuads(),
                SubmitNodeCollector.CustomGeometryRenderer { _, c ->
                    for (q in quads) {
                        var i = 0
                        while (i < 12) {
                            c.addVertex(q[i], q[i + 1], q[i + 2]); c.setColor(r, g, b, pulse)
                            i += 3
                        }
                    }
                },
            ),
        )

        // At 300: frame around the whole portal, seen through walls, so you can find it from anywhere nearby
        if (!ready) return
        val lineType = TracerRenderTypes.LINES ?: return
        val segs = ArrayList<FloatArray>()
        fun seg(ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double) {
            val a = p(ax, ay, az); val bb = p(bx, by, bz)
            segs.add(floatArrayOf(a.x, a.y, a.z, bb.x, bb.y, bb.z))
        }
        val x0 = minX; val y0 = minY; val z0 = minZ; val x1 = maxX; val y1 = maxY; val z1 = maxZ
        seg(x0, y0, z0, x1, y0, z0); seg(x0, y0, z1, x1, y0, z1); seg(x0, y1, z0, x1, y1, z0); seg(x0, y1, z1, x1, y1, z1)
        seg(x0, y0, z0, x0, y0, z1); seg(x1, y0, z0, x1, y0, z1); seg(x0, y1, z0, x0, y1, z1); seg(x1, y1, z0, x1, y1, z1)
        seg(x0, y0, z0, x0, y1, z0); seg(x1, y0, z0, x1, y1, z0); seg(x0, y0, z1, x0, y1, z1); seg(x1, y0, z1, x1, y1, z1)
        AlwaysOnTop.requested = true
        ctx.submitNodeCollector().submitCustom(
            SubmitRenderPhases.ALWAYS_ON_TOP,
            CustomFeatureRenderer.Submit(
                identity,
                lineType,
                SubmitNodeCollector.CustomGeometryRenderer { _, c ->
                    for (s in segs) {
                        var nx = s[3] - s[0]; var ny = s[4] - s[1]; var nz = s[5] - s[2]
                        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
                        nx /= len; ny /= len; nz /= len
                        c.addVertex(s[0], s[1], s[2]); c.setColor(r, g, b, 1f); c.setNormal(nx, ny, nz); c.setLineWidth(2.5f)
                        c.addVertex(s[3], s[4], s[5]); c.setColor(r, g, b, 1f); c.setNormal(nx, ny, nz); c.setLineWidth(2.5f)
                    }
                },
            ),
        )
    }

    private fun popupMs() = AddonsConfig.data.scorePopupSeconds.coerceIn(1, 10) * 1000L
    fun recentlyReached300() = reached300At != 0L && System.currentTimeMillis() - reached300At < popupMs()
    fun recentlyReached270() = reached270At != 0L && System.currentTimeMillis() - reached270At < popupMs()

    /** Run time when each milestone was reached, for the popup. */
    var time300 = ""
        private set
    var time270 = ""
        private set

    /** Paul's EZPZ perk (+10 score), from Hypixel's public election endpoint (no key), checked at most every 30 min. */
    object ElectionCheck {
        @Volatile var ezpz = false
            private set
        @Volatile var state = "not checked"
            private set
        @Volatile private var lastCheck = 0L
        @Volatile private var running = false
        private val client by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build() }

        fun ensure() {
            val now = System.currentTimeMillis()
            if (running || now - lastCheck < 30 * 60_000L) return
            running = true
            lastCheck = now
            Thread({
                try {
                    val req = HttpRequest.newBuilder(URI.create("https://api.hypixel.net/v2/resources/skyblock/election"))
                        .timeout(Duration.ofSeconds(15)).header("User-Agent", "TripleAddons").GET().build()
                    val body = client.send(req, HttpResponse.BodyHandlers.ofString()).body()
                    val mayor = JsonParser.parseString(body).asJsonObject.getAsJsonObject("mayor")
                    val perks = ArrayList<String>()
                    mayor?.getAsJsonArray("perks")?.forEach { p -> p.asJsonObject.get("name")?.asString?.let(perks::add) }
                    mayor?.getAsJsonObject("minister")?.getAsJsonObject("perk")?.get("name")?.asString?.let(perks::add)
                    ezpz = perks.any { it.equals("EZPZ", true) }
                    state = if (ezpz) "EZPZ active" else "no EZPZ (${mayor?.get("name")?.asString ?: "?"})"
                } catch (t: Throwable) {
                    state = "error: ${t.javaClass.simpleName}"
                    lastCheck = System.currentTimeMillis() - 25 * 60_000L // try again in 5 min
                } finally {
                    running = false
                }
            }, "TripleAddons-Election").apply { isDaemon = true }.start()
        }
    }
}

/** Score HUD: live score, rank and what is missing for 300. Movable in /ta hud. */
object ScoreHud : HudElement("dungeon_score", "Dungeon score", 0.01f, 0.40f) {
    override fun isEnabled() = AddonsConfig.data.scoreHud
    override fun shouldShow() = AddonsConfig.data.scoreHud && DungeonScore.active()
    override fun lines(example: Boolean) = DungeonScore.hudLines(example)
}

/** Popup in the middle of the screen when the score reaches 300 (or 270): your text and colour, movable in /ta hud. */
object ScoreAlert : HudElement("score_popup", "Score popup", 0.5f, 0.22f) {
    override fun isEnabled() = AddonsConfig.data.scoreAlert || AddonsConfig.data.score270Alert
    override val background: Boolean get() = false
    override val defaultScale: Float get() = 3f
    override val centerAnchored: Boolean get() = true

    override fun shouldShow() =
        (AddonsConfig.data.scoreAlert && DungeonScore.recentlyReached300()) ||
            (AddonsConfig.data.score270Alert && DungeonScore.recentlyReached270() && !DungeonScore.recentlyReached300())

    override fun lines(example: Boolean): List<String> {
        val d = AddonsConfig.data
        // Editor: the popup you have on (300 first), with your own text
        val is300 = if (example) d.scoreAlert else DungeonScore.recentlyReached300()
        val title = (if (is300) d.score300Popup else d.score270Popup).replace('&', '§').ifBlank { if (is300) "§a§l300" else "§e§l270" }
        if (!d.scorePopupTime) return listOf(title)
        val time = if (example) "5:12" else if (is300) DungeonScore.time300 else DungeonScore.time270
        // The time goes in a second, smaller-looking line (gray, no bold)
        return listOf(title, "§7$time")
    }
}
