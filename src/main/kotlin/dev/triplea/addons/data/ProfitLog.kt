package dev.triplea.addons.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * One line of the profit log. Plain fields with defaults so Gson can read files of older or newer versions.
 * Prices are saved as they were at that moment: what you earned last month doesn't change with today's market.
 */
class ProfitEntry {
    /** "chest", "reroll", "run", "time" or "session" (a session started by hand). */
    var kind: String = ""

    /** When it happened (epoch millis). */
    var at: Long = 0L

    /** Session it belongs to: the time that session started. */
    var session: Long = 0L

    /** "F7", "M5"... null if unknown. */
    var floor: String? = null

    // chest
    var chest: String? = null
    var coins: Long = 0L
    var key: Boolean = false
    var items: MutableList<Item>? = null

    /** Price of the feather (reroll) or the chest key (chest). null = there was no price yet. */
    var price: Long? = null

    /** Length of the run, or active time. */
    var ms: Long = 0L

    /** The run was completed. */
    var done: Boolean = false

    class Item(
        var id: String = "",
        var name: String = "",
        var count: Int = 1,
        /** Price of one. null = no price known then. */
        var price: Long? = null,
        var color: Int = -1,
    )
}

/** What to leave out of the numbers. */
class ProfitFilter(
    val floor: String? = null,
    val essence: Boolean = true,
    val kismets: Boolean = true,
    val keys: Boolean = true,
    /** true = only the time inside runs, false = also the time between them. */
    val onlyRunTime: Boolean = false,
)

enum class ProfitPeriod(val label: String) {
    SESSION("Session"), TODAY("Today"), WEEK("7 days"), TOTAL("Total");

    fun includes(e: ProfitEntry, session: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean = when (this) {
        SESSION -> e.session == session
        TODAY -> e.at >= startOfDay(now, zone, 0)
        WEEK -> e.at >= startOfDay(now, zone, 6)
        TOTAL -> true
    }

    private fun startOfDay(now: Long, zone: ZoneId, daysBack: Long): Long =
        LocalDate.ofInstant(Instant.ofEpochMilli(now), zone).minusDays(daysBack).atStartOfDay(zone).toInstant().toEpochMilli()
}

/** The numbers of a set of entries. */
class ProfitTotals(entries: Iterable<ProfitEntry>, val filter: ProfitFilter = ProfitFilter(), livePrice: (String) -> Long? = { null }) {

    class Drop(val id: String, val name: String, val color: Int) {
        var count = 0L
        var value = 0L
        /** How many of them have no price at all. */
        var unpriced = 0L
    }

    /** A chest or a reroll: what it changed and the profit after it. */
    class Point(val entry: ProfitEntry, val delta: Long, val total: Long)

    /** Oldest first. */
    val points: List<Point>

    /** Completed runs. */
    var runs = 0
        private set
    var chests = 0
        private set
    var chestCoins = 0L
        private set
    var kismets = 0
        private set
    var kismetCoins = 0L
        private set
    var keys = 0
        private set
    var keyCoins = 0L
        private set

    /** Time that counts for the profit per hour. */
    var ms = 0L
        private set

    /** Best first. */
    val drops: List<Drop>

    init {
        val byId = LinkedHashMap<String, Drop>()
        val steps = ArrayList<Point>()
        fun step(e: ProfitEntry, delta: Long) = steps.add(Point(e, delta, (steps.lastOrNull()?.total ?: 0L) + delta))
        for (e in entries) {
            if (filter.floor != null && e.floor != filter.floor) continue
            when (e.kind) {
                "chest" -> {
                    chests++
                    chestCoins += e.coins
                    var delta = -e.coins
                    if (e.key && filter.keys) {
                        val price = e.price ?: livePrice(KEY) ?: 0L
                        keys++
                        keyCoins += price
                        delta -= price
                    }
                    for (item in e.items.orEmpty()) {
                        if (!filter.essence && item.id.startsWith("ESSENCE_")) continue
                        val d = byId.getOrPut(item.id) { Drop(item.id, item.name, item.color) }
                        d.count += item.count
                        val price = item.price ?: livePrice(item.id)
                        if (price == null) d.unpriced += item.count else {
                            d.value += price * item.count
                            delta += price * item.count
                        }
                    }
                    step(e, delta)
                }
                "reroll" -> if (filter.kismets) {
                    val price = e.price ?: livePrice(KISMET) ?: 0L
                    kismets++
                    kismetCoins += price
                    step(e, -price)
                }
                "run" -> {
                    if (e.done) runs++
                    // The time between runs has no floor, so one floor alone always uses its run time
                    if (filter.onlyRunTime || filter.floor != null) ms += e.ms
                }
                "time" -> if (!filter.onlyRunTime && filter.floor == null) ms += e.ms
            }
        }
        points = steps
        drops = byId.values.sortedWith(compareByDescending<Drop> { it.value }.thenByDescending { it.count })
    }

    val revenue: Long = drops.sumOf { it.value }
    val spent: Long get() = chestCoins + kismetCoins + keyCoins
    val profit: Long get() = revenue - spent
    val unpriced: Long = drops.sumOf { it.unpriced }
    val isEmpty: Boolean get() = runs == 0 && chests == 0 && kismets == 0

    /** null in the first minute: the number would jump all over the place. [extraMs] = time not saved yet. */
    fun perHour(extraMs: Long = 0L): Long? = (ms + extraMs).takeIf { it >= 60_000L }?.let { (profit * 3_600_000.0 / it).toLong() }
    fun perRun(): Long? = if (runs > 0) profit / runs else null

    companion object {
        const val KISMET = "KISMET_FEATHER"
        const val KEY = "DUNGEON_CHEST_KEY"
    }
}

/**
 * Counts the time you spend doing dungeons. It keeps counting through a warp (you are nowhere for a few seconds) and
 * stops when you go somewhere else or stay still for too long outside a run.
 */
class ActiveClock(private val afkMs: Long = 120_000L, private val gapMs: Long = 60_000L) {

    /** Time counted and not taken yet. */
    var pending = 0L
        private set

    private var lastSeen = 0L
    private var lastInput = 0L

    /** Counting right now. */
    var active = false
        private set

    /**
     * [here] = in a dungeon or the Dungeon Hub, [busy] = in a run (waiting there is still part of the run),
     * [input] = you moved, looked around or have a menu open.
     */
    fun tick(now: Long, here: Boolean, busy: Boolean, input: Boolean) {
        active = false
        if (!here) return
        if (busy || input || lastInput == 0L) lastInput = now
        if (now - lastInput > afkMs) {
            lastSeen = 0L // coming back doesn't count the time you were away
            return
        }
        val passed = now - lastSeen
        if (lastSeen != 0L && passed in 1..gapMs) pending += passed
        lastSeen = now
        active = true
    }

    fun take(): Long = pending.also { pending = 0L }
}
