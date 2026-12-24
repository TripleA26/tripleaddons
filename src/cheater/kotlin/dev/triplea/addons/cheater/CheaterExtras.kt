package dev.triplea.addons.cheater

import dev.triplea.addons.Extras
import dev.triplea.addons.config.AddonsConfig

/** The cheater jar: mobs through walls, the full map and no wrong clicks. Only what you see changes. */
object CheaterExtras : Extras {

    private val d get() = AddonsConfig.data

    override fun throughWalls(kind: Extras.Mob) = when (kind) {
        Extras.Mob.STARRED -> d.starMobsThroughWalls
        Extras.Mob.BAT -> !d.batTracerNeedsLineOfSight
        Extras.Mob.BOSS -> d.bossThroughWalls
    }

    override fun fullMap() = d.dungeonMapScan
    override fun stopsWrongClicks() = d.terminalStopWrong

    override fun options(place: Extras.Place) = when (place) {
        Extras.Place.STARRED -> listOf(
            Extras.Option("starwalls", "Through walls", "Also shows the ones behind walls", { d.starMobsThroughWalls }) { d.starMobsThroughWalls = it },
        )
        Extras.Place.BATS -> listOf(
            Extras.Option("batslos", "Visible bats only", "Ignores bats behind walls", { d.batTracerNeedsLineOfSight }) { d.batTracerNeedsLineOfSight = it },
        )
        Extras.Place.BOSSES -> listOf(
            Extras.Option("bosswalls", "Bosses through walls", "Livid, Thorn, the bears and the dragons, also behind walls", { d.bossThroughWalls }) { d.bossThroughWalls = it },
        )
        Extras.Place.MAP -> listOf(
            Extras.Option("dmapscan", "Full map", "Shows every room from the start, not only the ones you've found", { d.dungeonMapScan }) { d.dungeonMapScan = it },
        )
        Extras.Place.TERMINALS -> listOf(
            Extras.Option("termwrong", "Stop wrong clicks", "A click on a wrong slot isn't sent", { d.terminalStopWrong }) { d.terminalStopWrong = it },
        )
    }
}
