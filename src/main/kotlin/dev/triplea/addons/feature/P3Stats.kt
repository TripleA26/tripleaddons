/*
 * Terminal message pattern from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/floor7/F7Titles.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.ChatEvents
import dev.triplea.addons.util.DungeonState
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents

/**
 * F7 / M7 phase 3: counts who does each terminal, device and lever and prints a summary in YOUR chat
 * (never in party chat) when the Core opens, or any time with /ta p3.
 *
 * The messages are the ones Hypixel sends:
 *   Name activated a terminal! (3/7)  /  Name completed a device! (1/2)  /  Name activated a lever! (2/2)
 */
object P3Stats {

    private val action = Regex("^(.+) (?:activated|completed) a (terminal|device|lever)! \\((\\d+)/(\\d+)\\)$")

    class Counts {
        var terminals = 0
            internal set
        var devices = 0
            internal set
        var levers = 0
            internal set
        val total get() = terminals + devices + levers
    }

    private val stats = LinkedHashMap<String, Counts>()

    fun init() {
        ChatEvents.onLine { onChat(it) }
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register { _, _ -> stats.clear() }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> stats.clear() }
    }

    private fun onChat(plain: String) {
        if (!DungeonState.inDungeon) return

        // A new boss fight starts: forget the previous run
        if (plain.startsWith("[BOSS] Maxor: WELL! WELL! WELL!")) {
            stats.clear()
            return
        }
        if (plain == "The Core entrance is opening!") {
            if (AddonsConfig.data.p3Stats) printSummary(manual = false)
            return
        }

        val match = action.matchEntire(plain) ?: return
        val name = match.groupValues[1].substringAfterLast(' ') // drops a rank like [MVP+] if there is one
        val counts = stats.getOrPut(name) { Counts() }
        when (match.groupValues[2]) {
            "terminal" -> counts.terminals++
            "device" -> counts.devices++
            else -> counts.levers++
        }
    }

    /** What a player did in this run, null if nothing. */
    fun of(name: String): Counts? = stats[name]

    /** [manual] = asked with /ta p3, so it also says when there is nothing yet. */
    fun printSummary(manual: Boolean) {
        if (stats.isEmpty()) {
            if (manual) Chat.info("No P3 stats yet.")
            return
        }
        Chat.info("§lPhase 3 stats")
        stats.entries.sortedByDescending { it.value.total }.forEach { (name, c) ->
            Chat.line("§f$name §8» §b${c.terminals} §7terminals §8| §e${c.devices} §7devices §8| §a${c.levers} §7levers")
        }
    }
}
