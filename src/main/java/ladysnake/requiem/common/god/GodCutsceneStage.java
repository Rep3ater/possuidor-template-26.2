package ladysnake.requiem.common.god;

/**
 * Pure-Java state machine stages, progressive QTE reaction timings, camera zoom levels,
 * non-linear cinematic easing curves, parabola kinematics, and axe color-merge progression
 * for the God cutscene system.
 */
public enum GodCutsceneStage {
    NONE(0, 0, false, false, 1.0F, 0),
    LUNGE(1, 24, false, false, 1.0F, 0),

    // Initial grab & evade QTE (rapidly tap W)
    STAGE_0_GRAB_QTE(2, 52, true, false, 0.92F, 7),
    STAGE_0_EVADED(3, 34, false, false, 1.0F, 0),

    // Neck lift & Domain Expansion into Desolate Sunset Void Plains
    DOMAIN_EXPANSION(4, 72, false, true, 0.88F, 0),

    // Attack 1: Iron Axe from void -> decapitation attempt
    STAGE_1_AXE_INTRO(5, 46, false, true, 0.85F, 0),
    STAGE_1_AXE_QTE(6, 44, true, true, 0.80F, 8),
    STAGE_1_DEATH_DECAPITATION(7, 140, false, true, 0.76F, 0),
    STAGE_1_DISARM(8, 48, false, true, 0.85F, 0),

    // Attack 2: Frustrated Omni-Man skull smash attempt
    STAGE_2_SMASH_INTRO(9, 44, false, true, 0.82F, 0),
    STAGE_2_SMASH_QTE(10, 38, true, true, 0.74F, 9),
    STAGE_2_DEATH_HEAD_CRUSH(11, 150, false, true, 0.70F, 0),
    STAGE_2_STOMACH_KICK(12, 52, false, true, 0.86F, 0),

    // Attack 3: Hand raise body explosion (3rd person -> 1st person shaking POV)
    STAGE_3_EXPLODE_INTRO(13, 50, false, true, 0.82F, 0),
    STAGE_3_EXPLODE_QTE(14, 32, true, true, 0.70F, 10),
    STAGE_3_DEATH_BODY_EXPLODE(15, 155, false, true, 0.74F, 0),
    STAGE_3_AXE_THROW(16, 56, false, true, 0.82F, 0),

    // Climax decision on ground (1st person sitting on butt): Flee (Hold S) vs Finish (Tap Space + W)
    STAGE_4_DECISION_QTE(17, 74, true, true, 0.85F, 8),
    STAGE_4_FLEE_CLEAN(18, 48, false, true, 0.92F, 0),
    STAGE_4_FLEE_LATE_THROW(19, 54, false, true, 0.90F, 0),

    // Finish sequence: High jump stomp onto axe + 3x "Hold Shift for 2 seconds"
    STAGE_5_FINISH_LEAP(20, 46, false, true, 0.78F, 0),
    STAGE_5_DEEPEN_1(21, 78, true, true, 0.68F, 40),
    STAGE_6_DEEPEN_2(22, 72, true, true, 0.52F, 40),
    STAGE_7_DEEPEN_3(23, 66, true, true, 0.36F, 40),
    STAGE_8_CLIMAX_KILL(24, 160, false, true, 0.34F, 0);

    public static final int COOLDOWN_TICKS = 30 * 20; // 30s cooldown on evade / flee
    public static final int SHIFT_HOLD_TICKS_REQUIRED = 40; // 2.0 seconds at 20 TPS
    public static final int FLEE_HOLD_TICKS_REQUIRED = 22; // ~1.1 seconds hold S to flee cleanly
    public static final float QTE_TIME_DILATION = 0.20F; // 20% local animation speed during QTE

    private final int id;
    private final int durationTicks;
    private final boolean qteActive;
    private final boolean inVoidDomain;
    private final float targetFovMultiplier;
    private final int requiredGoalCount;

    GodCutsceneStage(
        int id,
        int durationTicks,
        boolean qteActive,
        boolean inVoidDomain,
        float targetFovMultiplier,
        int requiredGoalCount
    ) {
        this.id = id;
        this.durationTicks = durationTicks;
        this.qteActive = qteActive;
        this.inVoidDomain = inVoidDomain;
        this.targetFovMultiplier = targetFovMultiplier;
        this.requiredGoalCount = requiredGoalCount;
    }

    public int id() {
        return id;
    }

    public int durationTicks() {
        return durationTicks;
    }

    public boolean isQteActive() {
        return qteActive;
    }

    public boolean isInVoidDomain() {
        return inVoidDomain;
    }

    public float targetFovMultiplier() {
        return targetFovMultiplier;
    }

    public int requiredGoalCount() {
        return requiredGoalCount;
    }

    public boolean isFirstPersonVictimPov() {
        return this == STAGE_3_EXPLODE_QTE
            || this == STAGE_4_DECISION_QTE
            || (this == STAGE_3_EXPLODE_INTRO);
    }

