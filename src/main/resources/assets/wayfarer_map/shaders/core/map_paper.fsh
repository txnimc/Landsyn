#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:globals.glsl>
#include <wayfarer_map:map_mood.glsl>
#include <wayfarer_map:parchment.glsl>

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

layout(location = 0) in vec2 worldUv;
layout(location = 1) in vec2 corner;
layout(location = 2) in vec2 regionIndex;
layout(location = 3) in vec4 vertexColor;
layout(location = 4) in vec2 across;
layout(location = 5) in vec2 kind;
layout(location = 6) in vec4 mood;
layout(location = 7) in float scorched;

layout(location = 0) out vec4 fragColor;

// Sampler2: the tiling noise (r, g soft clouds, b ridges, a grain). Sampler0 and 1 are unused here.
void main() {
    vec2 w = worldUv * 256.0;
    vec3 color = parchment(Sampler2, w, corner, scorched);
    color = moodLight(color, mood, gl_FragCoord.xy / ScreenSize, GameTime);
    fragColor = vec4(color, vertexColor.a) * ColorModulator;
}
