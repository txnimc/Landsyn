package ol1v3.landsyn.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import ol1v3.landsyn.client.ClientMap;
import ol1v3.landsyn.client.MapKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void landsyn$tick(CallbackInfo ci) {
        MapKey.tick((Minecraft) (Object) this);
    }

    @Inject(method = "clearClientLevel", at = @At("HEAD"))
    private void landsyn$left(Screen screen, CallbackInfo ci) {
        ClientMap.onDisconnect();
    }
}
