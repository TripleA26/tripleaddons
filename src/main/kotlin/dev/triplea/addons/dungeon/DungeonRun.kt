/*
 * Chat and tab patterns based on NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/DungeonListener.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.dungeon

import dev.triplea.addons.data.RunRecord
import dev.triplea.addons.data.RunStore
import dev.triplea.addons.event.BossEnterEvent
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.DeathEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.PhaseEvent
import dev.triplea.addons.event.RunEndEvent
import dev.triplea.addons.event.RunStartEvent
import dev.triplea.addons.event.SplitEvent
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.dungeon.map.DungeonMap
import dev.triplea.addons.feature.DungeonScore
import dev.triplea.addons.feature.P3Stats
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.stripCodes
import net.minecraft.client.Minecraft

/**
 * Life cycle of one dungeon run, the base the run features build on:
 *
 *   start (Mort) → Blood open → Watcher clear → Boss entry → boss phases → end (score + "Defeated")
 *
 * Every step is saved as a split (time from the start) and posted on the [Events] bus. When the run ends the whole
 * run is posted as a [RunEndEvent] and saved with [RunStore].
 *
 * Robust on purpose:
 *  - Joined late or reconnected? The sidebar timer starts the run anyway, marked as partial (never a PB).
 *  - Boss entry is whichever comes first: being inside the boss room or the boss's first line.
 *  - The end waits a moment after the summary header for the score and "Defeated" lines, then saves.
 *  - Leaving mid-run saves the run as not completed, so deaths and splits aren't lost.
 */
object DungeonRun {

    enum class State { IDLE, RUNNING, ENDING }

    var state = State.IDLE
        private set

    var floor: DungeonFloor? = null
        private set

    var partial = false
        private set

    private var startMs = 0L
    private var startedAt = 0L
    private var endMs = 0L

    private val _splits = ArrayList<RunRecord.Split>()
    val splits: List<RunRecord.Split> get() = _splits

    private val deaths = ArrayList<RunRecord.Death>()
    private val team = LinkedHashMap<String, RunRecord.Teammate>()

    private var boss: BossPhases.Boss? = null

    /** Index of the running boss phase, -1 before the boss. */
    var phaseIndex = -1
        private set

    private var score: Int? = null
    private var rank: String? = null
    private var defeated = false
    private var hypixelTimeMs: Long? = null
    private var endingTicks = 0
    private var tabTicks = 0

    /** A run already ended in this world: don't start a "late join" run from the sidebar timer again. */
    private var endedInThisWorld = false

    val running get() = state == State.RUNNING

    /** Time since the start of the run (frozen once it ends). 0 when there is no run. */
    val elapsedMs: Long
        get() = when (state) {
            State.IDLE -> 0L
            State.RUNNING -> System.currentTimeMillis() - startMs
            State.ENDING -> endMs - startMs
        }

    /** Label of what is running now: "Clear", "Blood", "Portal", a boss phase... */
    val currentLabel: String
        get() {
            if (state == State.IDLE) return ""
            if (phaseIndex >= 0) return boss?.phases?.getOrNull(phaseIndex)?.label ?: "Boss"
            if (has("boss")) return "Boss"
            if (has("watcher")) return "Portal"
            if (has("blood")) return "Blood"
            return "Clear"
        }

    /** Key of what is running now, for deaths: "clear", "blood", "portal", "boss" or "p.<phase>". */
    private val currentKey: String
        get() {
            if (phaseIndex >= 0) return "p." + (boss?.phases?.getOrNull(phaseIndex)?.key ?: "?")
            if (has("boss")) return "boss"
            if (has("watcher")) return "portal"
            if (has("blood")) return "blood"
            return "clear"
        }

    fun has(key: String) = _splits.any { it.key == key }

    private val runEndHeader = Regex("^(?:Master Mode )?The Catacombs - (?:Floor [IV]{1,3}|Entrance)$")

    /** The header of the summary that Hypixel prints when a run ends. */
    fun isRunEnd(line: String) = runEndHeader.matches(line)

