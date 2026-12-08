package ladysnake.requiem.common.locki;

import java.util.Locale;

/**
 * Pure-Java deterministic math and parser rules for Haures (Duke cat variants, Prince dice faces)
 * and Phenex (2,000-block 3D rebirth vector, divided-by-previous Haures flame damage,
 * stone bounce physics, and dual-soul max-health summation).
 */
public final class HauresPhenexMath {
    public static final int CAT_VARIANT_COUNT = 5;
    public static final int CAT_TIGER_VARIANT = 4;
    public static final double REBIRTH_DISTANCE_BLOCKS = 2000.0D;
    public static final double SOUL_MIX_FLEE_RADIUS_BLOCKS = 32.0D;

    private HauresPhenexMath() {}

    public static int clampCatVariant(int variant) {
        if (variant < 0) return 0;
        return variant % CAT_VARIANT_COUNT;
    }

    public static Integer parseCatVariant(String token) {
        if (token == null || token.isBlank()) return null;
        String t = token.trim().toLowerCase(Locale.ROOT)
            .replace("ê", "e")
            .replace("ã", "a")
            .replace("á", "a");
        return switch (t) {
            case "0", "cinza", "gray", "grey", "tabby", "malhado" -> 0;
            case "1", "laranja", "orange", "ginger", "ruivo" -> 1;
            case "2", "preto", "black", "negro" -> 2;
            case "3", "siames", "siamese", "creme" -> 3;
            case "4", "tigre", "tiger", "onca", "onça", "leopardo" -> CAT_TIGER_VARIANT;
            default -> null;
        };
    }

    /**
     * Computes a 3D offset of exact length 2,000 blocks from uniform unit randoms u, v in [0, 1).
     */
    public static double[] computeRebirthOffset3D(double u01, double v01) {
        double uy = u01 * 2.0D - 1.0D;
        double theta = v01 * (Math.PI * 2.0D);
        double horizRadius = Math.sqrt(Math.max(0.0D, 1.0D - uy * uy));
        double ux = horizRadius * Math.cos(theta);
        double uz = horizRadius * Math.sin(theta);
        return new double[]{
            ux * REBIRTH_DISTANCE_BLOCKS,
            uy * REBIRTH_DISTANCE_BLOCKS,
            uz * REBIRTH_DISTANCE_BLOCKS
        };
    }

    /**
     * Divides the newly rolled random fire damage by the directly previous fire damage.
     */
    public static float computeNextDividedFlameDamage(float randomBaseDamage, float previousDamage) {
        float safePrev = previousDamage > 0.0001F ? previousDamage : 1.0F;
        float divided = randomBaseDamage / safePrev;
        return Math.max(0.05F, Math.min(250.0F, divided));
    }

    /**
     * Realistic rigid-body stone reflection across a unit surface normal with normal restitution
     * and tangential skid friction.
     */
    public static double[] computeStoneBounceVelocity(
        double vx, double vy, double vz,
        double nx, double ny, double nz,
        double restitution, double tangentFriction
    ) {
        double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-9) return new double[]{vx, vy, vz};
        double unx = nx / len;
        double uny = ny / len;
        double unz = nz / len;

        double vnScalar = vx * unx + vy * uny + vz * unz;
        if (vnScalar >= 0.0D) {
            return new double[]{vx * tangentFriction, vy * tangentFriction, vz * tangentFriction};
        }
        double vnx = unx * vnScalar;
        double vny = uny * vnScalar;
        double vnz = unz * vnScalar;

        double vtx = vx - vnx;
        double vty = vy - vny;
        double vtz = vz - vnz;

        return new double[]{
            vtx * tangentFriction - vnx * restitution,
            vty * tangentFriction - vny * restitution,
            vtz * tangentFriction - vnz * restitution
        };
    }

    public static double computeMixedSoulMaxHealth(double soulAHp, double soulBHp) {
        return Math.max(1.0D, Math.min(1024.0D, soulAHp + soulBHp));
    }
}
