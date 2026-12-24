package dev.triplea.addons

import dev.triplea.addons.data.LookServer
import dev.triplea.addons.feature.AccessNews
import dev.triplea.addons.feature.AccessNews.Known
import kotlin.test.Test
import kotlin.test.assertEquals

class AccessNewsTest {

    private fun has(size: Boolean = false, images: Int = 0, gifs: Int = 0, capes: Int = 0) =
        LookServer.Access(size, images, gifs, (0 until capes).map { "$it" }.toSet(), null, false, false)

    private fun news(old: Known, new: LookServer.Access) = AccessNews.words(AccessNews.given(old, new))

    @Test
    fun `what was given is told`() {
        assertEquals("1 image cape", news(Known(), has(images = 1)))
        assertEquals("your size", news(Known(images = 1), has(size = true, images = 1)))
        assertEquals("1 image cape, 2 GIF capes and your size", news(Known(), has(true, 1, 2)))
        assertEquals("1 GIF cape", news(Known(gifs = 1), has(gifs = 2)))
    }

    @Test
    fun `a cape that is approved or taken isn't news`() {
        assertEquals("", news(Known(images = 1), has(capes = 1)))
        assertEquals("", news(Known(gifs = 1), has(capes = 1)))
        assertEquals("", news(Known(true, 1, 1, 2), has()))
        assertEquals("", news(Known(true, 1), has(true, 1)))
    }

    @Test
    fun `one given while another was approved`() {
        assertEquals("1 cape", news(Known(images = 1), has(images = 1, capes = 1)))
        assertEquals("1 GIF cape", news(Known(images = 1), has(gifs = 1, capes = 1)))
    }
}