    private val teamScore = Regex("^Team Score: (\\d+) \\((S\\+|S|A|B|C|D)\\)")
    private val defeatedLine = Regex("^☠ Defeated .+ in (?:(\\d+)h ?)?(?:(\\d+)m ?)?(\\d+)s.*$")
    private val deathLine = Regex("^☠ (?:You were|(\\w{1,16})) (.+?)(?: and became a ghost)?\\.$")
    private val tabPlayer = Regex("^\\[\\d+] (?:\\[[^\\]]+] )*(\\w{1,16})\\b.*\\((\\w+)(?: (\\w+))?\\)$")

    private const val MORT_START = "[NPC] Mort: Here, I found this map when I first entered the dungeon."
    private const val WATCHER_CLEAR = "[BOSS] The Watcher: You have proven yourself. You may pass."

    fun init() {
        Events.on<ChatEvent> { onChat(it.text) }
        Events.on<TickEvent> { onTick() }
        Events.on<WorldChangeEvent> { onWorldChange() }
    }

    private fun onWorldChange() {
        when (state) {
            State.RUNNING -> {
                endMs = System.currentTimeMillis()
                finish()
            }
            State.ENDING -> finish()
            State.IDLE -> {}
        }
        reset()
        endedInThisWorld = false
    }

    private fun reset() {
        state = State.IDLE
        floor = null
        partial = false
        _splits.clear()
        deaths.clear()
        team.clear()
        boss = null
        phaseIndex = -1
        score = null
        rank = null
        defeated = false
        hypixelTimeMs = null
        endingTicks = 0
    }

    private fun start(floor: DungeonFloor, offsetMs: Long, partial: Boolean) {
        reset()
        this.floor = floor
        this.partial = partial
        startMs = System.currentTimeMillis() - offsetMs
        startedAt = startMs
        boss = BossPhases.of(floor)
        state = State.RUNNING
        tabTicks = 0
        Events.post(RunStartEvent(floor, partial))
    }

    private fun mark(key: String, label: String, atMs: Long = System.currentTimeMillis() - startMs) {
        if (has(key)) return
        val split = RunRecord.Split(key, label, atMs)
        _splits.add(split)
        floor?.let { Events.post(SplitEvent(it, split)) }
    }

    private fun enterBoss() {
        if (has("boss")) return
        mark("boss", "Boss entry")
        val f = floor ?: return
        Events.post(BossEnterEvent(f))
        startPhase(0)
    }

    private fun startPhase(index: Int) {
        val phases = boss?.phases ?: return
        if (index !in phases.indices || index <= phaseIndex) return
        phaseIndex = index
        val p = phases[index]
        floor?.let { Events.post(PhaseEvent(it, index, p.key, p.label)) }
    }

    private fun onTick() {
        val f = DungeonState.dungeonFloor
        if (state == State.IDLE) {
            // Fallback start: already in a run we didn't see start (late join, reconnect, game restart)
            val elapsed = DungeonState.sidebarElapsedSeconds
            if (!endedInThisWorld && f != null && elapsed != null && elapsed > 0) start(f, elapsed * 1000L, partial = true)
            return
        }
        if (state == State.ENDING) {
            if (--endingTicks <= 0) {
                finish()
                reset()
            }
            return
        }
        if (DungeonState.inBoss) enterBoss()
        if (tabTicks-- <= 0) {
            tabTicks = 20
            readTeam()
        }
    }

