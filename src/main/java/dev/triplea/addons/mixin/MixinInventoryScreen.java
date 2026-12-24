package dev.triplea.addons.mixin;

import dev.triplea.addons.feature.CustomName;
import dev.triplea.addons.feature.OwnSize;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The player in the inventory has no name tag, also when yours is shown in third person, and keeps its normal size. */
@Mixin(InventoryScreen.class)
public class MixinInventoryScreen {

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;", at = @At("RETURN"), require = 0)
    private static void tripleAddons$noTag(LivingEntity entity, CallbackInfoReturnable<EntityRenderState> cir) {
        if (CustomName.getOverHead()) cir.getReturnValue().nameTag = null;
        OwnSize.setInInventory(cir.getReturnValue());
    }
}
