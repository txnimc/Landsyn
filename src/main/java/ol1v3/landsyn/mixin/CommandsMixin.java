package ol1v3.landsyn.mixin;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import ol1v3.landsyn.server.MapAll;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Commands.class)
public abstract class CommandsMixin {
    //? if >=26.4 {
    @Inject(method = "registerVanillaCommands", at = @At("TAIL"))
    private static void landsyn$register(CommandDispatcher<CommandSourceStack> dispatcher, Commands.CommandSelection selection, CommandBuildContext context, CallbackInfo ci) {
        MapAll.register(dispatcher);
    }
    //?} else {
    /*@org.spongepowered.asm.mixin.Shadow
    public abstract CommandDispatcher<CommandSourceStack> getDispatcher();

    @Inject(method = "<init>", at = @At("TAIL"))
    private void landsyn$register(Commands.CommandSelection selection, CommandBuildContext context, CallbackInfo ci) {
        MapAll.register(getDispatcher());
    }
    *///?}
}
