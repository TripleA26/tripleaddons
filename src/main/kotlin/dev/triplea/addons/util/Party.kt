/*
 * Party tracking adapted from the PartyUtils of NoammAddons
 * Copyright (c) 2026, Noamm9, with contributions by Haloys and jcnlk
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/PartyUtils.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.util

import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import net.minecraft.client.Minecraft

/**
 * Works out who is in the party and who leads it from the chat lines of Hypixel. It takes the lines and your name from
 * outside, so it can be tested without the game.
 */
class PartyTracker(private val self: () -> String) {

    private val names = ArrayList<String>()
    val members: List<String> get() = names

    /** Null while no line has said who leads. */
    var leader: String? = null
        private set

    /** Runs with the name of everyone who leaves, is kicked or disconnects. Your own name when it is you. */
    var onLeave: (String) -> Unit = {}

    /** True or false when it is known, null when it isn't (you joined before starting the game, for example). */
    val leading: Boolean? get() = leader?.equals(self(), ignoreCase = true) ?: if (joinedGroup) false else null

    /** You came from the finder: the leader is somebody else, even if no line has said who. */
    private var joinedGroup = false

    fun line(text: String) {
        if (text in LEFT || text.startsWith("The party was disbanded because ")) return over()
        if (DISBANDED.matches(text) || KICKED_YOU.matches(text)) return over()

        JOINED_YOU.matchEntire(text)?.let {
            clear()
            leader = add(it.groupValues[1])
            return
        }
        WITH.matchEntire(text)?.let { m -> m.groupValues[1].split(", ").forEach { addRanked(it) }; return }
        JOINED.matchEntire(text)?.let { add(it.groupValues[1]); return }
        FINDER.matchEntire(text)?.let {
            // Joining a group from the finder yourself: it is a new party and its leader is somebody else
            if (isSelf(it.groupValues[1])) {
                clear()
                joinedGroup = true
            }
            add(it.groupValues[1])
            return
        }
        if (text == "Party Finder > Your party has been queued in the dungeon finder!") {
            if (leader == null) leader = add(self())
            return
        }
        TRANSFERRED.matchEntire(text)?.let {
            val (to, why, from) = it.destructured
            leader = add(to)
            if (why == "because") remove(from) else add(from)
            return
        }
        ROLE.matchEntire(text)?.let {
            val (by, who, role) = it.destructured
            leader = if (role == "Leader") add(who).also { add(by) } else add(by).also { add(who) }
            return
        }
        GONE.matchEntire(text)?.let { remove(it.groupValues[1]); return }
        OFFLINE.matchEntire(text)?.let { m -> m.groupValues[1].split(", ").forEach { n -> nameOf(n)?.let(::remove) }; return }
        WARPED.matchEntire(text)?.let { leader = add(it.groupValues[1]); return }
        ENTERED.matchEntire(text)?.let { if (names.isNotEmpty()) leader = add(it.groupValues[1]); return }
        INVITED.matchEntire(text)?.let {
            val by = add(it.groupValues[1])
            if (leader == null && names.size == 1) leader = by // the first invite is what creates the party
            return
        }
        if (LIST_HEADER.matches(text)) return clear()
        LIST.matchEntire(text)?.let { m ->
            m.groupValues[2].split('●').forEach { part ->
                val name = addRanked(part) ?: return@forEach
                if (m.groupValues[1] == "Leader") leader = name
            }
            return
        }
        CHAT.matchEntire(text)?.let { add(it.groupValues[1]) }
    }

    /** The member whose name is [part] or the only one that starts with it. Null if nobody or several do. */
    fun find(part: String): String? =
        names.firstOrNull { it.equals(part, ignoreCase = true) }
            ?: names.filter { it.startsWith(part, ignoreCase = true) }.singleOrNull()

    private fun isSelf(name: String) = name.equals(self(), ignoreCase = true)

    private fun nameOf(ranked: String): String? = RANKED.matchEntire(ranked.trim())?.groupValues?.get(1)
    private fun addRanked(ranked: String): String? = nameOf(ranked)?.let(::add)

    private fun add(name: String): String =
        names.firstOrNull { it.equals(name, ignoreCase = true) } ?: name.also { names.add(it) }

    private fun remove(name: String) {
        if (isSelf(name)) return over()
        names.removeIf { it.equals(name, ignoreCase = true) }
        if (leader.equals(name, ignoreCase = true)) leader = null
        onLeave(name)
    }

    private fun over() {
        if (names.isEmpty()) return
        clear()
        onLeave(self())
    }

    private fun clear() {
        names.clear()
        leader = null
        joinedGroup = false
    }

    private companion object {
        const val RANK = "(?:\\[[^]]+] ?)?"
        const val NAME = "(\\w{1,16})"
        fun line(pattern: String) = Regex("^$pattern$")

        val RANKED = line("$RANK$NAME")
        val LEFT = setOf("You left the party.", "You are not in a party right now.", "You are not currently in a party.", "You are not in a party.")
        val DISBANDED = line("$RANK$NAME has disbanded the party!")
        val KICKED_YOU = line("You have been kicked from the party by $RANK$NAME")
        val JOINED_YOU = line("You have joined $RANK$NAME'?s? party!")
        val WITH = line("You'll be partying with: (.+)")
        val JOINED = line("$RANK$NAME joined the party\\.")
        val FINDER = line("Party Finder > $RANK$NAME joined the (?:dungeon )?group! \\(.+\\)")
        val TRANSFERRED = line("The party was transferred to $RANK$NAME (by|because) $RANK$NAME(?: left)?")
        val ROLE = line("$RANK$NAME has (?:promoted|demoted) $RANK$NAME to Party (Leader|Moderator|Member)")
        val GONE = line("$RANK$NAME (?:has left the party|has been removed from the party|was removed from (?:the|your) party because they disconnected)\\.")
        val OFFLINE = line("Kicked (.+) because they were offline\\.")
        val WARPED = line("Party Leader, $RANK$NAME, summoned you to their server\\.")
        val ENTERED = line("[^\\w\\s\\[]*\\s*$RANK$NAME entered (?:MM )?The Catacombs, (?:Floor [IVX]+|Entrance)!")
        val INVITED = line("$RANK$NAME invited $RANK\\w{1,16} to the party! They have \\d+ seconds to accept\\.")
        val LIST_HEADER = line("Party Members \\(\\d+\\)")
        val LIST = line("Party (Leader|Moderators|Members): (.+)")
        val CHAT = line("Party > $RANK$NAME(?: \\S{1,2})?: .*")
    }
}

/** The party you are in right now. */
object Party {

    val tracker = PartyTracker { Minecraft.getInstance().user.name }
    private val leaveHandlers = ArrayList<(String) -> Unit>()

    fun init() {
        tracker.onLeave = { name -> leaveHandlers.forEach { it(name) } }
        Events.on<ChatEvent> { tracker.line(it.text) }
    }

    fun onLeave(run: (String) -> Unit) { leaveHandlers.add(run) }

    /** False only when somebody else is known to lead. */
    fun mayLead(): Boolean = tracker.leading != false
}
