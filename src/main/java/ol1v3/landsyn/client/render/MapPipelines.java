package ol1v3.landsyn.client.render;

//? if >=26.4 {
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.resources.Identifier;
import ol1v3.landsyn.Landsyn;

/// The map's GUI pipelines: the paper, the painted land over it (with water, clouds and the fog's edge), small moving marks, and the clouds of the dive.
public final class MapPipelines {
    public static final GuiPipeline PAPER = GuiPipeline.of(() -> build("paper"));
    public static final GuiPipeline TERRAIN = GuiPipeline.of(() -> build("terrain"));
    public static final GuiPipeline MARKS = GuiPipeline.of(() -> build("marks"));
    public static final GuiPipeline VEIL = GuiPipeline.of(() -> build("veil"));
    /// A band of risen land in the gui's order; never drawn itself: {@link Relief} draws {@link #RELIEF} there.
    public static final GuiPipeline RELIEF_STAND_IN = GuiPipeline.of(() -> build("terrain", "relief_stand_in"));
    /// The risen land from meshes on the graphics card, projected by its vertex shader.
    public static final RenderPipeline RELIEF = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
        .withLocation(Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "pipeline/map_relief"))
        .withBindGroupLayout(BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withVertexShader(Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "core/map_relief"))
        .withFragmentShader(Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "core/map_terrain"))
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER1_SAMPLER2)
        .withVertexBinding(0, Relief.FORMAT)
        .withPushConstantSize(Relief.CONSTANTS)
        .withCull(false)
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .build();
    /// The trees on the risen land, from their corners on the graphics card.
    public static final RenderPipeline TREES = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
        .withLocation(Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "pipeline/map_trees"))
        .withBindGroupLayout(BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withVertexShader(Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "core/map_trees"))
        .withFragmentShader(Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "core/map_terrain"))
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER1_SAMPLER2)
        .withVertexBinding(0, Relief.TREE_FORMAT)
        .withPushConstantSize(Relief.CONSTANTS)
        .withCull(false)
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .build();

    private MapPipelines() {
    }

    private static RenderPipeline build(String name) {
        return build(name, name);
    }

    private static RenderPipeline build(String name, String location) {
        Identifier vertex = Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "core/map");
        Identifier fragment = Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "core/map_" + name);
        return RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "pipeline/map_" + location))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withVertexShader(vertex)
            .withFragmentShader(fragment)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER1_SAMPLER2)
            .withVertexBinding(0, DefaultVertexFormat.ENTITY)
            .withCull(false) // the far side of a ridge closes the gaps along it
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .build();
    }
}
//?} else if >=1.21.6 {
/*import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.resources.Identifier;
import ol1v3.landsyn.Landsyn;

/// The map's GUI pipelines: the paper, the painted land over it (with water, clouds and the fog's edge), small moving marks, and the clouds of the dive.
public final class MapPipelines {
    public static final RenderPipeline PAPER = build("paper");
    public static final RenderPipeline TERRAIN = build("terrain");
    public static final RenderPipeline MARKS = build("marks");
    public static final RenderPipeline VEIL = build("veil");
    /// Only drawn on 26.4 and later (Relief).
    public static final RenderPipeline RELIEF_STAND_IN = TERRAIN;

    private MapPipelines() {
    }

    private static RenderPipeline build(String name) {
        RenderPipeline.Builder builder = RenderPipeline.builder();
        // only the land reads the painted region and its mask; everything reads the noise (Sampler2)
        if (name.equals("terrain")) builder.withSampler("Sampler0").withSampler("Sampler1");
        return builder
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("Globals", UniformType.UNIFORM_BUFFER)
            .withLocation(Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "pipeline/map_" + name))
            .withVertexShader(Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "core/map"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "core/map_" + name))
            .withSampler("Sampler2")
            .withVertexFormat(DefaultVertexFormat.ENTITY, VertexFormat.Mode.QUADS)
            .withCull(false) // the far side of a ridge closes the gaps along it
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .build();
    }
}
*///?} else {
/*import ol1v3.landsyn.client.legacy.RenderPipeline;

/// The map's shaders before 1.21.6 (see RenderPipeline there).
public final class MapPipelines {
    public static final RenderPipeline PAPER = new RenderPipeline("paper");
    public static final RenderPipeline TERRAIN = new RenderPipeline("terrain");
    public static final RenderPipeline MARKS = new RenderPipeline("marks");
    public static final RenderPipeline VEIL = new RenderPipeline("veil");
    /// Only drawn on 26.4 and later (Relief).
    public static final RenderPipeline RELIEF_STAND_IN = TERRAIN;

    private MapPipelines() {
    }
}
*///?}
