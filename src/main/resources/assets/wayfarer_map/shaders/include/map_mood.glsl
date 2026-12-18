#ifndef WAYFARER_MAP_MOOD_GLSL
#define WAYFARER_MAP_MOOD_GLSL

// mood: x night, y rain, z dusk, w thunder, each 0..1. The map is read by candlelight at night, warms at dusk and
// greys under rain.
vec3 moodLight(vec3 color, vec4 mood, vec2 screen, float time) {
    float grey = dot(color, vec3(0.30, 0.59, 0.11));
    color = mix(color, vec3(grey) * vec3(0.93, 0.98, 1.04), mood.y * 0.32 + mood.w * 0.14);
    color *= 1.0 - mood.y * 0.12 - mood.w * 0.13;
    color *= mix(vec3(1.0), vec3(1.07, 0.93, 0.78), mood.z * 0.8);
    // a candle standing a little below the middle; whole flickers per cycle of the time, which wraps
    float flicker = 1.0 + 0.016 * sin(time * 6.2831853 * 3600.0) + 0.012 * sin(time * 6.2831853 * 8400.0 + 1.7);
    float away = length((screen - vec2(0.5, 0.42)) * vec2(1.25, 1.0));
    float candle = exp(-away * away * 3.2) * flicker;
    vec3 lit = color * mix(vec3(0.40, 0.42, 0.56), vec3(1.06, 0.84, 0.60), clamp(candle, 0.0, 1.0));
    return mix(color, lit, mood.x);
}

#endif
