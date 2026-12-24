package dev.triplea.addons

import dev.triplea.addons.data.ActiveClock
import dev.triplea.addons.data.Prices
import dev.triplea.addons.data.ProfitEntry
import dev.triplea.addons.data.ProfitFilter
import dev.triplea.addons.data.ProfitPeriod
import dev.triplea.addons.data.ProfitStore
import dev.triplea.addons.data.ProfitTotals
import java.nio.file.Files
import java.nio.file.Path
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val MIN = 60_000L
private const val HOUR = 60 * MIN

private fun chest(floor: String?, coins: Long, vararg items: ProfitEntry.Item, key: Long? = null, usedKey: Boolean = key != null) = ProfitEntry().also {
    it.kind = "chest"; it.floor = floor; it.chest = "Bedrock"; it.coins = coins; it.key = usedKey; it.price = key; it.items = items.toMutableList()
}
private fun item(id: String, n: Int, price: Long?) = ProfitEntry.Item(id, id, n, price)
private fun reroll(floor: String, price: Long?) = ProfitEntry().also { it.kind = "reroll"; it.floor = floor; it.price = price }
private fun run(floor: String, ms: Long, done: Boolean = true) = ProfitEntry().also { it.kind = "run"; it.floor = floor; it.ms = ms; it.done = done }
private fun time(ms: Long) = ProfitEntry().also { it.kind = "time"; it.ms = ms }

class ProfitTotalsTest {

    private val log = listOf(
        run("M7", 6 * MIN), chest("M7", 2_000_000, item("RECOMB", 1, 9_900_000), item("ESSENCE_WITHER", 40, 2_000)),
        reroll("M7", 1_500_000), chest("M7", 1_000_000, item("BOOK", 1, 0), item("ESSENCE_WITHER", 10, 2_100), key = 400_000),
        run("F5", 4 * MIN, done = false), run("F5", 5 * MIN), chest("F5", 0, item("RECOMB", 1, 10_000_000)),
        time(20 * MIN),
    )

    @Test
    fun `profit takes off chests, feathers and keys`() {
        val t = ProfitTotals(log)
        assertEquals(9_900_000L + 10_000_000 + 80_000 + 21_000, t.revenue)
        assertEquals(3_000_000L, t.chestCoins); assertEquals(3, t.chests)
        assertEquals(1, t.kismets); assertEquals(1_500_000L, t.kismetCoins)
        assertEquals(1, t.keys); assertEquals(400_000L, t.keyCoins)
        assertEquals(t.revenue - 4_900_000, t.profit)
        assertEquals(2, t.runs)
        assertEquals(t.profit * 3, t.perHour())
        assertEquals(t.profit / 2, t.perRun())
        assertEquals(listOf("RECOMB", "ESSENCE_WITHER", "BOOK"), t.drops.map { it.id })
        assertEquals(50L, t.drops[1].count); assertEquals(101_000L, t.drops[1].value)
    }

    @Test
    fun `the graph has one step per chest and feather and ends at the profit`() {
        val t = ProfitTotals(log)
        assertEquals(listOf(7_980_000L, -1_500_000L, -1_379_000L, 10_000_000L), t.points.map { it.delta })
        assertEquals(t.profit, t.points.last().total)
        for (f in listOf(ProfitFilter(floor = "M7"), ProfitFilter(essence = false), ProfitFilter(kismets = false), ProfitFilter(keys = false))) {
            val part = ProfitTotals(log, f)
            assertEquals(part.profit, part.points.last().total)
        }
        assertEquals(3, ProfitTotals(log, ProfitFilter(kismets = false)).points.size)
        assertTrue(ProfitTotals(emptyList()).points.isEmpty())
    }

    @Test
    fun `one floor uses its run time`() {
        val t = ProfitTotals(log, ProfitFilter(floor = "F5"))
        assertEquals(10_000_000L, t.profit); assertEquals(1, t.runs); assertEquals(9 * MIN, t.ms)
        val all = listOf("M7", "F5").sumOf { ProfitTotals(log, ProfitFilter(floor = it)).profit }
        assertEquals(ProfitTotals(log).profit, all)
    }

    @Test
    fun `switches leave things out`() {
        val t = ProfitTotals(log, ProfitFilter(essence = false, kismets = false, keys = false, onlyRunTime = true))
        assertEquals(19_900_000L - 3_000_000, t.profit)
        assertEquals(0, t.kismets); assertEquals(0, t.keys); assertEquals(15 * MIN, t.ms)
    }

