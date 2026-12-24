package dev.triplea.addons.gui

import dev.triplea.addons.feature.OwnSize
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.entity.state.AvatarRenderState
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.world.entity.Pose
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Your player in a box of the menu, with your skin, armor and cape, turned as you like. It always fits in the box. */
object PlayerPreview {

    /** The state that was sent to be drawn last; the renderer tells its size back with [before] and [after]. */
    @JvmField
    var state: EntityRenderState? = null

    /** Size other mods (or the server) give to your player: 1 = normal. */
    private var grown = 1f
    private var start = 1f
    private var failed = false

    /** The vanilla renderer makes players a bit smaller. */
    private const val VANILLA = 0.9375f
    private const val HEIGHT = 1.9f

    @JvmStatic
    fun before(m: Matrix4f) { start = tall(m) }

    @JvmStatic
    fun after(m: Matrix4f) {
        val v = if (start > 0f) tall(m) / start / VANILLA else 1f
        if (v.isFinite() && v > 0.01f) grown = v
    }

    /** Length of something 1 block tall, or as wide as tall: the biggest counts. */
    private fun tall(m: Matrix4f): Float {
        val up = sqrt(m.m10() * m.m10() + m.m11() * m.m11() + m.m12() * m.m12())
        val side = sqrt(m.m00() * m.m00() + m.m01() * m.m01() + m.m02() * m.m02())
        return max(up, side * 0.6f)
    }

    /**
     * @param x box in the pixels of the menu; [k] turns them into pixels of the game's GUI
     * @param turn degrees: 0 = from the front, 180 = from behind
     * @param ownSize shows how big [OwnSize] makes you, instead of always filling the box
     */
    fun draw(ctx: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, k: Float, turn: Float, ownSize: Boolean = false): Boolean {
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return false
        if (failed) return false
        try {
            val s = mc.entityRenderDispatcher.getRenderer(player).createRenderState(player, 1f) as? AvatarRenderState ?: return false
            s.nameTag = null
            s.shadowPieces.clear()
            s.outlineColor = 0
            s.bodyRot = 180f + turn
            s.yRot = 0f
            s.xRot = 0f
            s.pose = Pose.STANDING
            s.isCrouching = false
            s.isInvisible = false
            s.deathTime = 0f
            s.isFallFlying = false
            s.swimAmount = 0f
            s.isPassenger = false
            // A slow breeze, so the cape isn't dead
            val t = System.currentTimeMillis() % 100_000 / 1000f
            s.capeFlap = 3f + 2.5f * sin(t * 1.7f)
            s.capeLean = 5f
            s.capeLean2 = 1.2f * sin(t * 1.1f)
            state = s
            // Your own size is what you're choosing: next to it the preview keeps its zoom, unless you wouldn't fit
            val mine = max(OwnSize.height, OwnSize.width * 0.6f)
            val zoom = if (ownSize) mine / max(1f, mine) else 1f
            val size = h * k / HEIGHT / grown * zoom
            // Half the box, so the feet stay at the bottom
            val floor = h * k / size / 2f - 0.02f * grown
            val back = Quaternionf().rotateZ(Math.PI.toFloat())
            ctx.entity(
                s, size, Vector3f(0f, floor, 0f), back, Quaternionf(),
                (x * k).roundToInt(), (y * k).roundToInt(), ((x + w) * k).roundToInt(), ((y + h) * k).roundToInt(),
            )
            return true
        } catch (t: Throwable) {
            failed = true
            System.err.println("[TripleAddons] Could not draw the player in the menu: $t")
            return false
        }
    }
}
