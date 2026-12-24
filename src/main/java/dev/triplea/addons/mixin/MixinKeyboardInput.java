package dev.triplea.addons.mixin;

import dev.triplea.addons.feature.AutoSprint;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Auto sprint: the sprint key counts as held when the game reads the keys. The key itself isn't touched. */
@Mixin(KeyboardInput.class)
public class MixinKeyboardInput {

    @ModifyArg(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Input;<init>(ZZZZZZZ)V"), index = 6)
    private boolean tripleAddons$autoSprint(boolean sprint) {
        return AutoSprint.held(sprint);
    }
}
