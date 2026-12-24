package dev.triplea.addons.mixin;

import dev.triplea.addons.feature.CustomName;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells when the chat is cutting a message into lines, for {@link MixinComponentRenderUtils}. */
@Mixin(ChatComponent.class)
public class MixinChatComponentLines {

    @Inject(method = "addMessageToDisplayQueue", at = @At("HEAD"), require = 0)
    private void tripleAddons$start(GuiMessage message, CallbackInfo ci) {
        CustomName.setCuttingChat(true);
    }

    @Inject(method = "addMessageToDisplayQueue", at = @At("RETURN"), require = 0)
    private void tripleAddons$end(GuiMessage message, CallbackInfo ci) {
        CustomName.setCuttingChat(false);
    }
}
