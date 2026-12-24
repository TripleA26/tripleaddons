/*
 * Party message patterns based on SkyHanni
 * Copyright (c) the SkyHanni contributors
 * under the LGPL-2.1 license https://github.com/hannibal002/SkyHanni/blob/38124de1e7d7b0d8a9188f98e0e63ecdbf142e6c/LICENSE
 * https://github.com/hannibal002/SkyHanni/blob/38124de1e7d7b0d8a9188f98e0e63ecdbf142e6c/src/main/java/at/hannibal2/skyhanni/data/PartyApi.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.ChatEvents
import dev.triplea.addons.util.CommandQueue
import net.minecraft.client.Minecraft

/**
 * Listens to the Hypixel chat and, when someone on your blacklist joins the party,
 * sends `/party kick <name>` (only works if you are the party leader, as usual).
 *
 * The patterns are matched against the plain text without colors, so they don't depend on § codes.
 */
object AutoKick {

    /** Party Finder > Name joined the dungeon group! (Archer Level 9)  /  ...joined the group! (Combat Level 40) */
    private val partyFinderJoin =
        Regex("^Party Finder > (?:\\[[^\\]]+\\] )?(\\w{1,16}) joined the (?:dungeon )?group!.*$")

    /** [MVP+] Name joined the party. */
    private val normalJoin =
        Regex("^(?:\\[[^\\]]+\\] )?(\\w{1,16}) joined the party\\.$")

    private val recentlyHandled = HashMap<String, Long>()

    fun init() {
        ChatEvents.onLine { onChat(it) }
    }

    private fun onChat(plain: String) {
        val config = AddonsConfig.data
        if (!config.enabled) return

        val name = partyFinderJoin.matchEntire(plain)?.groupValues?.get(1)
            ?: normalJoin.matchEntire(plain)?.groupValues?.get(1)?.takeIf { !config.onlyPartyFinder }
            ?: return

        if (name.equals(Minecraft.getInstance().user.name, ignoreCase = true)) return

        val entry = AddonsConfig.find(name) ?: return

        // Ignore the same player joining again within a few seconds
        val now = System.currentTimeMillis()
        recentlyHandled.entries.removeIf { now - it.value > 10_000 }
        if (recentlyHandled.put(name.lowercase(), now) != null) return

        if (config.announceInParty) {
            val text = AddonsConfig.formatKickMessage(entry.name, entry.reason)
            if (text.isNotEmpty()) {
                // [TA] tag first, unless the message already starts with one; message first, then the kick
                val tagged = if (text.startsWith("[TA]") || text.startsWith(Chat.PARTY_PREFIX)) text else "${Chat.PARTY_PREFIX} $text"
                CommandQueue.add("pc $tagged")
            }
        }
        CommandQueue.add("party kick ${entry.name}")

        val why = if (entry.reason.isBlank()) "" else " §8(§7${entry.reason}§8)"
        Chat.info("§c${entry.name}§7 is on your blacklist, kicking them from the party$why")
    }
}
