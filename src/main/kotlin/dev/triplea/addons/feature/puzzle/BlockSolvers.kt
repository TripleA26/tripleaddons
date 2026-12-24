/*
 * Adapted from Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/dungeon/puzzlesolvers/WaterSolver.kt
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/dungeon/puzzlesolvers/BoulderSolver.kt
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/dungeon/puzzlesolvers/BeamsSolver.kt
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/dungeon/puzzlesolvers/TPMazeSolver.kt
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/dungeon/puzzlesolvers/QuizSolver.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature.puzzle

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.puzzle.Boulder
import dev.triplea.addons.dungeon.puzzle.IceFill
import dev.triplea.addons.dungeon.puzzle.Quiz
import dev.triplea.addons.dungeon.puzzle.TeleportMaze
import dev.triplea.addons.dungeon.puzzle.WaterBoard
import dev.triplea.addons.dungeon.puzzle.WaterBoard.Lever
import dev.triplea.addons.feature.DungeonQol
import dev.triplea.addons.render.BossMarks
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.PingProbe
import dev.triplea.addons.util.Popup
import dev.triplea.addons.util.ServerClock
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.LeverBlock
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.floor

/** Pairs of lanterns whose beam goes through the creeper. */
class BeamsSolver(room: PuzzleRoom) : PuzzleSolver(room) {

    private class Pair(val a: BlockPos, val b: BlockPos, val rgb: Int)

    private var pairs = emptyList<Pair>()
    private var active: Pair? = null
    private var seen = false
    private var lit = false

    override fun enabled() = d.puzzleBeams
    override fun begun() = lit

    override fun tick(mc: Minecraft) {
        val left = PuzzleData.beams.mapIndexedNotNull { i, b ->
            val one = room.name(b[0], b[1], b[2])
            val two = room.name(b[3], b[4], b[5])
            if (one == LIT && two == LIT) lit = true
            if (one !in LIGHTS || two !in LIGHTS || one != LANTERN && two != LANTERN) return@mapIndexedNotNull null
            Pair(room.pos(b[0], b[1], b[2]), room.pos(b[3], b[4], b[5]), COLORS[i % COLORS.size])
        }
        pairs = left
        if (left.isNotEmpty()) seen = true
        // The one you aim at stays chosen until you aim at another or it is done, so you can turn to its partner
        val aimed = aimedAt(mc, left.flatMap { p -> listOf(p to p.a, p to p.b) }) { AABB(it.second).inflate(0.3) }?.first
        active = aimed ?: left.firstOrNull { it.a == active?.a }
        if (seen && room.name(15, 69, 15) == "chest") done = true
    }

    override fun draw(draw: PuzzleDraw) {
        val on = active
        for (p in pairs) {
            val chosen = p === on
            val solid = if (chosen) 1.8 else if (on == null) 1.0 else 0.4
            draw.block(p.a, p.rgb, solid)
            draw.block(p.b, p.rgb, solid)
            if (chosen || on == null) draw.line(p.a.center, p.b.center, p.rgb)
        }
        // From the lantern in your crosshair to the one that goes with it
        val eye = Minecraft.getInstance().player ?: return
        fun close(p: BlockPos) = eye.lookAngle.dot(p.center.subtract(eye.eyePosition).normalize())
        if (on != null) draw.tracer((if (close(on.a) > close(on.b)) on.b else on.a).center, on.rgb)
    }

    override fun debug() = "pairs=${pairs.size} chosen=${active?.a?.toShortString()}"

    private companion object {
        const val LANTERN = "sea_lantern"
        const val LIT = "prismarine"
        val LIGHTS = setOf(LANTERN, LIT)
        val COLORS = intArrayOf(0xFF5555, 0x55FF55, 0x5599FF, 0xFFDD33, 0xFF66DD, 0x44E5E5, 0xFF9933, 0xFFFFFF, 0xA070FF, 0xB6F26A, 0xC98A5B)
    }
}

/** The right answer and the time until the next question. */
class QuizSolver(room: PuzzleRoom) : PuzzleSolver(room) {

    private val quiz = Quiz(PuzzleData.quiz, AddonsConfig.data.quizLearned) { Quiz.yearAt(System.currentTimeMillis()) }
    private var readyAt = 0.0
    private var warned = false

