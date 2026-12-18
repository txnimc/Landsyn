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

// Small moving things drawn by the shader alone. kind.x: 1 ripple (kind.y its age, 0..1000), 2 a fire's glow, 3 smoke
// rising, 4 a bird (kind.y its wing beat, 0..1000).
void main() {
    vec2 p = across;
    int what = int(kind.x + 0.5);
    float age = kind.y / 1000.0;
    float a = 0.0;
    vec3 color = vertexColor.rgb;
    if (what == 1) {
        float d = length(p);
        for (int i = 0; i < 3; i++) {
            float r = fract(age * 5.0 - float(i) * 0.22);
            if (age * 5.0 < float(i) * 0.22) continue;
            float ring = 1.0 - smoothstep(0.02, 0.07, abs(d - r * 0.92));
            a = max(a, ring * (1.0 - r) * 0.95);
        }
        a = max(a, 1.0 - smoothstep(0.06, 0.09, d));
        a *= 1.0 - smoothstep(0.8, 1.0, age);
    } else if (what == 2) {
        float flicker = 1.0 + 0.10 * sin(GameTime * 6.2831853 * 2400.0 + kind.y) + 0.06 * sin(GameTime * 6.2831853 * 6600.0);
        float d = length(p);
        a = exp(-d * d * 4.5) * (1.0 - smoothstep(0.8, 1.0, d)) * flicker;
    } else if (what == 3) {
        float up = (1.0 - p.y) * 0.5;
        float sway = (texture(Sampler2, vec2(kind.y * 0.013, up * 0.22 - GameTime * 70.0)).r - 0.5) * up * 1.5;
        float wide = 0.09 + up * 0.42;
        float body = 1.0 - smoothstep(0.2, 1.0, abs(p.x - sway) / wide);
        float puff = texture(Sampler2, vec2(p.x * 0.12 + 0.3, up * 0.30 - GameTime * 90.0)).g;
        a = body * smoothstep(0.25, 0.75, puff) * smoothstep(0.0, 0.08, up) * (1.0 - smoothstep(0.35, 1.0, up)) * 0.8;
    } else {
        float lift = sin(age * 6.2831853) * 0.5 + 0.15;
        float x = abs(p.x);
        float wing = -lift * x * (1.6 - x) + 0.25 * x * x;
        float px = fwidth(p.y);
        a = (1.0 - smoothstep(0.08, 0.08 + px * 1.5, abs(p.y - wing) * (1.0 + x))) * (1.0 - smoothstep(0.9, 1.0, x));
    }
    if (what != 2 && what != 1) color = moodLight(color, mood, gl_FragCoord.xy / ScreenSize, GameTime);
    fragColor = vec4(color, clamp(a, 0.0, 1.0) * vertexColor.a) * ColorModulator;
}
