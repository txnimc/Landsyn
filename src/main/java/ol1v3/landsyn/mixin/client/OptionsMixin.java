package ol1v3.landsyn.mixin.client;

import java.util.Arrays;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
//? if >=26.4
import net.minecraft.client.renderer.state.OptionsRenderState;
import ol1v3.landsyn.client.Dive;
import ol1v3.landsyn.client.MapKey;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds the map key to the game's list before the options are read, so its binding is saved like any other. */
@Mixin(Options.class)
public abstract class OptionsMixin {
    @Mutable
    @Final
    @Shadow
    public KeyMapping[] keyMappings;

    @Shadow
    public abstract java.io.File getFile();

    @Inject(method = "load", at = @At("HEAD"))
    private void landsyn$addKey(CallbackInfo ci) {
        ol1v3.landsyn.Migration.options(getFile().toPath(), MapKey.KEY.getName());
        for (KeyMapping key : keyMappings) if (key == MapKey.KEY) return;
        keyMappings = Arrays.copyOf(keyMappings, keyMappings.length + 1);
        keyMappings[keyMappings.length - 1] = MapKey.KEY;
    }

    // No slow fade of chunks first seen from the air, see Dive.clearView (before 26.4: LevelRendererMixin).
    //? if >=26.4 {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void landsyn$clearView(OptionsRenderState state, CallbackInfo ci) {
        if (Dive.clearView()) state.chunkSectionFadeInTime = 0;
    }
    //?}
}
