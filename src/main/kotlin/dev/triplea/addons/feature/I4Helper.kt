package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.skyblockId
import dev.triplea.addons.dungeon.I4Board
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.render.BossMarks
import dev.triplea.addons.render.WorldShapes
import dev.triplea.addons.util.ColorUtil
import dev.triplea.addons.util.DungeonState
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.world.item.BowItem
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.hypot

/**
 * F7 / M7 terminals, I4: the block to shoot, where to aim, where to go after it and the blocks already hit, while you
 * are on the plate. It only shows them: aiming and shooting is all yours.
 */
object I4Helper {

    private const val WALL_Z = 50

    private val d get() = AddonsConfig.data
    private val board = I4Board()
    private var on = false

    /** The bow in your hand shoots three arrows. Kept while you hold something else. */
    private var spread = true
    private var broken = false

    fun init() {
        Events.on<WorldChangeEvent> { on = false; board.reset() }
        Events.on<TickEvent> { onTick(it.mc) }
        BossMarks.labels(::count)
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx ->
            if (!broken) try {
                render(ctx)
            } catch (t: Throwable) {
                broken = true
                System.err.println("[TripleAddons] I4 helper disabled because drawing it failed: $t")
            }
        }
    }

    private fun here() = DungeonState.inDungeon && DungeonState.floor == 7 && DungeonState.inBoss

    private fun onTick(mc: Minecraft) {
        val me = mc.player
        val level = mc.level
        if (me == null || level == null || !d.i4Helper || !here() || !I4Alert.onI4Platform(me.x, me.y, me.z)) {
            // Leaving the plate starts it again
            if (on) board.reset()
            on = false
            return
        }
        val held = me.mainHandItem
        if (held.item is BowItem) {
            val three = "TERMINATOR" in held.skyblockId()
            if (three != spread) { spread = three; board.solve(spread) }
        }
        if (on) return
        on = true
        // The first one can be there before you
        for (b in 0 until I4Board.BLOCKS) if (level.getBlockState(pos(b)).block === Blocks.EMERALD_BLOCK) board.emerald(b, spread)
    }

    private fun pos(block: Int) = BlockPos(I4Board.x(block), I4Board.y(block), WALL_Z)

    /** Called from MixinClientLevel, before the block changes. */
    @JvmStatic
    fun onBlockUpdate(pos: BlockPos, state: BlockState) {
        if (!on || pos.z != WALL_Z || !Minecraft.getInstance().isSameThread) return
        val block = I4Board.at(pos.x, pos.y) ?: return
        if (state.block === Blocks.EMERALD_BLOCK) board.emerald(block, spread) else board.gone(block, spread)
    }

    private fun playing() = on && (board.target != null || board.hit.isNotEmpty()) && board.hit.size < I4Board.BLOCKS

    private fun count(): List<BossMarks.Label> {
        if (!d.i4Count || !playing()) return emptyList()
        return listOf(BossMarks.Label(Vec3(66.5, 131.6, WALL_Z - 0.4), "${board.hit.size}/${I4Board.BLOCKS}", d.i4Color and 0xFFFFFF, 100))
    }

    /** Where to put the crosshair, on the front of the wall, so that the arrows get there. */
    private fun look(me: LocalPlayer, partial: Float, a: I4Board.Aim): Vec3 {
        val eye = me.getEyePosition(partial)
        val z = WALL_Z.toDouble()
        val lift = I4Board.lift(hypot(a.x - eye.x, z - eye.z), a.y - eye.y)
        return Vec3(a.x, a.y + lift, z - 0.02)
    }

    private fun render(ctx: LevelRenderContext) {
        if (!playing()) return
        val mc = Minecraft.getInstance()
        val me = mc.player ?: return
        val partial = mc.deltaTracker.getGameTimeDeltaPartialTick(true)
        val rgb = d.i4Color and 0xFFFFFF
        val fill = d.i4Opacity.coerceIn(0, 100) / 100.0
        val shapes = WorldShapes(ctx)
        fun box(block: Int) = AABB(pos(block)).inflate(0.01)

        if (d.i4Hit) for (b in board.hit) shapes.faces(box(b), d.i4HitColor and 0xFFFFFF, fill * 0.8)
        board.target?.let {
            shapes.faces(box(it), rgb, fill)
            shapes.edges(box(it), rgb)
        }
        val aim = board.aim.takeIf { board.target != null }
        val next = board.next
        if (d.i4Next && next != null && next != aim) {
            val c = look(me, partial, next)
            square(shapes, c, 0.13, ColorUtil.mix(rgb, 0xFFFFFF, 0.7))
        }
        if (d.i4Aim && aim != null) {
            val c = look(me, partial, aim)
            square(shapes, c, 0.2, rgb)
            shapes.line(c.x - 0.34, c.y, c.z, c.x + 0.34, c.y, c.z, rgb)
            shapes.line(c.x, c.y - 0.34, c.z, c.x, c.y + 0.34, c.z, rgb)
        }
        shapes.submit(3f, true)
    }

    private fun square(shapes: WorldShapes, c: Vec3, r: Double, rgb: Int) {
        val at = listOf(-r to -r, r to -r, r to r, -r to r)
        for (i in at.indices) {
            val (ax, ay) = at[i]
            val (bx, by) = at[(i + 1) % 4]
            shapes.line(c.x + ax, c.y + ay, c.z, c.x + bx, c.y + by, c.z, rgb)
        }
    }

    /** `/ta i4 debug` */
    fun debug(): List<String> = listOf(
        "I4: on=${d.i4Helper} F7 boss=${here()} on the plate=$on three arrows=$spread target=${board.target} hit=${board.hit} aim=${board.aim} next=${board.next} drawing failed=$broken",
    )
}
