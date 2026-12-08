package ladysnake.requiem.common.locki;

/**
 * Pure-Java math and command-matching helpers for the Soul Reactor so they can be
 * shared by server/block logic and unit-tested without Minecraft bootstrap.
 */
public final class SoulReactorMath {
    public static final String RELEASE_COMMAND = "Release ae8a9925-8936-4627-a7e7-2926f4b780c6";

    private SoulReactorMath() {}

    public static boolean matchesReleasePhrase(String message) {
        return message != null && message.trim().equalsIgnoreCase(RELEASE_COMMAND);
    }

    public static float computeSoulSpeed(float agitation) {
        float clamped = Math.max(0.0F, Math.min(5.0F, agitation));
        return 0.065F + clamped * 0.115F;
    }

    public static int computeBounceFe(float agitation) {
        float clamped = Math.max(0.0F, Math.min(5.0F, agitation));
        return Math.round(160.0F * (1.0F + clamped * 1.85F));
    }

    public static int computeTrickleFe(float agitation) {
        float clamped = Math.max(0.0F, Math.min(5.0F, agitation));
        return Math.round(25.0F * (1.0F + clamped * 1.5F));
    }
}
