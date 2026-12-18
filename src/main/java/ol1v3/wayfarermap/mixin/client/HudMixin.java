package ol1v3.wayfarermap.mixin.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import ol1v3.wayfarermap.client.Dive;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hotbar and hearts stay behind during the dive. */
@Mixin(Hud.class)
public abstract class HudMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void wayfarer_map$noHud(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (Dive.running()) ci.cancel();
    }
}
