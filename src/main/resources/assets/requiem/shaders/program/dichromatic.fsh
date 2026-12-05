#version 150

uniform sampler2D DiffuseSampler;
uniform vec3 Highlight;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 source = texture(DiffuseSampler, texCoord);
    float luminance = dot(source.rgb, vec3(0.2126, 0.7152, 0.0722));
    float tone = 0.32 * step(0.24, luminance) + 0.68 * step(0.58, luminance);
    fragColor = vec4(Highlight * tone, 1.0);
}
