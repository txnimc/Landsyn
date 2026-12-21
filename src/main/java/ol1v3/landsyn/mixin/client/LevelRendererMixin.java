package ol1v3.landsyn.mixin.client;

//? if >=26.1 <26.4 {
/*import net.minecraft.client.OptionInstance;
import net.minecraft.client.renderer.LevelRenderer;
import ol1v3.landsyn.client.Dive;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/// No slow fade of chunks first seen from the air (Dive.clearView); on 26.4 this is done in OptionsMixin.
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Redirect(method = "compileSections", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;", ordinal = 0))
    private Object landsyn$clearView(OptionInstance<?> option) {
        return Dive.clearView() ? (Object) 0.0 : option.get();
    }
}
*///?}
