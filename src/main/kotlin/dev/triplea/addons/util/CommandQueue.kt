package dev.triplea.addons.util

import dev.triplea.addons.config.AddonsConfig
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.minecraft.client.Minecraft

/**
 * Commands the features want to send (`pc ...`, `party kick ...`). They go out one at a time with a small
 * pause between them (kickDelayTicks) so the server never sees a burst, and each one can ask to wait a bit first.
 */
object CommandQueue {

    private class Entry(val command: String, val dueTick: Long)

    private val entries = ArrayList<Entry>()
    private var tick = 0L
    private var cooldownTicks = 0

    fun init() {
        ClientTickEvents.END_CLIENT_TICK.register { onTick() }
    }

    /** Queues a command (without the leading slash). [delayTicks] = ticks to wait before it may be sent. */
    fun add(command: String, delayTicks: Int = 0) {
        synchronized(entries) { entries.add(Entry(command, tick + delayTicks.coerceAtLeast(0))) }
    }

    private fun onTick() {
        tick++
        if (Minecraft.getInstance().player == null) {
            synchronized(entries) { entries.clear() }
            return
        }
        if (cooldownTicks > 0) {
            cooldownTicks--
            return
        }
        val next = synchronized(entries) {
            val index = entries.indexOfFirst { it.dueTick <= tick }
            if (index < 0) null else entries.removeAt(index)
        } ?: return

        Chat.sendCommand(next.command)
        cooldownTicks = AddonsConfig.data.kickDelayTicks.coerceAtLeast(2)
    }
}
