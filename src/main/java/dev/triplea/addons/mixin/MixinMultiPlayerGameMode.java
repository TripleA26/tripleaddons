package dev.triplea.addons.mixin;

import dev.triplea.addons.dungeon.RewardChests;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sees which slot you click in a container (only to know when you open a dungeon reward chest). Never cancels. */
@Mixin(MultiPlayerGameMode.class)
public class MixinMultiPlayerGameMode {

    @Inject(method = "handleContainerInput", at = @At("HEAD"), require = 0)
    private void tripleAddons$slotClick(int containerId, int slotId, int button, ContainerInput input, Player player, CallbackInfo ci) {
        try {
            RewardChests.onSlotClick(containerId, slotId);
        } catch (Throwable t) {
            System.err.println("[TripleAddons] Reward chests: " + t);
        }
    }
}
