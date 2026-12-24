package dev.triplea.addons.feature

import dev.triplea.addons.render.SkyTexture
import net.fabricmc.loader.api.FabricLoader
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.asin

/**
 * Pictures of your own for the astral sky: any PNG or JPG in `config/tripleaddons/sky/`.
 *
 * - A 360° panorama (equirectangular, about twice as wide as tall) covers the whole sky.
 * - Any other picture (a wallpaper, a photo of space...) covers the sky above the horizon: it is shown twice around
 *   you (the second copy mirrored, so there is no seam), from the horizon at its bottom edge to the zenith at its top.
 *
 * The picture is turned into the sky texture once (off the main thread) and then drawn like the procedural sky.
 */
object SkyImages {

    val folder: Path get() = FabricLoader.getInstance().configDir.resolve("tripleaddons").resolve("sky")

    private val EXTENSIONS = setOf("png", "jpg", "jpeg", "bmp", "gif")

    val FIT_NAMES = listOf("Auto", "360° panorama", "Wallpaper")

    fun ensureFolder() {
        try {
            val dir = folder
            Files.createDirectories(dir)
            val readme = dir.resolve("README.txt")
            if (!Files.exists(readme)) {
                Files.writeString(
                    readme,
                    """
                    TripleAddons - astral sky pictures

                    Put PNG or JPG pictures in this folder and choose them in /ta > Visual > Sky picture
                    (or /ta astral image <name>).

                    - 360° panoramas (equirectangular, 2:1, e.g. 4096x2048) cover the whole sky.
                    - Any other picture (wallpaper, space photo) covers the sky above the horizon.

                    Up to 4096 px wide is used; bigger pictures are scaled down.
                    """.trimIndent(),
                )
            }
        } catch (_: Throwable) {
        }
    }

