package dev.triplea.addons.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.triplea.addons.render.BossMarks;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Doesn't draw the Livids that aren't the real one. By name only: 26.3 added a parameter to shouldRender. */
@Mixin(EntityRenderDispatcher.class)
public class MixinEntityRenderDispatcher {

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true, require = 0)
    private void tripleAddons$hide(CallbackInfoReturnable<Boolean> cir, @Local(argsOnly = true) Entity entity) {
        if (BossMarks.isHidden(entity)) cir.setReturnValue(false);
    }
}
