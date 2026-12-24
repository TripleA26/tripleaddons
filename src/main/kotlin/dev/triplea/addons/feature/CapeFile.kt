package dev.triplea.addons.feature

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.util.zip.CRC32
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageTypeSpecifier
import javax.imageio.metadata.IIOMetadataNode
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Reads a cape file and turns it into the 64x32 layout the game uses (or a multiple of it). Takes capes (64x32, 46x22,
 * 22x17 and bigger), strips of frames one under another, GIF, animated PNG, and any other picture, which is cut to the
 * shape of the cape. No Minecraft classes, so it can be tested alone.
 */
object CapeFile {

    const val AUTO = 0
    const val CAPE = 1
    const val PICTURE = 2

    const val MAX_BYTES = 40L * 1024 * 1024
    private const val MAX_SIDE = 4096
    private const val MAX_FRAMES = 240
    /** All the frames of a cape together, in pixels (4 bytes each). */
    private const val MAX_PIXELS = 12_000_000L

    private const val FLOOR = 0x15181C

    class Picture(val frames: List<BufferedImage>, val delays: IntArray, val fileW: Int = frames[0].width, val fileH: Int = frames[0].height) {
        val width get() = frames[0].width
        val height get() = frames[0].height
    }

    /** @property frames ARGB pixels of each frame, [scale]*64 x [scale]*32 */
    class Baked(
        val scale: Int, val frames: List<IntArray>, val delays: IntArray, val picture: Boolean, val wings: Boolean,
        val sourceW: Int, val sourceH: Int,
    ) {
        val width get() = 64 * scale
        val height get() = 32 * scale
        private val total = delays.sumOf { it.toLong() }

        fun frameAt(ms: Long): Int {
            if (frames.size < 2) return 0
            var t = ms % total
            for (i in delays.indices) { t -= delays[i]; if (t < 0) return i }
            return 0
        }
    }

    // ───────────────────────── Reading ─────────────────────────

    /** Whether a file that starts like this is of a kind that can be read, whatever its name says. */
    fun isPicture(start: ByteArray): Boolean {
        val s = String(start, Charsets.ISO_8859_1)
        return s.startsWith("\u0089PNG") || s.startsWith("GIF8") || s.startsWith("\u00FF\u00D8")
    }

    fun read(bytes: ByteArray): Picture {
        val head = String(bytes, 0, min(6, bytes.size), Charsets.ISO_8859_1)
        val pic = when {
            head.startsWith("GIF8") -> readGif(bytes)
            head.startsWith("\u0089PNG") -> readApng(bytes) ?: single(bytes)
            else -> single(bytes)
        }
        return splitStrip(pic)
    }

    /** Frames of [height] pixels one under another, for the capes that come with the mod. */
    fun readStrip(bytes: ByteArray, height: Int, delay: Int): Picture {
        val all = single(bytes).frames[0]
        val n = max(1, all.height / height)
        return Picture(List(n) { all.getSubimage(0, it * height, all.width, height) }, IntArray(n) { delay })
    }

    private fun single(bytes: ByteArray): Picture {
        val img = ImageIO.read(ByteArrayInputStream(bytes)) ?: throw IllegalArgumentException("Not a PNG, GIF or JPG")
        check(img.width, img.height)
        return Picture(listOf(img), intArrayOf(100))
    }

    private fun check(w: Int, h: Int) {
        require(w in 1..MAX_SIDE && h in 1..MAX_SIDE * 8 && w.toLong() * h <= 64_000_000L) { "The picture is too big" }
    }

