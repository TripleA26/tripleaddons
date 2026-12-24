package dev.triplea.addons.render

/**
 * Minecraft 26.3 skips the "always on top" render phase unless something asks for it that frame.
 * BatTracer sets [requested] while it has lines to draw and MixinLevelRenderer (26.3 only) reads it.
 * On 26.2 nothing reads it, so it is harmless there.
 */
object AlwaysOnTop {
    @JvmField
    @Volatile
    var requested = false
}
