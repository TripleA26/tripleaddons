package dev.triplea.addons.feature.puzzle

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.map.DungeonMap
import dev.triplea.addons.dungeon.map.RoomType
import dev.triplea.addons.dungeon.puzzle.RoomFrame
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.feature.DungeonScore
import dev.triplea.addons.render.BossMarks
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.DungeonState
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.fabricmc.fabric.api.event.player.UseBlockCallback
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import java.util.Locale

/**
 * Solvers of the puzzle rooms. Each room gets its own as soon as its blocks load, and only the one you are in works and
 * draws. Nothing is sent to the server.
 */
object PuzzleSolvers {

    private val d get() = AddonsConfig.data

    private class Entry(val room: PuzzleRoom, var solver: PuzzleSolver) {
        var enteredAt = 0L
        var ticksIn = 0
        var begun = false
        var told = false
        var broken = false
        var state = ' '
    }

    private val entries = LinkedHashMap<String, Entry>()
    private var current: Entry? = null
    private var tick = 0

    fun init() {
        Events.on<WorldChangeEvent> { entries.clear(); current = null }
        Events.on<TickEvent> { onTick(it.mc) }
        Events.on<ChatEvent> { e -> entries.values.forEach { if (works(it)) guarded(it) { it.solver.chat(e.text) } } }
        UseBlockCallback.EVENT.register { _, level, hand, hit ->
            if (level.isClientSide && hand == InteractionHand.MAIN_HAND) active()?.let { guarded(it) { it.solver.clicked(hit.blockPos) } }
            InteractionResult.PASS
        }
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx ->
            active()?.let { guarded(it) { val draw = PuzzleDraw(ctx); it.solver.draw(draw); draw.submit() } }
        }
        BossMarks.labels {
            var out: List<BossMarks.Label> = emptyList()
            if (d.puzzleTextSize > 0) active()?.let { guarded(it) { out = it.solver.labels() } }
            out
        }
    }

    private fun active(): Entry? = current?.takeIf(::works)

    private fun works(e: Entry) = d.puzzles && !e.broken && !e.solver.done && e.state != DONE && e.state != FAILED && e.solver.enabled()

    private inline fun guarded(e: Entry, run: () -> Unit) {
        try {
            run()
        } catch (t: Throwable) {
            e.broken = true
            System.err.println("[TripleAddons] ${e.room.name} solver disabled in this room: $t")
            t.printStackTrace()
        }
    }

    private fun onTick(mc: Minecraft) {
        if (!d.puzzles || !DungeonState.inDungeon || DungeonState.inBoss) { current = null; return }
        val player = mc.player ?: return
        if (tick-- <= 0) {
            tick = 9
            findRooms(mc)
            readStates()
        }
        entries.values.forEach { if (works(it)) guarded(it) { it.solver.watch() } }
        current = entries.values.firstOrNull { it.room.has(player.x, player.z) }
        val e = active() ?: return
        if (e.enteredAt == 0L) e.enteredAt = System.currentTimeMillis()
        guarded(e) { e.solver.tick(mc) }
        // Not on the first tick: what is in the room can take a moment to appear
        if (++e.ticksIn == 20) guarded(e) { e.begun = e.solver.begun() }
        if (e.solver.done) solved(e)
    }

    private fun findRooms(mc: Minecraft) {
        val level = mc.level ?: return
        for ((data, x, z) in DungeonMap.found(RoomType.PUZZLE)) {
            if (data.name in entries) continue
            // One corner of the roof is blue
            val roof = DungeonMap.roofAt(level, x, z)
            val frame = RoomFrame.find(x, z) { a, b -> PuzzleRoom.blockName(level.getBlockState(BlockPos(a, roof, b))) == "blue_terracotta" } ?: continue
            val room = PuzzleRoom(data.name, x, z, frame)
            entries[data.name] = Entry(room, solverFor(room) ?: continue)
        }
    }

    private fun solverFor(room: PuzzleRoom): PuzzleSolver? = when (room.name) {
        "Lower Blaze", "Higher Blaze" -> BlazeSolver(room)
        "Creeper Beams" -> BeamsSolver(room)
        "Three Weirdos" -> WeirdosSolver(room)
        "Tic Tac Toe" -> TicTacToeSolver(room)
        "Ice Path" -> IcePathSolver(room)
        "Ice Fill" -> IceFillSolver(room)
        "Quiz" -> QuizSolver(room)
        "Water Board" -> WaterSolver(room)
        "Boulder" -> BoulderSolver(room)
        "Teleport Maze" -> MazeSolver(room)
        else -> null
    }

    /** What the tab list says about each puzzle. */
    private fun readStates() {
        for (e in entries.values) {
            val state = DungeonScore.puzzleStates[tabName(e.room.name).lowercase()] ?: continue
            if (state == e.state) continue
            val before = e.state
            e.state = state
            if (state == FAILED && before != ' ') offerDraft(e)
            // An Architect's First Draft puts the room back
            if (state != FAILED && before == FAILED) solverFor(e.room)?.let { e.solver = it; e.broken = false; e.enteredAt = 0L; e.ticksIn = 0; e.told = false }
        }
    }

    private fun tabName(room: String) = if (room.endsWith("Blaze")) "Higher Or Lower" else room

    private fun solved(e: Entry) {
        if (e.told) return
        e.told = true
        val ms = System.currentTimeMillis() - e.enteredAt
        // Less than two seconds inside: it was already done
        if (!d.puzzleTimes || ms < 2_000 || e.ticksIn < 20) return
        val best = d.puzzleBest[e.room.name]
        val time = "§f${format(ms)}"
        if (e.begun) return Chat.info("${e.room.name} solved in $time")
        if (best == null || ms < best) {
            d.puzzleBest[e.room.name] = ms
            AddonsConfig.save()
        }
        Chat.info("${e.room.name} solved in $time" + when {
            best == null -> ""
            ms < best -> " §a(new best, before ${format(best)})"
            else -> " §8(best ${format(best)})"
        })
    }

    private fun format(ms: Long) = String.format(Locale.ROOT, "%.2fs", ms / 1000.0)

    private fun offerDraft(e: Entry) {
        if (!d.puzzleDraft) return
        Chat.clickable("${e.room.name} failed.", Chat.Button("§e[Get a draft]", "/gfs architect's first draft 1", "Takes an Architect's First Draft from your sacks"))
    }

    /** Called from MixinClientPacketListener, before you are moved. */
    @JvmStatic
    fun onTeleport(packet: ClientboundPlayerPositionPacket) {
        val mc = Minecraft.getInstance()
        if (!mc.isSameThread) return
        val e = active() ?: return
        val from = mc.player?.position() ?: return
        val to = packet.change()
        guarded(e) {
            e.solver.teleported(from, to.position(), to.yRot())
            if (e.solver.done) solved(e)
        }
    }

    /** `/ta puzzles` */
    fun debug(): List<String> {
        if (entries.isEmpty()) return listOf("No puzzle rooms found yet. In dungeon=${DungeonState.inDungeon} on=${d.puzzles}")
        return entries.values.map { e ->
            "${if (e === current) "§f> " else ""}${e.room.name} (${e.room.frame.turn}) tab=\"${e.state}\" on=${e.solver.enabled()} done=${e.solver.done} broken=${e.broken}" +
                if (e === current) " ${e.solver.debug()}" else ""
        }
    }

    private const val DONE = '✔'
    private const val FAILED = '✖'
}
