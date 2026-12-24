/*
 * Relic and cauldron positions from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/enums/WitherRelic.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.dungeon

/** The five relics of M7: where each one appears and the cauldron it goes to. */
enum class Relic(val label: String, val code: Char, val rgb: Int, val cauldron: Triple<Int, Int, Int>, val spawn: Triple<Int, Int, Int>) {
    RED("Red", 'c', 0xFF5555, Triple(51, 7, 42), Triple(20, 7, 59)),
    ORANGE("Orange", '6', 0xFFAA00, Triple(57, 7, 42), Triple(92, 7, 56)),
    GREEN("Green", 'a', 0x55FF55, Triple(49, 7, 44), Triple(20, 7, 94)),
    BLUE("Blue", 'b', 0x55FFFF, Triple(59, 7, 44), Triple(91, 7, 94)),
    PURPLE("Purple", '5', 0xC04CFF, Triple(54, 7, 41), Triple(56, 9, 132));

    /** Something at [x], [z] is on top of its cauldron. */
    fun atCauldron(x: Double, z: Double): Boolean {
        val dx = x - (cauldron.first + 0.5)
        val dz = z - (cauldron.third + 0.5)
        return dx * dx + dz * dz < 1.5 * 1.5
    }

    companion object {
        /** From the name of the item, like "Corrupted Red Relic". */
        fun of(name: String): Relic? {
            if (!name.contains("Relic")) return null
            return entries.firstOrNull { name.contains("Corrupted ${it.label} ") }
        }
    }
}

/** Who picks up each relic and how long it takes them to place it. Times are server ticks. */
class RelicRace {

    class Entry(val relic: Relic, val player: String, val pickedAt: Long, var placedAt: Long = -1) {
        val took: Int get() = (placedAt - pickedAt).toInt()
    }

    private val entries = LinkedHashMap<Relic, Entry>()

    /** When they appear, or -1. */
    var spawnAt = -1L
        private set

    val done: Boolean get() = entries.size == Relic.entries.size && entries.values.all { it.placedAt >= 0 }
    val all: List<Entry> get() = entries.values.sortedBy { it.placedAt }

    fun reset() {
        entries.clear()
        spawnAt = -1
    }

    fun necronDied(now: Long) { if (spawnAt < 0) spawnAt = now + SPAWN_TICKS }

    /** Returns whether the line was about a relic. */
    fun chat(line: String, now: Long): Boolean {
        val (player, color) = picked.matchEntire(line)?.destructured ?: return false
        val relic = Relic.entries.firstOrNull { it.label == color } ?: return false
        if (relic !in entries) entries[relic] = Entry(relic, player, now)
        return true
    }

    fun picked(relic: Relic) = relic in entries

    /** The relic is on its cauldron. Returns it the first time. */
    fun placed(relic: Relic, now: Long): Entry? {
        val e = entries[relic] ?: return null
        if (e.placedAt >= 0) return null
        e.placedAt = now
        return e
    }

    /** Ticks from the moment they appeared until this one was picked up, or null if that moment isn't known. */
    fun pickupDelay(e: Entry): Int? = if (spawnAt < 0) null else (e.pickedAt - spawnAt).toInt().coerceAtLeast(0)

    companion object {
        /** From Necron's death to the relics. */
        const val SPAWN_TICKS = 61
        private val picked = Regex("^(\\w{1,16}) picked the Corrupted (\\w+) Relic!$")
    }
}
