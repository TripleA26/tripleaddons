package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig

/** Switches read by the visual cleanup mixins (they are Java, so they call these static getters). */
object VisualCleanup {

    @JvmStatic
    fun hideFire(): Boolean = AddonsConfig.data.hideFireOverlay

    @JvmStatic
    fun noFrontCamera(): Boolean = AddonsConfig.data.noFrontCamera
}
