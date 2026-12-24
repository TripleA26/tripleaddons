package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.RunStore
import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.event.Events
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.ChatEvents
import dev.triplea.addons.util.DungeonState
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents
import java.util.Locale

/**
 * Small dungeon quality of life. Everything reads your own chat, action bar and saved runs; nothing is sent.
 *
 *  - Teammate history: when someone joins your party, how many runs you've done together (from your run history).
 *  - Blood timer: how long the Watcher took to spawn everything, and how long the blood took to clear.
 *  - Run cleanup: deletes old runs from the computer, never the ones with a PB or a best split.
 */
object DungeonQol {

    private val partyFinderJoin = Regex("^Party Finder > (?:\\[[^\\]]+\\] )?(\\w{1,16}) joined the (?:dungeon )?group!.*$")
    private val partyJoin = Regex("^(?:\\[[^\\]]+\\] )?(\\w{1,16}) joined the party\\.$")

    private const val WATCHER_SPAWNED = "[BOSS] The Watcher: That will be enough for now."
    private const val WATCHER_CLEAR = "[BOSS] The Watcher: You have proven yourself. You may pass."

    private val shownFor = HashMap<String, Long>()
    private var bloodOpenAt = 0L
    private var bloodSpawnedAt = 0L

    fun init() {
        ChatEvents.onLine { onChat(it) }
        Events.on<dev.triplea.addons.event.WorldChangeEvent> { reset() }
        autoClean()
    }

    private fun reset() {
        bloodOpenAt = 0L; bloodSpawnedAt = 0L
    }

    private fun onChat(line: String) {
        val d = AddonsConfig.data
        if (d.teammateHistory) {
            val name = (partyFinderJoin.matchEntire(line) ?: partyJoin.matchEntire(line))?.groupValues?.get(1)
            if (name != null) showHistory(name, auto = true)
        }
        if (!d.bloodTimer || !DungeonState.inDungeon) return
        val now = System.currentTimeMillis()
        when {
            line == WATCHER_SPAWNED -> {
                bloodSpawnedAt = now
                val took = if (bloodOpenAt > 0) " in §f${secs(now - bloodOpenAt)}" else ""
                Chat.line("§cBlood spawned$took§7. Kill it!")
            }
            line == WATCHER_CLEAR -> {
                val total = if (bloodOpenAt > 0) "§f${secs(now - bloodOpenAt)}" else "§f?"
                val kill = if (bloodSpawnedAt > 0) " §7(killing §f${secs(now - bloodSpawnedAt)}§7)" else ""
                Chat.line("§aBlood cleared§7 in $total$kill")
            }
            line.startsWith("[BOSS] The Watcher: ") && bloodOpenAt == 0L -> bloodOpenAt = now
        }
    }

    private fun secs(ms: Long) = String.format(Locale.ROOT, "%.1fs", ms / 1000.0)

    // ───────────────────────── Secret chime ─────────────────────────

    val CHIME_NAMES = arrayOf("Chime", "Pling", "Orb", "Bell")

    fun playChime() {
        val d = AddonsConfig.data
        playSound(d.secretChimeSound, d.secretChimeVolume)
    }

    private var lastPreview = 0L

    /** While a volume slider moves: not one sound for each step. */
    fun previewSound(which: Int, volume: Int) {
        val now = System.currentTimeMillis()
        if (now - lastPreview < 180) return
        lastPreview = now
        playSound(which, volume)
    }

