#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:globals.glsl>
#include <landsyn:map_mood.glsl>
#include <landsyn:parchment.glsl>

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

// Sampler0: the painted region (rgb; alpha = amount of water)
// Sampler1: how explored each spot is (r, blurred), pencil lines (g) and hatching (b)
// Sampler2: the tiling noise (r, g soft clouds, b ridges, a grain)
// GameTime runs 0..1 over 20 minutes. Every motion below moves a whole number of noise tiles per cycle, so it never
// jumps when the cycle wraps.

// A tree standing on the land, in the painting's own colours: x -1..1, y -1 (top) to 1 (foot).
vec4 tree(vec2 p, int shape, float seed, vec3 leaf) {
    float n = texture(Sampler2, p * 0.16 + seed * 0.137).g - 0.5;
    float px = max(fwidth(p.x), fwidth(p.y));
    float d;
    float light;
    float trunkTop;
    if (shape == 2) {
        // conifer: three skirts of branches
        float y = p.y * 0.5 + 0.5;
        float skirt = fract(y * 3.3);
        float wide = y * 0.72 + skirt * 0.24 * (0.4 + y);
        d = abs(p.x) - wide - n * 0.22;
        d = max(d, p.y - 0.72);
        d = max(d, -0.98 - p.y);
        light = 0.5 - p.x * 0.55 - skirt * 0.35;
        trunkTop = 0.6;
    } else if (shape == 3) {
        // a flat crown on a bare trunk
        vec2 q = vec2(p.x, (p.y + 0.55) * 2.3);
        d = length(q) - 0.88 - n * 0.35;
        light = 0.45 - p.x * 0.3 - q.y * 0.5;
        trunkTop = -0.4;
    } else {
        // round: three lobes
        d = length((p - vec2(0.0, -0.36)) * vec2(1.0, 0.95)) - 0.60;
        d = min(d, length(p - vec2(-0.42, 0.06)) - 0.46);
        d = min(d, length(p - vec2(0.42, 0.08)) - 0.46);
        d -= n * 0.26;
        light = 0.5 - p.x * 0.45 - (p.y + 0.15) * 0.55;
        trunkTop = 0.3;
    }
    light += n * 0.5;
    float crown = 1.0 - smoothstep(-px, px, d);
    vec3 color = leaf * mix(0.62, 1.38, smoothstep(0.1, 0.95, light));
    // the brush leaves a dark edge
    color *= mix(0.62, 1.0, smoothstep(0.0, 0.16, -d));
    float trunk = (1.0 - smoothstep(0.07, 0.07 + px, abs(p.x))) * step(trunkTop, p.y);
    vec3 bark = vec3(0.25, 0.18, 0.12);
    float shade = (1.0 - smoothstep(0.3, 0.85, length((p - vec2(0.14, 0.93)) * vec2(1.0, 6.0)))) * 0.38;
    float solid = max(crown, trunk);
    vec3 rgb = mix(bark, color, crown);
    float a = solid + shade * (1.0 - solid);
    return vec4(mix(vec3(0.10, 0.09, 0.07), rgb, solid / max(a, 0.001)), a);
}

// Pencil marks for land only seen from afar. mask g: lines, b: hatching.
float pencil(vec2 w, vec4 mask) {
    float grain = texture(Sampler2, w / 34.0).a;
    float lines = smoothstep(0.25, 0.8, mask.g);
    float wobble = texture(Sampler2, w / 70.0).r * 9.0;
    float stripe = smoothstep(0.35, 0.8, sin((w.x * 0.8 - w.y + wobble) * 0.62) * 0.5 + 0.5);
    return max(lines * 0.8, stripe * smoothstep(0.18, 0.7, mask.b) * 0.6) * (0.45 + grain * 0.75);
}

// One layer of stars, a star in some of the cells of {@code cell} blocks: dots of a pixel or two at any zoom, drifting two
// cells per cycle of the time (so they never jump when it wraps), each breathing at its own pace. Thinned out where the
// cells get too small to tell apart.
uint starHash(uvec2 v) {
    v = v * 1664525u + 1013904223u;
    v.x += v.y * 1664525u;
    v.y += v.x * 1664525u;
    v ^= v >> 16u;
    v.x += v.y * 1664525u;
    v.y += v.x * 1664525u;
    v ^= v >> 16u;
    return v.x ^ v.y;
}

