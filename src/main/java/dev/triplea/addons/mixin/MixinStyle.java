package dev.triplea.addons.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.triplea.addons.feature.PaintedName;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** The letters of a {@link PaintedName} can be scrambled for a moment. The game picks another one just as wide, so the line doesn't move. */
@Mixin(Style.class)
public class MixinStyle {

    @Shadow
    @Final
    private TextColor color;

    @ModifyReturnValue(method = "isObfuscated", at = @At("RETURN"), require = 0)
    private boolean tripleAddons$scramble(boolean obfuscated) {
        return obfuscated || (color != null && ((PaintedName.Letter) (Object) color).tripleAddons$scrambled());
    }
}