    override fun enabled() = d.puzzleQuiz

    override fun chat(text: String) {
        val question = quiz.question
        val started = quiz.chat(text, Minecraft.getInstance().user.name) { answer ->
            AddonsConfig.save()
            Chat.info("Saved for the next time: §f$question §a$answer")
        }
        if (started) readyAt = ServerClock.time() + if (quiz.stage == 1) FIRST_TICKS else NEXT_TICKS
        if (!quiz.unsure) warned = false else if (!warned) {
            warned = true
            Popup.show("§c§lUnknown question", "§7Choose it yourself", 4_000)
            DungeonQol.playSound(1, 100)
            Chat.info("The quiz has a question that isn't in the list: §f${quiz.question ?: "?"} §7${quiz.options.joinToString(", ")}")
        }
        if (quiz.finished) done = true
    }

    override fun clicked(pos: BlockPos) {
        SPOTS.forEachIndexed { i, (x, z) -> if (room.pos(x, 70, z).distManhattan(pos) <= 1) quiz.click(i) }
    }

    private fun spot(i: Int) = room.pos(SPOTS[i].first, 70, SPOTS[i].second)

    override fun draw(draw: PuzzleDraw) {
        val i = quiz.answer ?: return
        val rgb = if (wait() > 0) next else now
        draw.block(spot(i), rgb, 1.6)
        draw.tracer(spot(i).center, rgb)
    }

    private fun wait() = readyAt - ServerClock.time()

    override fun labels(): List<BossMarks.Label> {
        if (quiz.stage == 0) return emptyList()
        val wait = wait()
        val time = if (wait > 0) seconds(wait) else ""
        val i = quiz.answer
        if (i != null) return listOf(label(spot(i).center.add(0.0, 1.4, 0.0), "${quiz.options[i]} $time".trim(), if (wait > 0) next else now))
        val text = if (quiz.unsure) "Unknown question" else time
        return if (text.isEmpty()) emptyList() else listOf(label(spot(1).center.add(0.0, 1.4, 0.0), text, if (quiz.unsure) wrong else next))
    }

    override fun debug() = "stage=${quiz.stage} question=\"${quiz.question}\" options=${quiz.options.joinToString()} answer=${quiz.answer} list=${PuzzleData.quiz.size} saved=${d.quizLearned.size}"

    private companion object {
        const val FIRST_TICKS = 220
        const val NEXT_TICKS = 100
        val SPOTS = listOf(20 to 6, 15 to 9, 10 to 6)
    }
}

internal fun seconds(ticks: Double): String = String.format(Locale.ROOT, "%.1f", ticks / 20)

/** Which lever to pull and when. */
class WaterSolver(room: PuzzleRoom) : PuzzleSolver(room) {

    private var board: WaterBoard? = null
    private var chosen = ""
    /** How each lever was when the room loaded, and how it is. */
    private val first = HashMap<Lever, Boolean>()
    private val powered = HashMap<Lever, Boolean>()
    /** Your clicks that the server hasn't answered yet. */
    private val waiting = HashMap<Lever, Double>()
    private var closed = ""
    private var pingTicks = 0.0
    private var asked = false
    private var sounded: Any? = null

    override fun enabled() = d.puzzleWater
    override fun begun() = board?.startedAt != null || moved().isNotEmpty()

    /** A teammate can turn the water on while you are in another room. */
    override fun watch() = readLevers()

    private fun lever(l: Lever) = room.pos(l.x, l.y, l.z)

    private fun moved(): Set<Lever> =
        Lever.entries.filter { it != Lever.WATER && (powered[it] != first[it]) != (it in waiting) }.toSet()

    private fun readLevers() {
        for (l in Lever.entries) {
            val state = room.state(l.x, l.y, l.z)
            if (!state.hasProperty(LeverBlock.POWERED)) continue
            val on = state.getValue(LeverBlock.POWERED)
            first.putIfAbsent(l, on)
            val before = powered.put(l, on) ?: continue
            if (before != on) changed(l)
        }
    }

