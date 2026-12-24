package dev.triplea.addons.data

import com.google.gson.Gson
import dev.triplea.addons.config.AddonsConfig
import net.fabricmc.loader.api.FabricLoader
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Local history of dungeon runs: `.minecraft/config/tripleaddons/runs/<floor>.jsonl`, one JSON run per line.
 *
 * - Append-only: saving a run only adds a line, so a crash can never corrupt the older runs
 *   (a broken line is skipped when reading).
 * - Each floor has its own file, so F7 and M7 never mix and loading one floor is quick.
 * - Capped at [AddonsConfig.Data.runHistoryMax] runs per floor: the oldest are dropped.
 * - Disk work happens on a background thread; the game never waits for it.
 */
object RunStore {

    private val gson = Gson()
    private val dir: Path get() = FabricLoader.getInstance().configDir.resolve("tripleaddons").resolve("runs")

    private val io: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "TripleAddons-runs").apply { isDaemon = true }
    }

    /** Floor id -> runs, oldest first. Filled lazily the first time a floor is asked for. */
    private val cache = HashMap<String, MutableList<RunRecord>>()

    private fun file(floor: String) = dir.resolve("${floor.uppercase()}.jsonl")

    /** Every saved run of a floor, oldest first. */
    @Synchronized
    fun runs(floor: String): List<RunRecord> = loaded(floor).toList()

    @Synchronized
    private fun loaded(floor: String): MutableList<RunRecord> = cache.getOrPut(floor.uppercase()) { read(floor) }

    /** Saves a run (no-op if run history is turned off). */
    @Synchronized
    fun save(record: RunRecord) {
        if (!AddonsConfig.data.runHistory) return
        val list = loaded(record.floor)
        list.add(record)
        val max = AddonsConfig.data.runHistoryMax.coerceIn(10, 10_000)
        val trim = list.size > max
        if (trim) repeat(list.size - max) { list.removeAt(0) }
        val snapshot = if (trim) list.toList() else null
        val line = gson.toJson(record)
        io.execute {
            try {
                Files.createDirectories(dir)
                if (snapshot != null) rewrite(record.floor, snapshot)
                else Files.writeString(
                    file(record.floor), line + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND,
                )
            } catch (e: Exception) {
                System.err.println("[TripleAddons] Could not save the run: $e")
            }
        }
    }

    /** Saves again a run that got more data after it was saved. */
    @Synchronized
    fun update(record: RunRecord) {
        val list = loaded(record.floor)
        if (record !in list) return
        val snapshot = list.map(gson::toJson)
        io.execute {
            try {
                rewriteLines(record.floor, snapshot)
            } catch (e: Exception) {
                System.err.println("[TripleAddons] Could not save the run: $e")
            }
        }
    }

    /** Number of saved runs per floor id, for `/ta runs`. Reads every floor file. */
    @Synchronized
    fun counts(): Map<String, Int> {
        val ids = listOf("E") + (1..7).map { "F$it" } + (1..7).map { "M$it" }
        return ids.associateWith { loaded(it).size }.filterValues { it > 0 }
    }

    private val FLOORS = listOf("E") + (1..7).map { "F$it" } + (1..7).map { "M$it" }

    /** What [cleanup] would delete (or deleted): runs per floor. */
    class Cleanup(val removed: Map<String, Int>, val kept: Int) {
        val total get() = removed.values.sum()
    }

    /**
     * Deletes old runs from the computer. Never deletes a run that holds a PB or a best segment (gold split),
     * nor the newest [keepLast] runs of each floor. [olderThanDays] > 0 only deletes runs older than that.
     * [dryRun] only counts. Each floor file is copied to `<floor>.jsonl.bak` first (one undo).
     */
    @Synchronized
    fun cleanup(keepLast: Int, olderThanDays: Int = 0, dryRun: Boolean = false, floors: List<String> = FLOORS): Cleanup {
        val removed = LinkedHashMap<String, Int>()
        var kept = 0
        val cutoff = if (olderThanDays > 0) System.currentTimeMillis() - olderThanDays * 86_400_000L else Long.MAX_VALUE
        for (floor in floors.map { it.uppercase() }) {
            val list = loaded(floor)
            if (list.isEmpty()) continue
            val keepSet = dev.triplea.addons.dungeon.PersonalBests.of(floor).keepRuns
            val newest = list.takeLast(keepLast.coerceAtLeast(0)).toHashSet()
            val stay = list.filter { it in keepSet || it in newest || it.startedAt >= cutoff }
            val gone = list.size - stay.size
            kept += stay.size
            if (gone == 0) continue
            removed[floor] = gone
            if (dryRun) continue
            list.clear(); list.addAll(stay)
            dev.triplea.addons.dungeon.PersonalBests.invalidate(floor)
            val snapshot = stay.toList()
            io.execute {
                try {
                    val f = file(floor)
                    if (Files.exists(f)) Files.copy(f, f.resolveSibling(f.fileName.toString() + ".bak"), StandardCopyOption.REPLACE_EXISTING)
                    rewrite(floor, snapshot)
                } catch (e: Exception) {
                    System.err.println("[TripleAddons] Could not clean the runs of $floor: $e")
                }
            }
        }
        return Cleanup(removed, kept)
    }

    /** Puts back the runs from before the last cleanup of each floor. Returns the floors restored. */
    @Synchronized
    fun undoCleanup(): List<String> {
        val out = ArrayList<String>()
        for (floor in FLOORS) {
            val f = file(floor)
            val bak = f.resolveSibling(f.fileName.toString() + ".bak")
            if (!Files.exists(bak)) continue
            out.add(floor)
            io.execute {
                try {
                    Files.move(bak, f, StandardCopyOption.REPLACE_EXISTING)
                } catch (e: Exception) {
                    System.err.println("[TripleAddons] Could not restore $floor: $e")
                }
                synchronized(this) {
                    cache.remove(floor)
                    dev.triplea.addons.dungeon.PersonalBests.invalidate(floor)
                }
            }
        }
        return out
    }

    /** Every run of every floor, for the teammate history. */
    @Synchronized
    fun allRuns(): List<RunRecord> = FLOORS.flatMap { loaded(it) }

    private fun read(floor: String): MutableList<RunRecord> {
        val f = file(floor)
        if (!Files.exists(f)) return ArrayList()
        val out = ArrayList<RunRecord>()
        try {
            Files.readAllLines(f, StandardCharsets.UTF_8).forEach { line ->
                if (line.isBlank()) return@forEach
                try {
                    gson.fromJson(line, RunRecord::class.java)?.let { r ->
                        // Gson leaves lists null if a line misses them
                        if (r.splits == null) r.splits = mutableListOf()
                        if (r.deaths == null) r.deaths = mutableListOf()
                        if (r.team == null) r.team = mutableListOf()
                        if (r.rooms == null) r.rooms = mutableListOf()
                        if (r.doors == null) r.doors = mutableListOf()
                        out.add(r)
                    }
                } catch (e: Exception) {
                    // A half-written line (game closed while saving): skip it, keep the rest
                }
            }
        } catch (e: Exception) {
            System.err.println("[TripleAddons] Could not read $f: $e")
        }
        return out
    }

    /** Writes the whole file again (only when trimming), through a temp file so it is never left half written. */
    private fun rewrite(floor: String, runs: List<RunRecord>) = rewriteLines(floor, runs.map(gson::toJson))

    private fun rewriteLines(floor: String, lines: List<String>) {
        val target = file(floor)
        val tmp = target.resolveSibling(target.fileName.toString() + ".tmp")
        Files.newBufferedWriter(tmp, StandardCharsets.UTF_8).use { w ->
            lines.forEach { w.write(it); w.write("\n") }
        }
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
