package dev.triplea.addons.dungeon

/**
 * F7 / M7 terminals: which of the three gates between the sections is still up, from the chat. Each section ends when
 * everything in it is done and its gate is gone. A gate that nobody destroys opens [OPEN_TICKS] later.
 */
class SectionGates {

    /** From 1 to 4, or 0 when it isn't the terminals. The last section has no gate. */
    var section = 0
        private set

    /** Gates that are gone, in order. One can be destroyed before its section starts. */
    var gone = 0
        private set

    private var count = 0
    private var total = 0
    private var doneAt = -1.0

    /** Number of the gate to destroy, or 0 when there is none. */
    val standing: Int get() = if (section in 1..GATES && gone < section) section else 0

    fun reset() {
        section = 0
        gone = 0
        next()
    }

    private fun next() {
        count = 0
        total = 0
        doneAt = -1.0
    }

    private fun advance() {
        gone = maxOf(gone, section)
        section++
        next()
    }

    /** A line of chat at [now], in ticks. Returns the number of the gate when it says that one was destroyed. */
    fun chat(line: String, now: Double): Int {
        when (line) {
            START -> { reset(); section = 1 }
            END -> reset()
            DESTROYED -> if (section in 1..GATES && gone < GATES) {
                gone++
                val gate = gone
                if (doneAt >= 0 && gone >= section) advance()
                return gate
            }
            else -> if (section > 0) action.matchEntire(line)?.let { progress(it.groupValues[1].toInt(), it.groupValues[2].toInt(), now) }
        }
        return 0
    }

    private fun progress(n: Int, of: Int, now: Double) {
        // The count started again: the gate opened a bit before the time we expected
        if (section <= GATES && (n < count || (total > 0 && of != total))) advance()
        count = n
        total = of
        if (n < of || section > GATES || doneAt >= 0) return
        doneAt = now
        if (gone >= section) advance()
    }

    fun tick(now: Double) {
        if (doneAt >= 0 && now - doneAt >= OPEN_TICKS) advance()
    }

    companion object {
        const val GATES = 3
        const val OPEN_TICKS = 100.0
        const val START = "[BOSS] Goldor: Who dares trespass into my domain?"
        const val END = "The Core entrance is opening!"
        const val DESTROYED = "The gate has been destroyed!"
        private val action = Regex("^.+ (?:activated|completed) a (?:terminal|device|lever)! \\((\\d+)/(\\d+)\\)$")

        /**
         * The box (x1, y1, z1, x2, y2, z2) around the biggest group of touching blocks, or null when it is too small
         * to be a gate. Used on the blocks that went away when a gate was destroyed.
         */
        fun box(blocks: Collection<Triple<Int, Int, Int>>, least: Int = 12): List<Int>? {
            val left = HashSet(blocks)
            var best: List<Triple<Int, Int, Int>> = emptyList()
            while (left.isNotEmpty()) {
                val group = arrayListOf(left.first().also(left::remove))
                var i = 0
                while (i < group.size) {
                    val (x, y, z) = group[i++]
                    for (dx in -1..1) for (dy in -1..1) for (dz in -1..1) {
                        val p = Triple(x + dx, y + dy, z + dz)
                        if (left.remove(p)) group.add(p)
                    }
                }
                if (group.size > best.size) best = group
            }
            if (best.size < least) return null
            return listOf(
                best.minOf { it.first }, best.minOf { it.second }, best.minOf { it.third },
                best.maxOf { it.first }, best.maxOf { it.second }, best.maxOf { it.third },
            )
        }
    }
}
