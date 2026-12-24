package dev.triplea.addons.mixin;

import dev.triplea.addons.render.AlwaysOnTop;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Minecraft 26.3 only draws the always-on-top phase (the one the bat lines use to show through walls) when
 * vanilla itself queued something for it, so this makes it run while the tracer has lines.
 * Minecraft 26.2 has no such method: with require = 0 Mixin just skips the injection there, which is what lets
 * the same jar work on both versions.
 */
@Mixin(LevelRenderer.class)
public class MixinLevelRenderer {

    @Inject(method = "frameHasAlwaysOnTopGizmos", at = @At("HEAD"), cancellable = true, require = 0)
    private void tripleAddons$forceAlwaysOnTop(CallbackInfoReturnable<Boolean> cir) {
        if (AlwaysOnTop.requested) cir.setReturnValue(true);
    }
}
