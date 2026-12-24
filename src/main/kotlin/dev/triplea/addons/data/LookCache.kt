package dev.triplea.addons.data

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * The last list of shared looks, kept in a file: starting the game only asks for what changed, and the looks are still
 * there when the server isn't. They are saved the way the server sends them, so a newer version of the mod can read
 * parts this one doesn't know. It reads and writes files, so it is never called from the client thread.
 */
class LookCache(private val file: Path, private val server: String) {

    /** [since]: when the whole list was last downloaded. */
    class Saved(val seq: Long, val since: Long, val looks: Map<String, JsonElement>)

    /** Null when there is no list, it can't be read or it is from another server. */
    fun read(): Saved? = try {
        if (!Files.isRegularFile(file)) null
        else JsonParser.parseString(Files.readString(file)).asJsonObject.let { o ->
            if (o.get("server").asString != server) null
            else Saved(o.get("seq").asLong, o.get("since").asLong, o.getAsJsonObject("looks").entrySet().associate { it.key to it.value })
        }
    } catch (e: Exception) {
        System.err.println("[TripleAddons] Could not read $file: $e")
        null
    }

    /** In another file first, so closing the game halfway doesn't leave a broken list. */
    fun write(saved: Saved) {
        try {
            val out = JsonObject().apply {
                addProperty("server", server)
                addProperty("seq", saved.seq)
                addProperty("since", saved.since)
                add("looks", JsonObject().apply { for ((id, look) in saved.looks) add(id, look) })
            }
            Files.createDirectories(file.parent)
            val part = file.resolveSibling("${file.fileName}.part")
            Files.writeString(part, out.toString())
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            System.err.println("[TripleAddons] Could not save $file: $e")
        }
    }
}

/** The list of shared looks: the one of the [cache] with what [changes] says on top. [show] gets it when it is another one. */
class LookList(private val cache: LookCache, private val changes: (Long) -> LookServer.Changes, private val show: (Map<String, JsonElement>) -> Unit) {

    /** Null until the file is read. */
    private var list: LookCache.Saved? = null
    private var savedAt = 0L
    private var unsaved = false

    /** Asks for what changed since the last time, which may have been another day. If it fails, the list stays as it was. */
    fun update(now: Long) {
        val old = list ?: (cache.read()?.also { show(it.looks) } ?: LookCache.Saved(0, 0, emptyMap())).also { list = it }
        val from = if (now - old.since in 0..MAX_AGE_MS) old.seq else 0
        val pages = ArrayList<LookServer.Changes>()
        var at = from
        do {
            val page = changes(at)
            pages.add(page)
            at = page.seq
        } while (page.more && pages.size < 100)
        val whole = from == 0L || pages.any { it.reset }
        val new = LookCache.Saved(at, if (whole) now else old.since, merge(old.looks, from, pages))
        list = new
        if (whole || pages.any { it.looks.isNotEmpty() }) show(new.looks)
        if (whole || new.seq != old.seq) unsaved = true
        if (unsaved && now - savedAt >= SAVE_MS) {
            savedAt = now
            unsaved = false
            cache.write(new)
        }
    }

    companion object {
        /** Between two writes of the file: what isn't saved is only asked for again. */
        private const val SAVE_MS = 10 * 60_000L
        /** The whole list is downloaded again after this long, in case the saved one went wrong. */
        private const val MAX_AGE_MS = 7 * 24 * 60 * 60_000L

        /** [looks] with the changes of [pages]. A list asked from the start replaces the one before. */
        internal fun merge(looks: Map<String, JsonElement>, from: Long, pages: List<LookServer.Changes>): Map<String, JsonElement> {
            val out = HashMap(if (from == 0L) emptyMap() else looks)
            for (page in pages) {
                if (page.reset) out.clear()
                for ((id, look) in page.looks) if (look.isJsonNull) out.remove(id) else out[id] = look
            }
            return out
        }
    }
}
