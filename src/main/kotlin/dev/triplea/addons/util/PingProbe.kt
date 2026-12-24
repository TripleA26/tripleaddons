package dev.triplea.addons.util

import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.feature.DragonSpawnTimer
import net.minecraft.client.Minecraft
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket

/**
 * Measures your ping when something asks for it, with the same packet the F3 ping chart uses. If the server doesn't
 * answer in time, it gives the ping of the tab list.
 */
object PingProbe {

    private const val TIMEOUT_MS = 2_000L

    /** Marks our own packets, so the ones of the ping chart and of other mods don't count. */
    private var token = 0L
    private var sentAt = 0L
    private val waiting = ArrayList<(Int?) -> Unit>()

    fun init() {
        Events.on<TickEvent> { if (waiting.isNotEmpty() && ServerClock.now() - sentAt > TIMEOUT_MS) answer(fromTab()) }
        Events.on<WorldChangeEvent> { waiting.clear() }
    }

    /** [result] gets the ping in ms, or null if there is no way to know it. */
    fun measure(result: (Int?) -> Unit) {
        waiting.add(result)
        if (waiting.size > 1) return
        sentAt = ServerClock.now()
        token = System.nanoTime()
        Minecraft.getInstance().connection?.send(ServerboundPingRequestPacket(token))
    }

    /** From MixinClientPacketListener. Any thread. */
    @JvmStatic
    fun onPong(time: Long) {
        if (time != token) return
        val ms = (ServerClock.now() - sentAt).toInt()
        Minecraft.getInstance().execute { if (time == token) answer(ms) }
    }

    private fun answer(ms: Int?) {
        val all = waiting.toList()
        waiting.clear()
        all.forEach { it(ms) }
    }

    private fun fromTab(): Int? = DragonSpawnTimer.currentPing().takeIf { it > 1 }
}
