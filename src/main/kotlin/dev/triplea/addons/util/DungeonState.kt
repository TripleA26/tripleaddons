/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/location/LocationUtils.kt
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/ScoreboardUtils.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.util

import dev.triplea.addons.dungeon.DungeonFloor
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.world.scores.DisplaySlot
import net.minecraft.world.scores.PlayerTeam

/**
 * Very small "where am I" helper: reads the SkyBlock sidebar to know if you are in the Catacombs,
 * on which floor (Floor or Master Mode), whether you are in the boss room, and works out the F7 boss
 * phase from your position.
 */
object DungeonState {

    @JvmStatic var inDungeon = false
        private set

    /** True in the Dungeon Hub (the lobby of the Catacombs, sidebar shows "Dungeon Hub"). */
    @JvmStatic var inDungeonHub = false
        private set

    /** 0 = Entrance, 1..7 = floor number, null = unknown / not in a dungeon. Same for F and M (see [dungeonFloor]). */
    @JvmStatic var floor: Int? = null
        private set

    /** Floor with the mode: F7 and M7 are different floors. Null outside a dungeon. */
    @JvmStatic var dungeonFloor: DungeonFloor? = null
        private set

    /** True in Master Mode. */
    @JvmStatic val master: Boolean get() = dungeonFloor?.master == true

    /** True while you are inside the boss room of the current floor (by position, checked every tick). */
    @JvmStatic var inBoss = false
        private set

    /** "Time Elapsed" of the sidebar in seconds, or null if it isn't shown (before the run starts). */
    @JvmStatic var sidebarElapsedSeconds: Int? = null
        private set

    private var ticks = 0

    fun init() {
        Events.on<TickEvent> { onTick(it.mc) }
        Events.on<WorldChangeEvent> { reset() }
    }

    private fun reset() {
        inDungeon = false
        inDungeonHub = false
        floor = null
        dungeonFloor = null
        inBoss = false
        sidebarElapsedSeconds = null
        ticks = 0
    }

    private fun onTick(mc: Minecraft) {
        val player = mc.player
        if (mc.level == null || player == null) return reset()
        // The boss room check is cheap, so it runs every tick (the run timer uses it for "Boss entry")
        inBoss = isInBossRoom(player.x, player.y, player.z)
        if (ticks-- > 0) return
        ticks = 10 // twice per second is plenty

        val lines = scoreboardLines(mc)
        inDungeonHub = lines.any { "Dungeon Hub" in it } || tabArea(mc) == "Dungeon Hub"
        val line = lines.firstOrNull { "The Catacombs (" in it && "Queue" !in it }
        if (line == null) {
            // In M7 P5 the dragon lines fill the sidebar and push "The Catacombs (M7)" out of it. A dungeon is its own
            // world, so once we know we are in one we stay "in dungeon" until the world changes (reset()).
            if (inDungeon) {
                lines.firstNotNullOfOrNull { parseElapsed(it) }?.let { sidebarElapsedSeconds = it }
                return
            }
            inDungeon = false
            floor = null
            dungeonFloor = null
            sidebarElapsedSeconds = null
            return
        }
        inDungeon = true
        val parsed = parseFloor(line)
        dungeonFloor = parsed
        floor = parsed.number
        sidebarElapsedSeconds = lines.firstNotNullOfOrNull { parseElapsed(it) }
    }

    /** "Area: Dungeon Hub" in the tab list: it stays the same in every corner of the island. */
    private fun tabArea(mc: Minecraft): String? = try {
        mc.connection?.onlinePlayers?.firstNotNullOfOrNull { info ->
            info.tabListDisplayName?.string?.stripCodes()?.trim()?.takeIf { it.startsWith("Area: ") }?.removePrefix("Area: ")
        }
    } catch (_: Exception) {
        null // the list can change while it is being read
    }

    /** "The Catacombs (F7)" -> F7, "(M7)" -> M7, "(E)" -> Entrance. */
    private fun parseFloor(line: String): DungeonFloor {
        val inside = line.substringAfter("(").substringBefore(")").trim()
        return DungeonFloor.fromScoreboard(inside) ?: DungeonFloor(inside.lastOrNull()?.digitToIntOrNull() ?: 0, false)
    }

