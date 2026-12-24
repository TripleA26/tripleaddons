/*
 * Catacombs experience table from Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/utils/Utils.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.dungeon

import com.google.gson.JsonObject
import java.io.ByteArrayInputStream
import java.util.Base64
import java.util.Locale
import java.util.zip.GZIPInputStream

/** What is worth knowing that somebody doesn't have. */
enum class Gear(val label: String) {
    IMPACT("Wither Impact"), TERMINATOR("Terminator"), GYRO("Gyro"), DRAGON("Golden Dragon");
}

/** The dungeon data of a player, as our server gives it. */
class PlayerStats(
    val cata: Double,
    /** "Mage" to its level. */
    val classes: Map<String, Double>,
    val secrets: Long,
    /** "M7" to what they have done there. */
    val floors: Map<String, Floor>,
    val skyblock: Int,
    val power: Int,
    val missing: List<Gear>,
    /** They don't let the API see their items. */
    val itemsHidden: Boolean,
) {
    /** Times in ms, 0 when there isn't one. */
    class Floor(val runs: Int, val sPlus: Long, val best: Long)

    val runs = floors.values.sumOf { it.runs }

    companion object {
        fun read(json: JsonObject): PlayerStats {
            val bags = json.get("bags")?.takeIf { it.isJsonArray }?.asJsonArray?.map { it.asString }
            return PlayerStats(
                level(json.get("cata").asDouble),
                json.getAsJsonObject("classes").entrySet().associate { (k, v) -> k.replaceFirstChar(Char::uppercase) to level(v.asDouble) },
                json.get("secrets").asLong,
                json.getAsJsonObject("floors").entrySet().associate { (k, v) ->
                    v.asJsonArray.let { k to Floor(it[0].asInt, it[1].asLong, it[2].asLong) }
                },
                json.get("level").asInt, json.get("power").asInt,
                missing(bags?.let(::gearIn), json.get("dragon")?.asBoolean), bags == null,
            )
        }

        /** Null is what isn't known, and that is never missing. */
        private fun missing(items: Set<Gear>?, dragon: Boolean?) = Gear.entries.filter {
            if (it == Gear.DRAGON) dragon == false else items != null && it !in items
        }

        private val XP = longArrayOf(
            50, 75, 110, 160, 230, 330, 470, 670, 950, 1340, 1890, 2665, 3760, 5260, 7380, 10300, 14400, 20000, 27600, 38000,
            52500, 71500, 97000, 132000, 180000, 243000, 328000, 445000, 600000, 800000, 1065000, 1410000, 1900000, 2500000,
            3300000, 4300000, 5600000, 7200000, 9200000, 12000000, 15000000, 19000000, 24000000, 30000000, 38000000, 48000000,
            60000000, 75000000, 93000000, 116250000,
        )
        /** Each level after 50. */
        private const val XP_AFTER = 200_000_000L

        /** Catacombs or class level, with decimals. */
        fun level(xp: Double): Double {
            var left = xp
            XP.forEachIndexed { i, need ->
                if (left < need) return i + left / need
                left -= need
            }
            return XP.size + left / XP_AFTER
        }

        /** A list of three scrolls: only a wither blade with the whole Wither Impact has it. */
        private const val SCROLLS = "\u0009\u0000\u000eability_scroll\u0008\u0000\u0000\u0000\u0003"
        private val IDS = mapOf(Gear.TERMINATOR to "TERMINATOR", Gear.GYRO to "GYROKINETIC_WAND")

        /** How the id of an item is written inside a bag. */
        private fun written(id: String) = "\u0008\u0000\u0002id\u0000${id.length.toChar()}$id"

        /** [bags] are NBT files in gzip and base64. They are only searched for ids, there is no need to read the items. */
        fun gearIn(bags: List<String>): Set<Gear> {
            val found = HashSet<Gear>()
            for (bag in bags) {
                val text = try {
                    // A backpack is some KB: the limit is for a file made to fill the memory
                    GZIPInputStream(ByteArrayInputStream(Base64.getDecoder().decode(bag))).use { String(it.readNBytes(8_000_000), Charsets.ISO_8859_1) }
                } catch (_: Exception) { continue }
                if (SCROLLS in text) found += Gear.IMPACT
                for ((gear, id) in IDS) if (written(id) in text || written("STARRED_$id") in text) found += gear
            }
            return found
        }
    }
}

