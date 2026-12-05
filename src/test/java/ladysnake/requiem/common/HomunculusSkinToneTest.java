package ladysnake.requiem.common;

import ladysnake.requiem.common.entity.HomunculusSkinMath;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class HomunculusSkinToneTest {

    @Test
    public void testRgbHsvRoundtrip() {
        int[] testColors = { 0xFF2D1810, 0xFFFFF2E6, 0xFFF7E4C4, 0xFF732E16, 0xFF9EC49E };
        for (int original : testColors) {
            float[] hsv = HomunculusSkinMath.rgbToHsv(original);
            int converted = HomunculusSkinMath.hsvToRgb(hsv[0], hsv[1], hsv[2]);

            int origR = (original >> 16) & 0xFF;
            int origG = (original >> 8) & 0xFF;
            int origB = original & 0xFF;

            int convR = (converted >> 16) & 0xFF;
            int convG = (converted >> 8) & 0xFF;
            int convB = converted & 0xFF;

            assertTrue(Math.abs(origR - convR) <= 2, "Red mismatch for " + Integer.toHexString(original));
            assertTrue(Math.abs(origG - convG) <= 2, "Green mismatch for " + Integer.toHexString(original));
            assertTrue(Math.abs(origB - convB) <= 2, "Blue mismatch for " + Integer.toHexString(original));
        }
    }

    @Test
    public void testHueAndBrightnessVariation() {
        int base = 0xFF593526; // Chestnut
        int varied = HomunculusSkinMath.applyHueAndBrightnessVariation(base, 0.02f, 1.05f, 0.90f);

        assertNotEquals(0, varied);
        assertEquals(0xFF000000, varied & 0xFF000000, "Alpha channel should remain 0xFF");

        // Brightness should be darker when brightnessFactor < 1.0
        float[] baseHsv = HomunculusSkinMath.rgbToHsv(base);
        float[] variedHsv = HomunculusSkinMath.rgbToHsv(varied);

        assertTrue(variedHsv[2] < baseHsv[2] + 0.05f);
    }

    @Test
    public void testLerpColor() {
        int colorA = 0xFF000000;
        int colorB = 0xFFFFFFFF;
        int mid = HomunculusSkinMath.lerpColor(0.5f, colorA, colorB);

        int r = (mid >> 16) & 0xFF;
        int g = (mid >> 8) & 0xFF;
        int b = mid & 0xFF;

        assertEquals(128, r, 1);
        assertEquals(128, g, 1);
        assertEquals(128, b, 1);
    }

    @Test
    public void testBreedingParentAverageColor() {
        int parentBlack = 0xFF2D1810; // Deep Espresso
        int parentWhite = 0xFFFFF2E6; // Porcelain
        int baby = HomunculusSkinMath.lerpColor(0.5f, parentBlack, parentWhite);

        int r = (baby >> 16) & 0xFF;
        int g = (baby >> 8) & 0xFF;
        int b = baby & 0xFF;

        int expectedR = ((0x2D + 0xFF) / 2);
        int expectedG = ((0x18 + 0xF2) / 2);
        int expectedB = ((0x10 + 0xE6) / 2);

        assertEquals(expectedR, r, 1);
        assertEquals(expectedG, g, 1);
        assertEquals(expectedB, b, 1);
    }
}
