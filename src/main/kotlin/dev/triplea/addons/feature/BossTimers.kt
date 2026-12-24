package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.BossTicks
import dev.triplea.addons.dungeon.BossTicks.Timer
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.RunEndEvent
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.ServerClock
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import java.util.Locale
import kotlin.math.ceil

/** F7 / M7: when the next thing of each boss happens, counted in server ticks. Only on your screen. */
object BossTimers {

    private val d get() = AddonsConfig.data
    private val ticks = BossTicks()
    private var pillarRunning = false

    fun init() {
        Events.on<WorldChangeEvent> { reset() }
        Events.on<RunEndEvent> { reset() }
        Events.on<ChatEvent> {
            if (DungeonState.inDungeon && DungeonState.floor == 7) ticks.chat(it.text, ServerClock.time(), d.timerPillarTicks)
        }
        Events.on<TickEvent> { pillarSound() }
        HUDS.forEach(HudManager::register)
    }

    private fun reset() {
        ticks.reset()
        pillarRunning = false
    }

    private fun pillarSound() {
        val left = left(Timer.PILLAR)
        if (left == null && pillarRunning && on(Timer.PILLAR) && d.timerPillarSound && !ticksStopped()) DungeonQol.playSound(1, 100)
        pillarRunning = left != null
    }

    /** Storm died before the time of the pillar. */
    private fun ticksStopped() = left(Timer.PAD) == null

    fun left(t: Timer): Double? = ticks.left(t, ServerClock.time())
    fun length(t: Timer): Int = ticks.length(t)

    fun on(t: Timer): Boolean = d.bossTimers && when (t) {
        Timer.PAD -> d.timerPad
        Timer.LIGHTNING -> d.timerLightning
        Timer.PILLAR -> d.timerPillar
        Timer.TERMINALS -> d.timerTerminals
        Timer.GOLDOR -> d.timerGoldor
        Timer.NECRON -> d.timerNecron
    }

    /** Ticks as you want to read them. */
    fun format(left: Double): String = when {
        d.timerInTicks -> ceil(left).toInt().toString()
        left >= 200 -> String.format(Locale.ROOT, "%.1f", left / 20)
        else -> String.format(Locale.ROOT, "%.2f", left / 20)
    }

    val HUDS = listOf(
        TimerHud("boss_countdown", "Boss countdown", 0.38f, listOf(Timer.TERMINALS to 40.0, Timer.NECRON to 33.0)),
        TimerHud("storm_pad", "Storm pad", 0.55f, listOf(Timer.PAD to 13.0)),
        TimerHud("storm_timers", "Storm", 0.68f, listOf(Timer.LIGHTNING to 310.0, Timer.PILLAR to 34.0)),
        TimerHud("goldor_tick", "Goldor", 0.55f, listOf(Timer.GOLDOR to 42.0)),
    )

    /** `/ta ticks` */
    fun debug(): List<String> = listOf(
        "Boss timers: on=${d.bossTimers} F7=${DungeonState.floor == 7} boss=${DungeonState.inBoss} running=" +
            Timer.entries.mapNotNull { t -> left(t)?.let { "${t.label} ${ceil(it).toInt()}" } },
        "clock: tick=${ServerClock.world.count} world time agreed ${ServerClock.world.agreed} times, ${ServerClock.world.corrected} ticks corrected, ${ServerClock.meter.extra} extra packets",
    )
}

/** One or more timers, each with a thin bar that empties. [timers] come with the time shown in the HUD editor. */
class TimerHud(id: String, name: String, y: Float, private val timers: List<Pair<Timer, Double>>) : HudElement(id, name, 0.5f, y) {

    override val centerAnchored: Boolean get() = true
    override val background: Boolean get() = false
    override val defaultScale: Float get() = 1.5f

    private fun enabled() = timers.filter { BossTimers.on(it.first) }

    override fun isEnabled() = enabled().isNotEmpty()
    override fun shouldShow() = enabled().any { BossTimers.left(it.first) != null }

    private fun rows(): List<Pair<Timer, Double>> {
        val real = enabled().mapNotNull { (t, _) -> BossTimers.left(t)?.let { t to it } }
        return real.ifEmpty { enabled().take(2) }
    }

    private fun name(t: Timer) = if (AddonsConfig.data.timerNames) t.label + " " else ""

    override fun lines(example: Boolean) = (if (example) enabled().take(2) else rows()).map { (t, left) -> name(t) + BossTimers.format(left) }

    private val rowH get() = if (AddonsConfig.data.timerBars) 13f else LINE

    override fun bounds(lines: List<String>, screenW: Int, screenH: Int): FloatArray {
        val b = super.bounds(lines, screenW, screenH)
        b[3] = b[1] + (rowH * lines.size.coerceAtLeast(1) + PAD * 2 - 1) * pos.scale
        return b
    }

    override fun draw(ctx: GuiGraphicsExtractor, lines: List<String>, screenW: Int, screenH: Int) {
        val data = AddonsConfig.data
        val font = Minecraft.getInstance().font
        val s = pos.scale
        val b = bounds(lines, screenW, screenH)
        val inner = ((b[2] - b[0]) / s - PAD * 2).toInt()
        ctx.pose().pushMatrix()
        ctx.pose().translate(b[0] + PAD * s, b[1] + PAD * s)
        ctx.pose().scale(s, s)
        rows().take(lines.size).forEachIndexed { i, (t, left) ->
            val y = (i * rowH).toInt()
            val part = (left / BossTimers.length(t)).coerceIn(0.0, 1.0).toFloat()
            val color = 0xFF000000.toInt() or ((if (part <= 1 / 3f) data.timerSoonColor else data.timerColor) and 0xFFFFFF)
            val label = name(t)
            val time = BossTimers.format(left)
            val x = (inner - font.width(label + time)) / 2
            ctx.text(font, label, x, y, 0xFFB4B7C0.toInt(), true)
            ctx.text(font, time, x + font.width(label), y, color, true)
            if (data.timerBars) {
                ctx.fill(0, y + 9, inner, y + 10, 0x80000000.toInt())
                // Moves smoothly: whole pixels would jump on a bar this short
                ctx.pose().pushMatrix()
                ctx.pose().translate(0f, y + 9f)
                ctx.pose().scale(part, 1f)
                ctx.fill(0, 0, inner, 1, color)
                ctx.pose().popMatrix()
            }
        }
        ctx.pose().popMatrix()
    }
}
