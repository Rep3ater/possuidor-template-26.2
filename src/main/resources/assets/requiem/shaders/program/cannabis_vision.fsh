#version 150

uniform sampler2D DiffuseSampler;
uniform sampler2D HistorySampler;
uniform vec2 InSize;
uniform float Strength;
uniform float Phase;
uniform float Chaos;
uniform float Trail;

in vec2 texCoord;
out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

void main() {
    vec2 center = texCoord - 0.5;
    float edge = smoothstep(0.06, 0.66, length(center));
    vec2 aspect = vec2(InSize.y / InSize.x, 1.0);
    vec2 drift = vec2(sin(Phase + center.y * 6.0), cos(Phase + center.x * 5.0));
    float breathing = 0.018 + 0.010 * sin(Phase * 2.0);
    vec2 warped = texCoord - center * (breathing + 0.065 * edge) * Strength;
    warped += drift * aspect * 0.015 * Strength * (0.17 + edge);
    float angle = Chaos * 0.045 * sin(Phase + 10.0 * length(center));
    vec2 curl = vec2(-center.y, center.x) * angle;
    warped += curl + Chaos * 0.017 * vec2(sin(7.0 * center.y + Phase * 2.0), cos(8.0 * center.x + Phase));
    // Anchor the image under the crosshair and separate the channels toward the periphery.
    vec2 fringe = (center * 0.023 + vec2(0.003, 0.0) * aspect) * (Strength + Chaos * 0.46);
    vec3 color = vec3(
        texture(DiffuseSampler, warped + fringe).r,
        texture(DiffuseSampler, warped).g,
        texture(DiffuseSampler, warped - fringe).b
    );

    float light = dot(color, LUMA);
    vec3 paleGold = vec3(1.0, 0.83, 0.54);
    vec3 twilight = vec3(0.33, 0.23, 0.53);
    vec3 tint = mix(twilight, paleGold, smoothstep(0.04, 0.87, light));
    color = mix(vec3(light), color, 1.0 + 0.85 * Strength);
    color = mix(color, tint, Strength * (0.23 + 0.13 * edge));
    vec3 spectral = 0.5 + 0.5 * cos(vec3(0.0, 2.094, 4.188) + Phase + light * 8.0 + center.y * 5.0);
    color = mix(color, spectral * (0.32 + 0.68 * light), min(0.48, Chaos * 0.16));
    color *= 1.0 - 0.24 * edge * Strength;

    // Reuse the previous output so moving edges linger and then fade away.
    vec3 history = texture(HistorySampler, texCoord).rgb;
    float motion = smoothstep(0.035, 0.29, length(history - color));
    color = mix(color, history, Trail * (0.17 + 0.63 * motion));
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
