/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/java/com/github/noamm9/mixin/MixinScreenEffectRenderer.java
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.mixin;

import dev.triplea.addons.feature.VisualCleanup;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Visual cleanup: no fire on your screen. */
@Mixin(ScreenEffectRenderer.class)
public abstract class MixinScreenEffectRenderer {

    @Inject(method = "submitFire", at = @At("HEAD"), cancellable = true, require = 0)
    private static void tripleAddons$noFire(CallbackInfo ci) {
        if (VisualCleanup.hideFire()) ci.cancel();
    }
}
