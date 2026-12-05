package ladysnake.requiem.common.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;

import java.util.List;

/**
 * Generates natural and alchemical skin tone variations for homunculi.
 * Supports Black, White, Asian, Indigenous gradients, and random fantasy colors,
 * dynamically influenced by the spawning biome's climate, temperature, and environment.
 */
public final class HomunculusSkinToneGenerator {

    public record GeneratedSkinTone(int color, String name, String category) {}

    // Base color palettes (ARGB)
    // 1. Black (Melanin-rich, espresso, dark chocolate, chestnut, mahogany, warm umber)
    private static final List<Integer> PALETTE_BLACK = List.of(
        0xFF2D1810, // Deep Espresso
        0xFF3B2217, // Dark Chocolate
        0xFF4A2B1E, // Deep Mahogany
        0xFF593526, // Chestnut
        0xFF693F2D, // Warm Umber
        0xFF794A35, // Rich Bronze-Brown
        0xFF8A553D  // Warm Copper-Brown
    );

    // 2. White (Fair, porcelain, pale ivory, peach, light bisque, warm cream)
    private static final List<Integer> PALETTE_WHITE = List.of(
        0xFFFFF2E6, // Porcelain Alabaster
        0xFFF8E7D7, // Pale Ivory
        0xFFF3DEC8, // Fair Peach
        0xFFEED5BA, // Soft Rosy Fair
        0xFFE5C9AC, // Light Warm Bisque
        0xFFDBC0A0, // Fair Cream
        0xFFD1B594  // Sun-touched Fair
    );

    // 3. Asian (Golden ivory, warm honey, golden wheat, amber sand, golden tan)
    private static final List<Integer> PALETTE_ASIAN = List.of(
        0xFFF7E4C4, // Golden Ivory
        0xFFF0D6AD, // Golden Sand
        0xFFE8C895, // Warm Honey Wheat
        0xFFDFBA7E, // Amber Sand
        0xFFD4AB68, // Golden Tan
        0xFFC99C53, // Warm Ochre
        0xFFD6B278  // Golden Olive Tan
    );

    // 4. Indigenous (Reddish-brown earth, rust bronze, terracotta copper, sienna, warm adobe)
    private static final List<Integer> PALETTE_INDIGENOUS = List.of(
        0xFF732E16, // Deep Red Earth
        0xFF82371A, // Mahogany Bronze
        0xFF924220, // Rust Bronze
        0xFFA34D26, // Terracotta Copper
        0xFFB4592D, // Sun-baked Sienna
        0xFFC46534, // Warm Clay
        0xFFA95128  // Reddish Adobe
    );

    private HomunculusSkinToneGenerator() {}

    /**
     * Determines a skin tone with gradient, hue, and brightness variation influenced by the biome.
     */
    public static GeneratedSkinTone generateForBiome(Holder<Biome> biomeHolder, RandomSource random) {
        String category = chooseCategoryForBiome(biomeHolder, random);
        List<Integer> palette = switch (category) {
            case "Black" -> PALETTE_BLACK;
            case "White" -> PALETTE_WHITE;
            case "Asian" -> PALETTE_ASIAN;
            default -> PALETTE_INDIGENOUS;
        };

        // 1. Gradient interpolation between two neighboring palette shades
        int idx = random.nextInt(palette.size() - 1);
        int colorA = palette.get(idx);
        int colorB = palette.get(idx + 1);
        float blend = random.nextFloat();
        int baseColor = FastColor.ARGB32.lerp(blend, colorA, colorB);

        // 2. Continuous Hue & Brightness perturbation for natural skin undertones
        float hueShift = (random.nextFloat() - 0.5f) * 0.05f;

        // Saturation factor (0.88 - 1.12)
        float satFactor = 0.88f + random.nextFloat() * 0.24f;

        // Brightness factor (0.85 - 1.15)
        float brightnessFactor = 0.85f + random.nextFloat() * 0.30f;

        int finalColor = HomunculusSkinMath.applyHueAndBrightnessVariation(baseColor, hueShift, satFactor, brightnessFactor);
        String descriptiveName = category + " Tone #" + Integer.toHexString(finalColor & 0xFFFFFF).toUpperCase();

        return new GeneratedSkinTone(finalColor, descriptiveName, category);
    }

    /**
     * Weighted category selection influenced by the biome's climate, temperature, and tags.
     */
    private static String chooseCategoryForBiome(Holder<Biome> biomeHolder, RandomSource random) {
        if (biomeHolder == null) {
            return randomCategory(random);
        }

        // Arid & Hot biomes (Desert, Badlands, Savanna)
        if (biomeHolder.is(BiomeTags.IS_SAVANNA) || biomeHolder.is(BiomeTags.IS_BADLANDS)
                || biomeHolder.is(BiomeTags.HAS_DESERT_PYRAMID)) {
            int r = random.nextInt(100);
            if (biomeHolder.is(BiomeTags.IS_BADLANDS)) {
                // Badlands strongly influences rich terracotta and indigenous red-earth tones
                if (r < 50) return "Indigenous";
                if (r < 80) return "Black";
                if (r < 93) return "Asian";
                return "White";
            }
            if (r < 45) return "Black";
            if (r < 75) return "Indigenous";
            if (r < 92) return "Asian";
            return "White";
        }

        // Tropical & Humid biomes (Jungle, Swamp, Mangrove, Beach)
        if (biomeHolder.is(BiomeTags.IS_JUNGLE) || biomeHolder.is(BiomeTags.IS_BEACH)) {
            int r = random.nextInt(100);
            if (r < 40) return "Indigenous";
            if (r < 70) return "Black";
            if (r < 90) return "Asian";
            return "White";
        }

        // Snowy & Cold biomes (Snowy Plains, Ice Spikes, Cold Taiga, Frozen Peaks)
        boolean isCold = biomeHolder.is(BiomeTags.IS_TAIGA) || biomeHolder.value().coldEnoughToSnow(new BlockPos(0, 64, 0));
        if (isCold) {
            int r = random.nextInt(100);
            if (r < 55) return "White";
            if (r < 80) return "Asian";
            if (r < 92) return "Indigenous";
            return "Black";
        }

        // Temperate biomes (Plains, Forest, Meadow, Cherry, Birch) - balanced diverse gradient
        int r = random.nextInt(100);
        if (r < 28) return "White";
        if (r < 55) return "Asian";
        if (r < 80) return "Indigenous";
        return "Black";
    }

    private static String randomCategory(RandomSource random) {
        int r = random.nextInt(4);
        return switch (r) {
            case 0 -> "Black";
            case 1 -> "White";
            case 2 -> "Asian";
            default -> "Indigenous";
        };
    }

    /**
     * Shifts hue, saturation, and brightness (value) in HSV color space.
     */
    public static int applyHueAndBrightnessVariation(int rgb, float hueShift, float satFactor, float brightnessFactor) {
        return HomunculusSkinMath.applyHueAndBrightnessVariation(rgb, hueShift, satFactor, brightnessFactor);
    }

    public static float[] rgbToHsv(int rgb) {
        return HomunculusSkinMath.rgbToHsv(rgb);
    }

    public static int hsvToRgb(float h, float s, float v) {
        return HomunculusSkinMath.hsvToRgb(h, s, v);
    }
}
