package ladysnake.requiem.common;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import ladysnake.requiem.common.locki.HauresFlameType;
import ladysnake.requiem.common.locki.HauresPhenexMath;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

public class HauresAndPhenexFeaturesTest {

    @Test
    void testFiveCatSkinAssetsAndVariantParsing() throws Exception {
        assertEquals(0, HauresPhenexMath.parseCatVariant("cinza"));
        assertEquals(1, HauresPhenexMath.parseCatVariant("laranja"));
        assertEquals(2, HauresPhenexMath.parseCatVariant("preto"));
        assertEquals(3, HauresPhenexMath.parseCatVariant("siamês"));
        assertEquals(HauresPhenexMath.CAT_TIGER_VARIANT, HauresPhenexMath.parseCatVariant("tigre"));
        assertEquals(HauresPhenexMath.CAT_TIGER_VARIANT, HauresPhenexMath.parseCatVariant("tiger"));
        assertNull(HauresPhenexMath.parseCatVariant("unknown_variant"));

        String[] files = {
            "cat_0_gray.png",
            "cat_1_orange.png",
            "cat_2_black.png",
            "cat_3_siamese.png",
            "cat_4_tiger.png"
        };
        for (String file : files) {
            Path p = Path.of("src/main/resources/assets/requiem/textures/entity/cat_skin", file);
            assertTrue(Files.exists(p), "Missing cat skin texture: " + p);
            BufferedImage img = ImageIO.read(p.toFile());
            assertNotNull(img);
            assertEquals(64, img.getWidth(), "Cat skin width must be 64px for vanilla PlayerModel: " + file);
            assertEquals(64, img.getHeight(), "Cat skin height must be 64px for vanilla PlayerModel: " + file);
        }
    }

    @Test
    void testNoCraftingTableRecipeForPhenexFlamingStone() {
        assertFalse(Files.exists(Path.of("src/main/resources/data/requiem/recipe/haures_flaming_stone.json")),
            "Phenex stones must only be forged by tossing 1 Filled Soul Vessel into Haures fire");
        assertFalse(Files.exists(Path.of("src/main/resources/data/requiem/recipe/haures_flaming_stone_sulfur.json")),
            "Phenex stones must only be forged by tossing 1 Filled Soul Vessel into Haures fire");
    }

    @Test
    void testTenPixelgoreHauresFlamesAndDividedDamageMath() {
        assertEquals(10, HauresFlameType.values().length);
        assertEquals(HauresFlameType.CARMINE, HauresFlameType.byInput("carmim"));
        assertEquals(HauresFlameType.BLUE, HauresFlameType.byInput("azul"));
        assertEquals(HauresFlameType.BLACK, HauresFlameType.byInput("wither"));
        assertEquals(HauresFlameType.VIOLET, HauresFlameType.byInput("violeta"));
        assertEquals(HauresFlameType.RED, HauresFlameType.CARMINE.next());

        // Step 1: initial previous damage = 1.0 -> 16.0 / 1.0 = 16.0
        float d1 = HauresPhenexMath.computeNextDividedFlameDamage(16.0F, 1.0F);
        assertEquals(16.0F, d1, 0.001F);

        // Step 2: next random roll = 8.0 -> divided by directly previous (16.0) = 0.5
        float d2 = HauresPhenexMath.computeNextDividedFlameDamage(8.0F, d1);
        assertEquals(0.5F, d2, 0.001F);

        // Step 3: next random roll = 12.0 -> divided by directly previous (0.5) = 24.0
        float d3 = HauresPhenexMath.computeNextDividedFlameDamage(12.0F, d2);
        assertEquals(24.0F, d3, 0.001F);
    }

    @Test
    void testRealisticStoneBouncePhysicsAndSoulHealthSum() {
        double restitution = 0.58D;
        double friction = 0.78D;

        double[] bouncedFloor = HauresPhenexMath.computeStoneBounceVelocity(
            0.8D, -0.6D, 0.4D,
            0.0D, 1.0D, 0.0D,
            restitution, friction
        );
        assertTrue(bouncedFloor[1] > 0.3D, "Stone must bounce upward off horizontal floor");
        assertEquals(0.8D * friction, bouncedFloor[0], 1e-6);
        assertEquals(0.4D * friction, bouncedFloor[2], 1e-6);

        double[] bouncedWall = HauresPhenexMath.computeStoneBounceVelocity(
            0.9D, -0.2D, 0.3D,
            -1.0D, 0.0D, 0.0D,
            restitution, friction
        );
        assertTrue(bouncedWall[0] < -0.5D, "Stone must ricochet backward off vertical wall");
        assertEquals(-0.2D * friction, bouncedWall[1], 1e-6);

        assertEquals(120.0D, HauresPhenexMath.computeMixedSoulMaxHealth(100.0D, 20.0D), 1e-6);
    }

    @Test
    void testPhenexRebirth2000BlocksAllDirections() {
        Random rng = new Random(999L);
        boolean sawUp = false, sawDown = false, sawNorth = false, sawSouth = false, sawEast = false, sawWest = false;
        for (int i = 0; i < 200; i++) {
            double[] offset = HauresPhenexMath.computeRebirthOffset3D(rng.nextDouble(), rng.nextDouble());
            double len = Math.sqrt(offset[0] * offset[0] + offset[1] * offset[1] + offset[2] * offset[2]);
            assertEquals(2000.0D, len, 1e-3, "Every rebirth offset must be 2,000 blocks long");
            if (offset[1] > 800.0D) sawUp = true;
            if (offset[1] < -800.0D) sawDown = true;
            if (offset[2] < -800.0D) sawNorth = true;
            if (offset[2] > 800.0D) sawSouth = true;
            if (offset[0] > 800.0D) sawEast = true;
            if (offset[0] < -800.0D) sawWest = true;
        }
        assertTrue(sawUp && sawDown && sawNorth && sawSouth && sawEast && sawWest,
            "Rebirth must cover all 3D directions (up, down, north, south, east, west)");
    }

    @Test
    void testLangFireTagPatchouliAndRecipeJsonValidity() throws Exception {
        String[] jsonPaths = {
            "src/main/resources/assets/requiem/lang/en_us.json",
            "src/main/resources/assets/requiem/lang/pt_br.json",
            "src/main/resources/data/minecraft/tags/block/fire.json",
            "src/main/resources/data/requiem/recipe/haures_dice.json",
            "src/main/resources/assets/requiem/models/item/haures_flaming_stone.json",
            "src/main/resources/assets/requiem/models/item/haures_dice.json",
            "src/main/resources/assets/requiem/patchouli_books/guia_compatibilidade/en_us/entries/haures.json",
            "src/main/resources/assets/requiem/patchouli_books/guia_compatibilidade/en_us/entries/phenex.json"
        };
        for (String path : jsonPaths) {
            try (InputStream in = Files.newInputStream(Path.of(path))) {
                JsonObject obj = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                assertNotNull(obj, "Valid JSON expected for " + path);
            }
        }
    }
}
