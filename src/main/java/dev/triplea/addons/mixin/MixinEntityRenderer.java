package dev.triplea.addons.mixin;

import dev.triplea.addons.feature.DragonVisuals;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The names over the M7 dragons, hidden when their health is shown in our own way. */
@Mixin(EntityRenderer.class)
public class MixinEntityRenderer {

    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
        at = @At("TAIL"),
        require = 0
    )
    private void tripleAddons$dragonName(Entity entity, EntityRenderState state, float partialTicks, CallbackInfo ci) {
        if (state.nameTag != null && DragonVisuals.hidesName(entity, state.nameTag)) state.nameTag = null;
    }
}
