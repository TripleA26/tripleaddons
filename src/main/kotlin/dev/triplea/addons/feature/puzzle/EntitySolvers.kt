/*
 * Tic Tac Toe reading and Ice Path position from Skyblocker
 * Copyright (c) the Skyblocker contributors
 * under the LGPL-3.0-or-later license https://github.com/SkyblockerMod/Skyblocker/blob/a82a6ab47ce2d773e2fc79404b54d01f7ffc2804/LICENSE
 * https://github.com/SkyblockerMod/Skyblocker/blob/a82a6ab47ce2d773e2fc79404b54d01f7ffc2804/src/main/java/de/hysky/skyblocker/skyblock/dungeon/puzzle/TicTacToe.java
 * https://github.com/SkyblockerMod/Skyblocker/blob/a82a6ab47ce2d773e2fc79404b54d01f7ffc2804/src/main/java/de/hysky/skyblocker/skyblock/dungeon/puzzle/IcePath.java
 *
 * Same map colors in NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/solvers/puzzles/TicTacToeSolver.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature.puzzle

import dev.triplea.addons.dungeon.puzzle.IcePath
import dev.triplea.addons.dungeon.puzzle.ThreeWeirdos
import dev.triplea.addons.dungeon.puzzle.ThreeWeirdos.Verdict
import dev.triplea.addons.dungeon.puzzle.TicTacToe
import dev.triplea.addons.render.BossMarks
import dev.triplea.addons.util.stripCodes
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.decoration.ItemFrame
import net.minecraft.world.entity.monster.Blaze
import net.minecraft.world.entity.monster.Silverfish
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/** Which of these boxes you are aiming at, the closest first. */
internal fun <T> aimedAt(mc: Minecraft, things: List<T>, box: (T) -> AABB): T? {
    val p = mc.player ?: return null
    val from = p.eyePosition
    val to = from.add(p.lookAngle.scale(64.0))
    return things.mapNotNull { t ->
        val b = box(t)
        val d = if (b.contains(from)) 0.0 else b.clip(from, to).map { it.distanceToSqr(from) }.orElse(null) ?: return@mapNotNull null
        t to d
    }.minByOrNull { it.second }?.first
}

/** Blazes by health: from the lowest up, or from the highest down in the other room. */
class BlazeSolver(room: PuzzleRoom) : PuzzleSolver(room) {

    private class Target(val blaze: Entity, val health: Long)

    private var order = emptyList<Target>()
    private var aimed: Target? = null
    private var most = 0
    private var gone = 0

    override fun enabled() = d.puzzleBlaze
    override fun begun() = order.size < 10

    override fun tick(mc: Minecraft) {
        val level = mc.level ?: return
        val found = HashMap<Int, Target>()
        for (stand in level.getEntitiesOfClass(ArmorStand::class.java, room.box())) {
            val m = NAME.find(stand.name.string.stripCodes()) ?: continue
            val blaze = level.getEntity(stand.id - 1) as? Blaze
                ?: level.getEntitiesOfClass(Blaze::class.java, stand.boundingBox.inflate(0.5, 2.5, 0.5)).minByOrNull { it.distanceToSqr(stand) }
                ?: continue
            if (blaze.isRemoved) continue
            found[blaze.id] = Target(blaze, health(m.groupValues[1], m.groupValues[2]))
        }
        val up = compareBy<Target>({ it.health }, { it.blaze.id })
        order = found.values.sortedWith(if (room.name == LOWER) up.reversed() else up)
        aimed = aimedAt(mc, order) { it.blaze.boundingBox }
        most = maxOf(most, order.size)
        gone = if (order.isEmpty() && most > 0) gone + 1 else 0
        // Not at once: they can disappear for a moment while the room loads
        if (gone >= 10) done = true
    }

    private fun box(t: Target): AABB {
        val at = t.blaze.getPosition(partial())
        return AABB(at.x - 0.4, at.y, at.z - 0.4, at.x + 0.4, at.y + 1.8, at.z + 0.4).inflate(0.1)
    }

    private fun color(i: Int) = when (i) { 0 -> now; 1 -> next; else -> rest }

    private fun shown() = order.take(d.puzzleBlazeCount.coerceIn(1, 10))

