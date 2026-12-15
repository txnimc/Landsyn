#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;

// world position in region units (256 blocks)
layout(location = 0) out vec2 worldUv;
// the quad's corner (0..1 across it)
layout(location = 1) out vec2 corner;
// which region the quad covers: the same at all four corners
layout(location = 2) out vec2 regionIndex;
layout(location = 3) out vec4 vertexColor;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    worldUv = UV0;
    corner = Color.rg;
    regionIndex = UV0 - Color.rg;
    vertexColor = Color;
}
