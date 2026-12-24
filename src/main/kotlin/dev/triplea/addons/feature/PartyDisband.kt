package dev.triplea.addons.feature

import dev.triplea.addons.util.ChatEvents
import dev.triplea.addons.util.CommandQueue
import net.minecraft.client.Minecraft

/**
 * The party leader: says "!pt" in party chat. Another player with the party command runs
 * `/p transfer <you>`. When Hypixel confirms that the party was transferred to you,
 * the party is disbanded with `/p disband`.
 */
object PartyDisband {

    /** The party was transferred to [MVP+] You by [MVP+] Name  /  ... because [MVP+] Name left */
    private val transferredTo =
        Regex("^The party was transferred to (?:\\[[^\\]]+\\] )?(\\w{1,16}) (?:by|because) (?:\\[[^\\]]+\\] )?\\w{1,16}(?: left)?$")

    /** 0 = not waiting for a transfer. */
    private var awaitingUntil = 0L

    fun init() {
        ChatEvents.onLine { onChat(it) }
    }

    /** `/ta fu` */
    fun start() {
        awaitingUntil = System.currentTimeMillis() + 60_000
        CommandQueue.add("pc !pt")
    }

    private fun onChat(plain: String) {
        if (awaitingUntil == 0L) return
        if (System.currentTimeMillis() > awaitingUntil) {
            awaitingUntil = 0L
            return
        }
        val name = transferredTo.matchEntire(plain)?.groupValues?.get(1) ?: return
        if (!name.equals(Minecraft.getInstance().user.name, ignoreCase = true)) return

        awaitingUntil = 0L
        // 0.5 s so Hypixel does not answer "Woah slow down, you're doing that too fast!"
        CommandQueue.add("p disband", 10)
    }
}
