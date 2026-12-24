package dev.triplea.addons.event

import dev.triplea.addons.util.stripCodes
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.client.Minecraft

/**
 * Tiny typed event bus. Features subscribe with `Events.on<RunEndEvent> { ... }` instead of registering their own
 * Fabric callbacks, so the chat is parsed once and the dungeon events (run start, boss, phases, end) exist for everyone.
 *
 * Two things it does on purpose:
 *  - every handler runs inside its own try/catch: one broken feature can't stop the others or crash the game.
 *  - handlers of the same event run in the order they subscribed (core trackers subscribe first, in TripleAddons.kt).
 *
 * Everything runs on the client thread.
 */
object Events {

    private val handlers = HashMap<Class<*>, MutableList<(Any) -> Unit>>()

    inline fun <reified T : Any> on(noinline handler: (T) -> Unit) = subscribe(T::class.java, handler)

    fun <T : Any> subscribe(type: Class<T>, handler: (T) -> Unit) {
        @Suppress("UNCHECKED_CAST")
        handlers.getOrPut(type) { ArrayList() }.add(handler as (Any) -> Unit)
    }

    fun post(event: Any) {
        val list = handlers[event.javaClass] ?: return
        for (handler in list.toList()) {
            try {
                handler(event)
            } catch (e: Throwable) {
                System.err.println("[TripleAddons] Error while handling ${event.javaClass.simpleName}: $e")
                e.printStackTrace()
            }
        }
    }

    /** Hooks the Fabric callbacks once and turns them into bus events. */
    fun init() {
        ClientTickEvents.END_CLIENT_TICK.register { mc -> post(TickEvent(mc)) }
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register { _, _ -> post(WorldChangeEvent) }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> post(WorldChangeEvent) }
        ClientReceiveMessageEvents.ALLOW_GAME.register { message, overlay ->
            if (overlay) post(ActionBarEvent(message.string.stripCodes()))
            if (!overlay) {
                message.string.split('\n').forEach { line ->
                    val plain = line.stripCodes().trim()
                    if (plain.isNotEmpty()) post(ChatEvent(plain))
                }
            }
            true // never cancel the message, only react to it
        }
    }
}

/** End of every client tick. */
class TickEvent(val mc: Minecraft)

/** World changed or you disconnected: every per-world state should reset. */
object WorldChangeEvent

/** One clean chat line: no color codes, no padding. Not sent for action bar messages. */
class ChatEvent(val text: String)

/** Action bar text (above the hotbar), without color codes. */
class ActionBarEvent(val text: String)
