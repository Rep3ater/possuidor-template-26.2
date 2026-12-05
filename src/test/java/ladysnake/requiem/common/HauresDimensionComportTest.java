package ladysnake.requiem.common;

import ladysnake.requiem.common.locki.HauresAbilitySystem;
import ladysnake.requiem.common.locki.HauresDimensionConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class HauresDimensionComportTest {

    @Test
    public void testHauresTagSpelling() {
        String tag = HauresAbilitySystem.TAG;
        assertEquals("Haures", tag);
        assertTrue(tag.equalsIgnoreCase("haures"));
        assertTrue(tag.equalsIgnoreCase("HAURES"));
        assertTrue(tag.equalsIgnoreCase("Haures"));
    }

    @Test
    public void testFormulaEvaluation() {
        HauresDimensionConfig config = new HauresDimensionConfig("minecraft:overworld");

        // Simple arithmetic
        assertEquals(25.0, HauresDimensionConfig.evaluateExpression("x + y * z", 5, 4, 5), 0.001);

        // Functions
        assertEquals(0.0, HauresDimensionConfig.evaluateExpression("sin(0)", 0, 0, 0), 0.001);
        assertEquals(1.0, HauresDimensionConfig.evaluateExpression("cos(0)", 0, 0, 0), 0.001);
        assertEquals(5.0, HauresDimensionConfig.evaluateExpression("sqrt(25)", 0, 0, 0), 0.001);
        assertEquals(4.0, HauresDimensionConfig.evaluateExpression("abs(-4)", 0, 0, 0), 0.001);

        // Radial variable r = sqrt(x^2 + z^2)
        assertEquals(5.0, HauresDimensionConfig.evaluateExpression("r", 3, 0, 4), 0.001);

        // Equation mode: LHS - RHS
        config.setFormula("x^2 + y^2 + z^2 = 400");
        // At origin (0,0,0) -> 0 - 400 = -400
        assertEquals(-400.0, config.evaluateFormula(0, 0, 0), 0.001);
        // At radius 20 (20, 0, 0) -> 400 - 400 = 0 (on the sphere surface)
        assertEquals(0.0, config.evaluateFormula(20, 0, 0), 0.001);
    }

    @Test
    public void testFormulaValidation() {
        assertTrue(HauresDimensionConfig.isValidFormula("sin(x / 16) * 12 + cos(z / 16) * 12"));
        assertTrue(HauresDimensionConfig.isValidFormula("x^2 + y^2 + z^2 = 400"));
        assertTrue(HauresDimensionConfig.isValidFormula(""));

        assertFalse(HauresDimensionConfig.isValidFormula("sin(x / 16")); // missing parenthesis
        assertFalse(HauresDimensionConfig.isValidFormula("unknownFunction(x)"));
        assertFalse(HauresDimensionConfig.isValidFormula("x = ")); // missing RHS
    }

    @Test
    public void testConfigProperties() {
        HauresDimensionConfig config = new HauresDimensionConfig("minecraft:the_nether");
        config.setFormula("sin(x / 8) * 5");
        config.setCoordinateScale(45.5);
        config.setBaseHeight(128.0);
        config.setHeightVariation(32.0);
        config.setSmoothing(0.75);
        config.setNoiseType("Simplex");
        config.setNoiseScaleX(25.0);
        config.setNoiseScaleZ(30.0);
        config.setGravityMode("low");
        config.setTimeSpeed("fast");
        config.setWeatherMode("clear");

        assertEquals("minecraft:the_nether", config.dimensionId());
        assertEquals("sin(x / 8) * 5", config.formula());
        assertEquals(45.5, config.coordinateScale(), 0.001);
        assertEquals(128.0, config.baseHeight(), 0.001);
        assertEquals(32.0, config.heightVariation(), 0.001);
        assertEquals(0.75, config.smoothing(), 0.001);
        assertEquals("Simplex", config.noiseType());
        assertEquals(25.0, config.noiseScaleX(), 0.001);
        assertEquals(30.0, config.noiseScaleZ(), 0.001);
        assertEquals("low", config.gravityMode());
        assertEquals("fast", config.timeSpeed());
        assertEquals("clear", config.weatherMode());
    }
}
