package dev.triplea.addons

import dev.triplea.addons.config.SecretFile
import dev.triplea.addons.data.LookServer
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SecretFileTest {

    @TempDir
    lateinit var dir: Path

    private val file get() = dir.resolve("tripleaddons").resolve("webhook.txt")
    private val secret get() = SecretFile(file)

    @Test
    fun `it is saved, changed and deleted`() {
        assertEquals("", secret.read())
        secret.write("one")
        secret.write("two")
        assertEquals("two", secret.read())
        secret.write("")
        assertFalse(Files.exists(file))
        secret.write("")
    }

    @Test
    fun `the one of an older version moves out of the config`() {
        val config = dir.resolve("config.json")
        Files.writeString(config, """{"enabled":true,"webhookUrl":"https://x","blacklist":[{"name":"Bob"}],"none":null,"n":0.1}""")
        secret.takeFrom(config, "webhookUrl")
        assertEquals("https://x", secret.read())
        assertEquals("""{"enabled":true,"blacklist":[{"name":"Bob"}],"none":null,"n":0.1}""", Files.readString(config).replace(Regex("\\s"), ""))

        Files.writeString(config, """{"webhookUrl":"https://older"}""")
        secret.takeFrom(config, "webhookUrl")
        assertEquals("https://x", secret.read(), "the one that is already here stays")
        assertFalse("webhookUrl" in Files.readString(config))
    }

    @Test
    fun `a broken config stays as it is`() {
        val config = dir.resolve("config.json")
        Files.writeString(config, "{\"webhookUrl\":\"https://x\"")
        secret.takeFrom(config, "webhookUrl")
        secret.takeFrom(dir.resolve("nothing.json"), "webhookUrl")
        assertEquals("""{"webhookUrl":"https://x"""", Files.readString(config))
        assertEquals("", secret.read())
    }

    @Test
    fun `the name of a cape is never a path`() {
        assertTrue(LookServer.isHash("0123456789abcdef0123456789abcdef"))
        for (bad in listOf("", "..", "../0123456789abcdef0123456789abcd", "0123456789ABCDEF0123456789ABCDEF", "0123456789abcdef0123456789abcdef\n")) assertFalse(LookServer.isHash(bad), bad)
    }
}