    @Test
    fun `prices that were missing are filled in later`() {
        val e = listOf(chest("M7", 0, item("HANDLE", 1, null), item("WEIRD", 2, null), usedKey = true), reroll("M7", null))
        val t = ProfitTotals(e) { mapOf("HANDLE" to 400L, ProfitTotals.KEY to 30L, ProfitTotals.KISMET to 70L)[it] }
        assertEquals(300L, t.profit); assertEquals(2L, t.unpriced)
    }

    @Test
    fun `no rates out of nothing`() {
        val t = ProfitTotals(listOf(chest("M7", 100)))
        assertNull(t.perHour()); assertNull(t.perRun()); assertEquals(-100L, t.profit)
        assertNull(ProfitTotals(listOf(time(59_000))).perHour())
        assertTrue(ProfitTotals(listOf(time(HOUR))).isEmpty)
    }
}

class ActiveClockTest {
    /** Ticks every 50 ms for [ms]; returns the new time. */
    private fun ActiveClock.play(from: Long, ms: Long, here: Boolean = true, busy: Boolean = false, input: Boolean = true): Long {
        var t = from
        while (t < from + ms) { t += 50; tick(t, here, busy, input) }
        return t
    }

    @Test
    fun `counts dungeons and warps but not other islands`() {
        val c = ActiveClock()
        var t = c.play(1_000_000, 10 * MIN)
        assertEquals((10 * MIN).toDouble(), c.pending.toDouble(), 100.0)
        t = c.play(t, 15_000, here = false) // warping
        t = c.play(t, 5 * MIN)
        assertEquals((15 * MIN + 15_000).toDouble(), c.pending.toDouble(), 200.0)
        t = c.play(t, 20 * MIN, here = false) // selling at the hub
        c.play(t, 1 * MIN)
        assertEquals((16 * MIN + 15_000).toDouble(), c.pending.toDouble(), 300.0)
    }

    @Test
    fun `stops when AFK in the lobby but not during a run`() {
        val c = ActiveClock()
        var t = c.play(1_000_000, 1 * MIN)
        t = c.play(t, 30 * MIN, input = false)
        assertFalse(c.active)
        assertEquals((3 * MIN).toDouble(), c.pending.toDouble(), 200.0)
        t = c.play(t, 1 * MIN)
        assertEquals((4 * MIN).toDouble(), c.pending.toDouble(), 300.0)
        c.play(t, 6 * MIN, busy = true, input = false)
        assertEquals((10 * MIN).toDouble(), c.pending.toDouble(), 400.0)
    }

    @Test
    fun `a suspended computer is not playing time`() {
        val c = ActiveClock()
        val t = c.play(1_000_000, 1 * MIN)
        c.play(t + 5 * HOUR, 1 * MIN)
        assertTrue(c.pending <= 2 * MIN)
        assertEquals(c.pending, c.pending.let { p -> c.take().also { assertEquals(p, it) } })
        assertEquals(0L, c.pending)
    }
}

class ProfitStoreTest {
    private lateinit var dir: Path
    private val file get() = dir.resolve("a").resolve("profit.jsonl")
    private var now = 1_790_000_000_000L
    private fun store() = ProfitStore(file) { now }

    @BeforeTest fun setUp() { dir = Files.createTempDirectory("profit") }
    @AfterTest fun tearDown() { dir.toFile().deleteRecursively() }

    @Test
    fun `everything is still there after a restart`() {
        val a = store()
        a.add(chest("M7", 2_000_000, ProfitEntry.Item("NECRON_HANDLE", "Necron's Handle ✪", 1, 400_000_000, 0xFFAA00), key = 390_000))
        now += MIN; a.add(reroll("M7", 1_500_000))
        now += MIN; a.add(run("M7", 6 * MIN))
        a.flush()
        val b = store()
        assertEquals(3, b.entries.size)
        assertEquals("Necron's Handle ✪", b.entries[0].items!![0].name)
        assertEquals(ProfitTotals(a.entries).profit, ProfitTotals(b.entries).profit)
        assertEquals(400_000_000L - 2_000_000 - 390_000 - 1_500_000, ProfitTotals(b.entries).profit)
        assertEquals(a.session, b.session)
    }

    @Test
    fun `a cut or broken line only loses itself`() {
        val a = store()
        a.add(run("M7", MIN)); a.flush()
        Files.writeString(file, Files.readString(file) + "not json\n\n{\"kind\":\"chest\",\"at\":17900")
        val b = store()
        assertEquals(1, b.entries.size)
        b.add(run("M6", MIN)); b.add(run("M5", MIN)); b.flush()
        assertEquals(listOf("M7", "M6", "M5"), store().entries.map { it.floor })
    }