    override fun draw(draw: PuzzleDraw) {
        val shown = shown()
        shown.forEachIndexed { i, t -> draw.box(box(t), color(i), if (i == 0) 1.0 else 0.4) }
        for (i in 1 until shown.size) draw.line(box(shown[i - 1]).center, box(shown[i]).center, color(i))
        shown.firstOrNull()?.let { draw.tracer(box(it).center, now) }
        val bad = aimed
        if (d.puzzleBlazeAim && bad != null && bad !== order.firstOrNull()) draw.box(box(bad).inflate(0.12), wrong)
    }

    override fun labels(): List<BossMarks.Label> = shown().mapIndexed { i, t ->
        val b = box(t)
        label(Vec3(b.center.x, b.maxY + 0.7, b.center.z), if (i == 0) "${order.size} left" else "${i + 1}", color(i), if (i == 0) 0.9 else 0.8)
    }

    override fun debug() = "order=${order.joinToString { it.health.toString() }} aiming at ${aimed?.health}"

    companion object {
        const val LOWER = "Lower Blaze"
        private val NAME = Regex("Blaze [\\d,.]+[kKmM]?/([\\d,.]+)([kKmM]?)❤")

        fun health(number: String, unit: String): Long = when (unit.lowercase()) {
            "k" -> ((number.replace(",", "").toDoubleOrNull() ?: 0.0) * 1_000).toLong()
            "m" -> ((number.replace(",", "").toDoubleOrNull() ?: 0.0) * 1_000_000).toLong()
            else -> number.filter { it.isDigit() }.toLongOrNull() ?: 0
        }
    }
}

internal fun partial() = Minecraft.getInstance().deltaTracker.getGameTimeDeltaPartialTick(true)

/** The chest of the one who tells the truth. */
class WeirdosSolver(room: PuzzleRoom) : PuzzleSolver(room) {

    private val weirdos = ThreeWeirdos()
    private val heard = BooleanArray(3)
    private val unknown = ArrayList<String>()

    override fun enabled() = d.puzzleWeirdos

    override fun chat(text: String) {
        val m = NPC.matchEntire(text) ?: return
        val (name, said) = m.destructured
        val level = Minecraft.getInstance().level ?: return
        // Their name is on an armor stand over each one
        val stand = level.getEntitiesOfClass(ArmorStand::class.java, room.box(60.0, 80.0))
            .filter { name in it.name.string.stripCodes() }
            .minByOrNull { s -> NPCS.minOf { (x, z) -> flat(s, x, z) } } ?: return
        val who = NPCS.indices.minBy { flat(stand, NPCS[it].first, NPCS[it].second) }
        if (flat(stand, NPCS[who].first, NPCS[who].second) > 4.0) return
        heard[who] = true
        if (!weirdos.heard(who, said)) {
            unknown.add(said)
            println("[TripleAddons] three weirdos: unknown sentence \"$said\"")
        }
    }

    private fun flat(e: Entity, x: Int, z: Int): Double {
        val m = room.middle(x, 0.0, z)
        return (e.x - m.x) * (e.x - m.x) + (e.z - m.z) * (e.z - m.z)
    }

    override fun clicked(pos: BlockPos) {
        if (weirdos.right?.let { chest(it) } == pos) done = true
    }

    private fun chest(i: Int) = room.pos(NPCS[i].first + 1, 69, NPCS[i].second)

    override fun draw(draw: PuzzleDraw) {
        weirdos.chests.forEachIndexed { i, v ->
            if (v == Verdict.RIGHT) { draw.block(chest(i), now, 1.6); draw.tracer(chest(i).center, now) }
            if (v == Verdict.WRONG) draw.block(chest(i), wrong)
        }
    }

    override fun labels(): List<BossMarks.Label> {
        weirdos.right?.let { return listOf(label(chest(it).center.add(0.0, 0.9, 0.0), "Open", now)) }
        return NPCS.indices.filter { !heard[it] }.map { label(room.middle(NPCS[it].first, 71.6, NPCS[it].second), "Talk", next, 0.8) }
    }

    override fun debug() = "chests=${weirdos.chests.joinToString()} unknown=$unknown"

    private companion object {
        val NPC = Regex("^\\[NPC] ([^:]+): (.+)$")
        /** Where they stand. The chest of each one is the next block. */
        val NPCS = listOf(13 to 24, 15 to 25, 17 to 24)
    }
}

