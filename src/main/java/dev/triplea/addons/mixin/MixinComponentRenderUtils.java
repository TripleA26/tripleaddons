package dev.triplea.addons.mixin;

import dev.triplea.addons.feature.CustomName;
import net.minecraft.client.gui.components.ComponentRenderUtils;
import net.minecraft.network.chat.FormattedText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * The custom names in the chat: only in the lines that are drawn, the message itself stays the same. It is changed here
 * and not where the game asks for the lines, because chat mods cut the messages themselves and all of them end up here.
 */
@Mixin(ComponentRenderUtils.class)
public class MixinComponentRenderUtils {

    @ModifyVariable(method = "wrapComponents", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private static FormattedText tripleAddons$name(FormattedText text) {
        return CustomName.getCuttingChat() ? CustomName.inChat(text) : text;
    }
}
