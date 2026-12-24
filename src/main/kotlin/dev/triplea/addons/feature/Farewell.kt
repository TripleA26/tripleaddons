package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.util.ChatEvents
import dev.triplea.addons.util.CommandQueue

/**
 * Sends your farewell message to party chat when a dungeon run ends.
 *
 * The end of the run is the summary header Hypixel prints:
 *   The Catacombs - Floor VII   /   Master Mode The Catacombs - Floor V   /   The Catacombs - Entrance
 * The whole line has to match, so a player typing it in chat can't trigger it (their lines start with "Name:").
 */
object Farewell {

    private val runEnd = Regex("^(?:Master Mode )?The Catacombs - (?:Floor [IV]{1,3}|Entrance)$")

    private var lastSentAt = 0L

    fun init() {
        ChatEvents.onLine { onChat(it) }
    }

    private fun onChat(plain: String) {
        val config = AddonsConfig.data
        if (!config.farewellEnabled) return
        if (!runEnd.matches(plain)) return

        // One farewell per run
        val now = System.currentTimeMillis()
        if (now - lastSentAt < 30_000) return
        lastSentAt = now

        val text = config.farewellMessage.trim()
        if (text.isEmpty()) return
        CommandQueue.add("pc $text", config.farewellDelayTicks)
    }
}
