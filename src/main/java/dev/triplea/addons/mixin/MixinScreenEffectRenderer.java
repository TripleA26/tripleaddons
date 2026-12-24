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
