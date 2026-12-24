package dev.triplea.addons.feature.puzzle

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.render.BossMarks
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3

/** The solver of one room. It only looks at the game and draws on your screen: it never clicks, aims or moves. */
abstract class PuzzleSolver(val room: PuzzleRoom) {

    protected val d get() = AddonsConfig.data
    protected val now get() = d.puzzleNowColor and 0xFFFFFF
    protected val next get() = d.puzzleNextColor and 0xFFFFFF
    protected val rest get() = d.puzzleRestColor and 0xFFFFFF
    protected val wrong get() = d.puzzleWrongColor and 0xFFFFFF

    /** Solved. Set once by the solver itself, at the moment it sees it. */
    var done = false
        protected set

    abstract fun enabled(): Boolean

    /** Somebody had already begun when you came in, so the time doesn't count as a best one. */
    open fun begun(): Boolean = false

    /** Every tick while you are in the room. */
    open fun tick(mc: Minecraft) {}
    /** Every tick, also from other rooms. */
    open fun watch() {}
    open fun draw(draw: PuzzleDraw) {}
    open fun labels(): List<BossMarks.Label> = emptyList()
    open fun clicked(pos: BlockPos) {}
    open fun chat(text: String) {}
    open fun teleported(from: Vec3, to: Vec3, yaw: Float) {}
    open fun debug(): String = ""

    protected fun label(at: Vec3, text: String, rgb: Int, size: Double = 1.0) =
        BossMarks.Label(at, text, rgb, (d.puzzleTextSize * size).toInt())
}
