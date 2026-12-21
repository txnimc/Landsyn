package ol1v3.landsyn.mixin.client;

//? if >=26.4 {
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.StagedVertexBuffer;
import ol1v3.landsyn.client.render.MapPipelines;
import ol1v3.landsyn.client.render.Relief;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/// Where the map's stand-ins for risen land come up in the gui's draws, the land is drawn from its meshes instead.
@Mixin(GuiRenderer.class)
public abstract class GuiRendererMixin {
    @Shadow
    @Final
    private StagedVertexBuffer vertexBuffer;

    @Shadow
    protected abstract boolean tryEnableScissor(ScreenRectangle rectangle, RenderPass renderPass);

    @Inject(method = "executeDraw", at = @At("HEAD"), cancellable = true)
    private void landsyn$relief(@org.spongepowered.asm.mixin.injection.Coerce Object drawRecord, RenderPass pass, CallbackInfo ci) {
        GuiRendererDrawAccessor draw = (GuiRendererDrawAccessor) drawRecord;
        if (draw.landsyn$pipeline() != MapPipelines.RELIEF_STAND_IN.pipeline()) return;
        ci.cancel();
        StagedVertexBuffer.ExecuteInfo info = vertexBuffer.getExecuteInfo(draw.landsyn$draw());
        // four vertices, six indices, per stand-in
        int count = info == null ? 0 : info.indexCount() / 6;
        ScreenRectangle scissor = draw.landsyn$scissorArea();
        if (scissor != null) {
            if (!tryEnableScissor(scissor, pass)) {
                Relief.skip(count);
                return;
            }
        } else {
            pass.disableScissor();
        }
        Relief.execute(pass, count);
    }
}
//?}
