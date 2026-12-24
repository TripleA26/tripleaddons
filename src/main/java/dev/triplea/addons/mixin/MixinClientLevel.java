package dev.triplea.addons.mixin;

import dev.triplea.addons.feature.I4Helper;
import dev.triplea.addons.feature.SimonSaysSolver;
import dev.triplea.addons.feature.TerracottaTimer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Blocks the server changes: the flower pots of the F6 terracottas and the devices of F7. */
@Mixin(ClientLevel.class)
public class MixinClientLevel {

    @Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"), require = 0)
    private void tripleAddons$blockUpdate(BlockPos pos, BlockState state, int flags, CallbackInfo ci) {
        TerracottaTimer.onBlockUpdate(pos, state);
        SimonSaysSolver.onBlockUpdate(pos, state);
        I4Helper.onBlockUpdate(pos, state);
    }
}