/** Someone who joined your party. [clazz] is only known from the Party Finder. */
class PartyJoin(val name: String, val clazz: String?, val finder: Boolean) {
    companion object {
        private val FINDER = Regex("^Party Finder > (?:\\[[^]]+] )?(\\w{1,16}) joined the (?:dungeon )?group!(?: \\((\\w+) Level \\d+\\))?.*$")
        private val PARTY = Regex("^(?:\\[[^]]+] )?(\\w{1,16}) joined the party\\.$")

        fun of(line: String): PartyJoin? {
            FINDER.matchEntire(line)?.let { m -> return PartyJoin(m.groupValues[1], m.groupValues[2].takeIf { it in CLASSES }, true) }
            return PARTY.matchEntire(line)?.let { PartyJoin(it.groupValues[1], null, false) }
        }

        val CLASSES = listOf("Healer", "Mage", "Berserk", "Archer", "Tank")
    }
}

/** What is written about a player, for the floor and the class they come to play. */
class PlayerCard(private val name: String, private val stats: PlayerStats, clazz: String?, private val floor: String) {

    private val clazz = clazz ?: stats.classes.maxByOrNull { it.value }?.takeIf { it.value >= 1 }?.key

    /** Name, class and levels. */
    fun title(): String {
        val playing = clazz?.let { " §8· §e$it ${stats.classes[it]?.toInt() ?: "?"}" } ?: ""
        return "§b$name$playing §8· §7Cata §f${one(stats.cata)}"
    }

    /** How they do in that floor. */
    fun runs(): String {
        val f = stats.floors[floor] ?: return "§7$floor §cnever done" + rest()
        return "§7$floor ${time(f)} §8· §f${f.runs} §7run${if (f.runs == 1) "" else "s"}" + rest()
    }

    private fun rest() = (if (stats.runs == 0) "" else " §8· §f${one(stats.secrets.toDouble() / stats.runs)} §7secrets a run") +
        (if (stats.power > 0) " §8· §d${stats.power} §7MP" else "")

    /** What they don't have. Null if there is nothing to say. */
    fun missing(): String? {
        val parts = ArrayList<String>()
        if (stats.itemsHidden) parts += "§7Items hidden (API off)"
        if (stats.missing.isNotEmpty()) parts += "§7Missing §c" + stats.missing.joinToString("§7, §c") { it.label }
        return parts.joinToString(" §8· ").ifEmpty { null }
    }

    /** Everything else, for when the mouse is over the message. */
    fun details(): String {
        val lines = ArrayList<String>()
        lines += PartyJoin.CLASSES.joinToString(" §8/ ") { "§7$it §f${stats.classes[it]?.toInt() ?: 0}" }
        lines += "§7Secrets §f${String.format(Locale.ROOT, "%,d", stats.secrets)} §7in §f${String.format(Locale.ROOT, "%,d", stats.runs)} §7runs"
        lines += "§7SkyBlock level §f${stats.skyblock}"
        for (mode in listOf("F", "M")) {
            val done = (1..7).mapNotNull { n -> stats.floors["$mode$n"]?.let { "§7$mode$n ${time(it)} §8(§7${it.runs}§8)" } }
            if (done.isNotEmpty()) lines += ""
            lines += done
        }
        return lines.joinToString("\n")
    }

    private fun time(f: PlayerStats.Floor) = when {
        f.sPlus > 0 -> "§a${DungeonRun.formatTime(f.sPlus, false)} S+"
        f.best > 0 -> "§e${DungeonRun.formatTime(f.best, false)} §7without S+"
        else -> "§7no time"
    }

    private fun one(v: Double) = String.format(Locale.ROOT, "%.1f", v)
}
