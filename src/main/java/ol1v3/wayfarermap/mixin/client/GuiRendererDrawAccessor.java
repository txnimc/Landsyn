package ol1v3.wayfarermap.mixin.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** One of the gui's draws (a private record): which pipeline, its vertices and scissor. */
@Mixin(targets = "net.minecraft.client.gui.render.GuiRenderer$Draw")
public interface GuiRendererDrawAccessor {
    @Accessor("pipeline")
    RenderPipeline wayfarer_map$pipeline();

    @Accessor("draw")
    StagedVertexBuffer.Draw wayfarer_map$draw();

    @Accessor("scissorArea")
    ScreenRectangle wayfarer_map$scissorArea();
}
