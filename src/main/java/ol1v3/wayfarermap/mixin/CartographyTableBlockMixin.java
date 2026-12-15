package ol1v3.wayfarermap.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CartographyTableBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import ol1v3.wayfarermap.server.ServerMaps;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sneak and use a cartography table with an empty hand: share your map with the table and learn what it holds. */
@Mixin(CartographyTableBlock.class)
public abstract class CartographyTableBlockMixin {
    @Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true)
    private void wayfarer_map$share(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        if (!player.isSecondaryUseActive()) return;
        if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer)
            ServerMaps.useTable(serverPlayer, serverLevel, pos);
        cir.setReturnValue(InteractionResult.SUCCESS);
    }
}
