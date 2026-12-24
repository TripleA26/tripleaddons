/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/visual/RunSplits.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.dungeon

/**
 * Boss phases of each floor, found by the boss dialogue Hypixel prints (the same lines every run).
 * Each phase ends when its [Phase.endsWith] line shows up; the last phase ends with the run.
 */
object BossPhases {

    class Phase(val key: String, val label: String, private val ends: ((String) -> Boolean)?) {
        fun endsWith(line: String) = ends?.invoke(line) == true
    }

    class Boss(
        /** First line of the boss fight. Also counts as "boss entry" if the position check didn't fire first. */
        val start: (String) -> Boolean,
        val phases: List<Phase>,
    )

    private fun exact(text: String): (String) -> Boolean = { it == text }
    private fun prefix(text: String): (String) -> Boolean = { it.startsWith(text) }

    private val f7Phases = listOf(
        Phase("maxor", "Maxor", exact("[BOSS] Storm: Pathetic Maxor, just like expected.")),
        Phase("storm", "Storm", exact("[BOSS] Goldor: Who dares trespass into my domain?")),
        Phase("terminals", "Terminals", exact("The Core entrance is opening!")),
        Phase("goldor", "Goldor", exact("[BOSS] Necron: You went further than any human before, congratulations.")),
    )

    private val bosses: Map<String, Boss> = buildMap {
        put("1", Boss(
            exact("[BOSS] Bonzo: Gratz for making it this far, but I'm basically unbeatable."),
            listOf(
                Phase("bonzo1", "First kill", exact("[BOSS] Bonzo: Oh noes, you got me.. what ever will I do?!")),
                Phase("bonzo2", "Second kill", exact("[BOSS] Bonzo: Alright, maybe I'm just weak after all..")),
                Phase("end", "End dialogue", null),
            ),
        ))
        put("2", Boss(
            exact("[BOSS] Scarf: This is where the journey ends for you, Adventurers."),
            listOf(
                Phase("undeads", "Undeads", exact("[BOSS] Scarf: Those toys are not strong enough I see.")),
                Phase("scarf", "Scarf", null),
            ),
        ))
        put("3", Boss(
            exact("[BOSS] The Professor: I was burdened with terrible news recently..."),
            listOf(
                Phase("guardians", "Guardians", exact("[BOSS] The Professor: Oh? You found my Guardians' one weakness?")),
                Phase("professor", "Professor", exact("[BOSS] The Professor: I see. You have forced me to use my ultimate technique.")),
                Phase("guardifessor", "Guardifessor", null),
            ),
        ))
        put("4", Boss(
            exact("[BOSS] Thorn: Welcome Adventurers! I am Thorn, the Spirit! And host of the Vegan Trials!"),
            listOf(
                Phase("dialogue", "Dialogue", exact("[BOSS] Thorn: Dance! Dance with my Spirit animals! And may you perish in a delightful way!")),
                Phase("thorn", "Thorn", null),
            ),
        ))
        put("5", Boss(
            exact("[BOSS] Livid: Welcome, you've arrived right on time. I am Livid, the Master of Shadows."),
            listOf(
                Phase("dialogue", "Dialogue", exact("[BOSS] Livid: I respect you for making it to here, but I'll be your undoing.")),
                Phase("livid", "Livid", Regex("^\\[BOSS] \\w+ Livid: Impossible! How did you figure out which one I was\\?!$")::matches),
                Phase("end", "End dialogue", null),
            ),
        ))
        put("6", Boss(
            exact("[BOSS] Sadan: So you made it all the way here... Now you wish to defy me? Sadan?!"),
            listOf(
                Phase("terracottas", "Terracottas", exact("[BOSS] Sadan: ENOUGH!")),
                Phase("giants", "Giants", exact("[BOSS] Sadan: You did it. I understand now, you have earned my respect.")),
                Phase("sadan", "Sadan", null),
            ),
        ))
        put("F7", Boss(
            prefix("[BOSS] Maxor: WELL! WELL! WELL!"),
            f7Phases + Phase("necron", "Necron", null),
        ))
        // M7: Necron ends when the Wither King starts talking, then the dragons until the end
        put("M7", Boss(
            prefix("[BOSS] Maxor: WELL! WELL! WELL!"),
            f7Phases + listOf(
                Phase("necron", "Necron", prefix("[BOSS] Wither King:")),
                Phase("dragons", "Dragons", null),
            ),
        ))
    }

    /** Phases of a floor, or null for the Entrance (no phases). */
    fun of(floor: DungeonFloor): Boss? = when {
        floor.number == 7 -> bosses[floor.id]
        floor.number in 1..6 -> bosses[floor.number.toString()]
        else -> null
    }
}
