package ladysnake.requiem.client.gui;

import ladysnake.requiem.common.locki.ReversePacmanMaze;
import ladysnake.requiem.common.locki.ReversePacmanMaze.Direction;
import ladysnake.requiem.common.locki.ReversePacmanMaze.FleeingSoul;
import ladysnake.requiem.common.locki.ReversePacmanMaze.Tile;
import ladysnake.requiem.common.locki.SoulColorPalette;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Interactive Reverse Pac-Man minigame UI for Phenex soul extraction.
 * Uses unblurred crisp rendering and sub-tick smooth entity/board interpolation.
 */
public final class ReversePacmanScreen extends Screen {
    private final String sessionId;
    private final String sourceName;
    private final boolean trapsPlayer;
    private final ReversePacmanMaze maze;

    private Button claimButton;
    private Button abortButton;
    private boolean submitted;
    private int lastExtractedCount = 0;
    private int lastExpansionStage = 0;
    private float smoothRadius;
    private long lastFrameMillis;

    public ReversePacmanScreen(String sessionId, long seed, String sourceName, boolean trapsPlayer) {
        super(Component.literal("Demonic Brain Extraction"));
        this.sessionId = sessionId;
        this.sourceName = sourceName == null ? "" : sourceName;
        this.trapsPlayer = trapsPlayer;
        this.maze = new ReversePacmanMaze(seed);
        this.smoothRadius = this.maze.getRadius();
        this.lastFrameMillis = Util.getMillis();
    }

    @Override
    protected void init() {
        super.init();
        int btnY = this.height - 28;
        int centerX = this.width / 2;

        this.claimButton = this.addRenderableWidget(Button.builder(
            Component.literal("Finish & Claim (0)"),
            b -> finishAndSubmit(maze.getExtractedCount())
        ).bounds(centerX - 145, btnY, 138, 20).build());
        this.claimButton.active = false;

        this.abortButton = this.addRenderableWidget(Button.builder(
            Component.literal("Cancel"),
            b -> finishAndSubmit(0)
        ).bounds(centerX + 7, btnY, 138, 20).build());
        updateButtons();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Deliberately omit vanilla Gaussian blur and menu dirt/background passes for a sharp minigame canvas.
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
        // No-op: never apply blur shader behind the minigame GUI.
    }

