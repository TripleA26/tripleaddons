package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.util.ChatEvents
import dev.triplea.addons.util.CommandQueue
import net.minecraft.client.Minecraft

/**
 * Says hi in party chat to everyone who joins through the Party Finder (and only the Party Finder):
 *
 *   Party Finder > [MVP+] Name joined the dungeon group! (Archer Level 9)
 *
 * People on your blacklist are skipped while the auto-kick is on, since they are about to be removed.
 */
object Greeter {

    /** Groups: 1 = name, 2 = class (optional), 3 = level (optional). */
    private val partyFinderJoin =
        Regex("^Party Finder > (?:\\[[^\\]]+\\] )?(\\w{1,16}) joined the (?:dungeon )?group!(?: \\((\\w+) Level (\\d+)\\))?.*$")

    private val recentlyGreeted = HashMap<String, Long>()

    fun init() {
        ChatEvents.onLine { onChat(it) }
    }

    private fun onChat(plain: String) {
        val config = AddonsConfig.data
        if (!config.greeterEnabled) return

        val match = partyFinderJoin.matchEntire(plain) ?: return
        val name = match.groupValues[1]
        if (name.equals(Minecraft.getInstance().user.name, ignoreCase = true)) return
        if (config.enabled && AddonsConfig.isBlacklisted(name)) return

        // Ignore the same player joining again within a few seconds
        val now = System.currentTimeMillis()
        recentlyGreeted.entries.removeIf { now - it.value > 10_000 }
        if (recentlyGreeted.put(name.lowercase(), now) != null) return

        val text = AddonsConfig.formatGreeting(name, match.groupValues[2], match.groupValues[3])
        if (text.isEmpty()) return
        CommandQueue.add("pc $text", config.greeterDelayTicks)
    }
}