/** The button to press. The board is made of item frames with maps. */
class TicTacToeSolver(room: PuzzleRoom) : PuzzleSolver(room) {

    private var board = CharArray(9) { TicTacToe.EMPTY }
    private var move: Int? = null

    override fun enabled() = d.puzzleTicTacToe
    override fun begun() = board.count { it != TicTacToe.EMPTY } > 1

    override fun tick(mc: Minecraft) {
        val level = mc.level ?: return
        val read = CharArray(9) { TicTacToe.EMPTY }
        for (frame in level.getEntitiesOfClass(ItemFrame::class.java, room.box(65.0, 75.0))) {
            val id = frame.getFramedMapId(frame.item) ?: continue
            val (_, y, z) = room.local(frame.blockPosition())
            if (y !in 70..72 || z !in 15..17) continue
            val colors = level.getMapData(id)?.colors ?: continue
            // The middle of the picture: red cross or blue circle
            read[(72 - y) * 3 + 17 - z] = when (colors.getOrNull(8256)?.toInt()?.and(0xFF)) {
                114 -> TicTacToe.OTHER
                33 -> TicTacToe.YOU
                else -> continue
            }
        }
        if (read.contentEquals(board)) return
        board = read
        move = if (TicTacToe.yourTurn(read)) TicTacToe.best(read) else null
        if (TicTacToe.over(read) && TicTacToe.winner(read) != TicTacToe.OTHER) done = true
    }

    private fun button(i: Int) = room.pos(8, 72 - i / 3, 17 - i % 3)

    override fun draw(draw: PuzzleDraw) {
        val at = button(move ?: return)
        draw.block(at, now, 2.0)
        draw.tracer(at.center, now)
    }

    override fun debug() = "board=\"${String(board)}\" move=$move"
}

/** Where the silverfish has to go. */
class IcePathSolver(room: PuzzleRoom) : PuzzleSolver(room) {

    private var fish: Silverfish? = null
    private var last: IcePath.Spot? = null
    private var still = 0
    private var way = emptyList<IcePath.Spot>()
    private var moved = false

    override fun enabled() = d.puzzleIcePath
    override fun begun() = moved

    override fun tick(mc: Minecraft) {
        val level = mc.level ?: return
        val f = fish?.takeIf { !it.isRemoved }
            ?: level.getEntitiesOfClass(Silverfish::class.java, room.box(64.0, 71.0)).firstOrNull()?.also { fish = it }
        if (f == null) {
            // Out of the board through the exit
            if (way.size == 2 && last?.row?.let { it <= 2 } == true) done = true
            return
        }
        val (x, _, z) = room.local(f.blockPosition())
        val at = IcePath.Spot(23 - x, 24 - z)
        if (at.row <= 0 && at.col in IcePath.EXITS) { way = emptyList(); done = true; return }
        if (at.col !in 0 until IcePath.SIZE || at.row !in 0 until IcePath.SIZE) return
        still = if (at == last) still + 1 else 0
        last = at
        // It got where it had to: go on from there. While it slides, the way stays as it is
        if (way.size >= 2 && at == way[1]) way = way.drop(1)
        if (way.isNotEmpty() && at == way[0]) return
        if (way.size >= 2 && IcePath.between(at, way[0], way[1]) && still < 10) return
        if (still < 3) return
        way = IcePath.solve(at) { col, row -> !room.air(23 - col, 67, 24 - row) }
    }

    private fun point(s: IcePath.Spot) = room.middle(23 - s.col, 67.15, 24 - s.row)

    override fun draw(draw: PuzzleDraw) {
        draw.path(way.map(::point)) { when (it) { 0 -> now; 1 -> next; else -> rest } }
        val f = fish ?: return
        if (way.size < 2 || f.isRemoved) return
        draw.box(f.boundingBox.move(f.getPosition(partial()).subtract(f.position())).inflate(0.1), now)
    }

    override fun labels(): List<BossMarks.Label> {
        val f = fish ?: return emptyList()
        if (way.size < 2 || f.isRemoved) return emptyList()
        val hits = way.size - 1
        return listOf(label(f.getPosition(partial()).add(0.0, 0.8, 0.0), if (hits == 1) "Last hit" else "$hits hits", now, 0.8))
    }

    override fun debug() = "fish=$last still=$still way=${way.joinToString(" ")}"
}
