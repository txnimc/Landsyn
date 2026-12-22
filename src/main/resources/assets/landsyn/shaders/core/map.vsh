#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

// The entity vertex format, used for other things: see MapMesh.java
layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in vec3 Normal;

// world position in region units (256 blocks)
layout(location = 0) out vec2 worldUv;
// place within the region (land), across the screen (paper)
layout(location = 1) out vec2 corner;
// which region this is: the same at all corners
layout(location = 2) out vec2 regionIndex;
layout(location = 3) out vec4 vertexColor;
// across a sprite: -1 to 1
layout(location = 4) out vec2 across;
// x: what kind of thing (0 land), y: a free number
layout(location = 5) out vec2 kind;
// night, rain, dusk, thunder
layout(location = 6) out vec4 mood;
// 1 under a roof instead of a sky: charred paper, lava for water, ash for clouds
layout(location = 7) out float scorched;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    worldUv = UV0;
    corner = Color.rg;
    regionIndex = UV1.x == 0 ? UV0 - Color.rg : floor(UV0);
    vertexColor = Color;
    across = Normal.xy;
    kind = vec2(UV1);
    mood = vec4(UV2.x & 127, (UV2.x >> 7) & 127, UV2.y & 127, (UV2.y >> 7) & 127) / 127.0;
    // 0 or 1: under a roof; 2 more where there is no sky either
    scorched = float((UV2.y >> 14) & 1) + 2.0 * float((UV2.y >> 15) & 1);
}
