package dev.triplea.addons.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ProfileKeyPairManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The certificate of the player itself. Mods that keep the chat unsigned make the public getter return nothing, and we
 * don't use it for the chat.
 */
@Mixin(Minecraft.class)
public interface MinecraftAccessor {

    @Accessor("profileKeyPairManager")
    ProfileKeyPairManager tripleAddons$certificates();
}
