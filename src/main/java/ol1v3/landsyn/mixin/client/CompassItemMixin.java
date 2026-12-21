package ol1v3.landsyn.mixin.client;

//? if <1.21.6 {
/*import net.minecraft.core.GlobalPos;
import net.minecraft.world.item.CompassItem;
import net.minecraft.world.level.Level;
import ol1v3.landsyn.client.TrackedPin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/// Before the locator bar: a compass without a lodestone points to the pin the player follows, if any (on the
/// client only, where the needle is drawn; a lodestone compass never asks for the spawn).
@Mixin(CompassItem.class)
public abstract class CompassItemMixin {
    @Inject(method = "getSpawnPosition", at = @At("HEAD"), cancellable = true)
    private static void landsyn$followedPin(Level level, CallbackInfoReturnable<GlobalPos> cir) {
        if (!level.isClientSide()) return;
        GlobalPos pin = TrackedPin.compassTarget(level);
        if (pin != null) cir.setReturnValue(pin);
    }
}
*///?}
