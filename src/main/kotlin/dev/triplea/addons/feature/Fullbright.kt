package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.util.DungeonState
import net.minecraft.client.renderer.state.LightmapRenderState
import org.joml.Vector3f

/**
 * Sees in the dark: raises the light that every block has at least. The night vision effect and the brightness of the
 * game options aren't touched, so there is nothing to put back when it is turned off.
 */
object Fullbright {

    private val d get() = AddonsConfig.data
    private var amount = 0f
    private var last = 0L

    fun toggle() {
        d.fullbright = !d.fullbright
        AddonsConfig.save()
    }

    /** The game has just worked out the light of this moment. */
    @JvmStatic
    fun apply(state: LightmapRenderState) {
        val now = System.nanoTime()
        val seconds = ((now - last) / 1e9f).coerceIn(0f, 0.1f)
        last = now
        val target = if (d.fullbright && (!d.fullbrightDungeons || DungeonState.inDungeon)) d.fullbrightLevel.coerceIn(10, 100) / 100f else 0f
        // Comes in a quarter of a second instead of all at once
        amount = if (target > amount) minOf(target, amount + seconds * 4f) else maxOf(target, amount - seconds * 4f)
        if (amount <= 0f) return
        val light = state.ambientColor
        state.ambientColor = Vector3f(
            light.x() + (1f - light.x()) * amount, light.y() + (1f - light.y()) * amount, light.z() + (1f - light.z()) * amount,
        )
        state.darknessEffectScale *= 1f - amount
        state.bossOverlayWorldDarkening *= 1f - amount
    }
}
