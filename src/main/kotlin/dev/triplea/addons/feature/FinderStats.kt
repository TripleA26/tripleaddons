package dev.triplea.addons.feature

import dev.triplea.addons.data.LookServer
import dev.triplea.addons.dungeon.PlayerStats

/**
 * What is known about the players of a party of the Party Finder.
 * It is asked for one player at a time, only for the party you are looking at, and remembered for a while.
 */
object FinderStats {

    class Entry(val at: Long) {
        var stats: PlayerStats? = null
        var done = false
        var failed = false
    }

    private const val KEEP_MS = 30 * 60_000L
    private const val RETRY_MS = 60_000L

    private val known = HashMap<String, Entry>()
    private var asking = false
    private var pauseUntil = 0L

    fun of(name: String): Entry? = known[name.lowercase()]

    /** Asks for the first of [names] that isn't known yet. */
    fun want(names: List<String>) {
        val now = System.currentTimeMillis()
        if (asking || now < pauseUntil || !LookServer.available) return
        val name = names.firstOrNull { n -> of(n).let { it == null || now - it.at > if (it.failed) RETRY_MS else KEEP_MS } } ?: return
        val entry = Entry(now)
        known[name.lowercase()] = entry
        asking = true
        SharedLooks.signed({ who -> LookServer.player(who, LookServer.accountOf(name)) }) { result ->
            asking = false
            entry.done = true
            result.onSuccess { entry.stats = it }.onFailure {
                // A name that doesn't exist is a nick: the others can still be asked
                if ((it as? LookServer.Refused)?.reason == "no account") return@onFailure
                entry.failed = true
                pauseUntil = System.currentTimeMillis() + RETRY_MS
                System.err.println("[TripleAddons] Party Finder: no info for $name: $it")
            }
        }
    }
}
