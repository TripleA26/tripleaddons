package dev.triplea.addons.feature

import com.mojang.blaze3d.platform.NativeImage
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.LookServer
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.entity.state.AvatarRenderState
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.core.ClientAsset
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.player.PlayerSkin
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.Executors

/**
 * Your own cape, only on your screen: one of the mod or a file in `config/tripleaddons/capes/` ([CapeFile] reads it off
 * the main thread). It replaces the cape in the skin of your player just before it is drawn.
 */
object CustomCape {

    class Cape(val id: String, val name: String, val file: Path?)

    private class BuiltIn(val key: String, val height: Int, val delay: Int)

    private val BUILT_IN = listOf(
        BuiltIn("rune", 32, 100), BuiltIn("nebula", 64, 120), BuiltIn("embers", 32, 80), BuiltIn("aurora", 64, 130),
        BuiltIn("necron", 32, 110), BuiltIn("storm", 32, 110), BuiltIn("goldor", 32, 90), BuiltIn("maxor", 32, 120),
    )
    private val EXTENSIONS = setOf("png", "gif", "jpg", "jpeg", "apng")
    private const val MOD = "mod:"

    const val THUMB_W = 20
    const val THUMB_H = 32

    private val d get() = AddonsConfig.data
    val folder: Path get() = FabricLoader.getInstance().configDir.resolve("tripleaddons").resolve("capes")

    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "TripleAddons capes").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    }

    // ───────────────────────── List ─────────────────────────

    private var listed: List<Cape> = emptyList()
    private var listedAt = 0L

    /** The capes of the mod and then yours. The folder is read again every second while the menu asks for it. */
    fun list(): List<Cape> {
        val now = System.currentTimeMillis()
        if (listed.isNotEmpty() && now - listedAt < 1000) return listed
        listedAt = now
        val own = try {
            Files.createDirectories(folder)
            Files.list(folder).use { s ->
                s.filter { Files.isRegularFile(it) && it.fileName.toString().substringAfterLast('.').lowercase() in EXTENSIONS }.toList()
            }.sortedBy { it.fileName.toString().lowercase() }
        } catch (_: Exception) {
            emptyList()
        }
        listed = BUILT_IN.map { Cape(MOD + it.key, it.key.replaceFirstChar(Char::uppercase), null) } +
            own.map { Cape(it.fileName.toString(), it.fileName.toString().substringBeforeLast('.'), it) }
        return listed
    }

    fun current(): Cape? = list().firstOrNull { it.id == d.cape }

    fun options(id: String = d.cape) = d.capeOptions.getOrPut(id) { AddonsConfig.CapeOptions() }

    /** Copies files to the folder and wears the last one. Returns what to tell you. */
    fun add(files: List<Path>): String {
        var last: String? = null
        for (f in files) {
            val name = f.fileName.toString()
            if (name.substringAfterLast('.', "").lowercase() !in EXTENSIONS) continue
            try {
                if (!Files.isRegularFile(f)) continue
                if (Files.size(f) > CapeFile.MAX_BYTES) return "That file is too big"
                if (!CapeFile.isPicture(Files.newInputStream(f).use { it.readNBytes(8) })) return "Not a PNG, GIF or JPG"
                Files.createDirectories(folder)
                if (f.toAbsolutePath().normalize().parent != folder.toAbsolutePath().normalize()) {
                    Files.copy(f, folder.resolve(name), StandardCopyOption.REPLACE_EXISTING)
                }
                last = name
            } catch (e: Exception) {
                System.err.println("[TripleAddons] Could not copy the cape: $e")
                return "Could not copy that file"
            }
        }
        listedAt = 0
        d.cape = last ?: return "It has to be a PNG, GIF or JPG"
        // A new file with the name of an old one starts again
        d.capeOptions.remove(last)
        shareProblem = ""
        d.customCape = true
        shown = null
        wanted = null
        forget(last)
        AddonsConfig.save()
        return ""
    }

    /** Takes one of your capes off the list. The file goes to capes/removed, in case it was a mistake. */
    fun remove(cape: Cape) {
        val file = cape.file ?: return
        try {
            val dir = folder.resolve("removed")
            Files.createDirectories(dir)
            Files.move(file, dir.resolve(file.fileName), StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            System.err.println("[TripleAddons] Could not remove the cape: $e")
        }
        forget(cape.id)
        if (d.cape == cape.id) d.cape = MOD + "nebula"
        listedAt = 0
        AddonsConfig.save()
    }

    // ───────────────────────── Loading ─────────────────────────

    private val TEXTURE = Identifier.fromNamespaceAndPath("tripleaddons", "custom_cape")
    private val VANILLA_WINGS = Identifier.withDefaultNamespace("textures/entity/equipment/wings/elytra.png")
    private val vanillaWings = ClientAsset.ResourceTexture(VANILLA_WINGS, VANILLA_WINGS)

    @Volatile
    private var wanted: String? = null
    private var shown: String? = null
    private var baked: CapeFile.Baked? = null
    private val worn = Worn(TEXTURE)

    /** What went wrong with the chosen file, for the menu. */
    var problem = ""
        private set

    /** The cape that is on now (or the last one that could be read). */
    val showing: CapeFile.Baked? get() = baked
    val loading: Boolean get() = wanted != shown && problem.isEmpty()

    private var mask: BooleanArray? = null

    /** The shape of the vanilla elytra (or the one of your resource pack), to cut pictures with it. */
    private fun wingMask(): BooleanArray? = mask ?: try {
        Minecraft.getInstance().resourceManager.open(VANILLA_WINGS).use { s ->
            NativeImage.read(s).use { img ->
                BooleanArray(64 * 32) { i -> (img.getPixel(i % 64 * img.width / 64, i / 64 * img.height / 32) ushr 24) > 128 }
            }
        }.also { mask = it }
    } catch (_: Exception) {
        null
    }

    private fun read(cape: Cape): CapeFile.Picture {
        if (cape.file != null) return CapeFile.read(Files.readAllBytes(cape.file))
        val b = BUILT_IN.first { MOD + it.key == cape.id }
        val bytes = CustomCape::class.java.getResourceAsStream("/assets/tripleaddons/capes/${b.key}.png")!!.use { it.readBytes() }
        return CapeFile.readStrip(bytes, b.height, b.delay)
    }

    private fun request() {
        val o = options()
        val key = "${d.cape}|${settings(o)}"
        if (wanted == key) return
        wanted = key
        problem = ""
        val cape = current()
        if (cape == null) { problem = "That file isn't in the folder any more"; baked = null; return }
        val wings = wingMask()
        val (readAs, position) = o.readAs to o.position
        val cut = o.cut
        worker.execute {
            if (wanted != key) return@execute // you already chose something else
            val result = try {
                Result.success(CapeFile.bake(placed(editing?.takeIf { it.first == cape.id }?.second ?: read(cape), readAs, cut), readAs, position, wings))
            } catch (t: Throwable) {
                Result.failure(t)
            }
            Minecraft.getInstance().execute {
                if (wanted != key) return@execute
                result.onSuccess {
                    baked = it
                    worn.changed()
                    shown = key
                }.onFailure {
                    baked = null
                    problem = if (it is IllegalArgumentException) it.message ?: "Could not read that file" else "Could not read that file"
                    System.err.println("[TripleAddons] Could not read the cape ${cape.id}: $it")
                }
            }
        }
    }

    /** A cape that is being drawn: a texture with the frame of this moment. */
    private class Worn(val id: Identifier) {
        val asset = ClientAsset.ResourceTexture(id, id)
        private var texture: DynamicTexture? = null
        private var frame = -1

        /** The picture is another one, even if it has the same size. */
        fun changed() { frame = -1 }

        fun update(b: CapeFile.Baked, speed: Int) {
            val now = b.frameAt(System.currentTimeMillis() * speed.coerceIn(25, 300) / 100)
            val old = texture?.pixels
            if (old == null || old.width != b.width || old.height != b.height) {
                val image = NativeImage(b.width, b.height, false)
                fill(image, b.frames[now])
                val tex = DynamicTexture({ "TripleAddons cape" }, image)
                Minecraft.getInstance().textureManager.register(id, tex) // closes the one before
                texture = tex
            } else if (now != frame) {
                fill(old, b.frames[now])
                texture!!.upload()
            }
            frame = now
        }

        fun release() = Minecraft.getInstance().textureManager.release(id)
    }

    private fun fill(image: NativeImage, argb: IntArray) {
        val w = image.width
        for (y in 0 until image.height) for (x in 0 until w) image.setPixel(x, y, argb[y * w + x])
    }

    // ───────────────────────── Drawing ─────────────────────────

    private var failed = false

    /** Your player is about to be drawn: give it the cape. */
    @JvmStatic
    fun apply(state: AvatarRenderState) {
        if (!d.customCape || failed) return
        try {
            request()
            val b = baked ?: return
            worn.update(b, options().speed)
            wear(state, worn, d.capeElytra && b.wings)
        } catch (t: Throwable) {
            failed = true
            System.err.println("[TripleAddons] Custom cape turned off because it failed: $t")
        }
    }

    private fun wear(state: AvatarRenderState, worn: Worn, onElytra: Boolean) {
        val skin = state.skin
        // Without an elytra of its own, the game would take the one of the cape
        val elytra = if (onElytra) worn.asset else skin.elytra() ?: skin.cape() ?: vanillaWings
        state.skin = PlayerSkin(skin.body(), worn.asset, elytra, skin.model(), skin.secure())
        state.showCape = true
    }

    // ───────────────────────── The capes of the others ─────────────────────────

    /** What another player wears: a cape of the mod, or [OWN] and the name of the picture. */
    data class Shared(val key: String, val speed: Int, val elytra: Boolean, val hash: String? = null)

    const val OWN = "own"

    private class SharedWorn(val worn: Worn) { var usedAt = 0L }

    private val sharedPictures = HashMap<String, CapeFile.Baked?>()
    /** One texture for all the players with the same cape at the same speed. */
    private val sharedWorn = HashMap<String, SharedWorn>()
    private var nextShared = 0
    private var sweptAt = 0L

    /** What you share: the cape you wear, if it is one of the mod or you share your files too. */
    fun shared(): Shared? {
        if (!d.customCape) return null
        val speed = options().speed.coerceIn(25, 300)
        if (d.cape.startsWith(MOD)) return d.cape.removePrefix(MOD).takeIf(::isBuiltIn)?.let { Shared(it, speed, d.capeElytra) }
        return if (d.shareCapeFile) sentHash()?.let { Shared(OWN, speed, d.capeElytra, it) } else null
    }

    /** The file you wear is being made ready for the others. */
    var preparing = false
        private set
    /** Why your file can't be shared. */
    var shareProblem = ""
        private set

    private val sentFolder: Path get() = folder.resolveSibling("sent-capes")
    /** Pictures that were sent and are still on the disk, in case the server asks for them again. */
    private val kept = HashMap<String, Boolean>()

    /** What you sent of this file before the last time. */
    fun sentBefore(): List<String> = options().sentBefore.orEmpty()

    /** The name of the picture you sent of the file you wear, or null when you haven't sent it. */
    private fun sentHash(): String? {
        val hash = options().sent.orEmpty()
        if (hash == AddonsConfig.SEND) { send(); return null }
        if (!HASH.matches(hash)) return null
        return hash.takeIf { kept.getOrPut(it) { Files.isRegularFile(sentFolder.resolve(it)) } }
    }

    private val HASH = Regex("[0-9a-f]{32}")
    private const val MAX_BEFORE = 200

    fun sentPicture(hash: String) = LookServer.CapePicture(Files.readString(sentFolder.resolve(hash)))

    private var stateKey = ""
    private var stateAt = 0L

    /** The file you wear and how you cut it. Changes when any of them does. */
    private fun fileState(): String {
        val now = System.currentTimeMillis()
        if (now - stateAt > 1000 || !stateKey.startsWith("${d.cape}|")) {
            stateAt = now
            val file = folder.resolve(d.cape)
            stateKey = try { "${d.cape}|${Files.getLastModifiedTime(file).toMillis()}|${Files.size(file)}|" } catch (_: Exception) { "${d.cape}|" }
        }
        return stateKey + settings(options())
    }

    private fun settings(o: AddonsConfig.CapeOptions) = "${o.readAs}|${o.cut ?: o.position}"

    /** You sent it, but not the way it is now. */
    val changedSinceSent: Boolean get() = options().let { sentHash() != null && it.sentAs != fileState() }
    val neverSent: Boolean get() = !preparing && sentHash() == null

    /** Makes the small copy of the file you wear, the only thing the others get, and shares that one from now on. */
    fun send() {
        val file = current()?.file
        if (preparing || file == null) return
        val o = options()
        val state = fileState()
        val (readAs, position) = o.readAs to o.position
        val cut = o.cut
        preparing = true
        shareProblem = ""
        worker.execute {
            val made = runCatching {
                LookServer.CapePicture(CapeFile.shrink(placed(CapeFile.read(Files.readAllBytes(file)), readAs, cut), readAs, position)).also {
                    Files.createDirectories(sentFolder)
                    Files.writeString(sentFolder.resolve(it.hash), it.data)
                }
            }
            Minecraft.getInstance().execute {
                preparing = false
                made.onSuccess {
                    val before = o.sent
                    o.sent = it.hash
                    o.sentAs = state
                    kept[it.hash] = true
                    if (before != null && before != it.hash && HASH.matches(before)) {
                        o.sentBefore = (o.sentBefore.orEmpty() - before + before).takeLast(MAX_BEFORE).toMutableList()
                    }
                    if (before != null && before != it.hash && HASH.matches(before) && d.capeOptions.values.none { c -> c.sent == before }) {
                        kept.remove(before)
                        runCatching { Files.deleteIfExists(sentFolder.resolve(before)) }
                    }
                    AddonsConfig.save()
                }.onFailure {
                    if (o.sent == AddonsConfig.SEND) o.sent = ""
                    shareProblem = "Can't share that file"
                    System.err.println("[TripleAddons] Could not get the cape ready to share: $it")
                }
            }
        }
    }

    /** A picture with the cut you chose. The files that already are a cape stay as they are. */
    private fun placed(p: CapeFile.Picture, readAs: Int, cut: CapeFile.Cut?) =
        if (cut == null || !CapeFile.isPicture(p, readAs)) p else CapeFile.cut(p, cut)

    /** Reads the file you wear for the editor. [done] gets null when it can't be read. */
    fun open(done: (CapeFile.Picture?) -> Unit) {
        val cape = current() ?: return done(null)
        worker.execute {
            val p = runCatching { read(cape) }.getOrNull()
            Minecraft.getInstance().execute { editing = p?.let { cape.id to it }; done(p) }
        }
    }

    /** The file that is open in the editor, so it isn't read again after each change. */
    @Volatile
    private var editing: Pair<String, CapeFile.Picture>? = null

    fun closeEditor() { editing = null; refreshThumb() }

    fun isBuiltIn(key: String) = BUILT_IN.any { it.key == key }

    /** Another player is about to be drawn with a cape. */
    fun apply(state: AvatarRenderState, cape: Shared) {
        val (w, b) = moment(cape.hash ?: cape.key, cape.speed) ?: return
        wear(state, w, cape.elytra && b.wings)
    }

    /** The picture of a cape by its name, for the menu of the reviewers. */
    fun picture(hash: String): Pair<Identifier, CapeFile.Baked>? = moment(hash, 100)?.let { (w, b) -> w.id to b }

    fun has(hash: String): Boolean {
        if (wings == null) wings = wingMask()
        return sharedPictures[hash] != null
    }

    /** The texture of a shared cape with the frame of now, or null while it is being read. */
    private fun moment(key: String, speed: Int): Pair<Worn, CapeFile.Baked>? {
        val now = System.currentTimeMillis()
        if (now - sweptAt > 10_000) {
            sweptAt = now
            sharedWorn.values.removeIf { w -> (now - w.usedAt > 60_000).also { if (it) w.worn.release() } }
            // The ones of the mod are few. The pictures of the players go when nobody wears them near you
            sharedPictures.keys.removeIf { k -> !isBuiltIn(k) && k != key && k !in retryAt && sharedWorn.keys.none { it.startsWith("$k|") } }
        }
        val b = sharedPicture(key) ?: return null
        val w = sharedWorn.getOrPut("$key|$speed") { SharedWorn(Worn(Identifier.fromNamespaceAndPath("tripleaddons", "shared_cape_${nextShared++}"))) }
        w.usedAt = now
        w.worn.update(b, speed)
        return w.worn to b
    }

    private val network = Executors.newSingleThreadExecutor { r -> Thread(r, "TripleAddons shared capes").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    /** Pictures that are on their way or that failed: when to ask again. */
    private val retryAt = HashMap<String, Long>()
    private val downloaded: Path get() = folder.resolveSibling("shared-capes")

    /** The picture of a player: from the disk if you have seen it before. */
    private fun fetch(hash: String) {
        if (!LookServer.isHash(hash)) return
        val now = System.currentTimeMillis()
        if (now < (retryAt[hash] ?: 0)) return
        retryAt[hash] = now + 60_000
        network.execute {
            val file = downloaded.resolve(hash)
            val made = runCatching {
                val saved = runCatching { LookServer.CapePicture(Files.readString(file)) }.getOrNull()?.takeIf { it.hash == hash }
                val cape = saved ?: LookServer.cape(hash)
                show(hash, cape)
                if (saved == null) { Files.createDirectories(downloaded); Files.writeString(file, cape.data) }
            }
            made.onFailure { System.err.println("[TripleAddons] Could not get the cape $hash: $it") }
        }
    }

    /** Reads a picture that has just arrived. Not from the client thread. */
    fun show(hash: String, cape: LookServer.CapePicture) {
        val baked = CapeFile.bake(CapeFile.readShared(cape.file()), CapeFile.AUTO, 50, wings, CapeFile.MAX_SHARED_PIXELS)
        Minecraft.getInstance().execute { sharedPictures[hash] = baked; retryAt.remove(hash) }
    }

    @Volatile
    private var wings: BooleanArray? = null

    /** The frames of a cape, or null while they are being read. */
    private fun sharedPicture(key: String): CapeFile.Baked? {
        sharedPictures[key]?.let { return it }
        if (!isBuiltIn(key)) { wings = wingMask(); fetch(key); return null }
        if (key in sharedPictures) return null
        sharedPictures[key] = null
        val wings = wingMask()
        worker.execute {
            val made = try {
                CapeFile.bake(read(Cape(MOD + key, key, null)), 0, 50, wings)
            } catch (t: Throwable) {
                System.err.println("[TripleAddons] Could not read the cape $key: $t")
                null
            }
            Minecraft.getInstance().execute { sharedPictures[key] = made }
        }
        return null
    }

    // ───────────────────────── Pictures of the list ─────────────────────────

    class Thumb(val texture: Identifier?, val animated: Boolean)

    private val thumbs = HashMap<String, Thumb>()
    private var nextThumb = 0

    /** Small picture of a cape, or null while it is being read. */
    fun thumb(cape: Cape): Thumb? {
        thumbs[cape.id]?.let { return it.takeIf { t -> t !== PENDING } }
        thumbs[cape.id] = PENDING
        val o = options(cape.id)
        val n = nextThumb++
        worker.execute {
            val made = try {
                val p = read(cape)
                val from = o.cut?.first?.coerceIn(p.frames.indices) ?: 0
                val still = CapeFile.Picture(listOf(p.frames[from]), intArrayOf(100), p.fileW, p.fileH)
                val first = placed(still, o.readAs, o.cut?.copy(first = 0, last = -1))
                CapeFile.face(CapeFile.bake(first, o.readAs, o.position, null), THUMB_W, THUMB_H) to (p.frames.size > 1)
            } catch (_: Throwable) {
                null
            }
            Minecraft.getInstance().execute {
                thumbs[cape.id] = if (made == null) Thumb(null, false) else {
                    val image = NativeImage(THUMB_W, THUMB_H, false)
                    fill(image, made.first)
                    val id = Identifier.fromNamespaceAndPath("tripleaddons", "cape_thumb_$n")
                    Minecraft.getInstance().textureManager.register(id, DynamicTexture({ "TripleAddons cape list" }, image))
                    Thumb(id, made.second)
                }
            }
        }
        return null
    }

    private val PENDING = Thumb(null, false)

    /** The way the chosen cape is read changed: its picture in the list too. */
    fun refreshThumb() { forget(d.cape) }

    private fun forget(id: String) {
        val old = thumbs.remove(id) ?: return
        old.texture?.let { Minecraft.getInstance().textureManager.release(it) }
    }
}
