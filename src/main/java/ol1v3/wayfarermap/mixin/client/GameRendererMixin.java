package ol1v3.wayfarermap.mixin.client;

import net.minecraft.client.renderer.GameRenderer;
import ol1v3.wayfarermap.client.Dive;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No hand in view while the camera is out of the body. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void wayfarer_map$noHand(CallbackInfo ci) {
        if (Dive.inWorld()) ci.cancel();
    }
}
