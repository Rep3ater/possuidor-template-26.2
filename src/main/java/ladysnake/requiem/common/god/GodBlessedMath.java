package ladysnake.requiem.common.god;

/** Pure-Java blessed-ground circle and radial gradient math. */
public final class GodBlessedMath {
    public static final double MIN_RADIUS = 0.5D;
    public static final double MAX_RADIUS = 32.0D;

    private GodBlessedMath() { }

    public static double clampRadius(double reach) {
        if (Double.isNaN(reach) || Double.isInfinite(reach)) {
            return 4.5D;
        }
        return Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, reach));
    }

    public static boolean isInsideCircle(int centerX, int centerZ, int blockX, int blockZ, double radius) {
        double dx = blockX - centerX;
        double dz = blockZ - centerZ;
        return (dx * dx + dz * dz) <= (radius * radius);
    }

    public static int minY(double godY, double radius, int levelMinY) {
        return Math.max(levelMinY, (int) Math.floor(godY - radius));
    }

    public static int maxY(double godY, int levelMaxY) {
        return Math.min(levelMaxY - 1, (int) Math.floor(godY + 0.25D));
    }

    public static float radialGradientT(int centerX, int centerZ, int blockX, int blockZ, double radius) {
        double dx = blockX - centerX;
        double dz = blockZ - centerZ;
        double dist = Math.sqrt(dx * dx + dz * dz);
        return Math.max(0.0F, Math.min(1.0F, (float) (dist / Math.max(1.0D, radius))));
    }
}