    /** One of [CHIME_NAMES]. The game plays nothing louder than 100 %, so 250 % is the same sound two and a half times. */
    fun playSound(which: Int, volume: Int) {
        val sound = when (which.coerceIn(0, 3)) {
            1 -> SoundEvents.NOTE_BLOCK_PLING.value()
            2 -> SoundEvents.EXPERIENCE_ORB_PICKUP
            3 -> SoundEvents.NOTE_BLOCK_BELL.value()
            else -> SoundEvents.AMETHYST_BLOCK_CHIME
        }
        var left = volume.coerceIn(0, 300)
        while (left > 0) {
            Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(sound, 1.5f, minOf(left, 100) / 100f))
            left -= 100
        }
    }

    // ───────────────────────── Teammate history ─────────────────────────

    /** Chat line with the runs you've done with [name]. [auto] = from a join message (silent if none, once per 10 min). */
    fun showHistory(name: String, auto: Boolean) {
        val mc = Minecraft.getInstance()
        if (auto) {
            if (name.equals(mc.player?.name?.string, ignoreCase = true)) return
            val now = System.currentTimeMillis()
            if (now - (shownFor[name.lowercase()] ?: 0L) < 10 * 60_000L) return
            shownFor[name.lowercase()] = now
        }
        // Reading the run files can take a moment the first time: off the game thread
        Thread({
            val text = try { history(name) } catch (e: Exception) { null }
            mc.execute {
                when {
                    text != null -> Chat.line(text)
                    !auto -> Chat.info("No runs with $name in your history.")
                }
            }
        }, "TripleAddons-history").apply { isDaemon = true }.start()
    }

    private fun history(name: String): String? {
        val runs = RunStore.allRuns().filter { r -> r.team.any { it.name.equals(name, ignoreCase = true) } }
        if (runs.isEmpty()) return null
        val real = runs.first().team.first { it.name.equals(name, ignoreCase = true) }.name
        val deaths = runs.sumOf { r -> r.deaths.count { it.name.equals(name, ignoreCase = true) } }
        val top = runs.groupBy { it.floor }.maxByOrNull { it.value.size }!!
        val done = top.value.filter { it.completed && !it.partial && it.durationMs > 0 }
        val times = if (done.isEmpty()) "" else
            " §7(best §f${DungeonRun.formatTime(done.minOf { it.durationMs }, false)}§7, avg §f${DungeonRun.formatTime(done.map { it.durationMs }.average().toLong(), false)}§7)"
        val clazz = runs.last().team.firstOrNull { it.name.equals(name, ignoreCase = true) }?.clazz?.takeIf { it.isNotBlank() }
        val last = ago(runs.maxOf { it.startedAt })
        val deathText = if (deaths == 0) "§a0 deaths" else "§c$deaths death${if (deaths == 1) "" else "s"}"
        return "§b$real§7: §f${runs.size} §7run${if (runs.size == 1) "" else "s"} together, §f${top.key} ×${top.value.size}$times" +
            " §8· $deathText §8· §7last ${clazz?.let { "as $it " } ?: ""}$last"
    }

    private fun ago(at: Long): String {
        val m = (System.currentTimeMillis() - at) / 60_000L
        return when {
            m < 60 -> "${m}m ago"
            m < 60 * 24 -> "${m / 60}h ago"
            else -> "${m / (60 * 24)}d ago"
        }
    }

    // ───────────────────────── Run cleanup ─────────────────────────

    private var armedAt = 0L

    /** Button in /ta: the first click says what would go, the second (within 6 s) deletes. */
    fun cleanButton() {
        val d = AddonsConfig.data
        val now = System.currentTimeMillis()
        if (now - armedAt > 6000) {
            val preview = RunStore.cleanup(d.runCleanKeep, dryRun = true)
            if (preview.total == 0) {
                Chat.info("Nothing to delete: every run is a PB, a best split or one of your last ${d.runCleanKeep}.")
                return
            }
            armedAt = now
            Chat.line("§eClick again to delete §f${preview.total} §erun${if (preview.total == 1) "" else "s"} §7(${floorsText(preview)}). PBs, best splits and your last ${d.runCleanKeep} per floor stay.")
            return
        }
        armedAt = 0L
        clean(d.runCleanKeep, 0)
    }

    fun clean(keep: Int, days: Int) {
        val r = RunStore.cleanup(keep, days)
        if (r.total == 0) Chat.info("Nothing to delete.")
        else Chat.success("Deleted ${r.total} run${if (r.total == 1) "" else "s"} (${floorsText(r)}). ${r.kept} kept. §7/ta runs undo puts them back.")
    }

    fun undo() {
        val floors = RunStore.undoCleanup()
        if (floors.isEmpty()) Chat.info("No cleanup to undo.") else Chat.success("Runs restored: ${floors.joinToString(", ")}.")
    }

    private fun floorsText(c: RunStore.Cleanup) = c.removed.entries.joinToString(", ") { "${it.key} ${it.value}" }

    /** At start: deletes runs older than the days set in /ta (0 = off), keeping PBs, best splits and the newest ones. */
    private fun autoClean() {
        val d = AddonsConfig.data
        if (d.runAutoCleanDays <= 0) return
        Thread({
            try {
                val r = RunStore.cleanup(d.runCleanKeep, d.runAutoCleanDays)
                if (r.total > 0) println("[TripleAddons] Auto cleanup deleted ${r.total} old runs")
            } catch (e: Exception) {
                System.err.println("[TripleAddons] Auto cleanup failed: $e")
            }
        }, "TripleAddons-cleanup").apply { isDaemon = true }.start()
    }
}
