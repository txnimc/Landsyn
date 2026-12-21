package ol1v3.landsyn.mixin.client;

import net.minecraft.client.renderer.GameRenderer;
import ol1v3.landsyn.client.Dive;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No hand in view while the camera is out of the body, and no world at all behind a map that covers the screen. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    //? if >=26.4 {
    @Inject(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;extractWindow()V"))
    private void landsyn$noWorldBehindTheMap(CallbackInfo ci) {
        // the game's own way of drawing no world, as on the title screen: nothing gathered, nothing drawn, the frame cleared
        if (ol1v3.landsyn.client.MapScreen.coversWorld()) ((GameRenderer) (Object) this).gameRenderState().shouldRenderLevel = false;
    }
    //?} else if >=26.1 {
    /*// the world is not gathered or drawn behind the map: the first look at the level in each of these is whether to
    @org.spongepowered.asm.mixin.injection.Redirect(method = {"update", "extract", "render"}, at = @At(value = "FIELD",
        target = "Lnet/minecraft/client/Minecraft;level:Lnet/minecraft/client/multiplayer/ClientLevel;", ordinal = 0))
    private net.minecraft.client.multiplayer.ClientLevel landsyn$noWorldBehindTheMap(net.minecraft.client.Minecraft minecraft) {
        return ol1v3.landsyn.client.MapScreen.coversWorld() ? null : minecraft.level;
    }
    *///?} else {
    /*// the world is not drawn behind the map: the first look at the level is whether to
    @org.spongepowered.asm.mixin.injection.Redirect(method = "render", at = @At(value = "FIELD",
        target = "Lnet/minecraft/client/Minecraft;level:Lnet/minecraft/client/multiplayer/ClientLevel;", ordinal = 0))
    private net.minecraft.client.multiplayer.ClientLevel landsyn$noWorldBehindTheMap(net.minecraft.client.Minecraft minecraft) {
        return ol1v3.landsyn.client.MapScreen.coversWorld() ? null : minecraft.level;
    }

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void landsyn$fov(net.minecraft.client.Camera camera, float partialTicks, boolean useSetting, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Double> cir) {
        if (Dive.running()) cir.setReturnValue((double) Dive.fov(cir.getReturnValue().floatValue()));
    }
    *///?}

    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void landsyn$noHand(CallbackInfo ci) {
        if (Dive.inWorld()) ci.cancel();
    }
}
