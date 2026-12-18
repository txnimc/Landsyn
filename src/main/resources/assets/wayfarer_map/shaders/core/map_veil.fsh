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

// The clouds between world and map: banks lying one above the other over the land, seen by the same camera, so they
// turn with it, slide past each other and fall away below as it rises. Each bank is cut into slices that shrink towards
// its top, which makes heaps with sides. vertexColor.a: how thick; worldUv: the camera's direction (radians) and the
// logarithm of how far away it is; kind.y: its tilt off straight down, in 1/100 degrees.
const int BANKS = 4;
const int SLICES = 6;
const float STEP = 1.9; // each bank is this much further up than the one below
const float FOCAL = 1.35;

// without derivatives, which jump where the banks change places
float noise(vec2 q) {
    return textureLod(Sampler2, q, 0.0).r;
}

void main() {
    vec2 p = (gl_FragCoord.xy / ScreenSize - 0.5) * vec2(ScreenSize.x / ScreenSize.y, 1.0);
    float thick = vertexColor.a;
    float tilt = radians(kind.y / 100.0);
    float c = cos(tilt), s = sin(tilt);
    vec2 right = vec2(-cos(worldUv.x), -sin(worldUv.x)), ahead = vec2(-sin(worldUv.x), cos(worldUv.x));
    float below = max(FOCAL * c - p.y * s, 0.12);
    float level = worldUv.y / log(STEP);
    float edge = 0.67 - thick * 0.1;
    vec2 drift = vec2(GameTime * 12.0, GameTime * 6.0);

    vec3 light = vec3(0.0);
    float seen = 1.0;
    // from the nearest bank down, and each from its top
    for (int i = 0; i < BANKS; i++) {
        float up = fract(level) + float(i), id = floor(level) - float(i);
        float away = pow(STEP, up); // how far the camera is, as a multiple of the bank's height
        float present = 1.0 - smoothstep(float(BANKS) - 1.6, float(BANKS), up);
        vec2 place = fract(vec2(id * 0.3719, id * 0.6180)) + drift;
        for (int k = SLICES - 1; k >= 0 && seen > 0.03; k--) {
            float high = float(k) / float(SLICES - 1);
            float tall = 1.0 + 0.32 * high;
            float u = away / tall;
            if (u <= 1.02) continue;
            float reach = (u - 1.0) * c / below * tall;
            vec2 q = (right * (p.x * reach) + ahead * ((FOCAL * s + p.y * c) * reach - u * s * tall)) * 0.2 + place;
            float n = noise(q) * 0.66 + noise(q * 3.1 + 0.31) * 0.24 + noise(q * 8.3 + 0.67) * 0.10;
            float cut = edge + 0.22 * high * high;
            float a = smoothstep(cut, cut + 0.1, n) * present * smoothstep(1.02, 1.7, u) * 0.5;
            float lit = 0.69 + 0.31 * sqrt(high);
            light += vec3(lit, lit * 0.995, mix(lit, 1.0, 0.35)) * a * seen;
            seen *= 1.0 - a;
        }
    }
    float covered = 1.0 - seen;
    vec3 color = light / max(covered, 0.001);
    color = mix(color, color * vec3(0.62, 0.64, 0.68), mood.y * 0.6 + mood.w * 0.3);
    color = mix(color, color * vec3(1.02, 0.84, 0.74), mood.z);
    color = mix(color, color * vec3(0.20, 0.23, 0.34), mood.x);
    fragColor = vec4(color, covered * min(thick * 1.3, 1.0) * 0.62) * ColorModulator;
}
