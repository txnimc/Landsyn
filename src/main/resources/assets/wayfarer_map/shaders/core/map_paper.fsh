#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:globals.glsl>
#include <wayfarer_map:map_mood.glsl>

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

layout(location = 0) out vec4 fragColor;

// Sampler2: the tiling noise (r, g soft clouds, b ridges, a grain). Sampler0 and 1 are unused here.
// Old parchment: warm tan, big soft stains, fine fibres, darker towards the frame.
void main() {
    vec2 w = worldUv * 256.0;
    float stainBig = texture(Sampler2, w / 2400.0).r;
    float stain = texture(Sampler2, w / 900.0 + vec2(0.37, 0.71)).g;
    float blot = texture(Sampler2, w / 420.0 + vec2(0.13, 0.29)).r;
    float grain = texture(Sampler2, w / 96.0).a;
    float fibre = texture(Sampler2, vec2(w.x / 300.0, w.y / 30.0)).b;

    vec3 light = vec3(0.835, 0.745, 0.585);
    vec3 dark = vec3(0.640, 0.520, 0.360);
    vec3 color = mix(light, dark, smoothstep(0.35, 0.95, stainBig) * 0.55);
    color = mix(color, dark * 0.92, smoothstep(0.55, 0.9, stain) * 0.35);
    // little ring-shaped blotches
    float ring = smoothstep(0.62, 0.66, blot) * (1.0 - smoothstep(0.68, 0.74, blot));
    color = mix(color, dark * 0.85, ring * 0.25);
    color *= 0.95 + grain * 0.08;
    color *= 0.985 + fibre * 0.03;

    // the edge of the sheet darkens, as old paper does
    vec2 e = min(corner, 1.0 - corner);
    float edge = min(e.x * 1.6, e.y);
    color *= mix(0.72, 1.0, smoothstep(0.0, 0.12, edge));

    color = moodLight(color, mood, gl_FragCoord.xy / ScreenSize, GameTime);
    fragColor = vec4(color, vertexColor.a) * ColorModulator;
}
