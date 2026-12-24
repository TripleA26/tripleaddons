package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.RunEndEvent
import dev.triplea.addons.event.RunStartEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.ServerClock
import java.util.Locale

/**
 * Shows when the server stops answering and for how long, and at the end of a run how much time its lag took.
 * It only looks at when the server's ticks arrive; nothing is sent.
 */
object LagMeter : HudElement("lag", "Server lag", 0.5f, 0.2f) {

    private const val BACK_MS = 1_500L

    private var backAt = 0L
    private var backAfter = 0L
    private var runFrom = -1L
    private var runTicks = 0L
    private var runExtra = 0L

    fun init() {
        HudManager.register(this)
        ServerClock.onStallEnd { onBack(it) }
        Events.on<WorldChangeEvent> { runFrom = -1; backAfter = 0 }
        Events.on<RunStartEvent> { runFrom = ServerClock.now(); runTicks = ServerClock.meter.total; runExtra = ServerClock.meter.extra; ServerClock.startSample() }
        Events.on<RunEndEvent> { onRunEnd() }
    }

    private fun onBack(silent: Long) {
        if (DungeonState.inDungeon) println("[TripleAddons] lag: the server stopped for $silent ms")
        if (silent < AddonsConfig.data.lagAfterMs) return
        backAt = ServerClock.now()
        backAfter = silent
    }

    private fun onRunEnd() {
        val from = runFrom
        runFrom = -1
        if (from < 0 || !ServerClock.meter.live) return
        val real = ServerClock.now() - from
        val ticks = ServerClock.meter.total - runTicks
        val lost = real - ticks * 50
        println("[TripleAddons] lag: run of $real ms with $ticks ticks, $lost ms lost, ${ServerClock.meter.extra - runExtra} extra packets")
        println("[TripleAddons] lag: world time agreed ${ServerClock.world.agreed} times, ${ServerClock.world.corrected} ticks corrected")
        println("[TripleAddons] lag: first packets ${ServerClock.sample()}")
        if (AddonsConfig.data.lagSummary && lost >= 1_000) Chat.info("Server lag cost this run §f${secs(lost)}")
    }

    private fun secs(ms: Long) = String.format(Locale.ROOT, "%.1fs", ms / 1000f)

    override val centerAnchored: Boolean get() = true
    override fun isEnabled() = AddonsConfig.data.lagHud
    override fun shouldShow() = isEnabled() && ServerClock.meter.live && lines(false).isNotEmpty()

    override fun lines(example: Boolean): List<String> {
        val lag = if (example) 1_200L else ServerClock.stalledMs(AddonsConfig.data.lagAfterMs.toLong())
        return when {
            lag > 0 -> listOf("§cServer lag §f${secs(lag)}")
            backAfter > 0 && ServerClock.now() - backAt < BACK_MS -> listOf("§aServer back §7after ${secs(backAfter)}")
            AddonsConfig.data.lagAlways -> ServerClock.tps()?.let { listOf(tpsLine(it)) } ?: emptyList()
            else -> emptyList()
        }
    }

    private fun tpsLine(tps: Double): String {
        val color = if (tps >= 19) "§a" else if (tps >= 16) "§e" else "§c"
        return "§7TPS $color${String.format(Locale.ROOT, "%.1f", tps)}"
    }
}