    private val elapsedRegex = Regex("^Time Elapsed: (?:(\\d+)h ?)?(?:(\\d+)m ?)?(?:(\\d+)s)?$")

    /** "Time Elapsed: 05m 12s" -> 312. */
    private fun parseElapsed(line: String): Int? {
        val m = elapsedRegex.matchEntire(line.trim()) ?: return null
        val (h, min, sec) = m.destructured
        if (h.isEmpty() && min.isEmpty() && sec.isEmpty()) return null
        return (h.toIntOrNull() ?: 0) * 3600 + (min.toIntOrNull() ?: 0) * 60 + (sec.toIntOrNull() ?: 0)
    }

    /**
     * Boss room of each floor (F1..F7, same rooms in Master Mode).
     * Each row: x1, y1, z1, x2, y2, z2 (corners in any order).
     */
    private val bossRooms = arrayOf(
        intArrayOf(-14, 55, 49, -72, 146, -40),
        intArrayOf(-40, 99, -40, 24, 54, 59),
        intArrayOf(-40, 118, -40, 42, 64, 37),
        intArrayOf(-40, 112, -40, 50, 53, 47),
        intArrayOf(-40, 112, -8, 50, 53, 118),
        intArrayOf(-40, 51, -8, 22, 110, 134),
        intArrayOf(-8, 0, -8, 134, 254, 147),
    )

    private fun isInBossRoom(x: Double, y: Double, z: Double): Boolean {
        if (!inDungeon) return false
        val n = floor?.takeIf { it in 1..7 } ?: return false
        val r = bossRooms[n - 1]
        return x in minOf(r[0], r[3]).toDouble()..maxOf(r[0], r[3]).toDouble() &&
            y in minOf(r[1], r[4]).toDouble()..maxOf(r[1], r[4]).toDouble() &&
            z in minOf(r[2], r[5]).toDouble()..maxOf(r[2], r[5]).toDouble()
    }

    /**
     * Every line the scoreboard can show. Hypixel writes the sidebar text into the team prefix/suffix,
     * so the teams are read directly: that doesn't depend on
     * the sidebar sorting, the 15 line limit or the score entries. The old sidebar read is kept as a fallback.
     */
    fun scoreboardLines(mc: Minecraft): List<String> {
        val scoreboard = mc.level?.scoreboard ?: return emptyList()
        val fromTeams = try {
            scoreboard.playerTeams.map { (it.playerPrefix.string + it.playerSuffix.string).stripCodes() }
        } catch (e: Exception) {
            emptyList()
        }
        return fromTeams + sidebarLines(mc)
    }

    /** Text for `/ta debug`. */
    fun debugReport(): List<String> {
        val mc = Minecraft.getInstance()
        val p = mc.player
        val lines = scoreboardLines(mc)
        val out = ArrayList<String>()
        out.add("inDungeon=$inDungeon inDungeonHub=$inDungeonHub floor=${dungeonFloor ?: floor} inBoss=$inBoss elapsed=$sidebarElapsedSeconds f7Phase=${f7Phase()} pos=${p?.let { "%.0f %.0f %.0f".format(it.x, it.y, it.z) }}")
        out.add("scoreboard lines read: ${lines.size}, with 'Catacombs': ${lines.count { "Catacombs" in it }}")
        lines.filter { "Catacombs" in it }.take(4).forEach { out.add("  \"$it\"") }
        return out
    }

    private fun sidebarLines(mc: Minecraft): List<String> {
        val scoreboard = mc.level?.scoreboard ?: return emptyList()
        val objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR) ?: return emptyList()
        return scoreboard.listPlayerScores(objective)
            .sortedByDescending { it.value }
            .take(15)
            .map { score ->
                val name = score.ownerName().string
                PlayerTeam.formatNameForTeam(scoreboard.getPlayersTeam(name), Component.literal(name)).string.stripCodes()
            }
    }

    /** F7 boss phase (1..5) from the player's position, or null if not in the F7/M7 boss room. */
    fun f7Phase(): Int? {
        if (!inDungeon || floor != 7 || !inBoss) return null
        val p = Minecraft.getInstance().player ?: return null
        return when {
            p.y > 210 -> 1
            p.y > 155 -> 2
            p.y > 100 -> 3
            p.y > 45 -> 4
            else -> 5
        }
    }
}