    private fun changed(l: Lever) {
        if (waiting.remove(l) != null) return // yours, already counted
        val b = board ?: return
        if (l == Lever.WATER) {
            // By a teammate: it happened before you saw it, and your clicks take a while to arrive too
            if (b.startedAt == null) b.start(ServerClock.time() - pingTicks, moved()) else b.stop()
        } else b.pulled(l, ServerClock.time())
    }

    override fun clicked(pos: BlockPos) {
        val l = Lever.entries.firstOrNull { lever(it) == pos } ?: return
        val b = board ?: return
        if (l in waiting) return
        if (l == Lever.WATER) {
            if (b.startedAt == null) b.start(ServerClock.time(), moved()) else b.stop()
        } else b.pulled(l, ServerClock.time())
        waiting[l] = ServerClock.time()
    }

    override fun tick(mc: Minecraft) {
        if (!asked) { asked = true; PingProbe.measure { pingTicks = (it ?: 0) / 50.0 } }
        // The server never moved it: that click didn't count
        val time = ServerClock.time()
        waiting.entries.filter { time - it.value > LOST_TICKS }.forEach { (l, _) ->
            waiting.remove(l)
            if (l == Lever.WATER) board?.stop() else board?.missed(l)
        }
        val shut = DOORS.indices.filter { !room.air(15, 56, DOORS[it]) }.joinToString("")
        if (board?.startedAt != null) {
            closed = shut
            if (shut.isEmpty()) done = true
        } else if (Lever.WATER !in waiting) plan(shut)
        sound()
    }

    private fun plan(shut: String) {
        closed = shut
        val top = HashSet<String>()
        for (x in 14..16) for (y in 77..78) for (z in 26..27) top.add(room.name(x, y, z))
        val which = WaterBoard.variant(top)
        val key = "$which/$shut/${d.puzzleWaterFast}"
        if (key == chosen) return
        chosen = key
        board = PuzzleData.water[which]?.get(shut)?.let { WaterBoard(WaterBoard.order(it, d.puzzleWaterFast)) }
    }

    private fun wait(s: WaterBoard.Step): Double = s.at - (ServerClock.time() - (board?.startedAt ?: return s.at.toDouble()))

    private fun sound() {
        val b = board ?: return
        if (b.startedAt == null || !d.puzzleWaterSound) { sounded = null; return }
        val s = b.left(moved()).firstOrNull() ?: return
        val key = "${s.lever}${s.at}"
        if (wait(s) > 0 || sounded == key) return
        sounded = key
        DungeonQol.playSound(1, 60)
    }

    override fun draw(draw: PuzzleDraw) {
        val b = board ?: return
        val left = b.left(moved())
        left.distinctBy { it.lever }.take(3).forEachIndexed { i, s ->
            draw.block(lever(s.lever), if (i == 0) ready(s) else next, if (i == 0) 1.6 else 0.6)
        }
        val one = left.firstOrNull() ?: return
        draw.tracer(lever(one.lever).center, ready(one), d.puzzleWaterLine)
        left.getOrNull(1)?.takeIf { it.lever != one.lever }?.let { draw.line(lever(one.lever).center, lever(it.lever).center, next) }
    }

    private fun ready(s: WaterBoard.Step) = if (s.at == 0 || wait(s) <= 0) now else next

    override fun labels(): List<BossMarks.Label> {
        val b = board ?: return emptyList()
        val left = b.left(moved())
        val running = b.startedAt != null
        val row = HashMap<Lever, Int>()
        return left.mapIndexed { i, s ->
            val n = row.merge(s.lever, 1, Int::plus)!! - 1
            val due = if (running) wait(s) <= 0 else s.at == 0
            val text = when {
                s.undo -> "Put back"
                !running && s.lever == Lever.WATER && i > 0 -> "Last"
                due -> "Pull"
                else -> seconds(if (running) wait(s) else s.at.toDouble())
            }
            val rgb = if (due && (i == 0 || running || s.lever != Lever.WATER)) now else if (i <= 1) next else rest
            label(lever(s.lever).center.add(0.0, 0.7 + n * 0.55, 0.0), text, rgb, if (i == 0) 0.8 else 0.65)
        }
    }

    override fun debug() = "plan=$chosen closed=$closed running=${board?.startedAt != null} ends=${board?.length} moved=${moved()} ping=${"%.1f".format(pingTicks)} ticks left=${board?.left(moved())?.joinToString { "${it.lever}@${it.at}" }}"