    /** Picture files in the folder, by name. */
    fun list(): List<String> {
        ensureFolder()
        return try {
            folder.toFile().listFiles()
                ?.filter { it.isFile && it.extension.lowercase() in EXTENSIONS }
                ?.map { it.name }
                ?.sortedBy { it.lowercase() }
                ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun file(name: String): File? {
        if (name.isBlank() || name.contains('/') || name.contains('\\') || name.contains("..")) return null
        val f = folder.resolve(name).toFile()
        return if (f.isFile) f else null
    }

    /** Opens the folder in the file explorer. */
    fun openFolder(): Boolean {
        ensureFolder()
        val path = folder.toAbsolutePath().toString()
        val os = System.getProperty("os.name").lowercase()
        val cmd = when {
            os.contains("win") -> listOf("explorer", path)
            os.contains("mac") -> listOf("open", path)
            else -> listOf("xdg-open", path)
        }
        return try {
            ProcessBuilder(cmd).start()
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Turns [file] into an equirectangular sky picture.
     * @param fit 0 = auto (2:1-ish = panorama), 1 = panorama, 2 = wallpaper over the upper half
     * @param brightness percent, 100 = as is
     * @param rotate yaw rotation in degrees
     */
    fun bake(file: File, fit: Int, brightness: Int, rotate: Int, cancelled: () -> Boolean): SkyTexture.Baked? {
        val img = ImageIO.read(file) ?: throw IllegalArgumentException("not a picture ImageIO can read: ${file.name}")
        val sw = img.width
        val sh = img.height
        val src = img.getRGB(0, 0, sw, sh, null, 0, sw)
        val ratio = sw.toFloat() / sh.toFloat()
        val panorama = when (fit) {
            1 -> true
            2 -> false
            else -> ratio in 1.75f..2.3f
        }
        val w = (if (panorama) sw else sw * 2).coerceIn(1024, 4096) and 0x7FFFFFFE
        val h = w / 2
        val out = IntArray(w * h)
        val gain = brightness.coerceIn(10, 300) / 100f
        val rot = Math.toRadians(rotate.toDouble()).toFloat()
        val twoPi = (2 * PI).toFloat()

        // The bottom row of a wallpaper, averaged, colors the ground below the horizon
        var gr = 0f
        var gg = 0f
        var gb = 0f
        if (!panorama) {
            for (x in 0 until sw) {
                val c = src[(sh - 1) * sw + x]
                gr += (c shr 16 and 0xFF); gg += (c shr 8 and 0xFF); gb += (c and 0xFF)
            }
            gr /= sw * 255f; gg /= sw * 255f; gb /= sw * 255f
        }

        val rgb = FloatArray(3)
        for (y in 0 until h) {
            if (y and 31 == 0 && cancelled()) return null
            val pitch = (PI / 2 - (y + 0.5) / h * PI).toFloat()
            for (x in 0 until w) {
                var yaw = ((x + 0.5f) / w) * twoPi + rot
                yaw -= twoPi * kotlin.math.floor(yaw / twoPi)
                if (panorama) {
                    sample(src, sw, sh, yaw / twoPi * sw, (0.5f - pitch / PI.toFloat()) * sh, rgb, wrap = true)
                } else if (pitch >= 0f) {
                    var f = yaw / PI.toFloat() // 0..2
                    if (f > 1f) f = 2f - f // second copy mirrored
                    sample(src, sw, sh, f * (sw - 1), (1f - pitch / (PI.toFloat() / 2f)) * (sh - 1), rgb, wrap = false)
                } else {
                    val d = 1f - 0.75f * (-pitch / (PI.toFloat() / 2f)).coerceIn(0f, 1f).let { kotlin.math.sqrt(it) }
                    rgb[0] = gr * d; rgb[1] = gg * d; rgb[2] = gb * d
                }
                out[y * w + x] = AstralSkyModel.packColor(rgb[0] * gain, rgb[1] * gain, rgb[2] * gain)
            }
        }
        return SkyTexture.Baked(w, h, out, hazeOf(out, w, h))
    }

    /** Bilinear sample of [src] at pixel position (fx, fy), as r, g, b in 0..1. */
    private fun sample(src: IntArray, sw: Int, sh: Int, fx: Float, fy: Float, out: FloatArray, wrap: Boolean) {
        val x = fx - 0.5f
        val y = (fy - 0.5f).coerceIn(0f, sh - 1f)
        val x0f = kotlin.math.floor(x)
        val y0 = y.toInt().coerceIn(0, sh - 1)
        val y1 = (y0 + 1).coerceAtMost(sh - 1)
        val tx = x - x0f
        val ty = y - y0
        var x0 = x0f.toInt()
        var x1 = x0 + 1
        if (wrap) {
            x0 = ((x0 % sw) + sw) % sw
            x1 = ((x1 % sw) + sw) % sw
        } else {
            x0 = x0.coerceIn(0, sw - 1)
            x1 = x1.coerceIn(0, sw - 1)
        }
        val c00 = src[y0 * sw + x0]
        val c10 = src[y0 * sw + x1]
        val c01 = src[y1 * sw + x0]
        val c11 = src[y1 * sw + x1]
        for (k in 0..2) {
            val sh2 = 16 - 8 * k
            val a = (c00 shr sh2 and 0xFF) + ((c10 shr sh2 and 0xFF) - (c00 shr sh2 and 0xFF)) * tx
            val b = (c01 shr sh2 and 0xFF) + ((c11 shr sh2 and 0xFF) - (c01 shr sh2 and 0xFF)) * tx
            out[k] = (a + (b - a) * ty) / 255f
        }
    }

    /** Average color a little above the horizon, a bit brighter: the color of the indoor haze. */
    fun hazeOf(argb: IntArray, w: Int, h: Int): FloatArray {
        val pitch = asin(0.06)
        val y = ((0.5 - pitch / PI) * h).toInt().coerceIn(0, h - 1)
        var r = 0f
        var g = 0f
        var b = 0f
        for (x in 0 until w) {
            val c = argb[y * w + x]
            r += (c shr 16 and 0xFF); g += (c shr 8 and 0xFF); b += (c and 0xFF)
        }
        val n = w * 255f
        return floatArrayOf((r / n * 1.15f).coerceIn(0f, 1f), (g / n * 1.15f).coerceIn(0f, 1f), (b / n * 1.15f).coerceIn(0f, 1f))
    }
}
