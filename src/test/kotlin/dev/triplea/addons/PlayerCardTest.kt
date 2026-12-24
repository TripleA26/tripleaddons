package dev.triplea.addons

import com.google.gson.JsonParser
import dev.triplea.addons.data.LookServer
import dev.triplea.addons.dungeon.Gear
import dev.triplea.addons.dungeon.PartyJoin
import dev.triplea.addons.dungeon.PlayerCard
import dev.triplea.addons.dungeon.PlayerStats
import dev.triplea.addons.util.stripCodes
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.UUID
import java.util.zip.GZIPOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayerCardTest {

    private fun bag(text: String): String {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(text.toByteArray(Charsets.ISO_8859_1)) }
        return Base64.getEncoder().encodeToString(out.toByteArray())
    }
    private fun string(name: String, value: String) = "\u0008\u0000${name.length.toChar()}$name\u0000${value.length.toChar()}$value"
    private fun scrolls(n: Int) = "\u0009\u0000\u000eability_scroll\u0008\u0000\u0000\u0000${n.toChar()}"

    private fun stats(bags: String, dragon: String = "") = PlayerStats.read(JsonParser.parseString(
        """{"cata":569809640,"classes":{"healer":0,"mage":453559640,"berserk":0,"archer":125,"tank":0},"secrets":6000,
           "floors":{"F7":[100,310000,300000],"M7":[300,0,350500],"M4":[100,0,0]},"level":312,"power":1650,$dragon"bags":$bags}""").asJsonObject)

    @Test
    fun `levels from the experience`() {
        assertEquals(0.0, PlayerStats.level(0.0))
        assertEquals(0.5, PlayerStats.level(25.0))
        assertEquals(2.0, PlayerStats.level(125.0))
        assertEquals(50.0, PlayerStats.level(569_809_640.0))
        assertEquals(51.5, PlayerStats.level(869_809_640.0))
    }

    @Test
    fun `items inside the bags`() {
        val bags = listOf(bag(string("id", "TERMINATOR") + string("name", "GYROKINETIC_WAND")), "broken", bag(string("id", "ICE_SPRAY_WAND") + scrolls(3)))
        assertEquals(setOf(Gear.TERMINATOR, Gear.IMPACT), PlayerStats.gearIn(bags))
        assertEquals(emptySet(), PlayerStats.gearIn(listOf(bag(scrolls(2) + string("id", "TERMINATOR_2")))))
    }

    /** Made by `onlyGear` in server/src/gear.js, for somebody with a starred Terminator and a wither blade. */
    @Test
    fun `the bag our server sends`() {
        assertEquals(setOf(Gear.TERMINATOR, Gear.IMPACT), PlayerStats.gearIn(listOf("H4sIAAAAAAAAA+Nk4EtMyszJLKmML04uys/J4WBgYGDmYGDKTGHgCnEN8vX0cwzxDwIA9s2QcCcAAAA=")))
    }

    @Test
    fun `what is written about a player`() {
        val s = stats("[]")
        val mage = PlayerCard("Bob", s, null, "F7")
        assertEquals("Bob · Mage 49 · Cata 50.0", mage.title().stripCodes())
        assertEquals("F7 5:10 S+ · 100 runs · 12.0 secrets a run · 1650 MP", mage.runs().stripCodes())

        val tank = PlayerCard("Bob", s, "Tank", "M7")
        assertEquals("M7 5:50 without S+ · 300 runs · 12.0 secrets a run · 1650 MP", tank.runs().stripCodes())
        assertEquals("M6 never done · 12.0 secrets a run · 1650 MP", PlayerCard("Bob", s, "Tank", "M6").runs().stripCodes())
        assertTrue("M4 no time (100)" in tank.details().stripCodes())
    }

    @Test
    fun `only what is missing`() {
        fun missing(bags: String, dragon: String) = PlayerCard("Bob", stats(bags, dragon), "Tank", "F3").missing()?.stripCodes()
        val all = "[\"${bag(string("id", "TERMINATOR") + scrolls(3) + string("id", "GYROKINETIC_WAND"))}\"]"
        assertNull(missing(all, "\"dragon\":true,"))
        assertNull(missing(all, ""), "a server that doesn't say it")
        assertEquals("Missing Golden Dragon", missing(all, "\"dragon\":false,"))
        assertEquals("Missing Wither Impact, Terminator, Gyro", missing("[]", "\"dragon\":true,"))
        assertEquals("Items hidden (API off)", missing("null", "\"dragon\":true,"))
        assertEquals("Items hidden (API off) · Missing Golden Dragon", missing("null", "\"dragon\":false,"))
    }

    @Test
    fun `who joins the party`() {
        val finder = assertNotNull(PartyJoin.of("Party Finder > [MVP+] Bob_1 joined the dungeon group! (Mage Level 46)"))
        assertEquals(listOf("Bob_1", "Mage", true), listOf(finder.name, finder.clazz, finder.finder))
        assertNull(assertNotNull(PartyJoin.of("Party Finder > Bob joined the group! (Combat Level 40)")).clazz)
        val invited = assertNotNull(PartyJoin.of("[VIP] Bob joined the party."))
        assertEquals(listOf("Bob", null, false), listOf(invited.name, invited.clazz, invited.finder))
        assertNull(PartyJoin.of("Party > Bob: Alice joined the party."))
    }

    @Test
    fun `accounts without dashes`() {
        assertEquals(UUID.fromString("f69a79f4-44e9-4726-a5be-fca90e38aaf5"), LookServer.uuidOf("f69a79f444e94726a5befca90e38aaf5"))
    }
}
