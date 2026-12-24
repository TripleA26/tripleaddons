package dev.triplea.addons.util

import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import kotlin.math.exp
import kotlin.math.min

/**
 * Counts the ticks of the server from their arrival times. Everything takes the time as an argument, so it can be
 * tested without the game.
 */
class TickMeter {

    /** Ticks since the game started. */
    var total = 0L
        private set

    private var lastAt = -1L

    /** Smooth position on the tick line: ticks arrive in small bunches, and a countdown must not jump with them. */
    private var smooth = 0.0
    private var smoothAt = 0L

    /** Ticks the server may have done since the last one counted. */
    private var credit = 0.0
    private var creditAt = 0L

    /** Packets that weren't a tick. */
    var extra = 0L
        private set

    private val recent = ArrayDeque<Long>()
    private var watchedSince = 0L

    /** The server has sent ticks in this world. */
    val live: Boolean get() = lastAt >= 0

    fun reset() {
        lastAt = -1L
        recent.clear()
    }

    /**
     * A packet that marks a tick arrived. Hypixel sends some more than one per tick, and a server never does more than
     * 20 ticks per second except to catch up after it stopped, so the ones that don't fit in the time are not ticks.
     * Returns whether this one is.
     */
    fun tick(now: Long): Boolean {
        if (!live) credit = 1.0 else {
            val passed = now - creditAt
            if (credit > 1) credit = 1 + (credit - 1) * exp(-passed / CATCH_UP_MS)
            credit = min(credit + passed / 50.0, MAX_CREDIT)
        }
        creditAt = now
        if (credit < 0.6) {
            lastAt = now
            extra++
            return false
        }
        credit--
        if (!live) watchedSince = now
        val expected = total + ahead(now)
        total++
        val error = total - expected
        smooth = if (!live || error > SNAP) total.toDouble() else expected + error * (if (error > 0) 0.2 else 0.05) // a tick can be late, never early
        smoothAt = now
        lastAt = now
        recent.addLast(now)
        while (recent.first() < now - WINDOW_MS) recent.removeFirst()
        return true
    }

    /** Time since the last tick, 0 when the server isn't being followed. */
    fun silentMs(now: Long): Long = if (live) (now - lastAt).coerceAtLeast(0) else 0

    /** The game itself froze: the ticks were waiting on this side, so that time is not the server's. */
    fun forgive(now: Long) {
        if (live) lastAt = now
    }

    /** Ticks to add to [total] to know where the server is right now. Stops growing when the server goes quiet. */
    fun ahead(now: Long): Double =
        if (!live) 0.0 else (smooth + (now - smoothAt) / 50.0 - total).coerceIn(-SNAP, MAX_AHEAD)

    /** Ticks per second in the last seconds, or null while there isn't enough to tell. */
    fun tps(now: Long): Double? {
        if (!live) return null
        val span = (now - watchedSince).coerceAtMost(WINDOW_MS)
        if (span < 2_000) return null
        return (recent.count { it > now - span } * 1000.0 / span).coerceAtMost(20.0)
    }

    private companion object {
        const val WINDOW_MS = 5_000L
        const val MAX_AHEAD = 3.0
        /** How long after a stop the server can still be catching up. */
        const val CATCH_UP_MS = 500.0
        const val MAX_CREDIT = 200.0
        const val SNAP = 6.0
    }
}

/**
 * The clock of the server. Hypixel sends a ping packet on every tick, so countdowns that use it slow down, stop and
 * catch up together with the server. Where there are no ping packets (single player) it counts client ticks.
 */
object ServerClock {

    /** From this long without a tick, the blood and dragon countdowns say that the server is lagging. */
    const val STALL_MS = 350L

    /** After this long it isn't lag: the connection is gone or this place doesn't send ticks. */
    private const val GIVE_UP_MS = 30_000L

    private const val CLIENT_FREEZE_MS = 200L

    val meter = TickMeter()

    /** For timers that repeat for a long time. */
    val world = WorldTicks()

    private val listeners = ArrayList<() -> Unit>()
    private val stalls = ArrayList<(Long) -> Unit>()
    private var ticksInWorld = 0
    private var lastClientTick = 0L

    fun init() {
        Events.on<WorldChangeEvent> { meter.reset(); world.reset(); ticksInWorld = 0 }
        Events.on<TickEvent> { onClientTick() }
    }

    /** Runs on every tick of the server, on the client thread. */
    fun onTick(run: () -> Unit) { listeners.add(run) }

    /** Runs when the server comes back, with how long it was silent in ms. */
    fun onStallEnd(run: (Long) -> Unit) { stalls.add(run) }

    /** The first packets of a run, for the log: when they come and with which number. */
    private val sample = StringBuilder()
    private var sampleLeft = 0
    private var sampleAt = 0L

    fun startSample() { sample.clear(); sampleLeft = 80; sampleAt = now() }
    fun sample(): String = sample.toString().trim()

    /** Called from MixinClientCommonPacketListener with every ping packet. */
    @JvmStatic
    fun onPing(id: Int) {
        val now = now()
        val silent = meter.silentMs(now)
        val tick = meter.tick(now)
        if (sampleLeft > 0) {
            sampleLeft--
            sample.append(' ').append(now - sampleAt).append(if (tick) ":" else "x").append(id)
            sampleAt = now
        }
        if (silent in STALL_MS until GIVE_UP_MS) stalls.forEach { guarded { it(silent) } }
        if (tick) fire()
    }

    private fun onClientTick() {
        val now = now()
        if (lastClientTick > 0 && now - lastClientTick > CLIENT_FREEZE_MS) meter.forgive(now)
        lastClientTick = now
        // Only where the server has never sent a tick: doing it during lag would run ahead of the server
        if (!meter.live && ++ticksInWorld > 40) fire()
    }

    private fun fire() {
        world.tick()
        listeners.forEach { guarded(it) }
    }

    /** Called from MixinClientPacketListener with the time of the world. */
    @JvmStatic
    fun onWorldTime(time: Long) = world.sync(time)

    /** Where the server is now, in ticks. Only the difference between two of them means something. */
    fun time(): Double = world.count + ahead()

    private inline fun guarded(run: () -> Unit) {
        try {
            run()
        } catch (t: Throwable) {
            System.err.println("[TripleAddons] Server tick: $t")
        }
    }

    /** How long the server has been silent, or 0 if it's fine. */
    fun stalledMs(from: Long = STALL_MS): Long = meter.silentMs(now()).takeIf { it in from until GIVE_UP_MS } ?: 0

    fun ahead(): Double = meter.ahead(now())
    fun tps(): Double? = meter.tps(now())
    fun now(): Long = System.nanoTime() / 1_000_000
}
