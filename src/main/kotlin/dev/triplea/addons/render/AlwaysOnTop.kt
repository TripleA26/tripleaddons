/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/java/com/github/noamm9/mixin/MixinLevelRenderer.java
 *
 * Modified by TripleA26, 2026
 */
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
