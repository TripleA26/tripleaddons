package dev.triplea.addons

import com.sun.net.httpserver.HttpServer
import dev.triplea.addons.data.Prices
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.zip.GZIPOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DownloadTest {

    @Test
    fun `reads plain and compressed answers`() {
        val text = """{"name":"Necron's Handle ✯"}"""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        fun answer(path: String, code: Int, body: ByteArray, gzip: Boolean = false) = server.createContext(path) { x ->
            if (gzip) x.responseHeaders.add("Content-Encoding", "gzip")
            x.sendResponseHeaders(code, body.size.toLong())
            x.responseBody.use { it.write(body) }
        }
        answer("/plain", 200, text.toByteArray())
        answer("/gzip", 200, ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(text.toByteArray()) } }.toByteArray(), gzip = true)
        answer("/down", 525, ByteArray(1))
        server.start()
        try {
            val url = "http://127.0.0.1:${server.address.port}"
            assertEquals(text, Prices.get("$url/plain"))
            assertEquals(text, Prices.get("$url/gzip"))
            assertFailsWith<IllegalStateException> { Prices.get("$url/down") }
        } finally {
            server.stop(0)
        }
    }
}
