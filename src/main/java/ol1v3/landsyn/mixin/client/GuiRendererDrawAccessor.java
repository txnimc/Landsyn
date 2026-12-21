package ol1v3.landsyn.mixin.client;

//? if >=26.4 {
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/// One of the gui's draws (a private record): which pipeline, its vertices and scissor.
@Mixin(targets = "net.minecraft.client.gui.render.GuiRenderer$Draw")
public interface GuiRendererDrawAccessor {
    @Accessor("pipeline")
    RenderPipeline landsyn$pipeline();

    @Accessor("draw")
    StagedVertexBuffer.Draw landsyn$draw();

    @Accessor("scissorArea")
    ScreenRectangle landsyn$scissorArea();
}
//?}