    private companion object {
        /** Purple, orange, blue, green and red doors. */
        val DOORS = intArrayOf(19, 18, 17, 16, 15)
        const val LOST_TICKS = 25
    }
}

/** The boulders to push. After a wrong push it looks for another way from where you are. */
class BoulderSolver(room: PuzzleRoom) : PuzzleSolver(room) {

    private class Step(val push: Boulder.Push, val button: BlockPos)

    private var steps = emptyList<Step>()
    private var grid = ""
    private var steady = 0
    private var solved = false
    private var last: Boulder.Push? = null
    private var pushed = false

    override fun enabled() = d.puzzleBoulder
    override fun begun() = grid !in PuzzleData.boulder || pushed

    private fun read(): String = buildString {
        for (r in 0 until Boulder.ROWS) for (c in 0 until Boulder.COLS) append(if (room.air(24 - 3 * c, 66, 24 - 3 * r)) '0' else '1')
    }

    override fun tick(mc: Minecraft) {
        val p = mc.player ?: return
        val (x, y, z) = room.local(p.blockPosition())
        if (solved && z >= 26 && y in 64..68) { done = true; return }
        val seen = read()
        if (seen == grid) { steady++; if (steady == 5 && !solved) plan(x, z) ; return }
        if (grid.isNotEmpty()) {
            pushed = true
            steps.firstOrNull()?.let { s ->
                // The boulder of this step left its place: on to the next one
                val spot = Boulder.at(s.push.col, s.push.row)
                if (grid[spot] == '1' && seen[spot] == '0') { steps = steps.drop(1); last = s.push }
            }
            // Something else moved: this was another push
            if (grid.indices.any { grid[it] != seen[it] && !ahead(it) }) solved = false
        }
        grid = seen
        steady = 0
    }

    /** Where the last boulder was, or where it goes. */
    private fun ahead(spot: Int): Boolean {
        val p = last ?: return false
        val dc = spot % Boulder.COLS - p.col
        val dr = spot / Boulder.COLS - p.row
        return if (p.dc != 0) dr == 0 && dc * p.dc >= 0 else dc == 0 && dr * p.dr >= 0
    }

    private fun plan(x: Int, z: Int) {
        solved = true
        last = null
        val known = PuzzleData.boulder[grid]
        val row = if (z < 8) Boulder.ROWS else ((25 - z) / 3).coerceIn(0, Boulder.ROWS - 1)
        val col = ((25 - x) / 3).coerceIn(0, Boulder.COLS - 1)
        val seen = Boulder.solve(grid, col, row, ::hasButton)
        println("[TripleAddons] boulder: $grid known=${known?.map { "${it.push}${if (hasButton(it.push)) "" else " hidden"}" }} shortest with the buttons I see=$seen buttons=${buttons()}")
        if (known != null && (seen == null || seen.size >= known.size || !d.puzzleBoulderFast)) {
            steps = known.map { Step(it.push, room.pos(it.buttonX, 65, it.buttonZ)) }
            return
        }
        // Without another way, the rest of the old one is still the best there is
        val way = seen ?: Boulder.solve(grid, col, row) ?: return
        steps = way.map { Step(it, room.pos(buttonX(it), 65, buttonZ(it))) }
    }

    private fun isButton(at: BlockPos) = Minecraft.getInstance().level?.let { PuzzleRoom.blockName(it.getBlockState(at)).endsWith("_button") } == true

    private fun hasButton(p: Boulder.Push) = isButton(room.pos(buttonX(p), 65, buttonZ(p)))

    /** Every button there is, for the log. */
    private fun buttons() = (3..27).flatMap { x -> (6..27).filter { z -> isButton(room.pos(x, 65, z)) }.map { z -> "$x,$z" } }

    /** On the side of the boulder you push from. */
    private fun buttonX(p: Boulder.Push) = 24 - 3 * p.col + 2 * p.dc
    private fun buttonZ(p: Boulder.Push) = 24 - 3 * p.row + 2 * p.dr

