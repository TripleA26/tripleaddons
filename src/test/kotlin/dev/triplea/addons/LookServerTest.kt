package dev.triplea.addons

import com.google.gson.JsonParser
import dev.triplea.addons.data.LookServer
import dev.triplea.addons.feature.CustomCape
import dev.triplea.addons.feature.NameColors
import dev.triplea.addons.feature.NameLook
import dev.triplea.addons.feature.OwnSize
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LookServerTest {

    private val name = NameLook(NameColors.Spec(1, 5, listOf(0xFF0000, 0x00FF00), true, 9, 2, 150), bold = true, italic = false, underline = true)
    private val cape = CustomCape.Shared("nebula", 100, true)
    private val size = OwnSize.Shared(60, 150)
    private fun parse(json: String) = LookServer.parse(JsonParser.parseString(json))

    @Test
    fun `a look comes back the same`() {
        val json = LookServer.write(name, cape, size)
        val look = assertNotNull(parse(json))
        assertEquals(json, LookServer.write(look.name, look.cape, look.size))
        assertEquals(cape, look.cape)
        assertEquals(size, look.size)
        assertEquals("null", LookServer.write(null, null, null))
        assertNull(parse("null"))
    }

    @Test
    fun `what this version doesn't know is left out`() {
        val look = assertNotNull(parse("""{"cape":{"id":"new","speed":100},"name":{"mode":9,"stops":[1,2],"move":0,"color":1,"classColor":1,"speed":100},"size":{"height":9000,"width":100},"hat":1}"""))
        assertNull(look.cape)
        assertNull(look.name)
        assertEquals(OwnSize.Shared(270, 100), look.size)
        assertNull(assertNotNull(parse("""{"cape":5,"name":{}}""")).cape)
    }

    @Test
    fun `a cape that is a picture`() {
        val own = CustomCape.Shared("own", 120, false, "0123456789abcdef0123456789abcdef")
        val json = LookServer.write(null, own, null)
        assertEquals("""{"cape":{"id":"own","hash":"0123456789abcdef0123456789abcdef","speed":120,"elytra":false}}""", json)
        assertEquals(own, assertNotNull(parse(json)).cape)
        assertNull(assertNotNull(parse("""{"cape":{"id":"own","hash":"../../config","speed":120}}""")).cape)
        val rejected = assertNotNull(parse("""{"cape":{"id":"rejected"}}"""))
        assertNull(rejected.cape)
        assertEquals(true, rejected.rejected)
    }

    @Test
    fun `only the maker has a text`() {
        val json = LookServer.write(NameLook(name.colors, false, false, false, "§cTri\u202Eple ★"), null, null)
        assertNull(assertNotNull(assertNotNull(parse(json)).name).text)
        assertEquals("cTriple ★", LookServer.parse(JsonParser.parseString(json), maker = true)?.name?.text)
    }

    /** The server works it out on its own too: both have to give the same. */
    @Test
    fun `the id of a player`() {
        assertEquals("14fb61698ec7c5f8dce044991d2d2338", LookServer.playerId(UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5")))
    }
}
