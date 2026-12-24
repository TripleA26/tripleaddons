package dev.triplea.addons

import dev.triplea.addons.config.AddonsConfig.Entry
import dev.triplea.addons.config.BlacklistText
import kotlin.test.Test
import kotlin.test.assertEquals

class BlacklistTextTest {
    private fun pairs(text: String) = BlacklistText.read(text).map { it.name to it.reason }

    @Test
    fun whatIsCopiedIsReadTheSame() {
        val mine = listOf(Entry("__Bob__", "left at blood - twice"), Entry("Ana_1"), Entry("Leo", "says: gg"), Entry("123", "§cred\nline"))
        assertEquals(
            listOf("__Bob__" to "left at blood - twice", "Ana_1" to "", "Leo" to "says: gg", "123" to "red line"),
            pairs(BlacklistText.write(mine)),
        )
        assertEquals(emptyList(), pairs(BlacklistText.write(emptyList())))
    }

    @Test
    fun listsWrittenByHand() {
        assertEquals(
            listOf("Bob" to "", "Ana" to "dies a lot", "Leo" to "toxic", "Max" to "", "Tom" to "afk"),
            pairs("my list of shitters\r\nBob\r\n- Ana - dies a lot\r\n2. Leo: toxic\r\n\r\n• Max\r\n§8• §fTom §8- §7afk"),
        )
    }

    @Test
    fun otherTextIsNotAPlayer() {
        assertEquals(emptyList(), pairs("https://discord.gg/abc\nthanks for the run\nNameThatIsWayTooLong\nñoño\n---\n"))
    }

    @Test
    fun longReasonsAreCut() {
        assertEquals(BlacklistText.MAX_REASON, BlacklistText.read("Bob - " + "a".repeat(500)).single().reason.length)
    }

    @Test
    fun onlyTheNewOnesAreAdded() {
        val found = BlacklistText.compare("BOB - other reason\nAna\nana - afk\nMe\nLeo", listOf(Entry("Bob", "mine")), "me")
        assertEquals(listOf("ana" to "afk", "Leo" to ""), found.new.map { it.name to it.reason })
        assertEquals(1, found.known)
    }
}