    private fun onChat(line: String) {
        if (!DungeonState.inDungeon && state == State.IDLE) return

        if (line == MORT_START) {
            val f = DungeonState.dungeonFloor ?: return
            // A partial run started from the sidebar is replaced by the real start
            if (state == State.IDLE || partial) start(f, 0L, partial = false)
            return
        }
        if (state == State.IDLE) return

        if (state == State.RUNNING) {
            when {
                line.startsWith("[BOSS] The Watcher: ") && !has("blood") -> mark("blood", "Blood open")
                line == WATCHER_CLEAR -> mark("watcher", "Watcher clear")
            }

            val b = boss
            if (b != null) {
                if (!has("boss") && b.start(line)) enterBoss()
                // A phase ending starts the next one
                val p = b.phases.getOrNull(phaseIndex)
                if (p != null && p.endsWith(line)) {
                    mark("p.${p.key}", p.label)
                    startPhase(phaseIndex + 1)
                }
            }

            deathLine.matchEntire(line)?.let { m ->
                if ("reconnected" in line) return@let
                val me = Minecraft.getInstance().user.name
                val name = m.groupValues[1].ifEmpty { me }
                val death = RunRecord.Death(name, m.groupValues[2], elapsedMs, currentKey)
                deaths.add(death)
                floor?.let { Events.post(DeathEvent(it, death)) }
            }

            if (runEndHeader.matches(line)) {
                endMs = System.currentTimeMillis()
                state = State.ENDING
                endingTicks = 60 // wait 3 s for the score / Defeated lines
            }
        }

        // These come right after the header
        teamScore.find(line)?.let { m ->
            score = m.groupValues[1].toIntOrNull()
            rank = m.groupValues[2]
        }
        defeatedLine.matchEntire(line)?.let { m ->
            defeated = true
            val (h, min, s) = m.destructured
            hypixelTimeMs = ((h.toLongOrNull() ?: 0) * 3600 + (min.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)) * 1000
        }
    }

    /** Players and classes from the tab list: "[312] [MVP+] Name ♲ (Mage XLII)". */
    /** Your dungeon class from the tablist ("Healer", "Tank", "Mage", "Berserk", "Archer"), or null. */
    /** Class of a teammate from the tab list ("Healer", "Tank"...), or null. Read again at most once a second. */
    private var lastTeamRead = 0L
    fun classOf(name: String): String? {
        val now = System.currentTimeMillis()
        if (team[name]?.clazz.isNullOrEmpty() && now - lastTeamRead > 1000) { lastTeamRead = now; readTeam() }
        return team[name]?.clazz?.takeIf { it.isNotEmpty() }
    }

    fun myClass(): String? {
        val me = Minecraft.getInstance().user.name
        if (team[me]?.clazz.isNullOrEmpty()) readTeam()
        return team[me]?.clazz?.takeIf { it.isNotEmpty() }
    }

    /** How many of your party play a class. */
    fun countOf(clazz: String): Int = team.values.count { it.clazz == clazz }

    /** Living teammates (not you) in tab list order, the same order Hypixel uses for the arrows of the dungeon map. */
    fun aliveTeammates(): List<String> {
        val mc = Minecraft.getInstance()
        val conn = mc.connection ?: return emptyList()
        val me = mc.user.name
        return conn.listedOnlinePlayers
            .sortedWith(compareBy({ -it.tabListOrder }, { it.team?.name ?: "" }, { it.profile.name.lowercase() }))
            .mapNotNull { info ->
                val text = info.tabListDisplayName?.string?.stripCodes()?.trim() ?: return@mapNotNull null
                val (name, clazz) = tabPlayer.matchEntire(text)?.destructured ?: return@mapNotNull null
                name.takeIf { it != me && clazz != "DEAD" && clazz != "EMPTY" }
            }
            .distinct()
    }

    /** Every teammate in the tab list right now (not you): name -> still alive. */
    fun tabTeammates(): Map<String, Boolean> {
        val mc = Minecraft.getInstance()
        val conn = mc.connection ?: return emptyMap()
        val out = LinkedHashMap<String, Boolean>()
        for (info in conn.listedOnlinePlayers) {
            val text = info.tabListDisplayName?.string?.stripCodes()?.trim() ?: continue
            val (name, clazz) = tabPlayer.matchEntire(text)?.destructured ?: continue
            if (name != mc.user.name && clazz != "EMPTY") out[name] = clazz != "DEAD"
        }
        return out
    }

