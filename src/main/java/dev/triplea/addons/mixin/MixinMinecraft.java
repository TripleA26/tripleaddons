package dev.triplea.addons.mixin;

import dev.triplea.addons.feature.BatTracer;
import dev.triplea.addons.feature.DragonVisuals;
import dev.triplea.addons.feature.StarMobs;
import dev.triplea.addons.render.BossMarks;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Makes the bats we want to highlight "glow" (vanilla outline that follows the shape, visible through walls). */
@Mixin(Minecraft.class)
public class MixinMinecraft {

    @Inject(method = "shouldEntityAppearGlowing", at = @At("RETURN"), cancellable = true)
    private void tripleAddons$glowBats(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && (BatTracer.shouldGlow(entity) || DragonVisuals.shouldGlow(entity) || StarMobs.shouldGlow(entity) || BossMarks.shouldGlow(entity))) {
            cir.setReturnValue(true);
        }
    }
}
