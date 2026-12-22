#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

// The trees on the risen land, from their corners on the graphics card (Relief.java), stood up here as MapMesh.tree did
// it on the CPU, with the outputs map.vsh gives map_terrain.fsh for a tree.

// x, y: where it stands in the region, in blocks; z: the ground's height above the sea
layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
// x: how tall when grown
layout(location = 2) in vec2 UV0;
// kind of tree, seed
layout(location = 3) in ivec2 UV1;
// which corner: -1 or 1 across and down
layout(location = 4) in vec4 Normal;

layout(push_constant) uniform ReliefView {
    // middle of the screen, blocks per pixel, the camera's distance
    vec4 Screen;
    // cos and sin of the tilt, what heights are multiplied by, the height in the middle
    vec4 Lean;
    // the screen's right in the world, the region's corner from the middle
    vec4 Turn;
    // which region, how far the land has risen, the fade
    vec4 Region;
    // the gui's pose: m00 m01 m10 m11, then m20 m21
    vec4 PoseA;
    // m20 m21, then how far the trees have grown
    vec4 PoseB;
    // night and rain, dusk and thunder (and the scorch bit), packed
    ivec4 MoodBits;
};

layout(location = 0) out vec2 worldUv;
layout(location = 1) out vec2 corner;
layout(location = 2) out vec2 regionIndex;
layout(location = 3) out vec4 vertexColor;
layout(location = 4) out vec2 across;
layout(location = 5) out vec2 kind;
layout(location = 6) out vec4 mood;
layout(location = 7) out float scorched;


float perspective(float near, float h) {
    float distance = Screen.w;
    return distance / max(distance * 0.12, distance - near * Lean.y - h * Lean.x);
}

void main() {
    float wx = Turn.z + Position.x, wz = Turn.w + Position.y;
    float acrossScreen = wx * Turn.x + wz * Turn.y;
    float near = wz * Turn.x - wx * Turn.y;
    float foot = Position.z * Lean.z - Lean.w;
    float tall = UV0.x * PoseB.z;
    float scale = perspective(near, foot) / Screen.z;
    float x = Screen.x + acrossScreen * scale;
    float y0 = Screen.y + (near * Lean.x - foot * Lean.y) * scale;
    float top = Screen.y + (near * Lean.x - (foot + tall) * Lean.y) * perspective(near, foot + tall) / Screen.z;
    // seen from high above it leans back a little, or it would be a squashed tree
    float y1 = min(top, y0 - tall * 0.62 * scale);
    int shape = UV1.x;
    float wide = tall * (shape == 2 ? 0.36 : shape == 3 ? 0.62 : 0.47) * scale;
    vec2 corners = sign(Normal.xy);
    vec2 s = vec2(x + corners.x * wide, corners.y > 0.0 ? y0 : y1);
    // too small to see: nothing (all four corners on one spot)
    if (y0 - y1 < 0.6) s = vec2(x, y0);
    vec2 p = vec2(PoseA.x * s.x + PoseA.z * s.y + PoseB.x, PoseA.y * s.x + PoseA.w * s.y + PoseB.y);
    gl_Position = ProjMat * ModelViewMat * vec4(p, 0.0, 1.0);

    worldUv = Region.xy + Position.xy / 256.0;
    corner = Color.rg;
    regionIndex = floor(worldUv);
    vertexColor = vec4(Color.rgb, Region.w);
    across = corners;
    kind = vec2(UV1);
    mood = vec4(MoodBits.x & 127, (MoodBits.x >> 7) & 127, MoodBits.y & 127, (MoodBits.y >> 7) & 127) / 127.0;
    // 0 or 1: under a roof; 2 more where there is no sky either
    scorched = float((MoodBits.y >> 14) & 1) + 2.0 * float((MoodBits.y >> 15) & 1);
}
