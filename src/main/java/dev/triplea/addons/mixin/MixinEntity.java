package dev.triplea.addons.mixin;

import dev.triplea.addons.feature.BatTracer;
import dev.triplea.addons.feature.DragonVisuals;
import dev.triplea.addons.feature.StarMobs;
import dev.triplea.addons.render.BossMarks;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The outline of a glowing entity takes its color from getTeamColor, so the bats return the configured color. */
@Mixin(Entity.class)
public abstract class MixinEntity {

    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void tripleAddons$batColor(CallbackInfoReturnable<Integer> cir) {
        Entity self = (Entity) (Object) this;
        if (BatTracer.shouldGlow(self)) {
            cir.setReturnValue(BatTracer.glowColor());
        } else if (DragonVisuals.shouldGlow(self)) {
            cir.setReturnValue(DragonVisuals.glowColor(self));
        } else if (StarMobs.shouldGlow(self)) {
            cir.setReturnValue(StarMobs.glowColor(self));
        } else if (BossMarks.shouldGlow(self)) {
            cir.setReturnValue(BossMarks.glowColor(self));
        }
    }
}
