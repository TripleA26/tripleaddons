package dev.triplea.addons.dungeon.puzzle

/** What each of the three says tells if his chest is the good one. */
class ThreeWeirdos {

    enum class Verdict { UNKNOWN, WRONG, RIGHT }

    val chests = Array(3) { Verdict.UNKNOWN }

    fun heard(who: Int, text: String): Boolean {
        val v = judge(text) ?: return false
        chests[who] = v
        // Only one has the reward
        if (v == Verdict.RIGHT) for (i in 0..2) if (i != who) chests[i] = Verdict.WRONG
        if (chests.count { it == Verdict.WRONG } == 2) chests.indexOf(Verdict.UNKNOWN).let { if (it >= 0) chests[it] = Verdict.RIGHT }
        return true
    }

    val right: Int? get() = chests.indexOf(Verdict.RIGHT).takeIf { it >= 0 }

    companion object {
        private val RIGHT = listOf(
            "the reward is not in my chest!",
            "at least one of them is lying, and the reward is not in \\w+'s chest",
            "my chest doesn't have the reward\\. we are all telling the truth",
            "my chest has the reward and i'm telling the truth",
            "the reward isn't in any of our chests",
            "both of them are telling the truth\\. also, \\w+ has the reward in their chest",
        ).map { Regex("$it[.!]?") }

        private val WRONG = listOf(
            "one of us is telling the truth",
            "they are both telling the truth\\. the reward isn't in \\w+'s chest",
            "we are all telling the truth",
            "\\w+ is telling the truth and the reward is in his chest",
            "my chest doesn't have the reward\\. at least one of the others is telling the truth",
            "one of the others is lying",
            "they are both telling the truth, the reward is in \\w+'s chest",
            "they are both lying, the reward is in my chest",
            "the reward is in my chest",
            "the reward is not in my chest\\. they are both lying",
            "\\w+ is telling the truth",
            "my chest has the reward",
        ).map { Regex("$it[.!]?") }

        fun judge(text: String): Verdict? {
            val t = text.trim().lowercase()
            return when {
                RIGHT.any { it.matches(t) } -> Verdict.RIGHT
                WRONG.any { it.matches(t) } -> Verdict.WRONG
                else -> null
            }
        }
    }
}
