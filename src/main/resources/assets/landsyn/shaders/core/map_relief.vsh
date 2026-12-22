#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

// The risen land from a region's mesh on the graphics card (Relief.java), projected here as MapView.java does it on the
// CPU, with the outputs map.vsh gives map_terrain.fsh for the land.

// x, y: the place in the region (grid cells of 2 blocks), z: the height above the sea
layout(location = 0) in vec3 Position;
// x: how steep, y: how it turns from the light
layout(location = 1) in vec4 Normal;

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

void main() {
    const float CELLS = 128.0;
    const float CELL = 2.0;
    vec2 place = Position.xy;
    float ground = Position.z;
    float wx = Turn.z + place.x * CELL, wz = Turn.w + place.y * CELL;
    float acrossScreen = wx * Turn.x + wz * Turn.y;
    float near = wz * Turn.x - wx * Turn.y;
    float h = ground * Lean.z - Lean.w;
    float distance = Screen.w;
    float perspective = distance / max(distance * 0.12, distance - near * Lean.y - h * Lean.x);
    float sx = Screen.x + acrossScreen * perspective / Screen.z;
    float sy = Screen.y + (near * Lean.x - h * Lean.y) * perspective / Screen.z;
    vec2 p = vec2(PoseA.x * sx + PoseA.z * sy + PoseB.x, PoseA.y * sx + PoseA.w * sy + PoseB.y);
    gl_Position = ProjMat * ModelViewMat * vec4(p, 0.0, 1.0);

    corner = place / CELLS;
    regionIndex = Region.xy;
    worldUv = Region.xy + corner;
    vertexColor = vec4(corner, Region.z, Region.w);
    across = Normal.xy;
    kind = vec2(0.0, floor(ground * 16.0 + 0.5));
    mood = vec4(MoodBits.x & 127, (MoodBits.x >> 7) & 127, MoodBits.y & 127, (MoodBits.y >> 7) & 127) / 127.0;
    // 0 or 1: under a roof; 2 more where there is no sky either
    scorched = float((MoodBits.y >> 14) & 1) + 2.0 * float((MoodBits.y >> 15) & 1);
}
