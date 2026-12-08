package ladysnake.requiem.common.locki;

import java.util.Random;
import java.util.UUID;

/**
 * Coordinates vibrant varied color palettes for Extracted Souls, orbiting soul orbs,
 * Reverse Pac-Man fleeing souls, and Soul Reactor bouncing cores while preserving
 * the signature bright cream sphere and dark smoky-plum fire aesthetic.
 */
public final class SoulColorPalette {
    public static final int DEFAULT_CORE_RGB = 0x168A6E; // Signature emerald-teal core
    private static final int REFERENCE_SHELL_RGB = 0xFFF3EC;
    private static final int REFERENCE_WISP_RGB = 0x8F6673;
    private static final int REFERENCE_OUTLINE_RGB = 0x351721;
    private static final float GOLDEN_CONJUGATE = 0.61803398875F;
    private static final Random RANDOM = new Random();

    public record SoulColors(
        int coreRgb,
        int haloRgb,
        int shellRgb,
        int wispRgb,
        int outlineRgb
    ) {}

    private SoulColorPalette() {}

    public static int randomCoreRgb() {
        float hue = RANDOM.nextFloat();
        return fromHue(hue);
    }

    public static int pickDistinctCoreRgb(long seed, int index) {
        float base = Math.abs((seed * 0.00000011920929F)) % 1.0F;
        if (index == 0 && (seed & 3L) == 0L) {
            return DEFAULT_CORE_RGB;
        }
        float hue = (base + index * GOLDEN_CONJUGATE) % 1.0F;
        if (hue < 0.0F) hue += 1.0F;
        return fromHue(hue);
    }

    public static int coreRgbForUuid(UUID uuid, int index) {
        if (uuid == null) {
            return pickDistinctCoreRgb(index * 1337L + 42L, index);
        }
        long mix = uuid.getMostSignificantBits() ^ uuid.getLeastSignificantBits();
        return pickDistinctCoreRgb(mix, index);
    }

    public static int shiftCoreRgb(int baseCoreRgb, int stepIndex) {
        if (stepIndex == 0) return baseCoreRgb;
        float[] hsb = rgbToHsb(baseCoreRgb);
        float hue = (hsb[0] + stepIndex * GOLDEN_CONJUGATE) % 1.0F;
        return hsbToRgb(hue, Math.max(0.68F, hsb[1]), Math.max(0.76F, hsb[2]));
    }

    public static int fromHue(float hue) {
        float wrapped = hue - (float) Math.floor(hue);
        float sat = 0.72F + 0.16F * (float) Math.sin(wrapped * Math.PI * 4.0D);
        float bri = 0.78F + 0.14F * (float) Math.cos(wrapped * Math.PI * 2.0D);
        return hsbToRgb(wrapped, clamp01(sat), clamp01(bri));
    }

    public static SoulColors derive(int coreRgb) {
        int safeCore = coreRgb == 0 ? DEFAULT_CORE_RGB : (coreRgb & 0xFFFFFF);
        int halo = blendRgb(safeCore, 0xFFFFFF, 0.34F);
        int shell = blendRgb(REFERENCE_SHELL_RGB, safeCore, 0.11F);
        int wisp = blendRgb(REFERENCE_WISP_RGB, safeCore, 0.24F);
        int outline = blendRgb(REFERENCE_OUTLINE_RGB, safeCore, 0.16F);
        return new SoulColors(safeCore, halo, shell, wisp, outline);
    }

    public static int blendRgb(int rgbA, int rgbB, float t) {
        float k = clamp01(t);
        int rA = (rgbA >> 16) & 0xFF;
        int gA = (rgbA >> 8) & 0xFF;
        int bA = rgbA & 0xFF;
        int rB = (rgbB >> 16) & 0xFF;
        int gB = (rgbB >> 8) & 0xFF;
        int bB = rgbB & 0xFF;
        int r = Math.round(rA + (rB - rA) * k);
        int g = Math.round(gA + (gB - gA) * k);
        int b = Math.round(bA + (bB - bA) * k);
        return (r << 16) | (g << 8) | b;
    }

    public static float redF(int rgb) {
        return ((rgb >> 16) & 0xFF) / 255.0F;
    }

    public static float greenF(int rgb) {
        return ((rgb >> 8) & 0xFF) / 255.0F;
    }

    public static float blueF(int rgb) {
        return (rgb & 0xFF) / 255.0F;
    }

    public static int withAlpha(int rgb, int alpha) {
        return ((alpha & 0xFF) << 24) | (rgb & 0xFFFFFF);
    }

    private static float clamp01(float v) {
        return Math.max(0.0F, Math.min(1.0F, v));
    }

    private static float[] rgbToHsb(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255.0F;
        float g = ((rgb >> 8) & 0xFF) / 255.0F;
        float b = (rgb & 0xFF) / 255.0F;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float delta = max - min;
        float h = 0.0F;
        if (delta > 1e-5F) {
            if (max == r) {
                h = ((g - b) / delta) % 6.0F;
            } else if (max == g) {
                h = (b - r) / delta + 2.0F;
            } else {
                h = (r - g) / delta + 4.0F;
            }
            h /= 6.0F;
            if (h < 0.0F) h += 1.0F;
        }
        float s = max <= 1e-5F ? 0.0F : (delta / max);
        return new float[]{h, s, max};
    }

    private static int hsbToRgb(float h, float s, float b) {
        float hue = (h - (float) Math.floor(h)) * 6.0F;
        int sector = (int) Math.floor(hue);
        float f = hue - sector;
        float p = b * (1.0F - s);
        float q = b * (1.0F - s * f);
        float t = b * (1.0F - s * (1.0F - f));
        float r, g, bl;
        switch (sector % 6) {
            case 0 -> { r = b; g = t; bl = p; }
            case 1 -> { r = q; g = b; bl = p; }
            case 2 -> { r = p; g = b; bl = t; }
            case 3 -> { r = p; g = q; bl = b; }
            case 4 -> { r = t; g = p; bl = b; }
            default -> { r = b; g = p; bl = q; }
        }
        int ri = Math.max(0, Math.min(255, Math.round(r * 255.0F)));
        int gi = Math.max(0, Math.min(255, Math.round(g * 255.0F)));
        int bi = Math.max(0, Math.min(255, Math.round(bl * 255.0F)));
        return (ri << 16) | (gi << 8) | bi;
    }
}
