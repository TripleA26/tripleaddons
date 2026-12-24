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
