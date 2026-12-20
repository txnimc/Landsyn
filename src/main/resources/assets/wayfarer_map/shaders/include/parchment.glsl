#ifndef WAYFARER_MAP_PARCHMENT_GLSL
#define WAYFARER_MAP_PARCHMENT_GLSL

// Old parchment: warm tan, big soft stains, fine fibres, darker towards the frame. w: the place in blocks; screen: 0..1.
// Shared by the sheet itself and by the unexplored hills that rise out of it.
vec3 parchment(sampler2D noise, vec2 w, vec2 screen, float scorched) {
    float stainBig = texture(noise, w / 2400.0).r;
    float stain = texture(noise, w / 900.0 + vec2(0.37, 0.71)).g;
    float blot = texture(noise, w / 420.0 + vec2(0.13, 0.29)).r;
    float grain = texture(noise, w / 96.0).a;
    float fibre = texture(noise, vec2(w.x / 300.0, w.y / 30.0)).b;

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
    vec2 e = min(screen, 1.0 - screen);
    float edge = min(e.x * 1.6, e.y);
    color *= mix(0.72, 1.0, smoothstep(0.0, 0.12, edge));
    if (scorched > 0.5) {
        // charred: darker all over, burnt patches with a brown rim, and the frame eaten by soot
        float grey = dot(color, vec3(0.30, 0.59, 0.11));
        color = mix(color, vec3(grey), 0.25) * vec3(0.74, 0.62, 0.52);
        float burn = stainBig * 0.55 + stain * 0.30 + blot * 0.25 + (0.16 - min(edge, 0.16)) * 2.4 + (fibre - 0.5) * 0.08;
        color = mix(color, vec3(0.30, 0.15, 0.08), smoothstep(0.66, 0.80, burn) * 0.60);
        color = mix(color, vec3(0.085, 0.065, 0.055), smoothstep(0.78, 0.98, burn) * 0.85);
    }
    return color;
}

#endif
