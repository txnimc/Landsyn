package ol1v3.landsyn.mixin.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
//? if >=26.4 {
import net.minecraft.client.gui.Hud;
//?} else
/*import net.minecraft.client.gui.Gui;*/
import ol1v3.landsyn.client.Dive;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Hotbar and hearts stay behind during the dive.
//? if >=26.4 {
@Mixin(Hud.class)
//?} else
/*@Mixin(Gui.class)*/
public abstract class HudMixin {
    //? if >=26.4 {
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void landsyn$noHud(GuiGraphicsExtractor graphics, CallbackInfo ci) {
    //?} else if >=1.21.6 {
    /*@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void landsyn$noHud(GuiGraphicsExtractor graphics, net.minecraft.client.DeltaTracker delta, CallbackInfo ci) {
    *///?} else {
    /*@Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void landsyn$noHud(net.minecraft.client.gui.GuiGraphics graphics, net.minecraft.client.DeltaTracker delta, CallbackInfo ci) {
    *///?}
        if (Dive.running()) ci.cancel();
    }
}