    public boolean isDeepenShiftStage() {
        return this == STAGE_5_DEEPEN_1 || this == STAGE_6_DEEPEN_2 || this == STAGE_7_DEEPEN_3;
    }

    /**
     * Returns the axe penetration & color-merge progress in [0.0, 1.0] across the 3 Shift-hold stages.
     */
    public float axeMergeProgress(int holdProgressTicks) {
        float stageFraction = Math.max(0.0F, Math.min(1.0F, holdProgressTicks / (float) SHIFT_HOLD_TICKS_REQUIRED));
        return switch (this) {
            case STAGE_5_DEEPEN_1 -> stageFraction / 3.0F;
            case STAGE_6_DEEPEN_2 -> (1.0F + stageFraction) / 3.0F;
            case STAGE_7_DEEPEN_3 -> (2.0F + stageFraction) / 3.0F;
            case STAGE_8_CLIMAX_KILL -> 1.0F;
            default -> 0.0F;
        };
    }

    /**
     * Progressive FOV zoom multiplier: the deeper the axe digs into the God's chest,
     * the tighter the camera zooms in (down to 0.34x FOV).
     */
    public float computeDynamicFovMultiplier(int stageTicks, int holdProgressTicks) {
        if (isDeepenShiftStage() || this == STAGE_8_CLIMAX_KILL) {
            float merge = axeMergeProgress(holdProgressTicks);
            return 0.78F - (0.44F * merge);
        }
        return targetFovMultiplier;
    }

    // =========================================================================
    // Film-Grade Non-Linear Easing & Secondary Motion Curves
    // =========================================================================

    public static float clamp01(float t) {
        return Math.max(0.0F, Math.min(1.0F, t));
    }

    /** Sub-range normalized progress in [0, 1] for multi-act cinematic sequences. */
    public static float subPhase(float t, float start, float end) {
        if (end <= start) {
            return 1.0F;
        }
        return clamp01((t - start) / (end - start));
    }

    /** Smooth cubic acceleration and deceleration curve. */
    public static float easeInOutCubic(float t) {
        float x = clamp01(t);
        return x < 0.5F
            ? 4.0F * x * x * x
            : 1.0F - (float) Math.pow(-2.0F * x + 2.0F, 3.0D) / 2.0F;
    }

    /** Steep quartic acceleration for heavy strikes and falls. */
    public static float easeInQuart(float t) {
        float x = clamp01(t);
        return x * x * x * x;
    }

    /** Fast arrival with smooth, weighted deceleration. */
    public static float easeOutQuint(float t) {
        float x = clamp01(t);
        return 1.0F - (float) Math.pow(1.0F - x, 5.0D);
    }

    /** Overshoots 1.0 and settles back, simulating physical momentum and follow-through. */
    public static float easeOutBack(float t, float overshoot) {
        float x = clamp01(t);
        float c1 = overshoot;
        float c3 = c1 + 1.0F;
        float xm1 = x - 1.0F;
        return 1.0F + c3 * xm1 * xm1 * xm1 + c1 * xm1 * xm1;
    }

    /**
     * Film animation anticipation + strike + follow-through curve:
     * Pulls backward (-0.18) during [0, 0.25] for anticipation wind-up,
     * accelerates rapidly across [0.25, 0.75] with slight overshoot, and settles to 1.0.
     */
    public static float anticipationStrike(float t) {
        float x = clamp01(t);
        if (x < 0.25F) {
            float p = x / 0.25F;
            return -0.18F * (float) Math.sin(p * Math.PI);
        }
        float p = (x - 0.25F) / 0.75F;
        return easeOutBack(p, 1.45F);
    }

    /** Damped harmonic spring oscillation for impact recoil and secondary limb vibration. */
    public static float dampedSpring(float t, float frequency, float damping) {
        float x = Math.max(0.0F, t);
        return (float) (Math.exp(-damping * x) * Math.sin(frequency * x));
    }

    /**
     * Computes parabolic launch velocity (vx, vy, vz) to leap from (startX, startY, startZ)
     * to (targetX, targetY, targetZ) over flightTicks with gravity g and arc boost.
     */
    public static double[] computeParabolaVelocity(
        double startX, double startY, double startZ,
        double targetX, double targetY, double targetZ,
        int flightTicks
    ) {
        int ticks = Math.max(8, Math.min(36, flightTicks));
        double dx = targetX - startX;
        double dy = targetY - startY;
        double dz = targetZ - startZ;
        double horizDist = Math.sqrt(dx * dx + dz * dz);

        double vx = (dx / ticks) * 1.25D;
        double vz = (dz / ticks) * 1.25D;
        double arcHeight = Math.min(1.15D, 0.42D + horizDist * 0.032D + Math.max(0.0D, dy * 0.06D));
        double vy = Math.max(0.38D, Math.min(1.35D, arcHeight));
        return new double[] { vx, vy, vz };
    }

    public static GodCutsceneStage byId(int id) {
        for (GodCutsceneStage stage : values()) {
            if (stage.id == id) {
                return stage;
            }
        }
        return NONE;
    }
}
