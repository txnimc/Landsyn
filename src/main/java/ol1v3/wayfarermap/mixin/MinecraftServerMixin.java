package ol1v3.wayfarermap.mixin;

import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import ol1v3.wayfarermap.server.ServerMaps;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
    @Inject(method = "loadLevel", at = @At("TAIL"))
    private void wayfarer_map$started(CallbackInfo ci) {
        ServerMaps.onServerStarted((MinecraftServer) (Object) this);
    }

    @Inject(method = "tickServer", at = @At("TAIL"))
    private void wayfarer_map$tick(BooleanSupplier haveTime, CallbackInfo ci) {
        ServerMaps.tick((MinecraftServer) (Object) this);
    }

    @Inject(method = "saveEverything", at = @At("RETURN"))
    private void wayfarer_map$save(boolean silent, boolean flush, boolean force, CallbackInfoReturnable<Boolean> cir) {
        ServerMaps.saveAll();
    }

    @Inject(method = "stopServer", at = @At("HEAD"))
    private void wayfarer_map$stop(CallbackInfo ci) {
        ServerMaps.onServerStopped();
    }
}