    private fun canvas(w: Int, h: Int) = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)

    /** Big animations are made smaller as they are read: a cape never needs more, and it keeps the memory low. */
    private fun keep(img: BufferedImage, frames: Int): BufferedImage {
        val limit = if (frames > 60) 256 else 512
        val f = max(1, max(img.width, img.height) / limit)
        val w = max(1, img.width / f)
        val h = max(1, img.height / f)
        val out = canvas(w, h)
        if (f == 1) { out.createGraphics().apply { drawImage(img, 0, 0, null); dispose() }; return out }
        val src = img.getRGB(0, 0, img.width, img.height, null, 0, img.width)
        val px = IntArray(w * h)
        scale(src, img.width, img.height, 0.0, 0.0, img.width.toDouble(), img.height.toDouble(), px, w, 0, 0, w, h)
        out.setRGB(0, 0, w, h, px, 0, w)
        return out
    }

    private fun readGif(bytes: ByteArray): Picture {
        val reader = ImageIO.getImageReadersByFormatName("gif").next()
        ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { stream ->
            reader.input = stream
            val count = min(reader.getNumImages(true), MAX_FRAMES)
            // The size is in the header, after "GIF89a"
            val w = (bytes[6].toInt() and 0xFF) or ((bytes[7].toInt() and 0xFF) shl 8)
            val h = (bytes[8].toInt() and 0xFF) or ((bytes[9].toInt() and 0xFF) shl 8)
            check(w, h)
            val screen = canvas(w, h)
            val g = screen.createGraphics()
            val frames = ArrayList<BufferedImage>()
            val delays = ArrayList<Int>()
            for (i in 0 until count) {
                val img = reader.read(i)
                val meta = reader.getImageMetadata(i)
                val root = meta.getAsTree(meta.nativeMetadataFormatName) as IIOMetadataNode
                fun node(name: String) = root.getElementsByTagName(name).item(0) as? IIOMetadataNode
                val at = node("ImageDescriptor")
                val control = node("GraphicControlExtension")
                val x = at?.getAttribute("imageLeftPosition")?.toIntOrNull() ?: 0
                val y = at?.getAttribute("imageTopPosition")?.toIntOrNull() ?: 0
                val disposal = control?.getAttribute("disposalMethod") ?: "none"
                val before = if (disposal == "restoreToPrevious") copy(screen) else null
                g.drawImage(img, x, y, null)
                frames.add(keep(screen, count))
                // Browsers show 0 and 1 hundredths as 10
                val cs = control?.getAttribute("delayTime")?.toIntOrNull() ?: 10
                delays.add(if (cs <= 1) 100 else cs * 10)
                if (disposal == "restoreToBackgroundColor") clear(screen, x, y, img.width, img.height)
                if (before != null) put(screen, before)
            }
            g.dispose()
            reader.dispose()
            require(frames.isNotEmpty()) { "The GIF has no pictures" }
            return Picture(frames, delays.toIntArray(), w, h)
        }
    }

    private fun copy(img: BufferedImage) = canvas(img.width, img.height).also { put(it, img) }

    private fun put(to: BufferedImage, from: BufferedImage) {
        to.setRGB(0, 0, to.width, to.height, from.getRGB(0, 0, to.width, to.height, null, 0, to.width), 0, to.width)
    }

    private fun clear(img: BufferedImage, x: Int, y: Int, w: Int, h: Int) {
        for (yy in max(0, y) until min(img.height, y + h)) for (xx in max(0, x) until min(img.width, x + w)) img.setRGB(xx, yy, 0)
    }

    /** Animated PNG: each frame is put back together as a normal PNG. null when it isn't animated. */
    private fun readApng(bytes: ByteArray): Picture? {
        class Frame(val w: Int, val h: Int, val x: Int, val y: Int, val delay: Int, val dispose: Int, val blend: Int) {
            val data = ByteArrayOutputStream()
        }
        val input = DataInputStream(ByteArrayInputStream(bytes))
        input.skipBytes(8)
        var header: ByteArray? = null
        val shared = ArrayList<Pair<String, ByteArray>>()
        val list = ArrayList<Frame>()
        var animated = false
        while (input.available() >= 12) {
            val length = input.readInt()
            if (length < 0 || length > input.available()) break
            val type = String(ByteArray(4).also { input.readFully(it) }, Charsets.ISO_8859_1)
            val data = ByteArray(length).also { input.readFully(it) }
            input.readInt()
            when (type) {
                "IHDR" -> header = data
                "acTL" -> animated = true
                "PLTE", "tRNS" -> shared.add(type to data)
                "fcTL" -> {
                    val f = DataInputStream(ByteArrayInputStream(data))
                    f.readInt()
                    val w = f.readInt(); val h = f.readInt(); val x = f.readInt(); val y = f.readInt()
                    val num = f.readUnsignedShort(); val den = f.readUnsignedShort().let { if (it == 0) 100 else it }
                    val ms = num * 1000 / den
                    list.add(Frame(w, h, x, y, if (ms <= 10) 100 else ms, f.readUnsignedByte(), f.readUnsignedByte()))
                }
                "IDAT" -> list.lastOrNull()?.data?.write(data)
                "fdAT" -> list.lastOrNull()?.data?.write(data, 4, max(0, data.size - 4))
                "IEND" -> break
            }
        }
        val head = header ?: return null
        if (!animated || list.size < 2) return null
        val sizes = DataInputStream(ByteArrayInputStream(head))
        val w = sizes.readInt()
        val h = sizes.readInt()
        check(w, h)
        val screen = canvas(w, h)
        val count = min(list.size, MAX_FRAMES)
        val frames = ArrayList<BufferedImage>()
        for (f in list.take(count)) {
            check(f.w, f.h)
            val png = ByteArrayOutputStream()
            png.write(bytes, 0, 8)
            chunk(png, "IHDR", head.copyOf().also { putInt(it, 0, f.w); putInt(it, 4, f.h) })
            for ((type, data) in shared) chunk(png, type, data)
            chunk(png, "IDAT", f.data.toByteArray())
            chunk(png, "IEND", ByteArray(0))
            val img = ImageIO.read(ByteArrayInputStream(png.toByteArray())) ?: return null
            val before = if (f.dispose == 2) copy(screen) else null
            if (f.blend == 0) clear(screen, f.x, f.y, f.w, f.h)
            screen.createGraphics().apply { drawImage(img, f.x, f.y, null); dispose() }
            frames.add(keep(screen, count))
            if (f.dispose == 1) clear(screen, f.x, f.y, f.w, f.h)
            if (before != null) put(screen, before)
        }
        return Picture(frames, IntArray(count) { list[it].delay }, w, h)
    }

    private fun putInt(b: ByteArray, at: Int, v: Int) { for (i in 0..3) b[at + i] = (v shr (24 - i * 8)).toByte() }

    private fun chunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val name = type.toByteArray(Charsets.ISO_8859_1)
        val crc = CRC32().apply { update(name); update(data) }.value.toInt()
        val four = ByteArray(4)
        putInt(four, 0, data.size); out.write(four)
        out.write(name); out.write(data)
        putInt(four, 0, crc); out.write(four)
    }

    /** A still picture that is really 64x32 capes one under another: the part of each one that no cape uses is empty. */
    private fun splitStrip(p: Picture): Picture {
        val img = p.frames[0]
        val w = img.width
        val each = w / 2
        if (p.frames.size > 1 || w % 64 != 0 || img.height <= each || img.height % each != 0) return p
        val s = w / 64
        for (y in 0 until each) for (x in 47 * s until w) if ((img.getRGB(x, y) ushr 24) > 8) return p
        val n = min(MAX_FRAMES, img.height / each)
        return Picture(List(n) { img.getSubimage(0, it * each, w, each) }, IntArray(n) { 100 })
    }

    // ───────────────────────── Cut by hand ─────────────────────────

    /** What you see behind the see-through parts, and around a picture that doesn't fill the cape. */
    const val DARK = FLOOR

    /** How a picture is placed on the cape. The picture is mirrored first and then turned. */
    data class Cut(
        /** Middle of the cape on the turned picture, 0..1. */
        val x: Float = 0.5f,
        val y: Float = 0.5f,
        /** Percent. With 100 the cape is as much of the picture as it can, without leaving a gap. */
        val zoom: Float = 100f,
        /** Quarter turns to the right. */
        val turn: Int = 0,
        val mirror: Boolean = false,
        val fill: Int = DARK,
        /** Frames of an animation, both included. -1 = until the end. */
        val first: Int = 0,
        val last: Int = -1,
    ) {
        /** Always something that can be drawn, whatever the file of settings says. */
        fun fixed(w: Int, h: Int, frames: Int): Cut {
            val z = if (zoom.isFinite()) zoom.coerceIn(MIN_ZOOM, MAX_ZOOM) else 100f
            val t = Math.floorMod(turn, 4)
            val (cw, ch) = size(w, h, t, z)
            val (tw, th) = if (t % 2 == 0) w to h else h to w
            fun middle(v: Float, part: Double): Float {
                val a = (part / 2).toFloat()
                return (if (v.isFinite()) v else 0.5f).coerceIn(min(a, 1 - a), max(a, 1 - a))
            }
            val end = if (last < 0) frames - 1 else last.coerceIn(0, frames - 1)
            return Cut(middle(x, cw / tw), middle(y, ch / th), z, t, mirror, fill and 0xFFFFFF, first.coerceIn(0, end), if (end == frames - 1) -1 else end)
        }

        /** The zoom that shows the whole picture. */
        fun whole(w: Int, h: Int): Float {
            val (cw, ch) = size(w, h, turn, 100f)
            val (tw, th) = if (turn % 2 == 0) w to h else h to w
            return (100 * min(cw / tw, ch / th)).toFloat().coerceIn(MIN_ZOOM, 100f)
        }

        companion object {
            const val MIN_ZOOM = 10f
            const val MAX_ZOOM = 800f

            /** Width and height of the cape, in pixels of the turned picture. */
            fun size(w: Int, h: Int, turn: Int, zoom: Float): Pair<Double, Double> {
                val c = if (turn % 2 == 0) crop(w, h, 50) else crop(h, w, 50)
                return c[2] * 100 / zoom to c[3] * 100 / zoom
            }

            /** What [position] was before the pictures could be cut by hand. */
            fun at(w: Int, h: Int, position: Int): Cut {
                val c = crop(w, h, position)
                return Cut(((c[0] + c[2] / 2) / w).toFloat(), ((c[1] + c[3] / 2) / h).toFloat())
            }
        }
    }

    /** The part of the picture that you chose, with the shape of the cape. */
    fun cut(p: Picture, cut: Cut): Picture {
        val c = cut.fixed(p.width, p.height, p.frames.size)
        val kept = c.first..(if (c.last < 0) p.frames.size - 1 else c.last)
        val (cw, ch) = Cut.size(p.width, p.height, c.turn, c.zoom)
        val u = detail(min(cw / 10, ch / 16), kept.count(), MAX_PIXELS)
        val w = 10 * u
        val h = 16 * u
        val (tw, th) = if (c.turn % 2 == 0) p.width to p.height else p.height to p.width
        val x = c.x * tw - cw / 2
        val y = c.y * th - ch / 2
        val step = cw / w
        // Only where there is picture; the rest stays empty
        val x0 = ceil(-x / step - 0.5).toInt().coerceIn(0, w)
        val x1 = ceil((tw - x) / step - 0.5).toInt().coerceIn(x0, w)
        val y0 = ceil(-y / step - 0.5).toInt().coerceIn(0, h)
        val y1 = ceil((th - y) / step - 0.5).toInt().coerceIn(y0, h)
        val frames = p.frames.slice(kept).map { img ->
            val src = turned(img, c.turn, c.mirror)
            val px = IntArray(w * h)
            scale(src, tw, th, x + x0 * step, y + y0 * step, (x1 - x0) * step, (y1 - y0) * step, px, w, x0, y0, x1 - x0, y1 - y0)
            for (i in px.indices) px[i] = opaque(px[i], c.fill)
            canvas(w, h).also { it.setRGB(0, 0, w, h, px, 0, w) }
        }
        return Picture(frames, p.delays.sliceArray(kept), p.fileW, p.fileH)
    }

    private fun turned(img: BufferedImage, turn: Int, mirror: Boolean): IntArray {
        val w = img.width
        val h = img.height
        val src = img.getRGB(0, 0, w, h, null, 0, w)
        if (turn == 0 && !mirror) return src
        val out = IntArray(w * h)
        val tw = if (turn % 2 == 0) w else h
        for (y in 0 until h) for (x in 0 until w) {
            val mx = if (mirror) w - 1 - x else x
            val at = when (turn) {
                0 -> y * tw + mx
                1 -> mx * tw + h - 1 - y
                2 -> (h - 1 - y) * tw + w - 1 - mx
                else -> (w - 1 - mx) * tw + y
            }
            out[at] = src[y * w + x]
        }
        return out
    }

    /** A frame for the screen of the editor, at most [most] pixels wide or tall. */
    fun small(img: BufferedImage, most: Int): BufferedImage {
        val f = max(1.0, max(img.width, img.height) / most.toDouble())
        val w = max(1, (img.width / f).roundToInt())
        val h = max(1, (img.height / f).roundToInt())
        val px = IntArray(w * h)
        scale(img.getRGB(0, 0, img.width, img.height, null, 0, img.width), img.width, img.height, 0.0, 0.0, img.width.toDouble(), img.height.toDouble(), px, w, 0, 0, w, h)
        return canvas(w, h).also { it.setRGB(0, 0, w, h, px, 0, w) }
    }

    // ───────────────────────── Layout ─────────────────────────

    /** Pixels of the texture for each one of the cape: a power of two, less when there are many frames. */
    private fun detail(density: Double, frames: Int, maxPixels: Long): Int {
        var u = 1
        while (u < 16 && u < density) u *= 2
        while (u > 1 && frames.toLong() * 2048 * u * u > maxPixels) u /= 2
        return u
    }

    /** Size in cape pixels of the layout a picture of this shape has, or null when it isn't a cape. */
    private fun layout(w: Int, h: Int): Pair<Int, Int>? =
        listOf(64 to 32, 46 to 22, 22 to 17).firstOrNull { (lw, lh) -> abs(w.toDouble() * lh / (h.toDouble() * lw) - 1) < 0.008 }

    /** Whether [readAs] takes it as a picture to put on the cape, and not as a cape already made. */
    fun isPicture(p: Picture, readAs: Int) = readAs == PICTURE || (readAs == AUTO && layout(p.width, p.height) == null)

    /**
     * @param readAs [AUTO], [CAPE] or [PICTURE]
     * @param position 0..100: which part of a picture stays when it doesn't have the shape of the cape
     * @param wingMask which pixels of the 64x32 layout belong to the elytra, to put pictures on it too
     */
    fun bake(p: Picture, readAs: Int, position: Int, wingMask: BooleanArray?, maxPixels: Long = MAX_PIXELS): Baked {
        val found = layout(p.width, p.height)
        val cape = readAs == CAPE || (readAs == AUTO && found != null)
        val crop = crop(p.width, p.height, position)
        val density = if (cape) p.width / (found?.first ?: 64).toDouble() else min(crop[2] / 10, crop[3] / 16)
        val u = detail(density, p.frames.size, maxPixels)
        var wings = false
        val out = p.frames.map { img ->
            val src = img.getRGB(0, 0, img.width, img.height, null, 0, img.width)
            val px = IntArray(2048 * u * u)
            if (cape) {
                val (lw, lh) = found ?: (64 to 32)
                scale(src, img.width, img.height, 0.0, 0.0, img.width.toDouble(), img.height.toDouble(), px, 64 * u, 0, 0, lw * u, lh * u)
                if (!wings) wings = hasWings(px, u)
            } else {
                picture(src, img.width, img.height, crop, px, u, wingMask)
                wings = wingMask != null
            }
            flatten(px, u)
            px
        }
        return Baked(u, out, p.delays, !cape, wings, p.fileW, p.fileH)
    }

    /** x, y, width, height of the 10:16 part of the picture that is used. */
    private fun crop(w: Int, h: Int, position: Int): DoubleArray {
        val at = position.coerceIn(0, 100) / 100.0
        val cw = min(w.toDouble(), h * 10 / 16.0)
        val ch = min(h.toDouble(), w * 16 / 10.0)
        return doubleArrayOf((w - cw) * at, (h - ch) * at, cw, ch)
    }

    private fun picture(src: IntArray, w: Int, h: Int, c: DoubleArray, px: IntArray, u: Int, wingMask: BooleanArray?) {
        fun put(sx: Double, sy: Double, sw: Double, sh: Double, dx: Int, dy: Int, dw: Int, dh: Int) =
            scale(src, w, h, sx, sy, sw, sh, px, 64 * u, dx * u, dy * u, dw * u, dh * u)
        val (x, y, cw, ch) = c.toList()
        val edgeX = cw / 10
        val edgeY = ch / 16
        put(x, y, edgeX, ch, 0, 1, 1, 16)
        put(x + cw - edgeX, y, edgeX, ch, 11, 1, 1, 16)
        put(x, y, cw, edgeY, 1, 0, 10, 1)
        put(x, y + ch - edgeY, cw, edgeY, 11, 0, 10, 1)
        put(x, y, cw, ch, 1, 1, 10, 16)
        put(x, y, cw, ch, 12, 1, 10, 16)
        // The side against your back is darker
        for (yy in u until 17 * u) for (xx in 12 * u until 22 * u) px[yy * 64 * u + xx] = darker(px[yy * 64 * u + xx])
        if (wingMask == null) return
        put(x, y, cw, ch, 24, 2, 10, 20)
        put(x, y, cw, ch, 36, 2, 10, 20)
        put(x, y, edgeX, ch, 22, 2, 2, 20)
        put(x + cw - edgeX, y, edgeX, ch, 34, 2, 2, 20)
        put(x, y, cw, edgeY, 24, 0, 20, 2)
        for (yy in 0 until 32 * u) for (xx in 22 * u until 64 * u) if (!wingMask[yy / u * 64 + xx / u]) px[yy * 64 * u + xx] = 0
    }

    private fun darker(c: Int) = (c and 0xFF000000.toInt()) or ((c ushr 1) and 0x7F7F7F)

    private fun hasWings(px: IntArray, u: Int): Boolean {
        for (y in 0 until 22 * u) for (x in 23 * u until 46 * u) if ((px[y * 64 * u + x] ushr 24) > 128) return true
        return false
    }

    /** The game draws the cape without transparency, so see-through parts get a dark lining. */
    private fun flatten(px: IntArray, u: Int) {
        for (y in 0 until 17 * u) for (x in 0 until 22 * u) {
            val i = y * 64 * u + x
            px[i] = opaque(px[i])
        }
    }

    private fun opaque(c: Int, back: Int = FLOOR): Int {
        val a = c ushr 24
        if (a == 255) return c
        fun ch(s: Int) = (((c shr s) and 0xFF) * a + ((back shr s) and 0xFF) * (255 - a)) / 255 shl s
        return 0xFF000000.toInt() or ch(16) or ch(8) or ch(0)
    }

    /** Copies a part of [src] to a part of [dst]: averages when it gets smaller, keeps the pixels sharp when it gets bigger. */
    private fun scale(
        src: IntArray, sw: Int, sh: Int, x: Double, y: Double, w: Double, h: Double,
        dst: IntArray, stride: Int, dx: Int, dy: Int, dw: Int, dh: Int,
    ) {
        if (dw <= 0 || dh <= 0) return
        val stepX = w / dw
        val stepY = h / dh
        for (j in 0 until dh) {
            val y0 = y + j * stepY
            val ya = floor(if (stepY <= 1) y0 + stepY / 2 else y0).toInt().coerceIn(0, sh - 1)
            val yb = if (stepY <= 1) ya + 1 else ceil(y0 + stepY - 1e-6).toInt().coerceIn(ya + 1, sh)
            for (i in 0 until dw) {
                val x0 = x + i * stepX
                val xa = floor(if (stepX <= 1) x0 + stepX / 2 else x0).toInt().coerceIn(0, sw - 1)
                val xb = if (stepX <= 1) xa + 1 else ceil(x0 + stepX - 1e-6).toInt().coerceIn(xa + 1, sw)
                val at = (dy + j) * stride + dx + i
                if (xb - xa == 1 && yb - ya == 1) { dst[at] = src[ya * sw + xa]; continue }
                var a = 0L; var r = 0L; var g = 0L; var b = 0L
                for (yy in ya until yb) for (xx in xa until xb) {
                    val c = src[yy * sw + xx]
                    val ca = (c ushr 24).toLong()
                    a += ca; r += ((c shr 16) and 0xFF) * ca; g += ((c shr 8) and 0xFF) * ca; b += (c and 0xFF) * ca
                }
                val n = (yb - ya) * (xb - xa)
                dst[at] = if (a == 0L) 0 else ((a.toDouble() / n).roundToInt() shl 24) or ((r / a).toInt() shl 16) or ((g / a).toInt() shl 8) or (b / a).toInt()
            }
        }
    }

    // ───────────────────────── For the other players ─────────────────────────

    const val MAX_SHARED_BYTES = 256 * 1024
    private const val MAX_SHARED_SIDE = 512
    private const val MAX_SHARED_FRAMES = 60
    /** All the frames of the cape of another player. There can be many players on the screen. */
    const val MAX_SHARED_PIXELS = 2_000_000L

    /**
     * The cape in a file of up to [MAX_SHARED_BYTES]: only the part that is seen, with fewer frames and detail if it
     * is needed. Drawn again from zero, so nothing else that was in the file of the player is sent.
     */
    fun shrink(p: Picture, readAs: Int, position: Int): ByteArray {
        val found = layout(p.width, p.height)
        val cape = readAs == CAPE || (readAs == AUTO && found != null)
        val (lw, lh) = if (cape) found ?: (64 to 32) else 10 to 16
        val area = if (cape) doubleArrayOf(0.0, 0.0, p.width.toDouble(), p.height.toDouble()) else crop(p.width, p.height, position)
        val density = min(area[2] / lw, area[3] / lh)
        fun drawn(img: BufferedImage, u: Int): BufferedImage {
            val px = IntArray(lw * u * lh * u)
            scale(img.getRGB(0, 0, img.width, img.height, null, 0, img.width), img.width, img.height, area[0], area[1], area[2], area[3], px, lw * u, 0, 0, lw * u, lh * u)
            for (i in px.indices) px[i] = if (cape) (if ((px[i] ushr 24) < 128) 0 else px[i] or 0xFF000000.toInt()) else opaque(px[i])
            return canvas(lw * u, lh * u).also { it.setRGB(0, 0, lw * u, lh * u, px, 0, lw * u) }
        }
        fun useful(u: Int) = u == 1 || u / 2 < density
        if (p.frames.size == 1) {
            for (u in listOf(8, 4, 2, 1)) if (useful(u)) {
                val out = ByteArrayOutputStream()
                ImageIO.write(drawn(p.frames[0], u), "png", out)
                if (out.size() <= MAX_SHARED_BYTES) return out.toByteArray()
            }
        } else {
            for (u in listOf(4, 2, 1)) if (useful(u)) for (most in listOf(MAX_SHARED_FRAMES, MAX_SHARED_FRAMES / 2)) {
                val step = (p.frames.size + most - 1) / most
                val kept = p.frames.indices step step
                val delays = kept.map { i -> (i until min(i + step, p.delays.size)).sumOf { p.delays[it] } }
                val bytes = gif(kept.map { drawn(p.frames[it], u) }, delays)
                if (bytes.size <= MAX_SHARED_BYTES) return bytes
            }
        }
        throw IllegalArgumentException("Too big to share")
    }

    private fun gif(frames: List<BufferedImage>, delays: List<Int>): ByteArray {
        val out = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("gif").next()
        ImageIO.createImageOutputStream(out).use { stream ->
            writer.output = stream
            writer.prepareWriteSequence(null)
            for ((i, img) in frames.withIndex()) {
                val meta = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(img), null)
                val root = IIOMetadataNode(meta.nativeMetadataFormatName)
                root.appendChild(IIOMetadataNode("GraphicControlExtension").apply {
                    setAttribute("disposalMethod", "restoreToBackgroundColor")
                    setAttribute("userInputFlag", "FALSE")
                    setAttribute("transparentColorFlag", "FALSE")
                    setAttribute("delayTime", (delays[i] / 10).coerceIn(2, 65535).toString())
                    setAttribute("transparentColorIndex", "0")
                })
                meta.mergeTree(meta.nativeMetadataFormatName, root)
                writer.writeToSequence(IIOImage(img, null, meta), null)
            }
            writer.endWriteSequence()
        }
        writer.dispose()
        return out.toByteArray()
    }

    /** Reads the cape of another player. Anything bigger than what [shrink] makes is left out before opening it. */
    fun readShared(bytes: ByteArray): Picture {
        require(bytes.size in 24..MAX_SHARED_BYTES && isPicture(bytes.copyOf(8)) && bytes[0] != 0xFF.toByte()) { "Not a cape" }
        fun at(i: Int) = bytes[i].toInt() and 0xFF
        val gif = bytes[0] == 'G'.code.toByte()
        val w = if (gif) at(6) or (at(7) shl 8) else (at(16) shl 24) or (at(17) shl 16) or (at(18) shl 8) or at(19)
        val h = if (gif) at(8) or (at(9) shl 8) else (at(20) shl 24) or (at(21) shl 16) or (at(22) shl 8) or at(23)
        require(w in 1..MAX_SHARED_SIDE && h in 1..MAX_SHARED_SIDE) { "Too big" }
        return read(bytes).also { require(it.frames.size <= MAX_SHARED_FRAMES) { "Too many frames" } }
    }

    /** The outside of the cape on its own, [w] x [h], for the list in the menu. */
    fun face(b: Baked, w: Int, h: Int): IntArray {
        val out = IntArray(w * h)
        scale(b.frames[0], b.width, b.height, b.scale.toDouble(), b.scale.toDouble(), b.scale * 10.0, b.scale * 16.0, out, w, 0, 0, w, h)
        return out
    }
}
