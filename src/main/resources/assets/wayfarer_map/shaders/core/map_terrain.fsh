#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:globals.glsl>

// Sampler0: the painted region (rgb; alpha = amount of water)
// Sampler1: how explored each spot is (r), blurred
// Sampler2: the tiling noise (r, g soft clouds, b ridges, a grain)
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

layout(location = 0) in vec2 worldUv;
layout(location = 1) in vec2 corner;
layout(location = 2) in vec2 regionIndex;
layout(location = 3) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

// GameTime runs 0..1 over 20 minutes. Every motion below moves a whole number of noise tiles per cycle, so it never
// jumps when the cycle wraps.
void main() {
    vec2 local = worldUv - floor(regionIndex + 0.5);
    vec2 w = worldUv * 256.0;
    float t = GameTime;

    vec4 paint = texture(Sampler0, local);
    float explored = texture(Sampler1, local).r;

    // ---- fog of war: a soft, slowly breathing edge ----
    float wobble = texture(Sampler2, w / 340.0 + vec2(t * 2.0, t * 1.0)).r - 0.5;
    wobble += (texture(Sampler2, w / 120.0 - vec2(t * 3.0, -t * 2.0)).g - 0.5) * 0.6;
    float edge = explored + wobble * 0.42;
    float reveal = smoothstep(0.40, 0.58, edge);
    if (reveal <= 0.003) {
        discard;
    }
    // a faint darker rim before the parchment
    float rim = smoothstep(0.40, 0.50, edge) * (1.0 - smoothstep(0.52, 0.70, edge));

    vec3 color = paint.rgb;
    float water = paint.a;

    // ---- water: slow, wispy lighter streaks drifting across ----
    if (water > 0.01) {
        vec2 q = vec2(w.x / 190.0 + t * 6.0, w.y / 46.0 + t * 2.0);
        float streak = texture(Sampler2, q).b;
        float streak2 = texture(Sampler2, vec2(w.x / 120.0 - t * 4.0, w.y / 30.0 + t * 3.0)).b;
        float wave = smoothstep(0.72, 0.95, streak) * 0.65 + smoothstep(0.78, 0.97, streak2) * 0.4;
        float sparkle = smoothstep(0.86, 0.98, texture(Sampler2, w / 18.0 + vec2(t * 9.0, t * 5.0)).g);
        vec3 lightWater = vec3(0.62, 0.62, 0.58);
        color = mix(color, lightWater, clamp(wave * 0.38 + sparkle * 0.08, 0.0, 0.55) * water);
    }

    // ---- clouds: a few soft white wisps, stretched along the wind, and their faint shadows ----
    vec2 wind = vec2(t * 4.0, t * 2.0);
    vec2 cw = w * vec2(1.0, 2.2);
    float c1 = texture(Sampler2, cw / 1500.0 + wind).r;
    float c2 = texture(Sampler2, cw / 380.0 + wind * 3.0 + vec2(0.31, 0.17)).g;
    float cloud = smoothstep(0.62, 0.86, c1) * smoothstep(0.35, 0.8, c2);
    vec2 sw = (w + vec2(-30.0, -40.0)) * vec2(1.0, 2.2);
    float s1 = texture(Sampler2, sw / 1500.0 + wind).r;
    float s2 = texture(Sampler2, sw / 380.0 + wind * 3.0 + vec2(0.31, 0.17)).g;
    float shadow = smoothstep(0.62, 0.86, s1) * smoothstep(0.35, 0.8, s2);
    color *= 1.0 - shadow * 0.12;
    color = mix(color, vec3(0.94, 0.93, 0.89), cloud * 0.42);

    // painted on paper: the paper's grain shows through
    float grain = texture(Sampler2, w / 96.0).a;
    color *= 0.94 + grain * 0.1;

    color = mix(color, vec3(0.36, 0.27, 0.18), rim * 0.55);

    fragColor = vec4(color, reveal * vertexColor.a) * ColorModulator;
}
