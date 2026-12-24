package dev.triplea.addons.data

import com.google.gson.Gson
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The profit log on disk, one JSON entry per line. Same idea as [RunStore]: lines are only added, so a crash can't
 * damage what was saved before (a half-written line is skipped), and the disk work is on its own thread.
 */
class ProfitStore(private val file: Path, private val clock: () -> Long = System::currentTimeMillis) {

    private val gson = Gson()
    private val io: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "TripleAddons-profit").apply { isDaemon = true } }

    private val log = ArrayList<ProfitEntry>()
    val entries: List<ProfitEntry> get() = log

    /** Goes up with every change, so the HUD only does the sums again when something is new. */
    var revision = 0
        private set

    /** Start time of the current session, 0 = the next thing you do starts one. */
    var session = 0L
        private set

    init {
        read()
        log.lastOrNull()?.let { if (clock() - it.at <= SESSION_GAP_MS) session = it.session }
    }

    private fun read() {
        if (!Files.exists(file)) return
        try {
            file.toFile().bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                for (line in lines) {
                    if (line.isBlank()) continue
                    val e = try { gson.fromJson(line, ProfitEntry::class.java) } catch (_: Exception) { null } ?: continue
                    @Suppress("SENSELESS_COMPARISON")
                    if (e.kind == null || e.at <= 0L) continue
                    log.add(e)
                }
            }
        } catch (e: Exception) {
            System.err.println("[TripleAddons] Could not read $file: $e")
        }
    }

    /** Saves [entry] in the current session. After a long break it starts a new one by itself. */
    fun add(entry: ProfitEntry) {
        entry.at = clock()
        val last = log.lastOrNull()?.at ?: 0L
        // Active time is saved when it ends, so the break is what is left after taking it off
        if (session == 0L || entry.at - entry.ms - last > SESSION_GAP_MS) session = entry.at - entry.ms
        entry.session = session
        append(entry)
    }

    /** You are back in a dungeon with [pendingMs] not saved yet: closes the old session if the break was long. */
    fun closeOldSession(pendingMs: Long) {
        if (session == 0L || clock() - pendingMs - (log.lastOrNull()?.at ?: 0L) <= SESSION_GAP_MS) return
        session = 0L
        revision++
    }

    fun newSession() {
        session = clock()
        append(ProfitEntry().also { it.kind = "session"; it.at = session; it.session = session })
    }

    private fun append(entry: ProfitEntry) {
        log.add(entry)
        revision++
        val line = gson.toJson(entry) + "\n"
        io.execute {
            try {
                Files.createDirectories(file.parent)
                // A line cut by a crash would swallow this one: start on a clean line
                val lead = if (endsMidLine()) "\n" else ""
                Files.writeString(file, lead + line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND)
            } catch (e: Exception) {
                System.err.println("[TripleAddons] Could not save the profit: $e")
            }
        }
    }

    private var checkedEnd = false

    private fun endsMidLine(): Boolean {
        if (checkedEnd) return false
        checkedEnd = true
        if (!Files.exists(file) || Files.size(file) == 0L) return false
        java.io.RandomAccessFile(file.toFile(), "r").use { f ->
            f.seek(f.length() - 1)
            return f.read() != '\n'.code
        }
    }

    /** Starts from zero. The old log isn't deleted, it's renamed and stays in the same folder. */
    fun reset() {
        log.clear()
        session = 0L
        revision++
        val name = "profit-" + SimpleDateFormat("yyyy-MM-dd-HHmmss").format(Date(clock())) + ".jsonl"
        io.execute {
            try {
                if (Files.exists(file)) Files.move(file, file.resolveSibling(name))
            } catch (e: Exception) {
                System.err.println("[TripleAddons] Could not reset the profit: $e")
            }
        }
    }

    /** Waits for what is still being written (the game is closing). */
    fun flush() {
        try {
            io.submit {}.get(2, TimeUnit.SECONDS)
        } catch (_: Exception) {
        }
    }

    companion object {
        /** A break this long without dungeons starts a new session. */
        const val SESSION_GAP_MS = 60 * 60_000L
    }
}
