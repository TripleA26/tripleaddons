/*
 * Adapted from Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/dungeon/puzzlesolvers/WaterSolver.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.dungeon.puzzle

/**
 * Which levers to pull and when, for one board. Times are in ticks since the water was turned on; 0 = before that.
 *
 * Each time somebody pulls a lever it works everything out again: if that pull isn't in the answer it was following, it
 * looks for the known answer that fits best with all that has been pulled, and what fits in none has to be put back.
 */
class WaterBoard(answers: List<Map<Lever, List<Int>>>) {

    enum class Lever(val x: Int, val y: Int, val z: Int, val key: String) {
        COAL(20, 61, 10, "coal_block"), GOLD(20, 61, 15, "gold_block"), QUARTZ(20, 61, 20, "quartz_block"),
        DIAMOND(10, 61, 20, "diamond_block"), EMERALD(10, 61, 15, "emerald_block"), CLAY(10, 61, 10, "hardened_clay"),
        WATER(15, 60, 5, "water"),
    }

    /** [undo]: it was pulled when it shouldn't, so it goes back now. */
    class Step(val lever: Lever, val at: Int, val undo: Boolean = false)

    private class Answer(times: Map<Lever, List<Int>>) {
        val before = times.filterKeys { it != Lever.WATER }.filterValues { t -> t.count { it == 0 } % 2 == 1 }.keys
        val after = times.filterKeys { it != Lever.WATER }.mapValues { (_, t) -> t.filter { it > 0 }.sorted() }

        fun wrong(moved: Set<Lever>) = levers.filter { (it in before) != (it in moved) }
    }

    private class Pull(val lever: Lever, val at: Double)

    private val answers = answers.map(::Answer)
    private var plan = this.answers.first()

    /** Last pull of the answer it follows. */
    val length: Int get() = plan.after.values.flatten().maxOrNull() ?: 0

    var startedAt: Double? = null
        private set
    /** Levers that weren't as at first when the water was turned on. */
    private var movedAtStart = emptySet<Lever>()
    private val pulls = ArrayList<Pull>()

    /** The water is running since [at]. [moved] = levers that aren't as they were at first. */
    fun start(at: Double, moved: Set<Lever>) {
        prepare(moved)
        startedAt = at
        movedAtStart = moved
        pulls.clear()
        choose()
    }

    fun stop() {
        startedAt = null
        pulls.clear()
    }

    /** A lever was pulled at [now] with the water running. */
    fun pulled(lever: Lever, now: Double) {
        pulls.add(Pull(lever, now - (startedAt ?: return)))
        choose()
    }

    /** The last pull of that lever didn't count. */
    fun missed(lever: Lever) {
        val last = pulls.indexOfLast { it.lever == lever }
        if (last < 0) return
        pulls.removeAt(last)
        choose()
    }

    /** Before the water: the first answer, unless somebody has pulled levers that are only in another one. */
    private fun prepare(moved: Set<Lever>) {
        plan = answers.minBy { a -> moved.count { it !in a.before } }
    }

    private fun choose() {
        // The one it already follows wins if there is another as good
        plan = (listOf(plan) + answers).minBy { a -> a.wrong(movedAtStart).size + remaining(a).second }
    }

    /** What is left to pull with an answer, and how many pulls didn't fit in it. */
    private fun remaining(a: Answer): Pair<List<Step>, Int> {
        val late = a.wrong(movedAtStart)
        val left = levers.associateWith { l ->
            ArrayDeque((if (l in late) listOf(Step(l, 0)) else emptyList()) + (a.after[l] ?: emptyList()).map { Step(l, it) })
        }
        var bad = 0
        for (p in pulls) {
            val steps = left.getValue(p.lever)
            if ((steps.firstOrNull() ?: Step(p.lever, Int.MAX_VALUE)).at <= p.at + EARLY) steps.removeFirst()
            else {
                steps.addFirst(Step(p.lever, p.at.toInt(), true))
                bad++
            }
        }
        return left.values.flatten().sortedBy { it.at } to bad
    }

    /** What is left to pull, in order. */
    fun left(moved: Set<Lever>): List<Step> {
        if (startedAt != null) return remaining(plan).first
        prepare(moved)
        return plan.wrong(moved).map { Step(it, 0, it in moved) } + Step(Lever.WATER, 0) +
            plan.after.flatMap { (l, t) -> t.map { Step(l, it) } }.sortedBy { it.at }
    }

    companion object {
        /** From the two blocks where the water comes in, which are different on each of the four boards. */
        fun variant(top: Set<String>): Int? = when {
            "gold_block" in top && "terracotta" in top -> 0
            "emerald_block" in top && "quartz_block" in top -> 1
            "quartz_block" in top && "diamond_block" in top -> 2
            "gold_block" in top && "quartz_block" in top -> 3
            else -> null
        }

        /** The known answers of a board, first the one that ends before or the one with fewer pulls. */
        fun order(answers: List<Map<Lever, List<Int>>>, fast: Boolean): List<Map<Lever, List<Int>>> {
            fun pulls(a: Map<Lever, List<Int>>) = a.values.sumOf { it.size }
            fun end(a: Map<Lever, List<Int>>) = a.values.flatten().maxOrNull() ?: 0
            return answers.sortedWith(if (fast) compareBy(::end, ::pulls) else compareBy(::pulls, ::end))
        }

        private val levers = Lever.entries - Lever.WATER

        /** A pull this many ticks before its time is still that one. */
        private const val EARLY = 15
    }
}
