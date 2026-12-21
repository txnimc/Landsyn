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
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void landsyn$noHud(GuiGraphicsExtractor graphics, /*? if <26.4 {*//*net.minecraft.client.DeltaTracker delta,*//*?}*/ CallbackInfo ci) {
        if (Dive.running()) ci.cancel();
    }
}
