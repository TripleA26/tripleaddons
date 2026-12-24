package dev.triplea.addons

import dev.triplea.addons.feature.CapeFile
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CapeFileTest {

    private fun png(w: Int, h: Int, color: (Int, Int) -> Int): ByteArray {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until h) for (x in 0 until w) img.setRGB(x, y, color(x, y))
        return ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
    }

    private fun file(name: String) = javaClass.getResourceAsStream("/capes/$name")!!.use { it.readBytes() }
    private fun bake(bytes: ByteArray, readAs: Int = CapeFile.AUTO) = CapeFile.bake(CapeFile.read(bytes), readAs, 50, BooleanArray(2048) { true })

    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    @Test
    fun `a normal cape stays as it is`() {
        val b = bake(png(64, 32) { x, y -> if (x < 22 && y < 17) red else 0 })
        assertFalse(b.picture)
        assertFalse(b.wings)
        assertEquals(1, b.scale)
        assertEquals(red, b.frames[0][5 * 64 + 5])
    }

    @Test
    fun `big capes keep their detail and odd sizes are placed right`() {
        assertEquals(8, bake(png(512, 256) { _, _ -> red }).scale)
        val b = bake(png(46, 22) { x, _ -> if (x < 22) red else blue })
        assertFalse(b.picture)
        assertTrue(b.wings)
        assertEquals(red, b.frames[0][5 * b.width + 5])
        assertEquals(blue, b.frames[0][5 * b.width + 30])
    }

    @Test
    fun `strips of capes are frames`() {
        val b = bake(png(64, 96) { x, y -> if (x < 22 && y % 32 < 17) (if (y < 32) red else blue) else 0 })
        assertEquals(3, b.frames.size)
        assertEquals(red, b.frames[0][5 * 64 + 5])
        assertEquals(blue, b.frames[1][5 * 64 + 5])
        assertEquals(1, b.frameAt(150))
        assertEquals(0, b.frameAt(300))
    }

    @Test
    fun `gif and animated png`() {
        for (name in listOf("foto.gif", "anim_apng.png")) {
            val b = bake(file(name))
            assertTrue(b.frames.size > 1, name)
            assertTrue(b.picture, name)
            assertEquals(320, b.sourceW)
            assertFalse(b.frames[0].contentEquals(b.frames[b.frames.size / 2]), name)
        }
    }

    @Test
    fun `nothing is see-through and rubbish is refused`() {
        val b = bake(png(30, 30) { _, _ -> 0x40FF0000 })
        assertTrue((0 until 17 * b.scale).all { y -> (0 until 22 * b.scale).all { x -> (b.frames[0][y * b.width + x] ushr 24) == 255 } })
        assertFailsWith<IllegalArgumentException> { CapeFile.read("hola".toByteArray()) }
    }

    @Test
    fun `the capes of the mod can be read`() {
        for ((name, h) in listOf("rune" to 32, "nebula" to 64, "embers" to 32, "aurora" to 64, "necron" to 32, "storm" to 32, "goldor" to 32, "maxor" to 32)) {
            val bytes = javaClass.getResourceAsStream("/assets/tripleaddons/capes/$name.png")!!.use { it.readBytes() }
            val b = CapeFile.bake(CapeFile.readStrip(bytes, h, 100), CapeFile.AUTO, 50, null)
            assertTrue(b.picture, name)
            assertEquals(name != "rune", b.frames.size > 1, name)
        }
    }

    @Test
    fun `the copy for the others is small and looks the same`() {
        fun copy(bytes: ByteArray, readAs: Int = CapeFile.AUTO) = CapeFile.shrink(CapeFile.read(bytes), readAs, 50).also { assertTrue(it.size <= CapeFile.MAX_SHARED_BYTES) }
        fun back(bytes: ByteArray) = CapeFile.bake(CapeFile.readShared(bytes), CapeFile.AUTO, 50, BooleanArray(2048) { true }, CapeFile.MAX_SHARED_PIXELS)

        val cape = png(64, 32) { x, y -> if (x < 22 && y < 17) red else if (x in 24..40 && y < 20) blue else 0 }
        assertEquals(bake(cape).frames[0].toList(), back(copy(cape)).frames[0].toList())

        // Noise is the worst for the size
        val random = java.util.Random(1)
        val photo = back(copy(png(1000, 1600) { _, _ -> random.nextInt() or 0xFF000000.toInt() }))
        assertTrue(photo.picture && photo.wings)

        for (name in listOf("foto.gif", "anim_apng.png")) {
            val whole = bake(file(name))
            val small = back(copy(file(name)))
            assertTrue(small.frames.size in 2..60, name)
            assertTrue(kotlin.math.abs(small.delays.sum() - whole.delays.sum()) <= 20 * small.frames.size, name)
        }
        assertEquals(red, back(copy(png(100, 100) { _, _ -> red }, CapeFile.PICTURE)).let { it.frames[0][5 * it.width * it.scale + 5 * it.scale] })
    }

    @Test
    fun `what isn't a small picture is not opened`() {
        assertFailsWith<IllegalArgumentException> { CapeFile.readShared(png(1000, 10) { _, _ -> red }) }
        assertFailsWith<IllegalArgumentException> { CapeFile.readShared(ByteArray(300_000)) }
        assertFailsWith<IllegalArgumentException> { CapeFile.readShared("<html><body>hello, this is not a cape</body></html>".toByteArray()) }
    }

    // ───────────────────────── Cut by hand ─────────────────────────

    private val green = 0xFF00FF00.toInt()
    private val white = 0xFFFFFFFF.toInt()
    /** 40x20: red, green, blue and white quarters. */
    private val quarters = CapeFile.read(png(40, 20) { x, y -> if (y < 10) (if (x < 20) red else green) else if (x < 20) blue else white })

    /** Colors of the four corners and the middle of the top and the bottom. */
    private fun corners(c: CapeFile.Cut, p: CapeFile.Picture = quarters) = CapeFile.cut(p, c).frames[0].let { i ->
        listOf(i.getRGB(1, 1), i.getRGB(i.width - 2, 1), i.getRGB(1, i.height - 2), i.getRGB(i.width - 2, i.height - 2))
    }

    @Test
    fun `turned and mirrored pictures`() {
        assertEquals(listOf(red, green, blue, white), corners(CapeFile.Cut()))
        assertEquals(listOf(blue, red, white, green), corners(CapeFile.Cut(turn = 1)))
        assertEquals(listOf(white, blue, green, red), corners(CapeFile.Cut(turn = 2)))
        assertEquals(listOf(green, white, red, blue), corners(CapeFile.Cut(turn = 3)))
        assertEquals(listOf(green, red, white, blue), corners(CapeFile.Cut(mirror = true)))
        assertEquals(listOf(red, blue, green, white), corners(CapeFile.Cut(mirror = true, turn = 3)))
    }

    @Test
    fun `zoom and background`() {
        assertEquals(listOf(red, red, red, red), corners(CapeFile.Cut(x = 0f, y = 0f, zoom = 300f)))
        val fill = 0x123456
        val whole = CapeFile.Cut(fill = fill).let { it.copy(zoom = it.whole(40, 20)) }
        assertEquals(List(4) { fill or 0xFF000000.toInt() }, corners(whole))
        val img = CapeFile.cut(quarters, whole).frames[0]
        assertEquals(red, img.getRGB(1, img.height / 2 - 2))
        assertEquals(white, img.getRGB(img.width - 2, img.height / 2 + 2))
        assertEquals(16.0 / 10, img.height.toDouble() / img.width)
    }

    @Test
    fun `without changes it is the same as before`() {
        for (at in listOf(0, 50, 100)) for (name in listOf("foto.gif", "anim_apng.png")) {
            val p = CapeFile.read(file(name))
            val old = CapeFile.bake(p, CapeFile.PICTURE, at, null)
            val new = CapeFile.bake(CapeFile.cut(p, CapeFile.Cut.at(p.width, p.height, at)), CapeFile.AUTO, 50, null)
            assertTrue(new.picture)
            assertEquals(old.scale, new.scale)
            val far = old.frames[0].indices.count { i -> (0..16 step 8).any { kotlin.math.abs(((old.frames[0][i] shr it) and 0xFF) - ((new.frames[0][i] shr it) and 0xFF)) > 40 } }
            assertTrue(far < old.frames[0].size / 100, "$name $at: $far")
        }
    }

    @Test
    fun `part of an animation and settings that make no sense`() {
        val p = CapeFile.read(file("foto.gif"))
        val some = CapeFile.cut(p, CapeFile.Cut(first = 2, last = 4))
        assertEquals(p.delays.slice(2..4), some.delays.toList())
        assertEquals(1, CapeFile.cut(p, CapeFile.Cut(first = 3, last = 3)).frames.size)
        val odd = CapeFile.Cut(Float.NaN, 9f, -5f, -7, true, -1, 999, 900)
        assertEquals(1, CapeFile.cut(p, odd).frames.size)
        assertEquals(odd.fixed(p.width, p.height, p.frames.size), odd.fixed(p.width, p.height, p.frames.size).fixed(p.width, p.height, p.frames.size))
        val small = CapeFile.readShared(CapeFile.shrink(some, CapeFile.AUTO, 50))
        assertEquals(3, small.frames.size)
    }
}
