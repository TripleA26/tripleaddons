package dev.triplea.addons.mixin;

import dev.triplea.addons.feature.VisualCleanup;
import net.minecraft.client.CameraType;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Changing the camera goes from behind you straight to first person, without the view that looks at your face. */
@Mixin(Options.class)
public class MixinOptions {

    @ModifyVariable(method = "setCameraType", at = @At("HEAD"), argsOnly = true)
    private CameraType tripleAddons$skipFrontCamera(CameraType type) {
        return type == CameraType.THIRD_PERSON_FRONT && VisualCleanup.noFrontCamera() ? CameraType.FIRST_PERSON : type;
    }
}
