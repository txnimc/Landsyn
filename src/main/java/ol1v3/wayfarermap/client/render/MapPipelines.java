package ol1v3.wayfarermap.client.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.resources.Identifier;
import ol1v3.wayfarermap.WayfarerMap;

/** The map's GUI pipelines: the paper, the painted land over it (with water, clouds and the fog's edge), small moving marks, and the clouds of the dive. */
public final class MapPipelines {
    public static final GuiPipeline PAPER = GuiPipeline.of(() -> build("paper"));
    public static final GuiPipeline TERRAIN = GuiPipeline.of(() -> build("terrain"));
    public static final GuiPipeline MARKS = GuiPipeline.of(() -> build("marks"));
    public static final GuiPipeline VEIL = GuiPipeline.of(() -> build("veil"));
    /** A band of risen land in the gui's order; never drawn itself: {@link Relief} draws {@link #RELIEF} there. */
    public static final GuiPipeline RELIEF_STAND_IN = GuiPipeline.of(() -> build("terrain", "relief_stand_in"));
    /** The risen land from meshes on the graphics card, projected by its vertex shader. */
    public static final RenderPipeline RELIEF = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
        .withLocation(Identifier.fromNamespaceAndPath(WayfarerMap.MOD_ID, "pipeline/map_relief"))
        .withBindGroupLayout(BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withVertexShader(Identifier.fromNamespaceAndPath(WayfarerMap.MOD_ID, "core/map_relief"))
        .withFragmentShader(Identifier.fromNamespaceAndPath(WayfarerMap.MOD_ID, "core/map_terrain"))
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER1_SAMPLER2)
        .withVertexBinding(0, Relief.FORMAT)
        .withPushConstantSize(Relief.CONSTANTS)
        .withCull(false)
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .build();
    /** The trees on the risen land, from their corners on the graphics card. */
    public static final RenderPipeline TREES = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
        .withLocation(Identifier.fromNamespaceAndPath(WayfarerMap.MOD_ID, "pipeline/map_trees"))
        .withBindGroupLayout(BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withVertexShader(Identifier.fromNamespaceAndPath(WayfarerMap.MOD_ID, "core/map_trees"))
        .withFragmentShader(Identifier.fromNamespaceAndPath(WayfarerMap.MOD_ID, "core/map_terrain"))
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
        Identifier vertex = Identifier.fromNamespaceAndPath(WayfarerMap.MOD_ID, "core/map");
        Identifier fragment = Identifier.fromNamespaceAndPath(WayfarerMap.MOD_ID, "core/map_" + name);
        return RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(WayfarerMap.MOD_ID, "pipeline/map_" + location))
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
