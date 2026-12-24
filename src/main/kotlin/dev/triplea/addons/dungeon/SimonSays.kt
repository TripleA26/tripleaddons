package dev.triplea.addons.dungeon

/**
 * F7 / M7 terminals, first device: which buttons to press and in what order, from the lanterns that light up. It shows
 * the whole order again on each stage. The 16 places of the wall go from 0 to 15.
 */
class SimonSays {

    /** Everything that lit up in this stage. */
    private val shown = ArrayList<Int>()

    /** The buttons of this stage, in order. */
    var order: List<Int> = emptyList()
        private set

    /** How many of [order] are already pressed. */
    var pressed = 0
        private set

    /** The buttons are on the wall. */
    var ready = false
        private set

    /** No stage has got to the buttons since the start. */
    private var first = true
    private var running = false
    private var quietSince = -1.0
    private var startedAt = -1.0

    val left: List<Int> get() = order.drop(pressed)

    fun reset() {
        shown.clear()
        order = emptyList()
        pressed = 0
        ready = false
        first = true
        running = false
        quietSince = -1.0
        startedAt = -1.0
    }

    /** Somebody pressed the start button. The extra clicks of a skip come after the first lanterns, which still count. */
    fun start(now: Double) {
        if (startedAt >= 0 && now - startedAt < START_TICKS && !ready) return
        reset()
        startedAt = now
    }

    /** The order seen in this stage has the extra lantern of a skipped start. */
    val skippedStart: Boolean get() = skipped() && order.size < shown.size

    /**
     * A place lit up. Starting with extra clicks skips a stage: three lanterns come before there is any button, and the
     * first one isn't part of the order. [skip] says whether to expect that.
     */
    fun lantern(place: Int, skip: Boolean) {
        if (ready) {
            ready = false
            first = false
            shown.clear()
        }
        running = true
        quietSince = -1.0
        if (place in shown) return
        shown.add(place)
        pressed = 0
        order = if (skip && skipped()) shown.takeLast(2) else shown.toList()
    }

    private fun skipped() = first && shown.size >= 3

    fun buttons(up: Boolean, now: Double) {
        if (up) {
            quietSince = -1.0
            if (shown.isNotEmpty()) ready = true
        } else if (ready && quietSince < 0) quietSince = now
    }

    /** You clicked a button. Only the right one counts: the server says what happens with the others. */
    fun clicked(place: Int) {
        if (ready && !startsAt(place) && order.getOrNull(pressed) == place) pressed++
    }

    /** The server says that a button went in, whoever pressed it. */
    fun wentIn(place: Int) {
        if (!ready || startsAt(place)) return
        val i = order.indexOf(place)
        if (i >= pressed) pressed = i + 1
    }

    /** After a skip, the first button pressed tells where the order really starts. */
    private fun startsAt(place: Int): Boolean {
        val i = shown.indexOf(place)
        if (!skipped() || pressed > 0 || i !in 0..shown.size - 2) return false
        order = shown.drop(i)
        pressed = 1
        return true
    }

    /** True once when the buttons went away and nothing lit up again: somebody failed. */
    fun broke(now: Double): Boolean {
        if (!running || quietSince < 0 || now - quietSince < QUIET_TICKS) return false
        reset()
        return true
    }

    companion object {
        /** Between two stages it takes less than this. */
        const val QUIET_TICKS = 20.0

        /** The clicks of a skip fit in 9 ticks. The rest is for the ping. */
        const val START_TICKS = 20.0
    }
}
