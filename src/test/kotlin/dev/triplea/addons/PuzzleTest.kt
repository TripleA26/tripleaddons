package dev.triplea.addons

import dev.triplea.addons.dungeon.puzzle.Boulder
import dev.triplea.addons.dungeon.puzzle.IceFill
import dev.triplea.addons.dungeon.puzzle.IcePath
import dev.triplea.addons.dungeon.puzzle.Quiz
import dev.triplea.addons.dungeon.puzzle.RoomFrame
import dev.triplea.addons.dungeon.puzzle.TeleportMaze
import dev.triplea.addons.dungeon.puzzle.ThreeWeirdos
import dev.triplea.addons.dungeon.puzzle.TicTacToe
import dev.triplea.addons.dungeon.puzzle.WaterBoard
import dev.triplea.addons.dungeon.puzzle.WaterBoard.Lever
import dev.triplea.addons.feature.puzzle.BlazeSolver
import dev.triplea.addons.feature.puzzle.PuzzleData
import kotlin.math.atan2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PuzzleTest {

    @Test fun roomTurnsBothWays() {
        for (turn in RoomFrame.Turn.entries) {
            val f = RoomFrame.find(-120, 72) { x, z -> x == -120 + turn.dx && z == 72 + turn.dz }!!
            assertEquals(turn, f.turn)
            assertEquals(-120 to 72, f.toWorld(15, 15))
            for (x in 0..30) for (z in 0..30) {
                val (a, b) = f.toWorld(x, z)
                assertTrue(a in -135..-105 && b in 57..87)
                assertEquals(x to z, f.toRoom(a, b))
            }
        }
    }

    // Ice Fill

    private fun floor(vararg rows: String): Long = rows.joinToString("").foldIndexed(0L) { i, m, c -> if (c == '#') m else m or IceFill.bit(i) }

    private fun check(n: Int, ice: Long, start: Int, end: Int): List<Int> {
        val way = assertNotNull(IceFill(n).solve(ice, start, end))
        assertEquals(start, way.first())
        assertEquals(end, way.last())
        assertEquals(ice, way.fold(0L) { m, c -> m or IceFill.bit(c) })
        assertEquals(way.size, way.toSet().size)
        way.zipWithNext { a, b -> assertTrue(a / n == b / n && kotlin.math.abs(a - b) == 1 || kotlin.math.abs(a - b) == n) }
        return way
    }

    /** The corners of a way over a floor. */
    private fun expand(n: Int, vararg corners: Int): List<Int> = corners.toList().zipWithNext { a, b ->
        val step = if (a / n == b / n) (if (b > a) 1 else -1) else if (b > a) n else -n
        generateSequence(a) { it + step }.takeWhile { it != b }.toList()
    }.flatten() + corners.last()

    @Test fun iceFillKnownFloors() {
        check(3, floor("#..", "...", "..#"), 7, 1)
        for ((n, way) in listOf(
            5 to expand(5, 22, 20, 5, 6, 11, 12, 17, 18, 23, 24, 4, 3, 8, 7, 2),
            5 to expand(5, 22, 20, 0, 1, 11, 13, 23, 24, 4, 2),
            7 to expand(7, 45, 24, 23, 44, 43, 36, 35, 28, 29, 22, 21, 0, 1, 15, 16, 9, 12, 26, 25, 46, 48, 41, 40, 33, 34, 6, 3),
            7 to expand(7, 45, 38, 37, 44, 42, 35, 36, 29, 28, 0, 1, 15, 16, 9, 10, 31, 32, 18, 19, 47, 48, 6, 3),
        )) {
            val own = check(n, way.fold(0L) { m, c -> m or IceFill.bit(c) }, way.first(), way.last())
            println("ice fill: ${IceFill(n).turns(own)} turns, known way ${IceFill(n).turns(way)}")
        }
    }

    /** Boards drawn from random walks, so there is always a way. */
    @Test fun iceFillAnyFloorAndFromTheMiddle() {
        val random = java.util.Random(4)
        var done = 0
        var slowest = 0L
        while (done < 120) {
            val path = walk(7, 45, 3, random) ?: continue
            if (path.size < 28) continue
            done++
            val ice = path.fold(0L) { m, c -> m or IceFill.bit(c) }
            val t = System.nanoTime()
            val way = check(7, ice, 45, 3)
            slowest = maxOf(slowest, System.nanoTime() - t)
            assertTrue(IceFill(7).turns(way) <= IceFill(7).turns(path))
            // After some steps of another way, there is still one from there
            val from = path.size / 3
            check(7, path.drop(from).fold(0L) { m, c -> m or IceFill.bit(c) }, path[from], 3)
        }
        println("ice fill: slowest ${slowest / 1_000_000} ms")
        assertTrue(slowest < 3_000_000_000)
    }

    private fun walk(n: Int, start: Int, end: Int, random: java.util.Random): List<Int>? {
        val path = arrayListOf(start)
        while (path.last() != end) {
            val c = path.last()
            val near = listOfNotNull(
                (c + 1).takeIf { c % n < n - 1 }, (c - 1).takeIf { c % n > 0 }, (c + n).takeIf { c / n < n - 1 }, (c - n).takeIf { c / n > 0 },
            ).filter { it !in path }
            path.add(near.ifEmpty { return null }[random.nextInt(near.size)])
        }
        return path
    }

    @Test fun iceFillWithoutAWay() {
        assertNull(IceFill(3).solve(floor("...", "...", "..."), 7, 1))
    }

    // Ice Path

    @Test fun silverfishSlidesOut() {
        val walls = setOf(3 to 9, 8 to 8)
        val way = IcePath.solve(IcePath.Spot(16, 16)) { c, r -> (c to r) in walls }
        if (way.isNotEmpty()) assertTrue(way.last().row == 0 && way.last().col in IcePath.EXITS)
        // Against the wall at 7,10 there is a straight way up
        val simple = IcePath.solve(IcePath.Spot(16, 12)) { c, r -> c == 7 && r == 12 }
        assertEquals("[16,12, 8,12, 8,0]", simple.toString())
        assertTrue(IcePath.between(IcePath.Spot(10, 12), simple[0], simple[1]))
        assertFalse(IcePath.between(IcePath.Spot(10, 11), simple[0], simple[1]))
        assertTrue(IcePath.solve(IcePath.Spot(0, 0)) { _, _ -> true }.isEmpty())
    }

    // Tic Tac Toe

    @Test fun neverLosesTicTacToe() {
        fun play(b: CharArray) {
            if (TicTacToe.over(b)) { assertTrue(TicTacToe.winner(b) != TicTacToe.OTHER); return }
            if (TicTacToe.yourTurn(b)) play(b.copyOf().also { it[TicTacToe.best(b)!!] = TicTacToe.YOU })
            else for (i in b.indices) if (b[i] == TicTacToe.EMPTY) play(b.copyOf().also { it[i] = TicTacToe.OTHER })
        }
        play(CharArray(9) { ' ' })
        assertEquals(2, TicTacToe.best("OO XX X  ".toCharArray()))
    }

    // Three Weirdos

    @Test fun weirdos() {
        val w = ThreeWeirdos()
        assertTrue(w.heard(0, "One of us is telling the truth!"))
        assertNull(w.right)
        assertTrue(w.heard(2, "They are both telling the truth. The reward isn't in Benson's chest."))
        assertEquals(1, w.right)
        val direct = ThreeWeirdos()
        direct.heard(2, "The reward is not in my chest!")
        assertEquals(2, direct.right)
        assertEquals(ThreeWeirdos.Verdict.WRONG, direct.chests[0])
        assertFalse(ThreeWeirdos().heard(0, "Hello"))
    }

    // Boulder

    @Test fun boulderKnownRooms() {
        assertEquals(8, PuzzleData.boulder.size)
        for ((grid, pushes) in PuzzleData.boulder) {
            assertEquals(Boulder.COLS * Boulder.ROWS, grid.length)
            assertEquals('1', grid[Boulder.at(pushes[0].push.col, pushes[0].push.row)])
            for (k in pushes) {
                assertEquals(1, kotlin.math.abs(k.push.dc) + kotlin.math.abs(k.push.dr))
                // The button is next to its boulder, on the side you push from
                assertTrue(kotlin.math.abs(24 - 3 * k.push.col - k.buttonX) <= 2 && kotlin.math.abs(24 - 3 * k.push.row - k.buttonZ) <= 2)
            }
        }
    }

    @Test fun boulderFindsAWay() {
        val open = "0".repeat(35) + "1111111"
        // The one in front of the door goes up twice
        assertEquals(2, assertNotNull(Boulder.solve(open, 3, Boulder.ROWS)).size)
        assertEquals(emptyList(), Boulder.solve("0".repeat(42), 3, 2))
        assertNull(Boulder.solve(open, 3, Boulder.ROWS) { false })
        for ((grid, known) in PuzzleData.boulder) {
            // With every button there, never longer than the known answer
            assertTrue(assertNotNull(Boulder.solve(grid, 3, Boulder.ROWS)).size <= known.size)
            // With only the buttons of the known answer, the same one
            val pushes = known.map { it.push }
            assertEquals(known.size, assertNotNull(Boulder.solve(grid, 3, Boulder.ROWS) { it in pushes }, grid).size)
        }
    }

    // Water Board

    /** Pulls all that is left at its time. */
    private fun finish(b: WaterBoard, moved: MutableSet<Lever>) {
        var guard = 0
        while (true) {
            val s = b.left(moved).firstOrNull() ?: break
            if (s.lever == Lever.WATER) b.start(100.0, moved.toSet()) else {
                if (b.startedAt != null) b.pulled(s.lever, 100.0 + s.at)
                if (!moved.add(s.lever)) moved.remove(s.lever)
            }
            assertTrue(guard++ < 60)
        }
        assertNotNull(b.startedAt)
    }

    @Test fun waterData() {
        assertEquals(setOf(0, 1, 2, 3), PuzzleData.water.keys)
        for (doors in PuzzleData.water.values) {
            assertEquals(10, doors.size)
            for (answers in doors.values) for (a in answers) {
                assertTrue(Lever.WATER in a)
                val moved = HashSet<Lever>()
                finish(WaterBoard(listOf(a)), moved)
                assertEquals(Lever.entries.filter { l -> l != Lever.WATER && (a[l]?.size ?: 0) % 2 == 1 }.toSet(), moved)
            }
        }
    }

    private fun WaterBoard.text(m: Set<Lever> = emptySet()) = left(m).joinToString { "${it.lever}@${it.at}${if (it.undo) "!" else ""}" }

    @Test fun waterMistakes() {
        val b = WaterBoard(listOf(mapOf(Lever.GOLD to listOf(0, 40), Lever.CLAY to listOf(60), Lever.WATER to listOf(0))))
        assertEquals("GOLD@0, WATER@0, GOLD@40, CLAY@60", b.text())
        // One pulled by mistake before the water has to go back
        assertEquals("CLAY@0!, WATER@0, GOLD@40, CLAY@60", b.text(setOf(Lever.GOLD, Lever.CLAY)))
        // The water was turned on too early: that lever is due right now
        b.start(0.0, emptySet())
        assertEquals("GOLD@0, GOLD@40, CLAY@60", b.text())
        b.pulled(Lever.GOLD, 5.0)
        assertEquals("GOLD@40, CLAY@60", b.text())
        // The click didn't count
        b.missed(Lever.GOLD)
        assertEquals("GOLD@0, GOLD@40, CLAY@60", b.text())
        b.pulled(Lever.GOLD, 8.0)
        // Somebody pulls one that isn't in the answer, and it goes back
        b.pulled(Lever.QUARTZ, 12.0)
        assertEquals("QUARTZ@12!, GOLD@40, CLAY@60", b.text())
        b.pulled(Lever.QUARTZ, 20.0)
        assertEquals("GOLD@40, CLAY@60", b.text())
        // Too early: back, and again at its time. A bit early is fine
        b.pulled(Lever.CLAY, 22.0)
        assertEquals("CLAY@22!, GOLD@40, CLAY@60", b.text())
        b.pulled(Lever.CLAY, 25.0)
        b.pulled(Lever.GOLD, 30.0)
        assertEquals("CLAY@60", b.text())
        b.pulled(Lever.CLAY, 61.0)
        assertEquals("", b.text())
        // And once more when it was finished
        b.pulled(Lever.CLAY, 80.0)
        assertEquals("CLAY@80!", b.text())
        b.stop()
        assertEquals("GOLD@0, WATER@0, GOLD@40, CLAY@60", b.text())
    }

    @Test fun waterFollowsTheOtherAnswer() {
        val one = mapOf(Lever.GOLD to listOf(0), Lever.CLAY to listOf(60), Lever.WATER to listOf(0))
        val two = mapOf(Lever.COAL to listOf(20), Lever.EMERALD to listOf(50), Lever.WATER to listOf(0))
        val b = WaterBoard(listOf(one, two))
        // Before the water, a teammate prepares something
        assertEquals("GOLD@0, WATER@0, CLAY@60", b.text())
        assertEquals("WATER@0, CLAY@60", b.text(setOf(Lever.GOLD)))
        // Turned on with nothing prepared: the other answer needs nothing
        b.start(0.0, emptySet())
        assertEquals("COAL@20, EMERALD@50", b.text())
        b.pulled(Lever.COAL, 21.0)
        assertEquals("EMERALD@50", b.text())

        val three = mapOf(Lever.DIAMOND to listOf(20), Lever.QUARTZ to listOf(50), Lever.WATER to listOf(0))
        val c = WaterBoard(listOf(two, three))
        c.start(0.0, emptySet())
        assertEquals("COAL@20, EMERALD@50", c.text())
        c.pulled(Lever.DIAMOND, 20.0)
        assertEquals("QUARTZ@50", c.text())
    }

    /** Somebody pulls any lever at any moment: following what it says always ends with every lever where it has to be. */
    @Test fun waterAlwaysRecovers() {
        val random = java.util.Random(7)
        for (doors in PuzzleData.water.values) for (answers in doors.values) repeat(10) {
            val b = WaterBoard(WaterBoard.order(answers, false))
            val moved = HashSet<Lever>()
            fun flip(l: Lever) { if (!moved.add(l)) moved.remove(l) }
            while (b.startedAt == null) {
                val s = b.left(moved).first()
                if (s.lever == Lever.WATER) b.start(0.0, moved.toSet()) else flip(s.lever)
            }
            var now = 0.0
            var pranks = 3
            while (true) {
                val s = b.left(moved).firstOrNull() ?: break
                now = maxOf(now + 1, s.at.toDouble())
                val lever = if (pranks > 0 && random.nextInt(3) == 0) { pranks--; now -= 1; Lever.entries[random.nextInt(6)] } else s.lever
                b.pulled(lever, now); flip(lever)
            }
            assertTrue(answers.any { a -> Lever.entries.filter { l -> l != Lever.WATER && (a[l]?.size ?: 0) % 2 == 1 }.toSet() == moved })
        }
    }

    @Test fun waterPick() {
        for (doors in PuzzleData.water.values) for (a in doors.values) {
            assertTrue(WaterBoard(WaterBoard.order(a, true)).length <= WaterBoard(WaterBoard.order(a, false)).length)
        }
        assertEquals(1, WaterBoard.variant(setOf("air", "emerald_block", "quartz_block")))
        assertNull(WaterBoard.variant(setOf("air")))
    }

    // Quiz

    private val oruo = "[STATUE] Oruo the Omniscient: "

    @Test fun quizAnswers() {
        val list = PuzzleData.quiz
        val q = Quiz(list, HashMap()) { 400 }
        fun ask(vararg lines: String) = lines.forEach { q.chat(it, "Me") }
        assertTrue(q.chat("${oruo}I am Oruo the Omniscient. I have lived many lives.", "Me"))
        ask("Question #1", "What is the status of Scarf?", "ⓐ Stalker", "ⓑ Apprentice Necromancer", "ⓒ Professor")
        assertEquals(1, q.answer)
        q.chat("${oruo}Me answered Question #1 correctly!", "Me")
        assertNull(q.answer)
        // In two lines
        assertTrue(q.chat("${oruo}2 questions left... Then you will have proven your worth to me!", "Me"))
        ask("Question #2", "What is the name of the vendor in the Hub who sells stained", "glass?", "ⓐ Wool Weaver", "ⓑ Kat", "ⓒ Rick")
        assertEquals(0, q.answer)
        q.chat("${oruo}Me answered Question #2 correctly!", "Me")
        assertTrue(q.chat("${oruo}One more question!", "Me"))
        q.chat("${oruo}Me answered the final question correctly!", "Me")
        assertTrue(q.finished)
        val year = Quiz(list, HashMap()) { 400 }
        year.chat("${oruo}One more question!", "Me")
        for (l in listOf("What SkyBlock year is it?", "ⓐ Year 399", "ⓑ Year 401", "ⓒ Year 400")) year.chat(l, "Me")
        assertEquals(2, year.answer)
    }

    @Test fun quizWording() {
        fun answer(question: String, a: String, b: String, c: String): Int? {
            val q = Quiz(PuzzleData.quiz, HashMap()) { 400 }
            q.chat("${oruo}One more question!", "Me")
            for (l in question.split('|') + listOf("ⓐ $a", "ⓑ $b", "ⓒ $c")) q.chat(l, "Me")
            return q.answer
        }
        assertEquals(2, answer("How many Fairy Souls are there in Spiders Den?", "9 Fairy Souls", "190 Fairy Souls", "19 Fairy Souls"))
        assertEquals(0, answer("How many Fairy Souls are there in the Hub?", "81 Fairy Souls", "7 Fairy Souls", "20 Fairy Souls"))
        assertEquals(1, answer("How many Fairy Souls are there in Dungeon Hub?", "81 Fairy Souls", "7 Fairy Souls", "20 Fairy Souls"))
        assertEquals(1, answer("How many unique minions are there?", "61 Minions", "69 Minions", "96 Minions"))
        assertEquals(1, answer("Which of these is not a dragon in The End?", "Wise Dragon", "Zoomer Dragon", "Old Dragon"))
        // Two could be right, so it doesn't choose
        assertNull(answer("Which of these is not a dragon in The End?", "Wise Dragon", "Zoomer Dragon", "Older Dragon"))
        assertEquals(1, answer("What is the status of Maxor, Storm,|Goldor, and Necron?", "Stalker", "The Wither Lords", "Professor"))
        assertNull(answer("What is the status of Kuudra?", "Stalker", "The Wither Lords", "Professor"))
    }

    @Test fun quizSavesWhatYouGetRight() {
        val saved = HashMap<String, Quiz.Learned>()
        val told = ArrayList<String>()
        var list = PuzzleData.quiz
        val souls = "How many total Fairy Souls are there?"
        fun ask(question: String, a: String, b: String, c: String): Quiz {
            val q = Quiz(list, saved) { 400 }
            q.chat("${oruo}One more question!", "Me")
            for (l in listOf(question, "ⓐ $a", "ⓑ $b", "ⓒ $c")) q.chat(l, "Me")
            return q
        }
        fun Quiz.right(who: String) = chat("$oruo$who answered the final question correctly!", "Me") { told.add(it) }

        // Not in the list. A teammate gets it right: nothing to save, as you didn't choose it
        var q = ask(souls, "301 Fairy Souls", "200 Fairy Souls", "210 Fairy Souls")
        assertTrue(q.unsure)
        q.click(1); q.right("Other")
        assertTrue(saved.isEmpty())
        // You do
        q = ask(souls, "301 Fairy Souls", "200 Fairy Souls", "210 Fairy Souls")
        q.click(1); q.click(0); q.right("Me")
        assertEquals(listOf("301 Fairy Souls"), told)
        assertEquals(2, ask(souls, "295 Fairy Souls", "9 Fairy Souls", "301 Fairy Souls").answer)
        // It changes again: it doesn't show the old one, and saves the new one
        q = ask(souls, "310 Fairy Souls", "9 Fairy Souls", "8 Fairy Souls")
        assertTrue(q.unsure)
        q.click(0); q.right("Me")
        assertEquals(1, ask(souls, "301 Fairy Souls", "310 Fairy Souls", "8 Fairy Souls").answer)
        // A newer version of the mod knows better
        list = list + (souls to listOf("320"))
        assertEquals(2, ask(souls, "301 Fairy Souls", "310 Fairy Souls", "320 Fairy Souls").answer)
        // A question nobody had
        q = ask("Who is new here?", "Bob", "Ann", "Tim")
        assertTrue(q.unsure)
        q.click(2); q.right("Me")
        assertEquals(0, ask("Who is new here?", "Tim", "Ann", "Bob").answer)
        // The ones it knows are not saved
        q = ask("What is the status of Scarf?", "Stalker", "Apprentice Necromancer", "Professor")
        q.click(1); q.right("Me")
        assertEquals(2, saved.size)
        val gson = com.google.gson.Gson()
        assertEquals("Tim", gson.fromJson(gson.toJson(saved["who is new here"]), Quiz.Learned::class.java).answer)
    }

    // Teleport Maze

    @Test fun mazeCrossesTheLooks() {
        val pads = List(28) { i -> TeleportMaze.Pad((i / 4) * 8 + (i % 2) * 6.0, (i % 4 / 2) * 6.0 + (i / 12) * 3.0, i / 4) } +
            TeleportMaze.Pad(30.0, 60.0, -1) + TeleportMaze.Pad(30.0, 50.0, -1)
        val exit = 21
        fun yaw(from: Int) = Math.toDegrees(atan2(-(pads[exit].x - pads[from].x), pads[exit].z - pads[from].z)).toFloat()
        val m = TeleportMaze(pads)
        for ((from, to) in listOf(29 to 1, 2 to 8, 9 to 16)) m.teleported(pads[from].x, pads[from].z, pads[to].x, pads[to].z, yaw(to))
        assertTrue(exit in m.inLine)
        assertTrue(m.isUsed(2) && !m.isUsed(3))
        m.teleported(pads[17].x, pads[17].z, pads[20].x, pads[20].z, yaw(20))
        assertEquals(exit, m.next)
        assertEquals(exit, m.sure)
    }

    @Test fun otherData() {
        assertEquals(11, PuzzleData.beams.size)
        assertTrue(PuzzleData.beams.all { it.size == 6 })
        assertEquals(1_500_000, BlazeSolver.health("1.5", "M"))
        assertEquals(30_000, BlazeSolver.health("30,000", ""))
    }
}
