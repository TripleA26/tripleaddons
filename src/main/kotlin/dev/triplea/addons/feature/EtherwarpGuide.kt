/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/items/EtherwarpHelper.kt
 *
 * Adapted from Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/render/Etherwarp.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.skyblockId
import dev.triplea.addons.data.skyblockTag
import dev.triplea.addons.dungeon.BlockRay
import dev.triplea.addons.render.WorldShapes
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.entity.Pose
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.AbstractBannerBlock
import net.minecraft.world.level.block.BasePressurePlateBlock
import net.minecraft.world.level.block.BubbleColumnBlock
import net.minecraft.world.level.block.ButtonBlock
import net.minecraft.world.level.block.ComparatorBlock
import net.minecraft.world.level.block.FlowerPotBlock
import net.minecraft.world.level.block.LadderBlock
import net.minecraft.world.level.block.LeverBlock
import net.minecraft.world.level.block.NetherWartBlock
import net.minecraft.world.level.block.RedstoneTorchBlock
import net.minecraft.world.level.block.RepeaterBlock
import net.minecraft.world.level.block.SignBlock
import net.minecraft.world.level.block.SkullBlock
import net.minecraft.world.level.block.TripWireHookBlock
import net.minecraft.world.level.block.WallSkullBlock
import net.minecraft.world.level.block.piston.PistonHeadBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import kotlin.math.ceil
import kotlin.math.max

/** Marks the block an Etherwarp would take you to, or the one that stops it. Only on your screen. */
object EtherwarpGuide {

    /** [ok] = there is room to stand on it. */
    class Target(val pos: BlockPos, val ok: Boolean)

    private const val RANGE = 57

    private val d get() = AddonsConfig.data
    private var broken = false

    /** The block marked in this frame. */
    var marked: BlockPos? = null
        private set

    fun init() {
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx ->
            if (!broken) try {
                render(ctx)
            } catch (t: Throwable) {
                broken = true
                System.err.println("[TripleAddons] Etherwarp guide disabled because drawing it failed: $t")
            }
        }
    }

    /** How far this item can Etherwarp, or null if it can't. */
    private fun range(stack: ItemStack): Int? {
        if (stack.isEmpty) return null
        val tag = stack.skyblockTag()
        if (tag.getIntOr("ethermerge", 0) != 1 && tag.getStringOr("id", "") != "ETHERWARP_CONDUIT") return null
        return RANGE + tag.getIntOr("tuned_transmission", 0)
    }

    fun target(mc: Minecraft): Target? {
        val player = mc.player ?: return null
        val level = mc.level ?: return null
        val stack = player.mainHandItem
        val range = range(stack) ?: return null
        val conduit = stack.skyblockId() == "ETHERWARP_CONDUIT"
        if (!player.isShiftKeyDown && !conduit && !d.etherwarpAlways) return null

        // The item only works sneaking, so it is measured from there even if you aren't yet
        val height = if (!conduit && player.pose == Pose.STANDING) player.getEyeHeight(Pose.CROUCHING) else player.eyeHeight
        val from = player.position().add(0.0, height.toDouble(), 0.0)
        val to = from.add(player.lookAngle.scale(range.toDouble()))
        val pos = BlockPos.MutableBlockPos()
        return BlockRay.first(from.x, from.y, from.z, to.x, to.y, to.z) { x, y, z ->
            pos.set(x, y, z)
            val state = level.getBlockState(pos)
            if (passes(level, pos, state)) null else Target(pos.immutable(), roomToStand(level, pos, state))
        }
    }

    /** Blocks without a hitbox that stop the Etherwarp all the same. */
    private fun stopsAnyway(state: BlockState) = when (state.block) {
        is SignBlock, is AbstractBannerBlock, is TripWireHookBlock, is BasePressurePlateBlock -> true
        else -> false
    }

    /** The Etherwarp goes through this block. */
    private fun passes(level: ClientLevel, pos: BlockPos, state: BlockState): Boolean {
        if (state.isAir) return true
        if (stopsAnyway(state)) return false
        return when (state.block) {
            is ButtonBlock, is SkullBlock, is WallSkullBlock, is LadderBlock, is BubbleColumnBlock, is FlowerPotBlock,
            is PistonHeadBlock, is LeverBlock, is NetherWartBlock, is ComparatorBlock, is RedstoneTorchBlock, is RepeaterBlock -> true
            else -> state.getCollisionShape(level, pos).isEmpty
        }
    }

    private fun roomToStand(level: ClientLevel, pos: BlockPos, state: BlockState): Boolean {
        val top = state.getCollisionShape(level, pos).let { if (it.isEmpty) 0.0 else it.max(Direction.Axis.Y) }
        val feet = pos.above(max(1, ceil(top).toInt()))
        return isFree(level, feet) && isFree(level, feet.above())
    }

    private fun isFree(level: ClientLevel, pos: BlockPos): Boolean {
        val state = level.getBlockState(pos)
        return when (state.block) {
            is SkullBlock, is WallSkullBlock, is ComparatorBlock, is RepeaterBlock, is FlowerPotBlock, is LadderBlock -> false
            else -> stopsAnyway(state) || passes(level, pos, state)
        }
    }

    private fun render(ctx: LevelRenderContext) {
        marked = null
        if (!d.etherwarp) return
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return
        val target = target(mc) ?: return
        if (!target.ok && !d.etherwarpFail) return
        marked = target.pos
        val color = if (target.ok) d.etherwarpColor else d.etherwarpFailColor
        val shape = level.getBlockState(target.pos).getShape(level, target.pos)
        val box = (if (d.etherwarpFullBlock || shape.isEmpty) AABB(target.pos) else shape.bounds().move(target.pos)).inflate(0.003)
        val shapes = WorldShapes(ctx)
        if (d.etherwarpStyle != 0) shapes.faces(box, color, d.etherwarpOpacity.coerceIn(5, 100) / 100.0)
        if (d.etherwarpStyle != 1) shapes.edges(box, color)
        shapes.submit(d.etherwarpWidth.coerceIn(1, 8).toFloat(), d.etherwarpThrough)
    }

    /** `/ta etherwarp` */
    fun debug(): List<String> {
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return listOf("No world loaded.")
        val stack = player.mainHandItem
        val target = target(mc)
        return listOf(
            "Etherwarp: on=${d.etherwarp} item=\"${stack.skyblockId()}\" range=${range(stack)} sneaking=${player.isShiftKeyDown} eyes=${player.eyeHeight}",
            if (target == null) "No block (hold the item and sneak, or turn on \"Without sneaking too\")."
            else "Block: ${mc.level?.getBlockState(target.pos)?.block?.name?.string} at ${target.pos.toShortString()}, room to stand=${target.ok}",
        )
    }
}
