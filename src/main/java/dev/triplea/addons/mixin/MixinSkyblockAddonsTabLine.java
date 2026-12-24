package dev.triplea.addons.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.triplea.addons.feature.CustomName;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FormattedText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Room for the custom names in the compact tab list of SkyblockAddons. */
@Pseudo
@Mixin(targets = "com.fix3dll.skyblockaddons.features.tablist.TabLine", remap = false)
public class MixinSkyblockAddonsTabLine {

    @SuppressWarnings("UnresolvedMixinReference")
    @WrapOperation(
        method = "getWidth()I",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;width(Ljava/lang/String;)I"),
        require = 0
    )
    private int tripleAddons$width(Font font, String line, Operation<Integer> original) {
        FormattedText text = FormattedText.of(line);
        FormattedText changed = CustomName.inTab(text);
        int width = original.call(font, line);
        return changed == text ? width : Math.max(width, font.width(changed));
    }
}