    @Override
    public void tick() {
        super.tick();
        if (submitted) return;

        maze.tick();

        if (maze.getExtractedCount() > lastExtractedCount) {
            lastExtractedCount = maze.getExtractedCount();
            Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.SOUL_ESCAPE.value(), 1.2F, 0.7F));
        }
        if (maze.getExpansionStage() > lastExpansionStage) {
            lastExpansionStage = maze.getExpansionStage();
            Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.WARDEN_HEARTBEAT, 0.85F, 0.7F));
        }

        updateButtons();
        if (maze.isFinished()) {
            finishAndSubmit(maze.getExtractedCount());
        }
    }

    private void updateButtons() {
        if (claimButton != null) {
            int count = maze.getExtractedCount();
            claimButton.setMessage(Component.literal("Finish & Claim (" + count + ")"));
            claimButton.active = count > 0;
        }
    }

    private void finishAndSubmit(int count) {
        if (submitted) return;
        submitted = true;
        PacketDistributor.sendToServer(new RequiemNetworking.BrainMazeCompletePayload(
            sessionId,
            Math.max(0, count),
            maze.getTicksElapsed()
        ));
        onClose();
    }

    @Override
    public void onClose() {
        if (!submitted) {
            submitted = true;
            PacketDistributor.sendToServer(new RequiemNetworking.BrainMazeCompletePayload(
                sessionId,
                Math.max(0, maze.getExtractedCount()),
                maze.getTicksElapsed()
            ));
        }
        super.onClose();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        switch (keyCode) {
            case GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_UP -> {
                maze.setQueuedDirection(Direction.UP);
                return true;
            }
            case GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_DOWN -> {
                maze.setQueuedDirection(Direction.DOWN);
                return true;
            }
            case GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_LEFT -> {
                maze.setQueuedDirection(Direction.LEFT);
                return true;
            }
            case GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_RIGHT -> {
                maze.setQueuedDirection(Direction.RIGHT);
                return true;
            }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                if (maze.getExtractedCount() > 0) {
                    finishAndSubmit(maze.getExtractedCount());
                }
                return true;
            }
            default -> {}
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        long nowMillis = Util.getMillis();
        float dtSec = Mth.clamp((nowMillis - lastFrameMillis) / 1000.0F, 0.001F, 0.1F);
        lastFrameMillis = nowMillis;
        float lerpRate = 1.0F - (float) Math.exp(-10.0D * dtSec);
        smoothRadius += (maze.getRadius() - smoothRadius) * lerpRate;

        // Crisp translucent dark backdrop with no blur.
        graphics.fillGradient(0, 0, this.width, this.height, 0xCC09040A, 0xDD170914);

        int centerX = this.width / 2;
        int topHeader = 10;

        graphics.drawCenteredString(this.font, "Reverse Pac-Man: Demonic Brain Extraction", centerX, topHeader, 0xFFFFDFD0);

        String subtitle = trapsPlayer
            ? ("Live/Surgery Soul Source: " + (sourceName.isBlank() ? "Player" : sourceName))
            : "Unbound Demonic Brain — Catch fleeing souls (WASD / Arrows)";
        graphics.drawCenteredString(this.font, subtitle, centerX, topHeader + 12, trapsPlayer ? 0xFF5AE8C4 : 0xFFC8B2BC);

        int secs = maze.getTicksElapsed() / 20;
        String stats = String.format("Maze: %dx%d  |  Souls: %d  |  Shields: %d  |  Time: %ds",
            maze.getSize(), maze.getSize(), maze.getExtractedCount(), maze.getShields(), secs);
        graphics.drawCenteredString(this.font, stats, centerX, topHeader + 24, 0xFFF0EAE4);

        // Smooth expansion progress bar
        int barW = Math.min(260, this.width - 40);
        int barX = centerX - barW / 2;
        int barY = topHeader + 36;
        graphics.fill(barX, barY, barX + barW, barY + 5, 0xFF24131E);
        float progress;
        if (maze.getRadius() >= ReversePacmanMaze.MAX_RADIUS) {
            progress = 1.0F;
        } else {
            float exactElapsedInStage = (maze.getTicksElapsed() % ReversePacmanMaze.EXPAND_INTERVAL_TICKS) + partialTick;
            progress = exactElapsedInStage / (float) ReversePacmanMaze.EXPAND_INTERVAL_TICKS;
        }
        float smoothFillW = barW * Mth.clamp(progress, 0.0F, 1.0F);
        graphics.pose().pushPose();
        graphics.pose().translate(barX, barY, 0.0F);
        graphics.pose().scale(Math.max(0.01F, smoothFillW), 5.0F, 1.0F);
        graphics.fill(0, 0, 1, 1, 0xFF39C9A2);
        graphics.pose().popPose();

        // Smooth zoom-out grid sizing
        int availTop = barY + 12;
        int availBottom = this.height - 52;
        int availH = Math.max(84, availBottom - availTop);
        int availW = Math.max(84, this.width - 40);
        float smoothGridCells = smoothRadius * 2.0F + 1.0F;
        float cellSizeF = Math.max(5.0F, Math.min(availW / smoothGridCells, availH / smoothGridCells));
        int r = maze.getRadius();
        float boardPx = cellSizeF * (r * 2 + 1);
        float boardLeft = centerX - boardPx * 0.5F;
        float boardTop = availTop + (availH - boardPx) * 0.5F;

        // Board frame & backdrop
        graphics.pose().pushPose();
        graphics.pose().translate(boardLeft, boardTop, 0.0F);
        graphics.fill(-3, -3, Math.round(boardPx) + 3, Math.round(boardPx) + 3, 0xFF562034);
        graphics.fill(0, 0, Math.round(boardPx), Math.round(boardPx), 0xFF120810);

        float animTime = maze.getTicksElapsed() + partialTick;

        for (int gy = -r; gy <= r; gy++) {
            for (int gx = -r; gx <= r; gx++) {
                int px = Math.round((gx + r) * cellSizeF);
                int py = Math.round((gy + r) * cellSizeF);
                int nx = Math.round((gx + r + 1) * cellSizeF);
                int ny = Math.round((gy + r + 1) * cellSizeF);
                int w = Math.max(1, nx - px);
                int h = Math.max(1, ny - py);
                Tile tile = maze.getTile(gx, gy);
                if (tile == Tile.WALL) {
                    graphics.fill(px, py, px + w, py + h, 0xFF42192B);
                    if (w >= 7 && h >= 7) {
                        graphics.fill(px + 1, py + 1, px + w - 1, py + h - 1, 0xFF5D243C);
                    }
                } else if (tile == Tile.PELLET) {
                    int dot = Math.max(2, Math.round(cellSizeF * 0.22F));
                    int ox = px + (w - dot) / 2;
                    int oy = py + (h - dot) / 2;
                    graphics.fill(ox, oy, ox + dot, oy + dot, 0xFFD9C7CF);
                } else if (tile == Tile.POWER_NODE) {
                    float pulseScale = 0.34F + 0.08F * Mth.sin(animTime * 0.35F);
                    int dot = Math.max(3, Math.round(cellSizeF * pulseScale));
                    int ox = px + (w - dot) / 2;
                    int oy = py + (h - dot) / 2;
                    int pulse = ((maze.getTicksElapsed() / 4) % 2 == 0) ? 0xFFFF8844 : 0xFFFFD870;
                    graphics.fill(ox, oy, ox + dot, oy + dot, pulse);
                }
            }
        }

        // Smooth sub-pixel Fleeing Soul (pixel-art style + directional flame & smear)
        for (int i = 0; i < maze.getSouls().size(); i++) {
            FleeingSoul soul = maze.getSouls().get(i);
            float sxCell = maze.getInterpolatedSoulX(soul, partialTick);
            float syCell = maze.getInterpolatedSoulY(soul, partialTick);
            float scx = (sxCell + r + 0.5F) * cellSizeF;
            float scy = (syCell + r + 0.5F) * cellSizeF;
            float dx = soul.x - soul.prevX;
            float dy = soul.y - soul.prevY;
            drawGuiSoul(graphics, scx, scy, cellSizeF * 0.45F, dx, dy, soul.tintRgb, soul.isEmpowered(), animTime + i * 2.1F);
        }

        // Smooth sub-pixel Hunter (crisp pixel Phenex ghost)
        float hxCell = maze.getInterpolatedHunterX(partialTick);
        float hyCell = maze.getInterpolatedHunterY(partialTick);
        float hcx = (hxCell + r + 0.5F) * cellSizeF;
        float hcy = (hyCell + r + 0.5F) * cellSizeF;
        boolean blinkOff = maze.getHurtCooldownTicks() > 0 && (maze.getHurtCooldownTicks() % 4) < 2;
        if (!blinkOff) {
            drawGuiHunter(graphics, hcx, hcy, cellSizeF * 0.44F, maze.getActiveDirection(), animTime);
        }

        graphics.pose().popPose();

        graphics.drawCenteredString(this.font, maze.getStatusBanner(), centerX, this.height - 44, 0xFFE8CEC0);

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    // 10x10 pixel soul grid: 0=empty, 1=dark plum border, 2=cream shell, 3=halo, 4=core
    private static final int[][] PIXEL_SOUL_GRID = {
        {0, 0, 1, 1, 1, 1, 1, 1, 0, 0},
        {0, 1, 2, 2, 2, 2, 2, 2, 1, 0},
        {1, 2, 2, 3, 2, 2, 3, 2, 2, 1},
        {1, 2, 3, 4, 4, 3, 4, 2, 2, 1},
        {1, 2, 2, 4, 4, 4, 4, 3, 2, 1},
        {1, 2, 3, 4, 4, 4, 4, 2, 2, 1},
        {1, 2, 2, 3, 4, 4, 3, 2, 2, 1},
        {1, 2, 2, 2, 3, 2, 2, 2, 2, 1},
        {0, 1, 2, 2, 2, 2, 2, 2, 1, 0},
        {0, 0, 1, 1, 1, 1, 1, 1, 0, 0}
    };

    private static void drawGuiSoul(GuiGraphics graphics, float cx, float cy, float radius,
            float velX, float velY, int tintRgb, boolean empowered, float animTime) {
        SoulColorPalette.SoulColors colors = SoulColorPalette.derive(tintRgb);
        int outlineArgb = SoulColorPalette.withAlpha(empowered ? 0x6A160B : colors.outlineRgb(), 245);
        int wispArgb = SoulColorPalette.withAlpha(empowered ? 0xD64A22 : colors.wispRgb(), 220);
        int whiteFireArgb = SoulColorPalette.withAlpha(SoulColorPalette.blendRgb(0xFFFBF5, colors.coreRgb(), 0.14F), 235);
        int shellArgb = SoulColorPalette.withAlpha(empowered ? 0xFFF3B8 : colors.shellRgb(), 255);
        int haloArgb = SoulColorPalette.withAlpha(empowered ? 0xFF6028 : colors.haloRgb(), 230);
        int coreArgb = SoulColorPalette.withAlpha(empowered ? 0xFFE22014 : colors.coreRgb(), 255);

        float px = Math.max(1.0F, (radius * 2.0F) / 10.0F);
        graphics.pose().pushPose();
        graphics.pose().translate(cx, cy, 0.0F);

        // Motion-blur pixel smear trail when moving
        float speedSq = velX * velX + velY * velY;
        if (speedSq > 0.05F) {
            for (int g = 1; g <= 3; g++) {
                float offX = -velX * radius * 0.45F * g;
                float offY = -velY * radius * 0.45F * g;
                int smearAlpha = 110 - g * 28;
                int smearCol = SoulColorPalette.withAlpha(colors.shellRgb(), smearAlpha);
                fillPixelRect(graphics, offX - radius * 0.7F, offY - radius * 0.7F, radius * 1.4F, radius * 1.4F, smearCol);
            }
        }

        // Simulated directional white fiery smoke -> cooling smoky-plum pixels
        for (int p = 0; p < 5; p++) {
            float t = (p + 0.5F) / 5.0F;
            float flicker = Mth.sin(animTime * 0.55F + p * 1.7F) * px * (0.6F + t);
            float driftX = -velX * radius * 1.35F * t + flicker;
            float driftY = (-velY * radius * 1.35F - radius * (0.85F + 1.05F * t)) * 0.85F;
            float puffPx = px * (2.2F - t * 1.2F);
            int flameCol = t < 0.38F ? whiteFireArgb : (t < 0.72F ? wispArgb : outlineArgb);
            fillPixelRect(graphics, driftX - puffPx * 0.5F, driftY - puffPx * 0.5F, puffPx, puffPx, flameCol);
        }

        // Crisp 10x10 pixel orb sprite
        float half = px * 5.0F;
        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 10; col++) {
                int cell = PIXEL_SOUL_GRID[row][col];
                if (cell == 0) continue;
                int argb = switch (cell) {
                    case 1 -> outlineArgb;
                    case 2 -> shellArgb;
                    case 3 -> haloArgb;
                    default -> coreArgb;
                };
                fillPixelRect(graphics, -half + col * px, -half + row * px, px, px, argb);
            }
        }

        graphics.pose().popPose();
    }

    private static void drawGuiHunter(GuiGraphics graphics, float cx, float cy, float radius,
            Direction dir, float animTime) {
        float px = Math.max(1.0F, (radius * 2.0F) / 8.0F);
        float half = px * 4.0F;
        graphics.pose().pushPose();
        graphics.pose().translate(cx, cy + Mth.sin(animTime * 0.4F) * px * 0.4F, 0.0F);

        // Pixelated ghost body (crimson-orange Phenex pixel icon)
        fillPixelRect(graphics, -half + px, -half, px * 6, px * 7, 0xFFE33A3A);
        fillPixelRect(graphics, -half, -half + px, px * 8, px * 6, 0xFFE33A3A);
        // Bottom wavy skirt pixels
        int wave = ((int) (animTime / 3) % 2);
        for (int c = 0; c < 4; c++) {
            if ((c + wave) % 2 == 0) {
                fillPixelRect(graphics, -half + c * px * 2, half - px, px * 2, px, 0xFFE33A3A);
            }
        }

        // Crisp pixel eyes looking in movement direction
        float lx = dir.dx * px * 0.7F;
        float ly = dir.dy * px * 0.7F;
        fillPixelRect(graphics, lx - px * 2.4F, ly - px * 1.5F, px * 1.8F, px * 2.0F, 0xFFFFFFFF);
        fillPixelRect(graphics, lx + px * 0.6F, ly - px * 1.5F, px * 1.8F, px * 2.0F, 0xFFFFFFFF);
        fillPixelRect(graphics, lx * 1.4F - px * 1.9F, ly * 1.4F - px * 0.9F, px * 0.9F, px * 1.0F, 0xFF1A0A10);
        fillPixelRect(graphics, lx * 1.4F + px * 1.1F, ly * 1.4F - px * 0.9F, px * 0.9F, px * 1.0F, 0xFF1A0A10);

        graphics.pose().popPose();
    }

    private static void fillPixelRect(GuiGraphics graphics, float x, float y, float w, float h, int argb) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0F);
        graphics.pose().scale(Math.max(0.25F, w), Math.max(0.25F, h), 1.0F);
        graphics.fill(0, 0, 1, 1, argb);
        graphics.pose().popPose();
    }
}
