package dev.triplea.addons.feature.puzzle

import dev.triplea.addons.dungeon.puzzle.RoomFrame
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.abs

/** A puzzle room of the world, seen with its own coordinates: 0 to 30, always the same way round. */
class PuzzleRoom(val name: String, val centerX: Int, val centerZ: Int, val frame: RoomFrame) {

    fun pos(x: Int, y: Int, z: Int): BlockPos {
        val (a, b) = frame.toWorld(x, z)
        return BlockPos(a, y, b)
    }

    /** The center of a block. */
    fun middle(x: Int, y: Double, z: Int): Vec3 {
        val (a, b) = frame.toWorld(x, z)
        return Vec3(a + 0.5, y, b + 0.5)
    }

    fun local(p: BlockPos): Triple<Int, Int, Int> {
        val (a, b) = frame.toRoom(p.x, p.z)
        return Triple(a, p.y, b)
    }

    fun state(x: Int, y: Int, z: Int): BlockState = Minecraft.getInstance().level!!.getBlockState(pos(x, y, z))

    fun name(x: Int, y: Int, z: Int): String = blockName(state(x, y, z))

    fun air(x: Int, y: Int, z: Int): Boolean = state(x, y, z).isAir

    fun has(x: Double, z: Double): Boolean = abs(x - centerX - 0.5) <= 16 && abs(z - centerZ - 0.5) <= 16

    /** Everything between the two heights. */
    fun box(fromY: Double = 0.0, toY: Double = 200.0) =
        AABB(centerX - 15.0, fromY, centerZ - 15.0, centerX + 16.0, toY, centerZ + 16.0)

    companion object {
        fun blockName(state: BlockState): String = BuiltInRegistries.BLOCK.getKey(state.block).path
    }
}

internal val net.minecraft.core.BlockPos.center: net.minecraft.world.phys.Vec3 get() = net.minecraft.world.phys.Vec3.atCenterOf(this)
