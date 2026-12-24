package dev.triplea.addons.feature

import com.mojang.blaze3d.vertex.PoseStack
import dev.triplea.addons.config.AddonsConfig
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.entity.state.AvatarRenderState
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3
import kotlin.math.roundToInt

/**
 * Your player bigger, smaller, taller or wider, and the other players who share theirs ([SharedLooks]). It is only how
 * it is drawn: your hitbox, your reach and your camera stay the same. Multiplies whatever size other mods give you.
 */
object OwnSize {

    private val d get() = AddonsConfig.data

    /** What the others see, in percent. Bigger or smaller than [LIMITS] is only for your own screen, so nobody fills the screen of the others. */
    data class Shared(val height: Int, val width: Int)

    /** Null with the normal size. */
    fun shared(): Shared? = Shared((height * 100).roundToInt().coerceIn(LIMITS), (width * 100).roundToInt().coerceIn(LIMITS))
        .takeIf { it.height != 100 || it.width != 100 }

    val LIMITS = 25..270

    /** How tall and how wide you are drawn, 1 = normal. */
    val height: Float get() = if (d.ownSize) d.ownSizeAll.coerceIn(25, 300) / 100f * d.ownSizeHeight.coerceIn(25, 300) / 100f else 1f
    val width: Float get() = if (d.ownSize) d.ownSizeAll.coerceIn(25, 300) / 100f * d.ownSizeWidth.coerceIn(25, 300) / 100f else 1f

    /** The one drawn in the box of the inventory, where a bigger one would be cut. */
    @JvmStatic
    var inInventory: EntityRenderState? = null

    private fun mine(state: AvatarRenderState) = d.ownSize && state !== inInventory && state.id == Minecraft.getInstance().player?.id

    /** Called when a player is about to be drawn, with its feet at the origin. */
    @JvmStatic
    fun scale(state: AvatarRenderState, pose: PoseStack) {
        if (mine(state)) return pose.scale(width, height, width)
        val size = SharedLooks.sizeOf(state) ?: return
        pose.scale(size.width / 100f, size.height / 100f, size.width / 100f)
    }

    /** Your name tag stays right over your head. */
    @JvmStatic
    fun moveTag(state: AvatarRenderState) {
        if (mine(state)) moveTag(state, height)
    }

    /**
     * Your own name tag would cover the screen: in first person (shaders draw you there too, for your shadow) or with
     * a wall behind you, which pushes the camera into your head.
     */
    @JvmStatic
    fun tagInFace(you: Entity): Boolean {
        val camera = Minecraft.getInstance().gameRenderer.mainCamera()
        if (!camera.isDetached) return true
        val tag = you.position().add(0.0, you.bbHeight * height + 0.5, 0.0)
        return camera.position().distanceToSqr(tag) < TAG_ROOM * TAG_ROOM
    }

    /** Blocks between the camera and your name tag to see it. */
    private const val TAG_ROOM = 1.75

    fun moveTag(state: AvatarRenderState, height: Float) {
        state.nameTagAttachment?.let { state.nameTagAttachment = Vec3(it.x, it.y * height, it.z) }
    }
}