float stars(vec2 w, float cell, float px, float t, uint layer) {
    vec2 p = w / cell + vec2(t * 2.0, -t * 1.0);
    vec2 base = floor(p);
    float lit = 0.0;
    for (int dz = -1; dz <= 1; dz++) {
        for (int dx = -1; dx <= 1; dx++) {
            vec2 c = base + vec2(dx, dz);
            uint h = starHash(uvec2(ivec2(c)) + uvec2(layer * 7919u, layer * 104729u));
            float there = float(h & 1023u) / 1023.0;
            if (there < 0.78) continue;
            vec2 at = c + vec2(float((h >> 10) & 255u), float((h >> 18) & 255u)) / 255.0 * 0.8 + 0.1;
            float d = length(p - at) * cell;
            float size = max(px * (0.8 + 1.2 * (there - 0.78) / 0.22), 0.12);
            float breath = 0.65 + 0.35 * sin(t * 6.2831853 * float(40u + (h >> 26)) + float(h & 63u));
            lit = max(lit, (1.0 - smoothstep(size * 0.5, size * 1.6, d)) * breath * (0.45 + (there - 0.78) * 2.5));
        }
    }
    return lit * smoothstep(3.0, 7.0, cell / max(px, 0.0001));
}

void main() {
    float roof = mod(scorched, 2.0), skyless = step(1.5, scorched);
    vec2 local = worldUv - floor(regionIndex + 0.5);
    vec2 w = worldUv * 256.0;
    float t = GameTime;

    int shape = int(kind.x + 0.5);
    float risen = shape == 0 ? vertexColor.b : 1.0;
    float elevation = shape == 0 ? kind.y / 16.0 : 0.0;
    vec2 screen = gl_FragCoord.xy / ScreenSize;
    // how far apart the painting's texels lie here, along and across: on land seen edge-on the far one would pick a mip
    // so coarse that slopes smear and ridges let the paper through, so lean to the near one
    vec2 gx = dFdx(w), gy = dFdy(w);
    float wide = max(length(gx), length(gy)), narrow = min(length(gx), length(gy));
    float lod = min(max(0.0, log2(max(max(narrow, wide * mix(1.0, 0.25, risen)), 0.001))), mix(8.0, 2.0, risen));
    vec4 mask = texture(Sampler1, (local * 127.0 + 0.5) / 128.0);
    float explored = mask.r;
    // the mask's alpha is 1 where there is ground, 0 over the void
    float hollow = shape == 0 ? 1.0 - smoothstep(0.35, 0.65, mask.a) : 0.0;
    vec4 paint;
    float cover = 1.0;
    if (shape == 0) {
        vec2 at = local;
        if (risen > 0.0) {
            // a steep side is a thin strip of painting pulled tall: ragged brushwork, laid over the slope's own height,
            // breaks up the streaks (not at the region's edge, where the neighbour must match)
            vec2 side = min(local, 1.0 - local);
            vec2 slope = vec2(w.x, w.y + elevation * 1.5);
            vec2 ragged = vec2(texture(Sampler2, slope / 60.0).g, texture(Sampler2, slope / 60.0 + 0.4).g) - 0.5;
            at += ragged * risen * smoothstep(0.0, 0.03, min(side.x, side.y)) * smoothstep(0.2, 0.8, across.x) * 5.0 / 256.0;
        }
        paint = textureLod(Sampler0, (at * 255.0 + 0.5) / 256.0, lod);
    } else {
        vec4 drawn = tree(across, shape, kind.y, vertexColor.rgb);
        paint = vec4(drawn.rgb, 0.0);
        cover = drawn.a;
    }

    // ---- fog of war: a soft, slowly breathing edge ----
    float wobble = texture(Sampler2, w / 340.0 + vec2(t * 2.0, t * 1.0)).r - 0.5;
    wobble += (texture(Sampler2, w / 120.0 - vec2(t * 3.0, -t * 2.0)).g - 0.5) * 0.6;
    float edge = explored + wobble * 0.42;
    float reveal = smoothstep(0.40, 0.58, edge);
    float drawing = shape == 0 && mask.g + mask.b > 0.01 ? pencil(w, mask) * (1.0 - reveal) : 0.0;
    // unexplored hills: the sheet itself rises in their shape
    float hill = shape == 0 ? smoothstep(1.5, 4.0, elevation) * smoothstep(0.0, 0.15, risen) : 0.0;
    if (max(reveal * cover, max(drawing, hill)) <= 0.003) {
        discard;
    }
    // a faint darker rim before the parchment
    float rim = smoothstep(0.40, 0.50, edge) * (1.0 - smoothstep(0.52, 0.70, edge));

    vec3 color = paint.rgb;
    float water = paint.a;

    // close up the brush shows: dabs and dry strokes finer than the painting itself
    if (risen > 0.0 && shape == 0 && hollow < 0.99) {
        vec2 b = vec2(w.x, w.y + elevation * 1.5);
        float dab = texture(Sampler2, b / 64.0).g - 0.5;
        float stroke = texture(Sampler2, vec2(b.x / 22.0 + b.y / 60.0, b.y / 78.0)).b - 0.5;
        float bristle = texture(Sampler2, vec2(b.x / 9.0, b.y / 30.0)).a - 0.5;
        color *= 1.0 + (dab * 0.26 + stroke * 0.16 + bristle * 0.30) * risen * (1.0 - water * 0.7);
    }

    // ---- water: slow, wispy lighter streaks drifting across ----
    if (water > 0.01 && roof > 0.5) {
        // lava: cracks of light wander through the crust, and the glow along the shore breathes
        vec2 slow = vec2(w.x / 130.0 + t * 2.0, w.y / 130.0 - t * 1.0);
        float bend = texture(Sampler2, w / 210.0 - vec2(t * 1.0, t * 2.0)).r - 0.5;
        float crack = texture(Sampler2, slow + bend * 0.22).b;
        float fine = texture(Sampler2, vec2(w.x / 58.0 - t * 2.0, w.y / 58.0 + t * 3.0) + bend * 0.3).b;
        float pulse = texture(Sampler2, w / 300.0 + vec2(t * 8.0, t * 5.0)).g;
        float light = smoothstep(0.70, 0.96, crack) * 0.8 + smoothstep(0.82, 0.99, fine) * 0.35;
        color += vec3(0.86, 0.30, 0.07) * light * (0.35 + 0.9 * pulse) * water;
        color *= 1.0 + (pulse - 0.5) * 0.55 * smoothstep(0.25, 0.7, color.r) * water;
    } else if (water > 0.01) {
        vec2 q = vec2(w.x / 190.0 + t * 6.0, w.y / 46.0 + t * 2.0);
        float streak = texture(Sampler2, q).b;
        float streak2 = texture(Sampler2, vec2(w.x / 120.0 - t * 4.0, w.y / 30.0 + t * 3.0)).b;
        float wave = smoothstep(0.72, 0.95, streak) * 0.65 + smoothstep(0.78, 0.97, streak2) * 0.4;
        float sparkle = smoothstep(0.86, 0.98, texture(Sampler2, w / 18.0 + vec2(t * 9.0, t * 5.0)).g);
        vec3 lightWater = vec3(0.62, 0.62, 0.58);
        color = mix(color, lightWater, clamp(wave * 0.38 + sparkle * 0.08, 0.0, 0.55) * water);
    }

    // ---- the void: faint stars drifting slowly through the dark, a few of them breathing ----
    if (hollow > 0.01) {
        // inked haze: slow wisps of a lighter violet
        float haze = texture(Sampler2, w / 700.0 + vec2(t * 1.0, 0.0)).r * texture(Sampler2, w / 260.0 - vec2(0.0, t * 2.0)).g;
        color = mix(color, vec3(0.30, 0.27, 0.42), smoothstep(0.25, 0.6, haze) * 0.25 * hollow);
        float px = max(length(dFdx(w)), length(dFdy(w)));
        color = mix(color, vec3(0.86, 0.84, 0.95), (stars(w, 7.0, px, t, 0u) + stars(w, 31.0, px, t, 1u) * 1.3) * hollow);
    }

    // ---- clouds: a few soft white wisps, stretched along the wind, and their faint shadows ----
    vec2 wind = vec2(t * 4.0, t * 2.0);
    vec2 cw = w * vec2(1.0, 2.2);
    float c1 = texture(Sampler2, cw / 1500.0 + wind).r;
    float c2 = texture(Sampler2, cw / 380.0 + wind * 3.0 + vec2(0.31, 0.17)).g;
    // rain brings more of them, and darker ones
    float low = 0.62 - 0.20 * mood.y - 0.10 * mood.w;
    // none where there is no sky
    float sky = 1.0 - skyless;
    float cloud = smoothstep(low, low + 0.24, c1) * smoothstep(0.35 - 0.2 * mood.y, 0.8, c2) * sky;
    vec2 sw = (w + vec2(-30.0, -40.0)) * vec2(1.0, 2.2);
    float s1 = texture(Sampler2, sw / 1500.0 + wind).r;
    float s2 = texture(Sampler2, sw / 380.0 + wind * 3.0 + vec2(0.31, 0.17)).g;
    float shadow = smoothstep(low, low + 0.24, s1) * smoothstep(0.35 - 0.2 * mood.y, 0.8, s2) * sky;
    // close to the risen land you are under the clouds: their shadows stay, they themselves thin out
    color *= 1.0 - shadow * (0.12 + 0.14 * risen);
    vec3 cloudColor = mix(vec3(0.94, 0.93, 0.89), vec3(0.60, 0.61, 0.62), mood.y * 0.55 + mood.w * 0.3);
    // under a roof, thin smoke
    cloudColor = mix(cloudColor, vec3(0.20, 0.15, 0.13), roof);
    color = mix(color, cloudColor, cloud * (0.42 + 0.16 * mood.y) * (1.0 - 0.75 * risen));

    // painted on paper: the paper's grain shows through
    float grain = texture(Sampler2, w / 96.0).a;
    color *= 0.94 + grain * 0.1;

    color = mix(color, mix(vec3(0.36, 0.27, 0.18), vec3(0.10, 0.06, 0.04), roof), rim * 0.55);

    // far land fades into the paper
    color = mix(color, mix(vec3(0.80, 0.72, 0.58), vec3(0.33, 0.24, 0.19), roof), smoothstep(0.72, 1.05, screen.y) * 0.55 * risen);

    // what lies under the painting: pencil marks, on bare hills where nobody has been
    vec3 under = vec3(0.27, 0.23, 0.20);
    float underneath = drawing;
    if (hill > 0.0) {
        // the shape says it already
        drawing *= 1.0 - 0.6 * hill;
        vec3 sheet = parchment(Sampler2, w, screen, roof);
        // light from the north-west like the painted land, and thin strokes down the steep sides
        sheet *= clamp(1.0 - across.y * 0.62, 0.58, 1.18);
        float wobbly = texture(Sampler2, w / 40.0).r * 5.0;
        float stroke = smoothstep(0.55, 0.95, sin((w.x + wobbly) * 1.1) * 0.5 + 0.5) * (0.5 + grain * 0.6);
        sheet = mix(sheet, vec3(0.36, 0.28, 0.20), stroke * smoothstep(0.35, 0.9, across.x) * 0.30);
        underneath = drawing + hill * (1.0 - drawing);
        under = mix(sheet, under, drawing / max(underneath, 0.001));
    }
    float painted = reveal * cover;
    float alpha = painted + underneath * (1.0 - painted);
    color = mix(under, color, clamp(painted / max(alpha, 0.001), 0.0, 1.0));
    color = moodLight(color, mood, screen, t);
    fragColor = vec4(color, alpha * vertexColor.a) * ColorModulator;
}
