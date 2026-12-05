package ladysnake.requiem.common.god;

import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** Shared color, dye extraction, and moving gradient math for the God tag. */
public final class GodColorUtil {
    public static final int DEFAULT_PRIMARY_COLOR = 0xFFFED83D;
    public static final int DEFAULT_SECONDARY_COLOR = 0xFFFFFFFF;

    private GodColorUtil() { }

    @Nullable
    public static DyeColor extractDyeColor(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        DyeColor direct = DyeColor.getColor(stack);
        if (direct != null) {
            return direct;
        }
        for (DyeColor color : DyeColor.values()) {
            if (stack.is(color.getTag())) {
                return color;
            }
        }
        return null;
    }

    public static int dyeColorToRgb(DyeColor dye) {
        return extrapolateColor(dye.getTextureDiffuseColor() | 0xFF000000);
    }

    /**
     * Extrapolates a color's saturation and vibrancy in HSV space so muted vanilla dye
     * colors appear luminous and saturated while preserving hue.
     */
    public static int extrapolateColor(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255.0F;
        float g = ((rgb >> 8) & 0xFF) / 255.0F;
        float b = (rgb & 0xFF) / 255.0F;

        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float delta = max - min;

        float h = 0.0F;
        if (delta > 1.0E-5F) {
            if (max == r) {
                h = ((g - b) / delta) % 6.0F;
            } else if (max == g) {
                h = ((b - r) / delta) + 2.0F;
            } else {
                h = ((r - g) / delta) + 4.0F;
            }
            h /= 6.0F;
            if (h < 0.0F) {
                h += 1.0F;
            }
        }

        float s = (max <= 1.0E-5F) ? 0.0F : (delta / max);
        float v = max;

        if (s > 0.06F) {
            // Boost saturation and vibrancy significantly for chromatic dyes
            s = Math.min(1.0F, s * 1.45F + 0.14F);
            v = Math.min(1.0F, Math.max(v * 1.28F, 0.88F));
        } else {
            // Achromatic dyes (white, gray, black): accentuate contrast
            if (v > 0.5F) {
                v = Math.min(1.0F, v * 1.15F);
            } else {
                v = Math.max(0.08F, v * 0.85F);
            }
        }

        return hsvToRgb(h, s, v);
    }

    public static int hsvToRgb(float h, float s, float v) {
        float c = v * s;
        float hPrime = ((h % 1.0F + 1.0F) % 1.0F) * 6.0F;
        float x = c * (1.0F - Math.abs((hPrime % 2.0F) - 1.0F));
        float m = v - c;

        float r1;
        float g1;
        float b1;
        int sector = (int) Math.floor(hPrime) % 6;
        switch (sector) {
            case 0 -> { r1 = c; g1 = x; b1 = 0.0F; }
            case 1 -> { r1 = x; g1 = c; b1 = 0.0F; }
            case 2 -> { r1 = 0.0F; g1 = c; b1 = x; }
            case 3 -> { r1 = 0.0F; g1 = x; b1 = c; }
            case 4 -> { r1 = x; g1 = 0.0F; b1 = c; }
            default -> { r1 = c; g1 = 0.0F; b1 = x; }
        }

        int rOut = Math.max(0, Math.min(255, Math.round((r1 + m) * 255.0F)));
        int gOut = Math.max(0, Math.min(255, Math.round((g1 + m) * 255.0F)));
        int bOut = Math.max(0, Math.min(255, Math.round((b1 + m) * 255.0F)));
        return 0xFF000000 | (rOut << 16) | (gOut << 8) | bOut;
    }

    /** Linearly interpolates two ARGB colors, returning an opaque 0xFFRRGGBB color. */
    public static int lerpRgb(int c1, int c2, float t) {
        float clamped = Math.max(0.0F, Math.min(1.0F, t));
        int r1 = (c1 >> 16) & 0xFF;
        int g1 = (c1 >> 8) & 0xFF;
        int b1 = c1 & 0xFF;
        int r2 = (c2 >> 16) & 0xFF;
        int g2 = (c2 >> 8) & 0xFF;
        int b2 = c2 & 0xFF;
        int r = Math.round(r1 + (r2 - r1) * clamped);
        int g = Math.round(g1 + (g2 - g1) * clamped);
        int b = Math.round(b1 + (b2 - b1) * clamped);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** Smoothly moving cosine wave gradient in [0, 1] across characters over time. */
    public static float movingGradientT(int charIndex, long timeMillis) {
        double phase = (charIndex * 0.28D) - (timeMillis * 0.0034D);
        return 0.5F - 0.5F * (float) Math.cos(phase);
    }

    public static int movingGradientRgb(int primaryColor, int secondaryColor, int charIndex, long timeMillis) {
        return lerpRgb(primaryColor, secondaryColor, movingGradientT(charIndex, timeMillis));
    }

    /** Converts a 0xRRGGBB / 0xAARRGGBB color integer into normalized [0, 1] RGB float components. */
    public static float[] toRgbFloats(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255.0F;
        float g = ((rgb >> 8) & 0xFF) / 255.0F;
        float b = (rgb & 0xFF) / 255.0F;
        return new float[] { r, g, b };
    }

    /** Converts a 0xRRGGBB / 0xAARRGGBB color integer into a normalized [0, 1] RGB Vector3f for DustParticleOptions. */
    public static Vector3f toRgbVector(int rgb) {
        float[] c = toRgbFloats(rgb);
        return new Vector3f(c[0], c[1], c[2]);
    }
}