    @Test
    fun `sessions`() {
        val s = store()
        s.add(run("M7", 6 * MIN))
        val first = s.session
        now += 50 * MIN; s.add(run("M7", 6 * MIN)); assertEquals(first, s.session)
        now += 2 * HOUR; s.closeOldSession(1000); assertEquals(0L, s.session)
        s.add(run("M7", 6 * MIN)); val second = s.session; assertNotEquals(first, second)
        // A long run after a short break is not a break
        now += 70 * MIN; s.add(time(65 * MIN)); assertEquals(second, s.session)
        now += MIN; s.newSession(); assertNotEquals(second, s.session)
        val totals = ProfitTotals(s.entries.filter { ProfitPeriod.SESSION.includes(it, s.session, now) })
        assertTrue(totals.isEmpty)
        s.flush()
        assertEquals(s.session, store().session)
        now += 3 * HOUR
        assertEquals(0L, store().session)
    }

    @Test
    fun `reset keeps the old file`() {
        val s = store()
        s.add(run("M7", MIN)); s.reset(); s.add(run("F1", MIN)); s.flush()
        assertEquals(listOf("F1"), store().entries.map { it.floor })
        assertEquals(2, Files.list(file.parent).use { it.count() })
    }

    @Test
    fun `days start at local midnight`() {
        val zone = ZoneId.of("Europe/Madrid")
        fun at(d: Int, h: Int, m: Int) = ZonedDateTime.of(2026, 12, d, h, m, 0, 0, zone).toInstant().toEpochMilli()
        val clock = at(22, 0, 37)
        fun inPeriod(p: ProfitPeriod, t: Long) = p.includes(ProfitEntry().also { it.at = t }, 0, clock, zone)
        assertTrue(inPeriod(ProfitPeriod.TODAY, at(22, 0, 1)))
        assertFalse(inPeriod(ProfitPeriod.TODAY, at(21, 23, 59)))
        assertTrue(inPeriod(ProfitPeriod.WEEK, at(16, 0, 0)))
        assertFalse(inPeriod(ProfitPeriod.WEEK, at(15, 23, 59)))
        assertTrue(inPeriod(ProfitPeriod.TOTAL, at(1, 0, 0)))
    }
}

class PricesTest {
    // Shape and numbers of the real answers (2026-12-21)
    private val bazaar = """{"success":true,"products":{
        "KISMET_FEATHER":{"product_id":"KISMET_FEATHER","sell_summary":[{"amount":5,"pricePerUnit":1479888.5,"orders":1},{"pricePerUnit":1479000}],"buy_summary":[{"pricePerUnit":1531122.3}],"quick_status":{}},
        "ENCHANTMENT_INFINITE_QUIVER_6":{"sell_summary":[],"buy_summary":[{"pricePerUnit":8.8}],"quick_status":{}},
        "ENCHANTMENT_ULTIMATE_LEGION_1":{"sell_summary":[{"pricePerUnit":2078244.3}],"buy_summary":[{"pricePerUnit":2149130.3}],"quick_status":{}}}}"""

    @Test
    fun `bazaar sides, books and pets`() {
        Prices.load(Prices.parseBazaar(bazaar), Prices.parseBins("""{"NECRON_HANDLE":408000000,"SPIRIT;4":3650000,"SPIRIT;3":1799999,"PET-LION-EPIC":5,"THUNDERLORD;7":9.9E7,"ENCHANTED_BOOK-ABSORB-1":12}"""))
        assertEquals(2_078_244L, Prices.price("ENCHANTMENT_ULTIMATE_LEGION_1"))
        assertEquals(0L, Prices.price("ENCHANTMENT_INFINITE_QUIVER_6"), "nobody buys it")
        assertEquals(1_531_122L, Prices.cost("KISMET_FEATHER"))
        assertEquals(408_000_000L, Prices.price("NECRON_HANDLE"))
        assertEquals(3_650_000L, Prices.price("PET-SPIRIT-LEGENDARY"))
        assertEquals(1_799_999L, Prices.price("PET-SPIRIT-EPIC"))
        assertEquals(5L, Prices.price("PET-LION-EPIC"))
        assertEquals(99_000_000L, Prices.price("ENCHANTMENT_THUNDERLORD_7"))
        assertEquals(12L, Prices.price("ENCHANTMENT_ABSORB_1"))
        assertNull(Prices.price("NOT_A_THING")); assertNull(Prices.price(""))
    }
}
