package dev.triplea.addons.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.triplea.addons.feature.CustomCape;
import dev.triplea.addons.feature.CustomName;
import dev.triplea.addons.feature.OwnSize;
import dev.triplea.addons.feature.SharedLooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Your custom name over your head and your own cape, and the ones the other players share. The cape goes where the game keeps the one of your account, so it
 * is drawn with the size, the pose and the movement of your player, whatever other mods do to them.
 */
@Mixin(AvatarRenderer.class)
public class MixinAvatarRenderer {

    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
        at = @At("TAIL"),
        require = 0
    )
    private void tripleAddons$look(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
        if (entity != Minecraft.getInstance().player) {
            SharedLooks.apply(entity, state);
            return;
        }
        if (state.nameTag != null && CustomName.getOverHead()) state.nameTag = CustomName.decorate(state.nameTag);
        CustomCape.apply(state);
        OwnSize.moveTag(state);
    }

    /** Your own size. At the start, so it adds to what other mods do here. */
    @Inject(
        method = "scale(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V",
        at = @At("HEAD"),
        require = 0
    )
    private void tripleAddons$size(AvatarRenderState state, PoseStack pose, CallbackInfo ci) {
        OwnSize.scale(state, pose);
    }

    /** The game never draws your own name tag; with the custom name on, you see it in third person. */
    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/Avatar;D)Z", at = @At("RETURN"), cancellable = true, require = 0)
    private void tripleAddons$ownTag(Avatar entity, double distance, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue() || entity != Minecraft.getInstance().player || !CustomName.getOverHead()) return;
        if (!Minecraft.getInstance().gui.hud.isHidden() && !entity.isInvisible() && !entity.isSpectator() && !OwnSize.tagInFace(entity)) cir.setReturnValue(true);
    }
}
