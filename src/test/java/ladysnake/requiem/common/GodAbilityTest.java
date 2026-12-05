package ladysnake.requiem.common;

import ladysnake.requiem.common.god.GodBlessedMath;
import ladysnake.requiem.common.god.GodChatEntry;
import ladysnake.requiem.common.god.GodColorUtil;
import ladysnake.requiem.common.god.GodCutsceneStage;
import ladysnake.requiem.common.god.GodModCompatHandler;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class GodAbilityTest {

    @Test
    public void testColorGradientInterpolation() {
        int red = 0xFFFF0000;
        int blue = 0xFF0000FF;
        assertEquals(red, GodColorUtil.lerpRgb(red, blue, 0.0F));
        assertEquals(blue, GodColorUtil.lerpRgb(red, blue, 1.0F));

        int mid = GodColorUtil.lerpRgb(red, blue, 0.5F);
        int r = (mid >> 16) & 0xFF;
        int g = (mid >> 8) & 0xFF;
        int b = mid & 0xFF;
        assertTrue(Math.abs(r - 128) <= 1);
        assertEquals(0, g);
        assertTrue(Math.abs(b - 128) <= 1);

        // Clamps out-of-range t cleanly
        assertEquals(red, GodColorUtil.lerpRgb(red, blue, -2.0F));
        assertEquals(blue, GodColorUtil.lerpRgb(red, blue, 3.0F));
    }

    @Test
    public void testMovingGradientChangesOverTimeAndIndex() {
        float t0 = GodColorUtil.movingGradientT(0, 0L);
        float t1 = GodColorUtil.movingGradientT(5, 0L);
        float tLater = GodColorUtil.movingGradientT(0, 500L);
        assertTrue(t0 >= 0.0F && t0 <= 1.0F);
        assertTrue(t1 >= 0.0F && t1 <= 1.0F);
        assertNotEquals(t0, t1);
        assertNotEquals(t0, tLater);
    }

    @Test
    public void testBlessedGroundCircleAndRadialGradient() {
        double radius = GodBlessedMath.clampRadius(4.5D);
        assertEquals(4.5D, radius, 1.0E-6);
        assertEquals(GodBlessedMath.MAX_RADIUS, GodBlessedMath.clampRadius(500.0D), 1.0E-6);
        assertEquals(4.5D, GodBlessedMath.clampRadius(Double.NaN), 1.0E-6);

        // Center and cardinal edge inside radius 4.5, diagonal (4, 3) outside (16 + 9 = 25 > 20.25)
        assertTrue(GodBlessedMath.isInsideCircle(10, 20, 10, 20, radius));
        assertTrue(GodBlessedMath.isInsideCircle(10, 20, 14, 20, radius));
        assertTrue(GodBlessedMath.isInsideCircle(10, 20, 13, 23, radius));
        assertFalse(GodBlessedMath.isInsideCircle(10, 20, 14, 23, radius));
        assertFalse(GodBlessedMath.isInsideCircle(10, 20, 15, 20, radius));

        assertEquals(0.0F, GodBlessedMath.radialGradientT(10, 20, 10, 20, radius), 1.0E-5F);
        float midT = GodBlessedMath.radialGradientT(10, 20, 12, 20, radius);
        float edgeT = GodBlessedMath.radialGradientT(10, 20, 14, 20, radius);
        assertTrue(midT > 0.3F && midT < 0.6F);
        assertTrue(edgeT > midT && edgeT <= 1.0F);
    }

    @Test
    public void testBlessedGroundVerticalBounds() {
        assertEquals(59, GodBlessedMath.minY(64.0D, 4.5D, -64));
        assertEquals(64, GodBlessedMath.maxY(64.0D, 320));
        assertEquals(-64, GodBlessedMath.minY(-62.0D, 10.0D, -64));
    }

    @Test
    public void testGodChatTypewriterAndLifetime() {
        GodChatEntry entry = new GodChatEntry("Hello", 0xFFFF0000, 0xFF0000FF);

        assertEquals(0, entry.visibleCodePoints(0.0F));
        entry.elapsedTicks = 1;
        assertEquals(1, entry.visibleCodePoints(0.0F));

        entry.elapsedTicks = 5;
        assertEquals(5, entry.visibleCodePoints(0.0F));
        assertEquals(1.0F, entry.alpha(0.0F), 1.0E-5F);

        // Fade-out begins after typing (5) + hold (90) = 95 ticks, lasts 20 ticks
        entry.elapsedTicks = 105;
        assertEquals(0.5F, entry.alpha(0.0F), 1.0E-5F);

        entry.elapsedTicks = entry.totalDurationTicks();
        assertEquals(0.0F, entry.alpha(0.0F), 1.0E-5F);
    }

    @Test
    public void testColorExtrapolationAndDustRgbVector() {
        // Muted unsaturated green-ish RGB (0x5E7C16 is vanilla green dye diffuse)
        int mutedGreen = 0xFF5E7C16;
        int extrapolated = GodColorUtil.extrapolateColor(mutedGreen);

        int origG = (mutedGreen >> 8) & 0xFF;
        int newG = (extrapolated >> 8) & 0xFF;
        int newB = extrapolated & 0xFF;

        // Vibrancy / dominant channel should be boosted and saturation contrast increased
        assertTrue(newG > origG, "Extrapolated green channel should be brighter than muted vanilla dye");
        assertTrue(newG - newB > origG - (mutedGreen & 0xFF), "Extrapolated color should have stronger saturation");

        float[] vec = GodColorUtil.toRgbFloats(0xFF8040FF);
        assertEquals(128.0F / 255.0F, vec[0], 1.0E-4F);
        assertEquals(64.0F / 255.0F, vec[1], 1.0E-4F);
        assertEquals(1.0F, vec[2], 1.0E-4F);
    }

    @Test
    public void testParabolaVelocityAndCutsceneQteProgression() {
        double[] vel = GodCutsceneStage.computeParabolaVelocity(0.0D, 64.0D, 0.0D, 12.0D, 64.0D, 9.0D, 18);
        assertEquals(3, vel.length);
        assertTrue(vel[0] > 0.0D, "Velocity X should point toward positive X target");
        assertTrue(vel[1] >= 0.38D, "Velocity Y should provide upward parabolic arc");
        assertTrue(vel[2] > 0.0D, "Velocity Z should point toward positive Z target");

        // Each successive QTE requires faster reaction (shorter duration and higher tap count)
        assertTrue(GodCutsceneStage.STAGE_1_AXE_QTE.durationTicks() < GodCutsceneStage.STAGE_0_GRAB_QTE.durationTicks());
        assertTrue(GodCutsceneStage.STAGE_2_SMASH_QTE.durationTicks() < GodCutsceneStage.STAGE_1_AXE_QTE.durationTicks());
        assertTrue(GodCutsceneStage.STAGE_3_EXPLODE_QTE.durationTicks() < GodCutsceneStage.STAGE_2_SMASH_QTE.durationTicks());

        assertTrue(GodCutsceneStage.STAGE_1_AXE_QTE.requiredGoalCount() > GodCutsceneStage.STAGE_0_GRAB_QTE.requiredGoalCount());
        assertTrue(GodCutsceneStage.STAGE_2_SMASH_QTE.requiredGoalCount() > GodCutsceneStage.STAGE_1_AXE_QTE.requiredGoalCount());
        assertTrue(GodCutsceneStage.STAGE_3_EXPLODE_QTE.requiredGoalCount() > GodCutsceneStage.STAGE_2_SMASH_QTE.requiredGoalCount());

        // Axe deepening stages progressively merge color (0 -> 1/3 -> 2/3 -> 1) and zoom FOV tighter
        float m1 = GodCutsceneStage.STAGE_5_DEEPEN_1.axeMergeProgress(40);
        float m2 = GodCutsceneStage.STAGE_6_DEEPEN_2.axeMergeProgress(40);
        float m3 = GodCutsceneStage.STAGE_7_DEEPEN_3.axeMergeProgress(40);
        assertEquals(1.0F / 3.0F, m1, 1.0E-4F);
        assertEquals(2.0F / 3.0F, m2, 1.0E-4F);
        assertEquals(1.0F, m3, 1.0E-4F);

        float fovStart = GodCutsceneStage.STAGE_5_DEEPEN_1.computeDynamicFovMultiplier(0, 0);
        float fovMid = GodCutsceneStage.STAGE_6_DEEPEN_2.computeDynamicFovMultiplier(0, 20);
        float fovEnd = GodCutsceneStage.STAGE_7_DEEPEN_3.computeDynamicFovMultiplier(0, 40);
        assertTrue(fovMid < fovStart, "FOV should zoom in as axe digs deeper");
        assertTrue(fovEnd < fovMid, "FOV should reach tightest zoom at full axe penetration");
    }

    @Test
    public void testCinematicEasingCurvesAndExtendedKillTimings() {
        assertEquals(0.0F, GodCutsceneStage.easeInOutCubic(0.0F), 1.0E-5F);
        assertEquals(0.5F, GodCutsceneStage.easeInOutCubic(0.5F), 1.0E-5F);
        assertEquals(1.0F, GodCutsceneStage.easeInOutCubic(1.0F), 1.0E-5F);

        // Anticipation strike pulls backward (< 0) during wind-up, overshoots (> 1) during follow-through, and settles to 1.0
        assertTrue(GodCutsceneStage.anticipationStrike(0.12F) < 0.0F, "Anticipation wind-up should pull backward");
        assertTrue(GodCutsceneStage.anticipationStrike(0.75F) > 1.0F, "Follow-through should slightly overshoot 1.0");
        assertEquals(1.0F, GodCutsceneStage.anticipationStrike(1.0F), 1.0E-4F);

        // Damped spring decays toward zero over time
        float sEarly = Math.abs(GodCutsceneStage.dampedSpring(0.1F, 15.0F, 3.0F));
        float sLate = Math.abs(GodCutsceneStage.dampedSpring(2.0F, 15.0F, 3.0F));
        assertTrue(sEarly > sLate, "Damped spring oscillation should decay over time");

        // All 4 cinematic kills should be extended multi-act sequences (>= 140 ticks / 7.0s)
        assertTrue(GodCutsceneStage.STAGE_1_DEATH_DECAPITATION.durationTicks() >= 140);
        assertTrue(GodCutsceneStage.STAGE_2_DEATH_HEAD_CRUSH.durationTicks() >= 140);
        assertTrue(GodCutsceneStage.STAGE_3_DEATH_BODY_EXPLODE.durationTicks() >= 140);
        assertTrue(GodCutsceneStage.STAGE_8_CLIMAX_KILL.durationTicks() >= 140);
    }

    @Test
    public void testOptionalModCompatibilitySafeFallbacks() {
        assertFalse(GodModCompatHandler.isSableLoaded());
        assertFalse(GodModCompatHandler.isCreateSimulatedLoaded());
        assertFalse(GodModCompatHandler.isCorpseLoaded());
        assertFalse(GodModCompatHandler.isCpmLoaded());
        assertFalse(GodModCompatHandler.isShaderPackInUse());
    }
}
