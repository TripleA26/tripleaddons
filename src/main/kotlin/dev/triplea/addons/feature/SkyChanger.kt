package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.util.DungeonState

/**
 * Changes how the sky looks (stars, moon, sky color) on your screen only, by feeding a fixed world time to the
 * sky while it is being drawn. MixinSkyRenderer flips
 * [extractingSky] around the sky code and MixinAttributeTrackSampler swaps the time it reads.
 * The horizon fog color is not changed: it has a different signature on 26.2 and 26.3, so it is left out to keep
 * one jar for both versions.
 * The real world time (and everything the server does) is not touched.
 */
object SkyChanger {

    /** true only while vanilla is working out the sky, set by the mixins. */
    @JvmField
    var extractingSky = false

    /** Where the sky changes apply (shared by the night sky and the astral sky): 0 = everywhere, 1 = any dungeon, 2 = F7/M7 boss room. */
    @JvmStatic
    fun inScope(): Boolean = when (AddonsConfig.data.skyScope) {
        0 -> true
        1 -> DungeonState.inDungeon
        else -> DungeonState.f7Phase() != null
    }

    @JvmStatic
    fun shouldApply(): Boolean = AddonsConfig.data.skyEnabled && inScope()

    @JvmStatic
    fun time(): Long = AddonsConfig.data.skyTime.coerceIn(0, 23999).toLong()
}
