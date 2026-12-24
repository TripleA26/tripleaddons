package dev.triplea.addons

import dev.triplea.addons.feature.ChatCommands
import dev.triplea.addons.feature.ChatCommands.Channel
import dev.triplea.addons.util.PartyTracker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChatCommandsTest {

    private fun read(line: String) = ChatCommands.read(line)?.let { Triple(it.channel, it.sender, it.text) }

    @Test fun readsEveryChat() {
        assertEquals(Triple(Channel.PARTY, "Bob", "!f7"), read("Party > [MVP++] Bob: !f7"))
        assertEquals(Triple(Channel.PARTY, "Bob", "!ping"), read("Party > Bob ⚒: !ping"))
        assertEquals(Triple(Channel.GUILD, "Bob", "!tps"), read("Guild > [VIP] Bob [Officer]: !tps"))
        assertEquals(Triple(Channel.COOP, "Bob", "!fps"), read("Co-op > Bob: !fps"))
        assertEquals(Triple(Channel.PRIVATE, "Bob", "!inv"), read("From [MVP+] Bob: !inv"))
    }

    @Test fun ignoresOtherLines() {
        assertNull(read("[312] [MVP+] Bob: Party > Ann: !kick Triple"))
        assertNull(read("To [MVP+] Bob: !inv"))
        assertNull(read("Party Finder > Bob joined the dungeon group! (Archer Level 9)"))
    }

    @Test fun instances() {
        assertEquals("CATACOMBS_FLOOR_SEVEN", ChatCommands.instanceOf("f7"))
        assertEquals("CATACOMBS_ENTRANCE", ChatCommands.instanceOf("f0"))
        assertEquals("MASTER_CATACOMBS_FLOOR_FOUR", ChatCommands.instanceOf("m4"))
        assertEquals("KUUDRA_INFERNAL", ChatCommands.instanceOf("t5"))
        for (no in listOf("m0", "t0", "t6", "f8", "fps", "f", "f77")) assertNull(ChatCommands.instanceOf(no))
    }

    private val left = ArrayList<String>()
    private fun party(vararg lines: String) = PartyTracker { "Me" }.also { p -> p.onLeave = { left.add(it) }; lines.forEach(p::line) }

    @Test fun youLeadThePartyYouCreate() {
        val p = party("[MVP+] Me invited Bob to the party! They have 60 seconds to accept.", "Bob joined the party.")
        assertEquals(true, p.leading)
        assertEquals(listOf("Me", "Bob"), p.members)
    }

    @Test fun joiningSomeoneElse() {
        val p = party("You have joined [MVP++] Bob's party!", "You'll be partying with: [VIP] Ann, Carl")
        assertEquals(false, p.leading)
        assertEquals(listOf("Bob", "Ann", "Carl"), p.members)
        p.line("The party was transferred to [MVP+] Me by [MVP++] Bob")
        assertEquals(true, p.leading)
        p.line("The party was transferred to Ann because [MVP+] Me left")
        assertEquals("Me", left.last())
    }

    @Test fun unknownUntilALineSaysIt() {
        val p = party("Party > Bob: hi")
        assertNull(p.leading)
        p.line("Party Members (3)")
        p.line("Party Leader: [MVP+] Me ●")
        p.line("Party Members: Bob ● [VIP] Ann ●")
        assertEquals(true, p.leading)
        assertEquals(listOf("Me", "Bob", "Ann"), p.members)
    }

    @Test fun invitedByOthersWithoutKnowingTheLeader() {
        // With all invite on, whoever invites isn't always the leader
        assertNull(party("Party > Ann: hi", "Bob invited Carl to the party! They have 60 seconds to accept.").leading)
    }

    @Test fun joiningFromTheFinder() {
        val p = party("Party Finder > Me joined the dungeon group! (Tank Level 40)", "Party > Bob: hi")
        assertEquals(false, p.leading)
        p.line("The party was transferred to Me by Bob")
        assertEquals(true, p.leading)
    }

    @Test fun notInAParty() {
        party("You are not currently in a party.")
        assertEquals(emptyList<String>(), left)
    }

    @Test fun leaving() {
        val p = party("Me invited Bob to the party! They have 60 seconds to accept.", "Bob joined the party.", "Ann joined the party.")
        p.line("[VIP] Bob has left the party.")
        p.line("Kicked [VIP] Ann because they were offline.")
        assertEquals(listOf("Bob", "Ann"), left)
        assertEquals(true, p.leading)
        p.line("Me has disbanded the party!")
        assertEquals(null, p.leading)
        assertEquals("Me", left.last())
    }

    @Test fun findsByTheStartOfTheName() {
        val p = party("Bobby joined the party.", "Bob joined the party.", "Annie joined the party.")
        assertEquals("Bob", p.find("bob"))
        assertEquals("Annie", p.find("an"))
        assertNull(p.find("b"))
        assertNull(p.find("x"))
    }
}