    override fun draw(draw: PuzzleDraw) {
        val shown = if (d.puzzleBoulderNext) steps.take(1) else steps
        shown.forEachIndexed { i, s ->
            val rgb = when (i) { 0 -> now; 1 -> next; else -> rest }
            draw.block(s.button, rgb, if (i == 0) 2.0 else 0.8)
        }
        steps.firstOrNull()?.let { draw.tracer(it.button.center, now) }
    }

    override fun labels(): List<BossMarks.Label> {
        val shown = if (d.puzzleBoulderNext) steps.take(1) else steps
        return shown.mapIndexed { i, s -> label(s.button.center.add(0.0, 0.5, 0.0), "${i + 1}" + if (isButton(s.button)) "" else " Hidden", when (i) { 0 -> now; 1 -> next; else -> rest }, 0.7) }
    }

    override fun debug() = "grid=$grid known=${grid in PuzzleData.boulder} steps=${steps.joinToString { it.push.toString() }} buttons=${buttons()}"
}

/** One line over each ice floor. If you leave it, there is a new one from where you are. */
class IceFillSolver(room: PuzzleRoom) : PuzzleSolver(room) {

    private inner class Floor(val ox: Int, val y: Int, val oz: Int, val n: Int) {
        val start = (n - 1) * n + n / 2
        val end = n / 2
        val stepped = IntArray(n * n) { NEVER }
        var ice = 0L
        var packed = 0L
        var way: List<Int>? = null
        var stuck = false
        var asking = false
        private var askedFor = ""

        fun cell(x: Int, z: Int): Int? = if (ox - x in 0 until n && oz - z in 0 until n) ox - x + (oz - z) * n else null
        fun point(c: Int): Vec3 = room.middle(ox - c % n, y + 0.06, oz - c / n)

        fun read() {
            var nowIce = 0L
            var nowPacked = 0L
            for (c in 0 until n * n) {
                val x = ox - c % n
                val z = oz - c / n
                if (!room.air(x, y, z)) continue
                val under = room.state(x, y - 1, z).block
                if (under === Blocks.ICE) nowIce = nowIce or IceFill.bit(c) else if (under === Blocks.PACKED_ICE) nowPacked = nowPacked or IceFill.bit(c)
            }
            if (nowIce and packed != 0L) stepped.fill(NEVER) // the floor was put back
            ice = nowIce
            packed = nowPacked
        }

        /** Without the ones you have just stepped on, which take a moment to change. */
        fun left(): Long {
            var left = ice
            for (c in stepped.indices) if (ticks - stepped[c] < FRESH_TICKS) left = left and IceFill.bit(c).inv()
            return left
        }

        fun update(at: Int?) {
            if (at != null) stepped[at] = ticks
            if (ice == 0L) { way = null; stuck = false; return }
            val left = left()
            val from = at ?: if (packed == 0L) start else return
            val todo = left and IceFill.bit(from).inv()
            val now = way
            val i = now?.indexOf(from) ?: -1
            if (now != null && i >= 0 && now.drop(i + 1).fold(0L) { m, c -> m or IceFill.bit(c) } == todo) { stuck = false; return }
            if (todo == 0L) return
            val key = "$from/$todo"
            if (asking || key == askedFor) return
            askedFor = key
            asking = true
            WORK.execute {
                val found = try { IceFill(n).solve(todo, from, end) } catch (t: Throwable) { null }
                Minecraft.getInstance().execute { asking = false; way = found; stuck = found == null }
            }
        }
    }

    private val floors = listOf(Floor(16, 70, 9, 3), Floor(17, 71, 16, 5), Floor(18, 72, 25, 7))
    private var ticks = 0
    private var here: Floor? = null
    private var hereCell: Int? = null
    private var hadIce = false

    override fun enabled() = d.puzzleIceFill
    override fun begun() = floors.any { it.packed != 0L }

    override fun tick(mc: Minecraft) {
        val p = mc.player ?: return
        ticks++
        val (x, _, z) = room.local(p.blockPosition())
        here = null
        hereCell = null
        for (f in floors) {
            f.read()
            val cell = if (abs(p.y - f.y) < 0.9) f.cell(x, z) else null
            if (cell != null) { here = f; hereCell = cell }
            f.update(cell)
        }
        if (floors.any { it.ice != 0L }) hadIce = true
        else if (hadIce && floors.all { it.packed != 0L }) done = true
    }

