/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/java/com/github/noamm9/mixin/MixinSkyRenderer.java
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.triplea.addons.feature.SkyChanger;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.spongepowered.asm.mixin.Mixin;

/** Marks the moment the sky is being worked out, so SkyChanger's time is used only for it. */
@Mixin(SkyRenderer.class)
public class MixinSkyRenderer {

    @WrapMethod(method = "extractRenderState", require = 0)
    private void tripleAddons$sky(ClientLevel level, float partialTicks, Camera camera, SkyRenderState state, Operation<Void> original) {
        SkyChanger.extractingSky = SkyChanger.shouldApply();
        try {
            original.call(level, partialTicks, camera, state);
        } finally {
            SkyChanger.extractingSky = false;
        }
    }
}
