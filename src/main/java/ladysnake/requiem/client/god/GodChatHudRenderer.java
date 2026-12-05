package ladysnake.requiem.client.god;

import ladysnake.requiem.common.god.GodChatEntry;
import ladysnake.requiem.common.god.GodColorUtil;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.List;

/**
 * Renders God's typed-out side-screen chat messages with a continuously moving
 * gradient matching God's Colorset.
 */
public final class GodChatHudRenderer {
    private static final int MAX_TEXT_WIDTH = 185;
    private static final int LINE_SPACING = 11;
    private static final int H_PADDING = 9;
    private static final int V_PADDING = 6;
    private static final int MARGIN_RIGHT = 12;

    private GodChatHudRenderer() { }

    public static void render(GuiGraphics graphics, float partialTick) {
        List<GodChatEntry> entries = GodClientState.chatEntries();
        if (entries.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        Font font = mc.font;
        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();
        long nowMs = Util.getMillis();

        int curY = Math.max(58, (int) (screenHeight * 0.30F));

        for (GodChatEntry entry : entries) {
            float alpha = entry.alpha(partialTick);
            int alphaByte = Math.round(alpha * 255.0F);
            if (alphaByte < 5) {
                continue;
            }

            List<FormattedText> wrapped = font.getSplitter().splitLines(entry.text, MAX_TEXT_WIDTH, Style.EMPTY);
            if (wrapped.isEmpty()) {
                continue;
            }

            int maxLineWidth = 0;
            for (FormattedText line : wrapped) {
                maxLineWidth = Math.max(maxLineWidth, font.width(line));
            }
            int boxWidth = Math.max(48, maxLineWidth + H_PADDING * 2 + 4);
            int boxHeight = (wrapped.size() - 1) * LINE_SPACING + 9 + V_PADDING * 2;
            if (curY + boxHeight > screenHeight - 16) {
                break;
            }

            int x = screenWidth - MARGIN_RIGHT - boxWidth;
            int y = curY;

            // Subtle dark backdrop so any dye gradient remains legible against sky or caves
            int bgAlpha = Math.round(alpha * 185.0F);
            int bgColor = (bgAlpha << 24) | 0x110F18;
            graphics.fill(x, y, x + boxWidth, y + boxHeight, bgColor);

            // Moving gradient vertical accent bar on the right edge
            int barX0 = x + boxWidth - 2;
            int barX1 = x + boxWidth;
            for (int row = 0; row < boxHeight; row += 2) {
                int stepColor = GodColorUtil.movingGradientRgb(entry.primaryColor, entry.secondaryColor, row / 2, nowMs);
                int barColor = (alphaByte << 24) | (stepColor & 0xFFFFFF);
                graphics.fill(barX0, y + row, barX1, Math.min(y + boxHeight, y + row + 2), barColor);
            }

            // Subtle moving gradient top/bottom hairlines
            int topEdge = (Math.round(alpha * 110.0F) << 24)
                | (GodColorUtil.movingGradientRgb(entry.primaryColor, entry.secondaryColor, 0, nowMs) & 0xFFFFFF);
            int botEdge = (Math.round(alpha * 110.0F) << 24)
                | (GodColorUtil.movingGradientRgb(entry.primaryColor, entry.secondaryColor, boxHeight / 2, nowMs) & 0xFFFFFF);
            graphics.fill(x, y, x + boxWidth - 2, y + 1, topEdge);
            graphics.fill(x, y + boxHeight - 1, x + boxWidth - 2, y + boxHeight, botEdge);

            // Render typed-out characters with moving gradient
            int remainingCodePoints = entry.visibleCodePoints(partialTick);
            int globalCharIdx = 0;
            int textY = y + V_PADDING;
            int textColorMask = (alphaByte << 24) | 0xFFFFFF;

            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, 50.0F);
            for (FormattedText line : wrapped) {
                if (remainingCodePoints <= 0) {
                    break;
                }
                String lineStr = line.getString();
                int lineCpCount = lineStr.codePointCount(0, lineStr.length());
                int showCp = Math.min(lineCpCount, remainingCodePoints);
                remainingCodePoints -= showCp;

                MutableComponent coloredLine = Component.empty();
                int offset = 0;
                for (int i = 0; i < showCp; i++) {
                    int cp = lineStr.codePointAt(offset);
                    int charCount = Character.charCount(cp);
                    String piece = lineStr.substring(offset, offset + charCount);
                    offset += charCount;

                    int charRgb = GodColorUtil.movingGradientRgb(
                        entry.primaryColor, entry.secondaryColor, globalCharIdx++, nowMs
                    );
                    coloredLine.append(Component.literal(piece).withStyle(s -> s.withColor(charRgb & 0xFFFFFF)));
                }
                graphics.drawString(font, coloredLine, x + H_PADDING, textY, textColorMask, true);
                textY += LINE_SPACING;
            }
            graphics.pose().popPose();

            curY += boxHeight + 6;
        }
    }
}