    override fun draw(draw: PuzzleDraw) {
        // Only the floor you are on, or the one that comes next
        val f = here?.takeIf { it.ice != 0L } ?: floors.firstOrNull { it.ice != 0L } ?: return
        val way = f.way ?: return
        val from = if (f === here) way.indexOf(hereCell).coerceAtLeast(0) else 0
        draw.path(corners(way.drop(from), f.n).map(f::point)) { when (it) { 0 -> now; 1 -> next; else -> rest } }
    }

    /** Only the places where the way turns. */
    private fun corners(way: List<Int>, n: Int): List<Int> =
        way.filterIndexed { i, c -> i == 0 || i == way.lastIndex || c - way[i - 1] != way[i + 1] - c }

    override fun labels(): List<BossMarks.Label> {
        val f = here?.takeIf { it.stuck } ?: return emptyList()
        return listOf(label(f.point(f.end).add(0.0, 1.4, 0.0), "No way left, start again", wrong, 0.8))
    }

    override fun debug() = floors.joinToString(" | ") { f ->
        "${f.n}x${f.n}: ice=${java.lang.Long.bitCount(f.ice)} done=${java.lang.Long.bitCount(f.packed)} way=${f.way?.size} turns=${f.way?.let { IceFill(f.n).turns(it) }} stuck=${f.stuck}"
    }

    private companion object {
        const val NEVER = -1_000_000
        const val FRESH_TICKS = 30
        val WORK = Executors.newSingleThreadExecutor { r -> Thread(r, "TripleAddons puzzles").apply { isDaemon = true } }
    }
}

/** The pad to take, from where every teleport leaves you looking. */
class MazeSolver(room: PuzzleRoom) : PuzzleSolver(room) {

    private val pads = PADS.map { (x, z) -> room.pos(x, 69, z) }
    private val maze = TeleportMaze(PADS.mapIndexed { i, (x, z) ->
        val m = room.middle(x, 69.0, z)
        TeleportMaze.Pad(m.x, m.z, if (i < 28) i / 4 else -1)
    })

    override fun enabled() = d.puzzleMaze
    override fun begun() = false

    override fun teleported(from: Vec3, to: Vec3, yaw: Float) {
        // Where the pads leave you. Any other teleport in the room is yours
        if (abs(to.y - 69.5) > 0.01 || !half(to.x) || !half(to.z)) return
        maze.teleported(from.x, from.z, to.x, to.z, yaw)
        if (maze.near(to.x, to.z) == END) done = true
    }

    private fun half(v: Double) = abs(v * 2 - floor(v * 2 + 0.5)) < 1e-6

    override fun draw(draw: PuzzleDraw) {
        val sure = maze.sure
        pads.forEachIndexed { i, p ->
            when {
                i == sure -> draw.block(p, now, 2.0)
                i == maze.next -> draw.block(p, if (sure == null) now else next, 1.6)
                maze.isUsed(i) -> draw.block(p, wrong, 0.8)
                i in maze.inLine -> draw.block(p, next, 0.8)
            }
        }
        (maze.next ?: sure)?.let { draw.tracer(pads[it].center, now) }
    }

    override fun labels(): List<BossMarks.Label> =
        maze.sure?.let { listOf(label(pads[it].center.add(0.0, 1.2, 0.0), "Exit", now)) } ?: emptyList()

    override fun debug() = "in line=${maze.inLine} next=${maze.next} sure=${maze.sure} used=${pads.indices.count { maze.isUsed(it) }}"

    private companion object {
        /** Four for each cell, then the end and the start. */
        val PADS = listOf(
            4 to 12, 4 to 6, 10 to 12, 10 to 6, 4 to 20, 4 to 14, 10 to 20, 10 to 14, 4 to 28, 4 to 22, 10 to 28, 10 to 22,
            12 to 28, 12 to 22, 18 to 28, 18 to 22, 20 to 28, 20 to 22, 26 to 28, 26 to 22, 26 to 20, 26 to 14, 20 to 20, 20 to 14,
            26 to 12, 26 to 6, 20 to 12, 20 to 6, 15 to 14, 15 to 12,
        )
        const val END = 28
    }
}
