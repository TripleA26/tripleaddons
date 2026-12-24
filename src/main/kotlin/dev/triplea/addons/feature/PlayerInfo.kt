package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.LookServer
import dev.triplea.addons.data.RunStore
import dev.triplea.addons.dungeon.PartyJoin
import dev.triplea.addons.dungeon.PlayerCard
import dev.triplea.addons.dungeon.PlayerStats
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.ChatEvents
import dev.triplea.addons.util.Party
import net.minecraft.client.Minecraft

/**
 * How good is who just joined your party, for the floor and the class they come to play: their time, runs, secrets and
 * what they don't have. Only you see it. The data comes from the API of Hypixel through our own server.
 */
object PlayerInfo {

    /** "Last played" and the floors somebody would choose. */
    val FLOORS = listOf("", "F1", "F2", "F3", "F4", "F5", "F6", "F7", "M1", "M2", "M3", "M4", "M5", "M6", "M7")

    private val d get() = AddonsConfig.data
    private val shown = HashMap<String, Long>()
    private var told = false

    fun init() {
        if (LookServer.available) ChatEvents.onLine { onChat(it) }
    }

    private fun onChat(line: String) {
        if (!d.playerInfo) return
        val join = PartyJoin.of(line) ?: return
        if (d.playerInfoFinder && !join.finder) return
        if (join.name.equals(Minecraft.getInstance().user.name, ignoreCase = true)) return
        // About to be kicked
        if (d.enabled && AddonsConfig.isBlacklisted(join.name)) return
        val now = System.currentTimeMillis()
        if (now - (shown.put(join.name.lowercase(), now) ?: 0L) < 60_000) return
        show(join.name, join.clazz, auto = true)
    }

    /** [auto]: nobody asked for it, so a server that is down is only mentioned once. */
    fun show(name: String, clazz: String?, auto: Boolean) {
        val mc = Minecraft.getInstance()
        val near = mc.connection?.onlinePlayers?.firstOrNull { it.profile.name().equals(name, ignoreCase = true) }?.profile
        SharedLooks.signed({ who ->
            val uuid = near?.id() ?: LookServer.accountOf(name)
            val stats = LookServer.player(who, uuid)
            stats to (d.playerInfoFloor.ifEmpty { RunStore.allRuns().maxByOrNull { it.startedAt }?.floor?.takeIf { it in FLOORS } ?: "F7" })
        }) { result ->
            result.onSuccess { (stats, floor) ->
                if (stats == null) Chat.info("§b$name§7 has no dungeon data.")
                else card(PlayerCard(near?.name() ?: name, stats, clazz, floor), near?.name() ?: name, auto)
            }.onFailure { failed(name, it, auto) }
        }
    }

    private fun card(card: PlayerCard, name: String, auto: Boolean) {
        val lines = listOfNotNull(card.title(), card.runs(), if (d.playerInfoGear) card.missing() else null)
        val buttons = ArrayList<Chat.Button>()
        if (auto && d.playerInfoButtons) {
            if (Party.mayLead()) buttons += Chat.Button("§8[§cKick§8]", "/party kick $name", "§7Kick $name from the party")
            buttons += Chat.Button("§8[§7Blacklist§8]", "/ta add $name", "§7Add $name to your blacklist")
        }
        Chat.card(lines, card.details(), buttons)
    }

    private fun failed(name: String, error: Throwable, auto: Boolean) {
        val reason = (error as? LookServer.Refused)?.reason
        System.err.println("[TripleAddons] No player info for $name: ${reason ?: error}")
        if (auto && reason != "no account") {
            if (told) return
            told = true
        }
        Chat.info("No info about §b$name§7: " + when (reason) {
            "no account" -> "that player doesn't exist"
            "key" -> "our server has no valid Hypixel key"
            "busy", "limit" -> "too many requests, try again in a few minutes"
            "hypixel" -> "Hypixel's API doesn't answer"
            "no certificate", "expired", "certificate", "signature" -> "restart the game"
            else -> "no connection"
        } + ".")
    }
}
