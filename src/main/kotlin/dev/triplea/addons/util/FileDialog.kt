package dev.triplea.addons.util

import net.minecraft.client.Minecraft
import org.lwjgl.PointerBuffer
import org.lwjgl.system.MemoryStack
import org.lwjgl.util.tinyfd.TinyFileDialogs
import java.nio.file.Files
import java.nio.file.Path

/** The system's window to choose a file. */
object FileDialog {

    @Volatile
    private var busy = false

    /**
     * Asks for a picture; [chosen] gets it on the main thread. Minecraft 26.3 doesn't come with the library for this, so
     * there [fallback] opens in the file explorer instead.
     */
    fun open(title: String, fallback: Path, chosen: (Path) -> Unit) {
        if (busy) return
        busy = true
        // Its own thread: the window blocks until you close it and the game has to go on
        Thread({
            try {
                val path = Tiny.ask(title)
                if (path != null) Minecraft.getInstance().execute { chosen(Path.of(path)) }
            } catch (_: LinkageError) {
                openFolder(fallback)
            } catch (t: Throwable) {
                System.err.println("[TripleAddons] Could not open the file window: $t")
                openFolder(fallback)
            } finally {
                busy = false
            }
        }, "TripleAddons file window").apply { isDaemon = true }.start()
    }

    /** On its own so the class is only looked for when it's used. */
    private object Tiny {
        fun ask(title: String): String? = MemoryStack.stackPush().use { stack ->
            val types: PointerBuffer = stack.mallocPointer(4)
            for (t in listOf("*.png", "*.gif", "*.jpg", "*.jpeg")) types.put(stack.UTF8(t))
            types.flip()
            TinyFileDialogs.tinyfd_openFileDialog(title, null as CharSequence?, types, "Pictures (PNG, GIF, JPG)", false)
        }
    }

    fun openFolder(folder: Path) {
        try {
            Files.createDirectories(folder)
            val path = folder.toAbsolutePath().toString()
            val os = System.getProperty("os.name").lowercase()
            ProcessBuilder(if (os.contains("win")) "explorer" else if (os.contains("mac")) "open" else "xdg-open", path).start()
        } catch (t: Throwable) {
            System.err.println("[TripleAddons] Could not open the folder: $t")
        }
    }
}
