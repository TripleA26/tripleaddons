package dev.triplea.addons.config

import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * A text that isn't kept with the rest of the config, so sending `tripleaddons.json` to somebody doesn't give it away.
 * It isn't encrypted: the mod would need the key next to it. Where the system can, only your user reads the file.
 */
class SecretFile(private val path: Path) {

    fun read(): String = try {
        if (Files.exists(path)) Files.readString(path).trim() else ""
    } catch (e: Exception) {
        System.err.println("[TripleAddons] Could not read ${path.fileName}: ${e.javaClass.simpleName}")
        ""
    }

    /** Throws when it can't be saved. */
    fun write(text: String) {
        if (text.isEmpty()) { Files.deleteIfExists(path); return }
        if (Files.exists(path) && read() == text) return
        Files.createDirectories(path.parent)
        val tmp = path.resolveSibling("${path.fileName}.tmp")
        Files.deleteIfExists(tmp)
        Files.createFile(tmp)
        // Not on Windows, where the folder of the user is already only theirs
        tmp.toFile().run { setReadable(false, false); setReadable(true, true) }
        Files.writeString(tmp, text)
        Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING)
    }

    /** Older versions had it inside [config], as [key]: it moves here. If something fails it stays there for the next time. */
    fun takeFrom(config: Path, key: String) {
        try {
            if (!Files.exists(config)) return
            val json = Files.newBufferedReader(config).use { JsonParser.parseReader(it) }.asJsonObject
            val old = json.get(key) ?: return
            // The one that is already here is newer
            if (old.isJsonPrimitive && old.asString.isNotBlank() && read().isEmpty()) write(old.asString.trim())
            json.remove(key)
            val tmp = config.resolveSibling("${config.fileName}.tmp")
            Files.newBufferedWriter(tmp).use { GsonBuilder().setPrettyPrinting().serializeNulls().create().toJson(json, it) }
            Files.move(tmp, config, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            System.err.println("[TripleAddons] Could not move $key out of ${config.fileName}: ${e.javaClass.simpleName}")
        }
    }
}
