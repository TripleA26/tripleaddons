package dev.triplea.addons.util

import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events

/**
 * One place that turns the Hypixel chat into clean lines (no § codes, no padding) for the features.
 * Kept for the older features; it is now a thin wrapper over the event bus ([Events] parses the chat once).
 */
object ChatEvents {

    fun onLine(handler: (String) -> Unit) {
        Events.on<ChatEvent> { handler(it.text) }
    }
}
