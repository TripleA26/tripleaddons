package dev.triplea.addons.mixin;

import dev.triplea.addons.feature.Fullbright;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The light of the world, once the game has worked it out and before it is drawn. */
@Mixin(LightmapRenderStateExtractor.class)
public class MixinLightmap {

    @Inject(method = "extract", at = @At("TAIL"), require = 0)
    private void tripleAddons$fullbright(LightmapRenderState state, float partialTicks, CallbackInfo ci) {
        Fullbright.apply(state);
    }
}
