package dev.triplea.addons.mixin;

import dev.triplea.addons.feature.CustomName;
import net.minecraft.network.chat.FormattedText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The custom names in the compact tab list of SkyblockAddons. */
@Pseudo
@Mixin(targets = "com.fix3dll.skyblockaddons.features.tablist.TabListRenderer", remap = false)
public class MixinSkyblockAddonsTabListRenderer {

    /** 0 is the header and 2 the footer. */
    @SuppressWarnings("UnresolvedMixinReference")
    @ModifyArg(
        method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/locale/Language;getVisualOrder(Lnet/minecraft/network/chat/FormattedText;)Lnet/minecraft/util/FormattedCharSequence;", ordinal = 1),
        require = 0
    )
    private static FormattedText tripleAddons$name(FormattedText line) {
        return CustomName.inTab(line);
    }
}
