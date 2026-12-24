package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.RunStartEvent
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.Keybinds
import dev.triplea.addons.util.Party
import net.minecraft.client.gui.screens.ChatScreen

/**
 * Starts the same floor again some seconds after a run ends, for the party leader. Off unless you turn it on. The
 * countdown is on the screen and can be cancelled, and it waits while you have a chest open.
 */
object AutoRequeue : HudElement("requeue", "Requeue", 0.5f, 0.35f) {

    const val MAX_SECONDS = 60
    private const val MORE_SECONDS = 10

    /** Ticks left, -1 when there is no countdown. */
    private var left = -1
    private var waiting = false

    /** Someone left the party since the run started. */
    private var someoneLeft = false
    private var lastSentAt = 0L

    fun init() {
        HudManager.register(this)
        Events.on<RunStartEvent> { someoneLeft = false }
        Events.on<ChatEvent> { if (DungeonRun.isRunEnd(it.text)) onRunEnd() }
        Events.on<TickEvent> { onTick(it) }
        Events.on<WorldChangeEvent> { left = -1 }
        Party.onLeave {
            someoneLeft = true
            if (AddonsConfig.data.requeueFullParty) cancel("someone left the party")
        }
    }

    private fun onRunEnd() {
        val d = AddonsConfig.data
        if (!d.autoRequeue || left >= 0 || !Party.mayLead()) return
        if (ChatCommands.downtimeAsked) return
        if (d.requeueFullParty && someoneLeft) {
            Chat.info("No requeue: someone left the party during the run")
            return
        }
        left = d.requeueDelay.coerceIn(1, MAX_SECONDS) * 20
        Chat.clickable(
            "Requeue in §f${d.requeueDelay}s§7. ",
            Chat.Button("§c[Cancel]", "/ta requeue cancel", "§7Stay here this time"),
            Chat.Button("§a[+$MORE_SECONDS s]", "/ta requeue wait", "§7Wait a bit more this time"),
        )
    }

    private fun onTick(e: TickEvent) {
        while (Keybinds.requeue.consumeClick()) if (left >= 0) cancel("you cancelled it") else now()
        if (left < 0) return
        val screen = e.mc.gui.screen()
        waiting = AddonsConfig.data.requeueWaitMenus && screen != null && screen !is ChatScreen
        if (waiting) return
        if (--left > 0) return
        left = -1
        if (AddonsConfig.data.autoRequeue && Party.mayLead()) now()
    }

    /** Requeues right away: the key, `/ta requeue` and the end of the countdown. */
    fun now() {
        left = -1
        val time = System.currentTimeMillis()
        if (time - lastSentAt < 3_000) return
        if (!Party.mayLead()) return Chat.error("Only the party leader can requeue.")
        lastSentAt = time
        Chat.sendCommand("instancerequeue")
    }

    /** More time, only for this countdown. */
    fun waitMore() {
        if (left < 0) return Chat.info("There is no requeue to delay")
        left += MORE_SECONDS * 20
        Chat.info("Requeue in §f${(left + 19) / 20}s")
    }

    /** Stops the countdown, if there is one. */
    fun cancel(why: String) {
        if (left < 0) return
        left = -1
        Chat.info("Requeue cancelled: $why")
    }

    override val centerAnchored: Boolean get() = true
    override fun isEnabled() = AddonsConfig.data.autoRequeue
    override fun shouldShow() = isEnabled() && left >= 0

    override fun lines(example: Boolean): List<String> {
        val seconds = if (example && left < 0) 5 else (left + 19) / 20
        val first = if (waiting && !example) "§eRequeue when you close this" else "§fRequeue in §a${seconds}s"
        return if (Keybinds.requeue.isUnbound) listOf(first) else listOf(first, "§7${Keybinds.keyName(Keybinds.requeue)} to cancel")
    }
}
