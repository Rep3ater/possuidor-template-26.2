package ladysnake.requiem.common.god;

/** Pure-Java timing and typewriter progress model for God's side-screen chat entries. */
public final class GodChatEntry {
    public static final float CHARS_PER_TICK = 1.0F;
    public static final int FADE_IN_TICKS = 4;
    public static final int HOLD_AFTER_TYPING_TICKS = 90;
    public static final int FADE_OUT_TICKS = 20;

    public final String text;
    public final int primaryColor;
    public final int secondaryColor;
    public int elapsedTicks;

    public GodChatEntry(String text, int primaryColor, int secondaryColor) {
        this.text = text;
        this.primaryColor = primaryColor;
        this.secondaryColor = secondaryColor;
        this.elapsedTicks = 0;
    }

    public int totalCodePoints() {
        return this.text.codePointCount(0, this.text.length());
    }

    public int totalDurationTicks() {
        return totalCodePoints() + HOLD_AFTER_TYPING_TICKS + FADE_OUT_TICKS;
    }

    public float alpha(float partialTick) {
        float t = this.elapsedTicks + partialTick;
        float fadeIn = Math.max(0.0F, Math.min(1.0F, t / (float) FADE_IN_TICKS));
        int fadeStart = totalCodePoints() + HOLD_AFTER_TYPING_TICKS;
        if (t > fadeStart) {
            float fadeOut = 1.0F - Math.max(0.0F, Math.min(1.0F, (t - fadeStart) / (float) FADE_OUT_TICKS));
            return fadeIn * fadeOut;
        }
        return fadeIn;
    }

    public int visibleCodePoints(float partialTick) {
        int total = totalCodePoints();
        float progress = (this.elapsedTicks + partialTick) * CHARS_PER_TICK;
        return Math.max(0, Math.min(total, (int) Math.floor(progress)));
    }
}
