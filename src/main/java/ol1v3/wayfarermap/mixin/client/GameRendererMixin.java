package ol1v3.wayfarermap.mixin.client;

import net.minecraft.client.renderer.GameRenderer;
import ol1v3.wayfarermap.client.Dive;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No hand in view while the camera is out of the body, and no world at all behind a map that covers the screen. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;extractWindow()V"))
    private void wayfarer_map$noWorldBehindTheMap(CallbackInfo ci) {
        // the game's own way of drawing no world, as on the title screen: nothing gathered, nothing drawn, the frame cleared
        if (ol1v3.wayfarermap.client.MapScreen.coversWorld()) ((GameRenderer) (Object) this).gameRenderState().shouldRenderLevel = false;
    }

    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void wayfarer_map$noHand(CallbackInfo ci) {
        if (Dive.inWorld()) ci.cancel();
    }
}