    /** False when the tab list says you are a ghost. */
    fun amAlive(): Boolean {
        val mc = Minecraft.getInstance()
        return mc.connection?.listedOnlinePlayers.orEmpty().none { info ->
            val m = tabPlayer.matchEntire(info.tabListDisplayName?.string?.stripCodes()?.trim() ?: "")
            m != null && m.groupValues[1] == mc.user.name && m.groupValues[2] == "DEAD"
        }
    }

    /** Everyone in the run, with you. */
    val names: Set<String> get() = team.keys

    /** Class level of a teammate as the tab list shows it ("XLII"), or "". */
    fun levelOf(name: String): String = team[name]?.level ?: ""

    /** Reads the classes in the tab list again. */
    fun refreshTeam() = readTeam()

    private fun readTeam() {
        val conn = Minecraft.getInstance().connection ?: return
        try {
            for (info in conn.onlinePlayers) {
                val text = info.tabListDisplayName?.string?.stripCodes()?.trim() ?: continue
                val m = tabPlayer.matchEntire(text) ?: continue
                val (name, clazz, level) = m.destructured
                if (clazz == "DEAD" || clazz == "EMPTY") {
                    team.putIfAbsent(name, RunRecord.Teammate(name, "", ""))
                } else {
                    team[name] = RunRecord.Teammate(name, clazz, level)
                }
            }
        } catch (e: Exception) {
            // The tab list can change while we read it; try again next second
        }
    }

    private fun finish() {
        val f = floor ?: return
        val total = endMs - startMs
        // Close the last running boss phase with the end of the run
        if (state == State.ENDING) {
            val p = boss?.phases?.getOrNull(phaseIndex)
            if (p != null) mark("p.${p.key}", p.label, total)
            mark("end", "End", total)
        }
        readTeam()
        val me = Minecraft.getInstance().user.name
        val record = RunRecord().also { r ->
            r.floor = f.id
            r.startedAt = startedAt
            r.durationMs = total
            r.hypixelTimeMs = hypixelTimeMs
            r.completed = defeated
            r.partial = partial
            r.score = score
            r.rank = rank
            r.myClass = team[me]?.clazz?.takeIf { it.isNotEmpty() }
            r.splits = _splits.map { RunRecord.Split(it.key, it.label, it.atMs) }.toMutableList()
            r.deaths = deaths.toMutableList()
            r.team = team.values.map { t ->
                val p3 = P3Stats.of(t.name)
                RunRecord.Teammate(t.name, t.clazz, t.level, null, p3?.terminals ?: 0, p3?.devices ?: 0, p3?.levers ?: 0)
            }.toMutableList()
            r.secretsFound = DungeonScore.found
            r.secretsTotal = DungeonScore.totalSecrets
            r.crypts = DungeonScore.cryptCount
            r.rooms = DungeonMap.credits.rooms(DungeonMap.rooms.values, startMs).toMutableList()
            r.doors = DungeonMap.cells.indices.filter { DungeonMap.cells[it]?.kind == DungeonMap.Kind.DOOR }.toMutableList()
        }
        endedInThisWorld = true
        RunStore.save(record)
        Events.post(RunEndEvent(record))
        state = State.IDLE
    }

    /** Text for `/ta run`. */
    fun debugReport(): List<String> {
        val out = ArrayList<String>()
        out.add("run: state=$state floor=$floor partial=$partial elapsed=${formatTime(elapsedMs)} now=$currentLabel deaths=${deaths.size}")
        _splits.forEach { out.add("  ${it.label}: ${formatTime(it.atMs)}") }
        if (team.isNotEmpty()) out.add("  team: " + team.values.joinToString(", ") { "${it.name} (${it.clazz.ifEmpty { "?" }})" })
        return out
    }

    /** 312_400 -> "5:12.4"; over an hour "1:05:12". */
    fun formatTime(ms: Long, decimals: Boolean = true): String {
        val totalSec = ms / 1000
        val h = totalSec / 3600
        val m = (totalSec / 60) % 60
        val s = totalSec % 60
        val base = if (h > 0) "$h:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
        else "$m:${s.toString().padStart(2, '0')}"
        return if (decimals && h == 0L) "$base.${(ms % 1000) / 100}" else base
    }
}
