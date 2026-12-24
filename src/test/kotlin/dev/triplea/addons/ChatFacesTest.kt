package dev.triplea.addons

import dev.triplea.addons.feature.ChatFaces
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChatFacesTest {

    private val faces = ChatFaces.FACES.associate { it.shortcut to it.text }

    private fun say(text: String) = ChatFaces.replace(text, faces)
    private fun run(command: String) = ChatFaces.command(command, faces)

    @Test
    fun `shortcuts become faces`() {
        assertEquals("( ﾟ◡ﾟ)/", say("o/"))
        assertEquals("hi ( ﾟ◡ﾟ)/ all", say("hi O/ all"))
        assertEquals("= ＾● ⋏ ●＾ =(ᵔᴥᵔ)!", say(":cat::dog:!"))
        assertEquals("¯\\_(ツ)_/¯", say(":shrug:"))
    }

    @Test
    fun `other words and links stay`() {
        for (text in listOf("to/from", "go/no", "x<3", ":nothing:", "12:30:15", "https://a.b/:cat:/o/", "a  b ")) assertEquals(text, say(text))
    }

    @Test
    fun `only the message of a command changes`() {
        assertEquals("pc ( ﾟ◡ﾟ)/", run("pc o/"))
        assertEquals("p chat hi ❤", run("p chat hi <3"))
        assertEquals("msg o/ ( ﾟ◡ﾟ)/", run("msg o/ o/"))
        assertEquals("w Bob ( ﾟ◡ﾟ)/", run("w Bob o/"))
        assertEquals("r ( ﾟ◡ﾟ)/", run("r o/"))
        for (c in listOf("warp o/", "p invite o/", "p o/", "pc", "msg Bob", "g kick Bob o/")) assertEquals(c, run(c))
    }

    @Test
    fun `never longer than what the game accepts`() {
        val long = List(80) { "o/" }.joinToString(" ")
        assertTrue(say(long).length in 248..256)
        assertTrue(run("pc $long").length in 247..255)
        val full = "o/ " + "a".repeat(253)
        assertEquals(full, say(full))
    }

    @Test
    fun `every character can be sent and shortcuts are unique`() {
        assertEquals(ChatFaces.FACES.size, faces.size)
        for (f in ChatFaces.FACES) {
            assertEquals(f.shortcut.lowercase(), f.shortcut)
            assertTrue(f.text.none { it == '§' || it < ' ' || it.code == 127 || it.isSurrogate() }, f.shortcut)
        }
    }
}
