package ladysnake.requiem.common.entity;

/**
 * Pure Java color space math for homunculus skin tone, gradient, hue, and brightness calculations.
 */
public final class HomunculusSkinMath {

    private HomunculusSkinMath() {}

    public static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }

    public static int lerpColor(float t, int colorA, int colorB) {
        int a1 = (colorA >> 24) & 0xFF;
        int r1 = (colorA >> 16) & 0xFF;
        int g1 = (colorA >> 8) & 0xFF;
        int b1 = colorA & 0xFF;

        int a2 = (colorB >> 24) & 0xFF;
        int r2 = (colorB >> 16) & 0xFF;
        int g2 = (colorB >> 8) & 0xFF;
        int b2 = colorB & 0xFF;

        int a = Math.round(a1 + (a2 - a1) * t);
        int r = Math.round(r1 + (r2 - r1) * t);
        int g = Math.round(g1 + (g2 - g1) * t);
        int b = Math.round(b1 + (b2 - b1) * t);

        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static int applyHueAndBrightnessVariation(int rgb, float hueShift, float satFactor, float brightnessFactor) {
        float[] hsv = rgbToHsv(rgb);
        float newH = (hsv[0] + hueShift + 1.0f) % 1.0f;
        float newS = clamp(hsv[1] * satFactor, 0.0f, 1.0f);
        float newV = clamp(hsv[2] * brightnessFactor, 0.0f, 1.0f);
        return hsvToRgb(newH, newS, newV);
    }

    public static float[] rgbToHsv(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255.0f;
        float g = ((rgb >> 8) & 0xFF) / 255.0f;
        float b = (rgb & 0xFF) / 255.0f;

        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float delta = max - min;

        float h = 0.0f;
        if (delta > 0.0001f) {
            if (max == r) {
                h = ((g - b) / delta) % 6.0f;
            } else if (max == g) {
                h = ((b - r) / delta) + 2.0f;
            } else {
                h = ((r - g) / delta) + 4.0f;
            }
            h /= 6.0f;
            if (h < 0.0f) h += 1.0f;
        }

        float s = max == 0.0f ? 0.0f : delta / max;
        float v = max;

        return new float[] { h, s, v };
    }

    public static int hsvToRgb(float h, float s, float v) {
        h = (h % 1.0f + 1.0f) % 1.0f;
        s = clamp(s, 0.0f, 1.0f);
        v = clamp(v, 0.0f, 1.0f);

        int r, g, b;
        if (s == 0) {
            r = g = b = Math.round(v * 255.0f);
        } else {
            float varH = h * 6.0f;
            int i = (int) varH;
            float f = varH - i;
            float p = v * (1.0f - s);
            float q = v * (1.0f - s * f);
            float t = v * (1.0f - s * (1.0f - f));

            float rf, gf, bf;
            switch (i) {
                case 0 -> { rf = v; gf = t; bf = p; }
                case 1 -> { rf = q; gf = v; bf = p; }
                case 2 -> { rf = p; gf = v; bf = t; }
                case 3 -> { rf = p; gf = q; bf = v; }
                case 4 -> { rf = t; gf = p; bf = v; }
                default -> { rf = v; gf = p; bf = q; }
            }
            r = Math.round(rf * 255.0f);
            g = Math.round(gf * 255.0f);
            b = Math.round(bf * 255.0f);
        }
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
