package dev.triplea.addons

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import dev.triplea.addons.data.LookCache
import dev.triplea.addons.data.LookList
import dev.triplea.addons.data.LookServer
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LookCacheTest {

    private fun json(text: String) = JsonParser.parseString(text)
    private fun page(vararg looks: Pair<String, String>, reset: Boolean = false, seq: Long = 5) =
        LookServer.Changes(reset, seq, false, looks.map { it.first to json(it.second) })

    @Test
    fun `the list comes back the same`() {
        val dir = Files.createTempDirectory("looks")
        val file = dir.resolve("new").resolve("looks.json")
        val cache = LookCache(file, "https://one")
        assertNull(cache.read())
        // With a part this version doesn't know
        val looks = mapOf("a" to json("""{"size":{"height":60,"width":150},"hat":1}"""))
        cache.write(LookCache.Saved(7, 1234, looks))
        cache.write(LookCache.Saved(8, 1234, looks))
        val saved = assertNotNull(cache.read())
        assertEquals(8, saved.seq)
        assertEquals(1234, saved.since)
        assertEquals(looks, saved.looks)
        assertNull(LookCache(file, "https://another").read())
        Files.writeString(file, """{"server":"https://one","seq":""")
        assertNull(cache.read())
        dir.toFile().deleteRecursively()
    }

    @Test
    fun `changes on top of the list`() {
        val old = mapOf("a" to json("1"), "b" to json("2"))
        assertEquals(mapOf("b" to json("3"), "c" to json("4")), LookList.merge(old, 4, listOf(page("a" to "null", "b" to "3"), page("c" to "4"))))
        assertEquals(old, LookList.merge(old, 4, emptyList()))
        // Asked from the start, or the server started again
        assertEquals(mapOf("c" to json("4")), LookList.merge(old, 0, listOf(page("c" to "4"))))
        assertEquals(mapOf("c" to json("4")), LookList.merge(old, 4, listOf(page(reset = true), page("c" to "4"))))
    }

    @Test
    fun `the looks are there when the server is not`() {
        val dir = Files.createTempDirectory("looks")
        val file = dir.resolve("looks.json")
        val day = 24 * 60 * 60_000L
        val start = 100 * day
        val asked = ArrayList<Long>()
        var shown = emptyMap<String, JsonElement>()
        var answer: LookServer.Changes? = page("a" to "1", "b" to "2")
        // Like opening the game again
        fun open() = LookList(LookCache(file, "https://one"), { asked.add(it); answer ?: error("down") }) { shown = it }

        open().update(start)
        val both = mapOf("a" to json("1"), "b" to json("2"))
        assertEquals(both, shown)

        shown = emptyMap()
        answer = null
        val list = open()
        assertFails { list.update(start + day) }
        assertEquals(both, shown)

        answer = page("a" to "null", seq = 6)
        list.update(start + day)
        assertEquals(mapOf("b" to json("2")), shown)
        assertEquals(listOf(0L, 5L, 5L), asked)

        // An old list is still shown, but the whole of it is asked for
        shown = emptyMap()
        answer = null
        assertFails { open().update(start + 8 * day) }
        assertEquals(mapOf("b" to json("2")), shown)
        assertEquals(0L, asked.last())
        dir.toFile().deleteRecursively()
    }
}
