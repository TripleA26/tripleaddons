/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/core/RoomType.kt
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/core/DoorType.kt
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/core/RoomState.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.dungeon.map

import com.google.gson.JsonParser
import java.io.InputStreamReader

/**
 * Room data of the Catacombs: name, type, shape, secrets, crypts and the "core" hashes that identify each room from its
 * blocks. The data is in rooms.json and uses the modern block names.
 */
enum class RoomType { BLOOD, FAIRY, RARE, CHAMPION, PUZZLE, TRAP, NORMAL, ENTRANCE;

    companion object {
        /** Colour of the room on Hypixel's hotbar map. */
        fun fromMapColor(color: Int) = when (color) {
            18 -> BLOOD
            82 -> FAIRY
            34 -> RARE
            74 -> CHAMPION
            66 -> PUZZLE
            62 -> TRAP
            63, 85 -> NORMAL
            30 -> ENTRANCE
            else -> null
        }
    }
}

enum class DoorType { BLOOD, WITHER, NORMAL, ENTRANCE;

    companion object {
        fun fromMapColor(color: Int) = when (color) {
            18 -> BLOOD
            30 -> ENTRANCE
            119 -> WITHER
            74, 82, 66, 62, 85, 63 -> NORMAL
            else -> null
        }
    }
}

/** In the order things happen to a room: lower = better known. */
enum class RoomState { GREEN, CLEARED, DISCOVERED, FAILED, UNOPENED, UNDISCOVERED }

class RoomData(
    val name: String,
    val type: RoomType,
    val shape: String,
    val cores: List<Int>,
    val secrets: Int,
    val crypts: Int,
    val trappedChests: Int,
)

object RoomDatabase {

    private val byCore = HashMap<Int, RoomData>()
    val all = ArrayList<RoomData>()

    fun load() {
        if (all.isNotEmpty()) return
        try {
            val stream = RoomDatabase::class.java.getResourceAsStream("/assets/tripleaddons/dungeon/rooms.json") ?: return
            val arr = InputStreamReader(stream, Charsets.UTF_8).use { JsonParser.parseReader(it).asJsonArray }
            for (el in arr) {
                val o = el.asJsonObject
                val type = runCatching { RoomType.valueOf(o.get("type").asString) }.getOrNull() ?: continue
                val data = RoomData(
                    o.get("name").asString,
                    type,
                    o.get("shape")?.asString ?: "1x1",
                    o.getAsJsonArray("cores")?.map { it.asInt } ?: emptyList(),
                    o.get("secrets")?.takeUnless { it.isJsonNull }?.asInt ?: 0,
                    o.get("crypts")?.takeUnless { it.isJsonNull }?.asInt ?: 0,
                    o.get("trappedChests")?.takeUnless { it.isJsonNull }?.asInt ?: 0,
                )
                all.add(data)
                data.cores.forEach { byCore[it] = data }
            }
        } catch (t: Throwable) {
            System.err.println("[TripleAddons] Could not read the dungeon room list: $t")
        }
    }

    fun byCore(core: Int): RoomData? = byCore[core]
}
