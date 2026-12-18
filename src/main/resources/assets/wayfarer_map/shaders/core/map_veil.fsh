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

// The clouds you pass through between the world and the map. vertexColor.a: how thick; kind.y: how far through (0..1000),
// which makes them rush past.
void main() {
    vec2 p = (gl_FragCoord.xy / ScreenSize - 0.5) * vec2(ScreenSize.x / ScreenSize.y, 1.0);
    float through = kind.y / 1000.0;
    float thick = vertexColor.a;
    float sum = 0.0;
    float weight = 0.0;
    // layers growing towards the eye, each fading in and out as it passes
    for (int i = 0; i < 4; i++) {
        float f = fract(through * 1.6 + float(i) * 0.25);
        float scale = mix(1.5, 0.22, f);
        vec2 q = p * scale + vec2(float(i) * 0.37, float(i) * 0.61);
        float n = texture(Sampler2, q * 0.42).r * 0.62 + texture(Sampler2, q * 1.1 + 0.3).g * 0.38;
        float w = sin(f * 3.14159265);
        sum += n * w;
        weight += w;
    }
    float n = sum / max(weight, 0.001);
    float edge = 1.12 - thick * 1.35;
    float a = smoothstep(edge, edge + 0.34, n + length(p) * 0.16 * (1.0 - thick));
    a = mix(a, 1.0, smoothstep(0.86, 1.0, thick));
    vec3 color = mix(vec3(0.70, 0.71, 0.73), vec3(0.97, 0.955, 0.925), smoothstep(0.25, 0.75, n));
    color = mix(color, color * vec3(0.62, 0.64, 0.68), mood.y * 0.6 + mood.w * 0.3);
    color = mix(color, color * vec3(1.02, 0.84, 0.74), mood.z);
    color = mix(color, color * vec3(0.20, 0.23, 0.34), mood.x);
    fragColor = vec4(color, a) * ColorModulator;
}
