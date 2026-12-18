package ol1v3.wayfarermap.mixin.client;

import java.util.Arrays;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.state.OptionsRenderState;
import ol1v3.wayfarermap.client.Dive;
import ol1v3.wayfarermap.client.MapKey;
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

    @Inject(method = "load", at = @At("HEAD"))
    private void wayfarer_map$addKey(CallbackInfo ci) {
        for (KeyMapping key : keyMappings) if (key == MapKey.KEY) return;
        keyMappings = Arrays.copyOf(keyMappings, keyMappings.length + 1);
        keyMappings[keyMappings.length - 1] = MapKey.KEY;
    }

    /** No slow fade of chunks first seen from the air, see {@link Dive#clearView}. */
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void wayfarer_map$clearView(OptionsRenderState state, CallbackInfo ci) {
        if (Dive.clearView()) state.chunkSectionFadeInTime = 0;
    }
}
