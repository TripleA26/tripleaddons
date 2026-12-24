/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/solvers/LividSolver.kt
 *
 * Adapted from Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/boss/LividSolver.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.dungeon

import dev.triplea.addons.util.stripCodes

/** The nine Livids: the name of the entity, the color of its name tag (and of the ceiling when it's the real one). */
enum class LividColor(val entityName: String, val label: String, val code: Char, val rgb: Int) {
    WHITE("Vendetta Livid", "White", 'f', 0xFFFFFF),
    MAGENTA("Crossed Livid", "Pink", 'd', 0xFF55FF),
    RED("Hockey Livid", "Red", 'c', 0xFF5555),
    GRAY("Doctor Livid", "Gray", '7', 0xAAAAAA),
    GREEN("Frog Livid", "Dark green", '2', 0x00AA00),
    LIME("Smile Livid", "Green", 'a', 0x55FF55),
    BLUE("Scream Livid", "Blue", '9', 0x5555FF),
    PURPLE("Purple Livid", "Purple", '5', 0xAA00AA),
    YELLOW("Arcade Livid", "Yellow", 'e', 0xFFFF55);

    companion object {
        private val byName = entries.associateBy { it.entityName }
        fun ofEntity(name: String): LividColor? = byName[name]

        private val HEALTH = Regex("([\\d.,]+[kKmMbB]?)(?:/[\\d.,]+[kKmMbB]?)?\\s*❤")

        /** "4.2M" from his name tag, with or without color codes in it. */
        fun healthIn(nameTag: String): String? = HEALTH.find(nameTag.stripCodes())?.groupValues?.get(1)
    }
}

/**
 * Tells which Livid is the real one from the wool of the ceiling. The ceiling is already red before the clones appear,
 * so red only counts once the clones are there and it has stayed red for a moment.
 */
class LividPicker {

    private var redFor = 0

    /** Once per client tick. [ceiling] is null where there is no wool, [clones] is how many Livids are in the room. */
    fun pick(ceiling: LividColor?, clones: Int): LividColor? {
        if (ceiling != LividColor.RED) {
            redFor = 0
            return ceiling
        }
        if (clones < MIN_CLONES) redFor = 0 else redFor++
        return ceiling.takeIf { redFor > RED_WAIT }
    }

    fun reset() { redFor = 0 }

    companion object {
        const val MIN_CLONES = 5
        const val RED_WAIT = 20
    }
}
