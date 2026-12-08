#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 OutSize;
uniform float TintR;
uniform float TintG;
uniform float TintB;
uniform float Phase;
uniform float Invert;
uniform float Intensity;
uniform float Style;

in vec2 texCoord;
out vec4 fragColor;

float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

void main() {
    vec3 Tint = vec3(TintR, TintG, TintB);
    vec2 centered = texCoord - vec2(0.5);
    float aspect = OutSize.x / max(1.0, OutSize.y);
    vec2 radial = vec2(centered.x * aspect, centered.y);
    float dist = length(radial);
    vec2 dir = dist > 1e-4 ? centered / max(dist, 0.001) : vec2(0.0);

    // Subtle radial chromatic punch peaking at impact start
    float fade = clamp(1.0 - Phase, 0.0, 1.0);
    float chromaOffset = (0.0045 + 0.006 * fade) * clamp(Intensity, 0.3, 1.6);
    float r = texture(DiffuseSampler, clamp(texCoord + dir * chromaOffset, 0.001, 0.999)).r;
    float g = texture(DiffuseSampler, texCoord).g;
    float b = texture(DiffuseSampler, clamp(texCoord - dir * chromaOffset, 0.001, 0.999)).b;
    vec3 original = vec3(r, g, b);

    // Crisp luminance + neighbor edge contour for manga ink lines
    vec2 px = vec2(2.0 / max(1.0, OutSize.x), 2.0 / max(1.0, OutSize.y));
    float lumC = dot(original, vec3(0.2126, 0.7152, 0.0722));
    float lumX = dot(texture(DiffuseSampler, clamp(texCoord + vec2(px.x, 0.0), 0.001, 0.999)).rgb, vec3(0.2126, 0.7152, 0.0722));
    float lumY = dot(texture(DiffuseSampler, clamp(texCoord + vec2(0.0, px.y), 0.001, 0.999)).rgb, vec3(0.2126, 0.7152, 0.0722));
    float edge = abs(lumC - lumX) + abs(lumC - lumY);

    float ink = step(0.42, lumC + edge * 0.65);
    if (edge > 0.16) {
        ink = 0.0; // dark ink silhouette lines
    }

    // Radial anime speed lines fanning from center
    float angle = atan(radial.y, radial.x);
    float raySlot = floor((angle + 3.14159265) * 18.0 + Style * 7.0 + floor(Phase * 6.0) * 1.7);
    float rayRand = hash11(raySlot);
    float rayMask = smoothstep(0.18, 0.62, dist) * step(0.58, rayRand);
    float fineSlot = floor((angle + 3.14159265) * 42.0 + floor(Phase * 9.0) * 3.1);
    float fineMask = smoothstep(0.24, 0.72, dist) * step(0.76, hash11(fineSlot));
    float speedLine = clamp(rayMask + fineMask * 0.85, 0.0, 1.0);

    // Expanding shockwave ring for Soul Nova / Soul Rend
    float ringPos = 0.08 + Phase * 0.78;
    float ring = smoothstep(0.06, 0.0, abs(dist - ringPos)) * (Style >= 0.5 ? 1.0 : 0.45);

    float bw = Invert > 0.5 ? (1.0 - ink) : ink;
    bw = Invert > 0.5 ? min(1.0, bw + speedLine * 0.95) : max(0.0, bw - speedLine * 0.95);

    // Pure black & white manga ink contrast accented by soul tint on shockwave/edges
    vec3 whiteTone = mix(vec3(1.0), clamp(Tint * 1.35 + vec3(0.32), 0.0, 1.0), 0.28 + ring * 0.55);
    vec3 blackTone = mix(vec3(0.015), Tint * 0.35, ring * 0.5);
    vec3 impactColor = mix(blackTone, whiteTone, bw);

    // Style 1 (Black Flash): add crimson-white lightning streaks on high contrast edges
    if (Style > 0.5 && Style < 1.5 && edge > 0.12) {
        impactColor = mix(impactColor, clamp(Tint * 1.5 + vec3(0.25), 0.0, 1.0), 0.75);
    }

    // Snap hard into impact on early frames, smoothly blend back on final tail
    float strength = smoothstep(1.0, 0.18, Phase) * clamp(Intensity, 0.25, 1.0);
    fragColor = vec4(mix(original, impactColor, strength), 1.0);
}
