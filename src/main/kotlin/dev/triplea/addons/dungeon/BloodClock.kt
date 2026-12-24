/*
 * Move times and head textures from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/BloodCamp.kt
 *
 * Same head textures in Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/dungeon/BloodCamp.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.dungeon

import kotlin.math.max

/** Times of the blood room, in server ticks from the Watcher's first line. */
object BloodClock {

    /** Usual flight of a head: the first ones, and the ones after "Let's see how you can handle this". */
    const val FLIGHT_SLOW = 80f
    const val FLIGHT_FAST = 42f

    /** The Watcher only moves every 3 s from this moment on, and needs a while after his line. */
    private const val FIRST_MOVE = 420
    private const val MOVE_EVERY = 60
    private const val AFTER_LINE = 50

    /** Blocks a head flies before it is a mob. */
    const val LENGTH_SLOW = 15.8
    const val LENGTH_FAST = 11.7

    /** Ticks a head is behind the usual pace. Below 0 it is ahead: it was already flying when it came into view. */
    fun behind(flight: Float, length: Double, elapsed: Float, travelled: Double): Float =
        elapsed - (travelled / length * flight).toFloat()

    /**
     * Ticks until a head becomes a mob: the flight minus the ticks it has been flying. [behind] only counts when it is
     * clearly off the usual pace, because positions arrive every few ticks and would make the time jump.
     */
    fun landsIn(flight: Float, elapsed: Float, behind: Float): Float =
        flight - elapsed + (if (behind > 5f || behind < -6f) behind else 0f)

    /** Soonest moment the Watcher moves, by floor (0 = Entrance). */
    private val BASE = intArrayOf(480, 580, 500, 500, 500, 470, 470, 420)

    fun base(floor: Int): Int = BASE[floor.coerceIn(0, 7)]

    /**
     * When the first four mobs can die. [handleAt] = tick of "Let's see how you can handle this"; while it is -1 the
     * moment moves back with [now], because he hasn't said it yet.
     */
    fun firstWave(floor: Int, handleAt: Int, now: Int): Int {
        val ready = (if (handleAt < 0) now else handleAt) + AFTER_LINE
        val turns = max(0, ready - FIRST_MOVE + MOVE_EVERY - 1) / MOVE_EVERY
        return max(base(floor), FIRST_MOVE + turns * MOVE_EVERY)
    }

    val WATCHER_SKINS = hashSetOf(
        "5662b6fb4b8b586dc4cdf803b0444d9b41d245cdf668dab38fa6c064afe8e461",
        "2739d7f4e66a7db2ea6cd414e4c4ba41df7a92455c9fc42caab014665c367ad5",
        "bf6e1e7ed36586c2d98057002bc1adc981e2889f7bd7b5b3852bc55cc7802204",
        "4cec40008e1c31c1984f4d650abb3410f2037119fd624afc953563b73515a077",
        "b37dd18b5983a767e556dc64424af4b9abdb75d4c9e8b097818afbc431bf0e09",
        "f5f0d78fe38d1d7f75f08cdcf2a1855d6da0337e114a3c63e3bf3c618bc732b0",
        "51967db5e3199916252021903cf4e9952ef7cec220faaca1ba79bafe5938bd80",
        "9fd61e8055f6ee97ab5b6196a8d7ec98078ac37e00376157b6b520eaaa2f93af",
        "e5c1dc47a04ce57001a8b726f018cdef40b7ea9d7bd6d835ca495a0ef169f893",
    )

    val MOB_SKINS = hashSetOf(
        "5a79860aca799407c0faa10b1bbcf42998fad4ebcf31d7a214180826b4ac94e1",
        "4774871190c878c9a2c4496c1e10257c6c4ea13807d72c15d7ac6ab3a7a9a8dc",
        "f4624a9a8c69ca204504abb043d47456cd9b09749a36357462303f276a229d4",
        "c919e5b8d56f062a21d224de14af771e2f55d09b59e7b099d09daa57540b79cf",
        "a89f6303af85877610912dc04b8b1e89724752f0a7eea05ab6547e228179c06f",
        "67237eddaebdbbdaacfa912885560ccdc65da93b4c3d513532868ec23bb5b448",
        "ff184c19e725623d32828a0a4e741e86f135ac63dbc828ff3c8468338f3683b",
        "5cccd53f5191c29a9dc8f0170fbdc4e59e66476aae33de27b468f1de1b7cf3b2",
        "b5ba76e02cab72fa7d8ac54ceec849976ab0b00a01068d68c266766bf70c3997",
        "aa23c8cde2943c84249de8351bc3540be5f8afaaba8b2cb032fc5acad78a269b",
        "9171f35b8f508142bd8c65417d0f324153ab9147739ee4d10dea733cc80eaa20",
        "7d12b2ade413a6cd7cca3c95e961ba9f0ae7165fa41fc7b5d5f094a01240c609",
        "96c3e31cfc66733275c42fcfb5d9a44342d643b55cd14c9c77d273a2352",
        "8421ba5b8e3573ef97beb5b40e15d15b20f30631c4c5330c3deda3047df0e92",
        "ad22772f769045fdc5be819ad68b01a97ac04c60886d2ca7afee39b282f7a383",
        "ad67f97d7f821729beb34a82c3f13592b40439fe5248e72576fde7aa180bf77",
        "fb3973a752b24a2f3abb003427f6dbe6ca3a61db0a1bcf351c6eab27ec27e50",
        "12716ecbf5b8da00b05f316ec6af61e8bd02805b21eb8e440151468dc656549c",
        "3260325171a7ba8460830c0eea515c757a665e5b16a14207ba1a3182752bee87",
        "62d8fd3aa5617b1dac0aae9c81f6dd70ad93a59942f460d27e4d55a5cb8918e8",
        "56fc854bb84cf4b7697297973e02b79bc10698460b51a639c60e5e417734e11",
        "7de7bbbdf22bfe17980d4e20687e386f11d59ee1db6f8b4762391b79a5ac532d",
        "c1007c5b7114abec734206d4fc613da4f3a0e99f71ff949cedadc99079135a0b",
    )
}
