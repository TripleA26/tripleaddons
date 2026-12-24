/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/floor7/IHateDiorite.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.util.DungeonState
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks

/**
 * F7 / M7 boss room (as soon as you enter, any phase): replaces the diorite pillars with colored glass (client side only).
 */
object IHateDiorite {

    private class Pillar(x: Int, z: Int, glass: Block) {
        val state = glass.defaultBlockState()
        val area: Iterable<BlockPos> = BlockPos.betweenClosed(
            BlockPos(x - RADIUS, BASE_Y, z - RADIUS),
            BlockPos(x + RADIUS, BASE_Y + HEIGHT, z + RADIUS),
        )
    }

    private const val RADIUS = 3
    private const val BASE_Y = 169
    private const val HEIGHT = 37

    private val pillars = arrayOf(
        Pillar(46, 41, Blocks.STAINED_GLASS.lime()),
        Pillar(46, 65, Blocks.STAINED_GLASS.yellow()),
        Pillar(100, 65, Blocks.STAINED_GLASS.purple()),
        Pillar(100, 41, Blocks.STAINED_GLASS.red()),
    )

    fun init() {
        ClientTickEvents.START_CLIENT_TICK.register { mc ->
            val level = mc.level ?: return@register
            if (!AddonsConfig.data.iHateDiorite) return@register
            if (DungeonState.f7Phase() == null) return@register // only in the F7/M7 boss room, any phase

            for (pillar in pillars) {
                for (pos in pillar.area) {
                    val block = level.getBlockState(pos).block
                    if (block == Blocks.DIORITE || block == Blocks.POLISHED_DIORITE) {
                        level.setBlock(pos, pillar.state, 19)
                    }
                }
            }
        }
    }
}
