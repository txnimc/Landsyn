package ol1v3.wayfarermap.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import ol1v3.wayfarermap.client.ClientMap;
import ol1v3.wayfarermap.client.MapKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void wayfarer_map$tick(CallbackInfo ci) {
        MapKey.tick((Minecraft) (Object) this);
    }

    @Inject(method = "clearClientLevel", at = @At("HEAD"))
    private void wayfarer_map$left(Screen screen, CallbackInfo ci) {
        ClientMap.onDisconnect();
    }
}
