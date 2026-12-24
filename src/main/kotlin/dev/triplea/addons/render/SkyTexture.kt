package dev.triplea.addons.render

import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.AbstractTexture
import net.minecraft.client.renderer.texture.DynamicTexture
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * The astral sky as one equirectangular picture (x = yaw 0..360°, y = zenith at the top to nadir at the bottom),
 * registered as [SkyRenderType.SKY_TEXTURE]. Pictures are made off the main thread (procedural nebula or a picture of
 * your own, see [dev.triplea.addons.feature.SkyImages]) and uploaded on the main thread when they are done. Until then
 * (and if anything fails) [ready] stays false and the colored dome is drawn instead.
 */
object SkyTexture {

    class Baked(val width: Int, val height: Int, val argb: IntArray, val haze: FloatArray)

    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "TripleAddons sky baker").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    /** Key of the picture that is on the GPU now. */
    @Volatile
    var shownKey: String? = null
        private set

    /** Key of the picture that is being made (or was made last). */
    @Volatile
    private var wantedKey: String? = null

    private val generation = AtomicInteger()

    private var texture: DynamicTexture? = null

    /** Haze color of the picture on the GPU (r, g, b). */
    @Volatile
    var haze: FloatArray = floatArrayOf(0.2f, 0.25f, 0.3f)
        private set

    @Volatile
    var info: String = "nothing baked yet"
        private set

    /** A picture is on the GPU and it is the one for [key]. */
    fun ready(key: String): Boolean = shownKey == key && texture != null

    /**
     * Makes sure the picture for [key] is (being) made. [bake] runs on a background thread; it gets a function that
     * says whether a newer request replaced it, so it can stop early. Call it every frame: it does nothing while the
     * same key is wanted. The previous picture stays on screen until the new one is ready.
     */
    fun request(key: String, bake: (cancelled: () -> Boolean) -> Baked?) {
        if (wantedKey == key) return
        wantedKey = key
        val gen = generation.incrementAndGet()
        info = "baking $key"
        worker.execute {
            val cancelled = { generation.get() != gen }
            if (cancelled()) return@execute
            val t0 = System.nanoTime()
            val baked = try {
                bake(cancelled)
            } catch (t: Throwable) {
                info = "baking failed: $t"
                System.err.println("[TripleAddons] Could not make the astral sky picture: $t")
                null
            } ?: return@execute
            if (cancelled()) return@execute
            val ms = (System.nanoTime() - t0) / 1_000_000
            Minecraft.getInstance().execute {
                if (generation.get() != gen) return@execute
                try {
                    upload(baked)
                    shownKey = key
                    haze = baked.haze
                    info = "${baked.width}x${baked.height} baked in $ms ms ($key)"
                } catch (t: Throwable) {
                    info = "upload failed: $t"
                    System.err.println("[TripleAddons] Could not upload the astral sky picture: $t")
                }
            }
        }
    }

    /** Forget the wanted key, so the next [request] bakes again even with the same key (e.g. the file changed). */
    fun invalidate() {
        wantedKey = null
    }

    private fun upload(b: Baked) {
        val old = texture
        if (old != null && old.pixels != null && old.pixels!!.width == b.width && old.pixels!!.height == b.height) {
            fill(old.pixels!!, b)
            old.upload()
            return
        }
        val image = NativeImage(b.width, b.height, false)
        fill(image, b)
        val tex = DynamicTexture({ "TripleAddons astral sky" }, image)
        linearRepeat(tex)
        // register() closes the previous texture registered under the same id
        Minecraft.getInstance().textureManager.register(SkyRenderType.SKY_TEXTURE, tex)
        texture = tex
    }

    private fun fill(image: NativeImage, b: Baked) {
        val w = b.width
        for (y in 0 until b.height) {
            val row = y * w
            for (x in 0 until w) image.setPixel(x, y, b.argb[row + x])
        }
    }

    /**
     * Smooth filtering, wrapping around the yaw seam. The sampler classes moved between 26.2 and 26.3, so this is all
     * by name; if it fails the texture keeps its default sampler (sharp, which still works).
     */
    private fun linearRepeat(tex: AbstractTexture) {
        try {
            val rs = Class.forName("com.mojang.blaze3d.systems.RenderSystem")
            val cache = rs.getMethod("getSamplerCache").invoke(null)
            val getRepeat = cache.javaClass.methods.first { it.name == "getRepeat" && it.parameterCount == 1 }
            val filterCls = getRepeat.parameterTypes[0]
            val linear = filterCls.enumConstants.first { (it as Enum<*>).name == "LINEAR" }
            val sampler = getRepeat.invoke(cache, linear)
            val field = AbstractTexture::class.java.getDeclaredField("sampler")
            field.trySetAccessible()
            field.set(tex, sampler)
        } catch (t: Throwable) {
            info += " (default sampler: $t)"
        }
    }
}
