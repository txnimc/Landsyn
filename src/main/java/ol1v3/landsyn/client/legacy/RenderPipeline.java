package ol1v3.landsyn.client.legacy;

//? if <1.21.6 {
/*import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import ol1v3.landsyn.Landsyn;
import org.jspecify.annotations.Nullable;

/// One of the map's shaders before 1.21.6: {@code assets/minecraft/shaders/core/landsyn_map_<name>.json}, made from the
/// newer shaders by the build (mod.gradle.kts). Loaded the first time it is drawn; a shader that fails to load draws
/// nothing and says so once.
public final class RenderPipeline {
    /// The game's own textured quads (icons): {@link GuiGraphicsExtractor#blit} draws them the old way.
    public static final RenderPipeline GUI_TEXTURED = new RenderPipeline(null);

    private final @Nullable String name;
    private @Nullable ShaderInstance shader;
    private boolean failed;

    public RenderPipeline(@Nullable String name) {
        this.name = name;
    }

    public @Nullable ShaderInstance shader() {
        if (shader == null && !failed && name != null) {
            try {
                shader = new ShaderInstance(Minecraft.getInstance().getResourceManager(), "landsyn_map_" + name, DefaultVertexFormat.NEW_ENTITY);
            } catch (Exception e) {
                failed = true;
                Landsyn.LOG.error("The map's {} shader did not load", name, e);
            }
        }
        return shader;
    }
}
*///?}
