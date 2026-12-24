package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.util.DungeonState
import net.minecraft.client.Minecraft

/**
 * Plays as if the sprint key was held all the time. Everything else is still up to the game: it doesn't sprint
 * backwards, without food or while something slows you down, and the server gets the same as with the key held.
 */
object AutoSprint {

    /** The game reads the keys of this tick: is sprint held? [pressed] = the real key. */
    @JvmStatic
    fun held(pressed: Boolean): Boolean {
        val d = AddonsConfig.data
        if (pressed || !d.autoSprint || (d.autoSprintDungeons && !DungeonState.inDungeon)) return pressed
        val mc = Minecraft.getInstance()
        // An open menu lets go of every key, this one too
        if (mc.gui.screen() != null) return false
        return !(d.autoSprintNoWater && mc.player?.isInWater == true)
    }
}
