package ladysnake.requiem.client.gui;

import ladysnake.requiem.common.locki.HauresDimensionConfig;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * TerraMath-inspired dimension comportment and terrain math customization GUI.
 * Opens when a player tagged "Haures" says "World!".
 */
public final class HauresDimensionScreen extends Screen {
    private static final String[] PRESET_NAMES = {
        "Trigonometric Waves", "Spherical Island", "Sinc Ripple Basin",
        "Stepped Terraces", "Torus Archway", "Twisted Spiral",
        "Floating Pillars", "Saddle Surface"
    };

    private static final String[] PRESET_FORMULAS = {
        "sin(x / 16) * 12 + cos(z / 16) * 12",
        "x^2 + y^2 + z^2 = 400",
        "sin(r / 8) * 16 / (1 + r / 32)",
        "floor(sin(x / 24) * 8) * 4 + floor(cos(z / 24) * 8) * 4",
        "(sqrt(x^2 + z^2) - 30)^2 + y^2 = 144",
        "sin(r / 10 + x / 20) * 14",
        "abs(sin(x / 12) * cos(z / 12)) > 0.7 ? 40 : -20",
        "(x^2 - z^2) / 60"
    };

    private final String initialDimension;
    private final List<String> availableDimensions;
    private final HauresDimensionConfig config;
    private int dimensionIndex = 0;
    private int presetIndex = 0;

    // Controls
    private EditBox formulaBox;
    private String validationMessage = "✔ Formula valid";
    private boolean formulaValid = true;

    // Preview state
    private float previewYaw = 45.0f;
    private float previewPitch = 30.0f;
    private float previewZoom = 2.4f;
    private boolean isDraggingPreview = false;
    private double lastMouseX, lastMouseY;

    public HauresDimensionScreen(String currentDimension, List<String> availableDimensions, HauresDimensionConfig config) {
        super(Component.literal("TerraMath Dimension Comportment"));
        this.initialDimension = currentDimension;
        this.availableDimensions = new ArrayList<>(availableDimensions.isEmpty() ? List.of(currentDimension) : availableDimensions);
        this.config = config.copy();
        for (int i = 0; i < this.availableDimensions.size(); i++) {
            if (this.availableDimensions.get(i).equals(currentDimension)) {
                this.dimensionIndex = i;
                break;
            }
        }
    }

    @Override
    protected void init() {
        super.init();
        this.clearWidgets();

        int leftX = 14;
        int topY = 28;
        int ctrlW = Math.min(270, (this.width / 2) - 24);

        // 1. Separate Dimension Target (Locked to Haures' World)
        this.addRenderableWidget(Button.builder(
            Component.literal("§eDimension: §bHaures' World (requiem:world)"),
            btn -> {}
        ).bounds(leftX, topY, ctrlW, 20).build());

        // 2. Formula Input & Action Buttons
        int formulaY = topY + 24;
        this.formulaBox = new EditBox(this.font, leftX, formulaY, ctrlW - 46, 20, Component.literal("Terrain Formula"));
        this.formulaBox.setMaxLength(1024);
        this.formulaBox.setHint(Component.literal("Formula (e.g. sin(x/16)*12)"));
        this.formulaBox.setValue(this.config.formula());
        this.formulaBox.setResponder(this::onFormulaChanged);
        this.addRenderableWidget(this.formulaBox);

        // Random / Preset button (🔀)
        this.addRenderableWidget(Button.builder(Component.literal("🔀"), btn -> {
            this.presetIndex = (this.presetIndex + 1) % PRESET_FORMULAS.length;
            this.formulaBox.setValue(PRESET_FORMULAS[this.presetIndex]);
        }).bounds(leftX + ctrlW - 44, formulaY, 20, 20).build());

        // Swap Y/Z button (⇄)
        this.addRenderableWidget(Button.builder(Component.literal("⇄"), btn -> {
            String f = this.formulaBox.getValue();
            f = f.replace("y", "###TEMP###").replace("z", "y").replace("###TEMP###", "z");
            this.formulaBox.setValue(f);
        }).bounds(leftX + ctrlW - 22, formulaY, 20, 20).build());

        // 3. Terrain Settings Section
        int terrainY = formulaY + 28;

        // Coordinate Scale Slider
        this.addRenderableWidget(new NumberSlider(
            leftX, terrainY, ctrlW - 22, 18,
            "Scale", 1.0, 100.0, this.config.coordinateScale(),
            val -> this.config.setCoordinateScale(val)
        ));
        this.addRenderableWidget(Button.builder(Component.literal("↺"), btn -> {
            this.config.setCoordinateScale(20.0);
            this.rebuildWidgets();
        }).bounds(leftX + ctrlW - 20, terrainY, 18, 18).build());

        // Advanced Density Cycle
        int advY = terrainY + 22;
        this.addRenderableWidget(CycleButton.booleanBuilder(Component.literal("On"), Component.literal("Off"))
            .withInitialValue(this.config.advancedDensity())
            .create(leftX, advY, ctrlW, 18, Component.literal("Advanced Mode"),
                (btn, val) -> this.config.setAdvancedDensity(val)));

        // Base Height Slider
        int baseHY = advY + 22;
        this.addRenderableWidget(new NumberSlider(
            leftX, baseHY, ctrlW - 22, 18,
            "Base Height", -64.0, 320.0, this.config.baseHeight(),
            val -> this.config.setBaseHeight(val)
        ));
        this.addRenderableWidget(Button.builder(Component.literal("↺"), btn -> {
            this.config.setBaseHeight(64.0);
            this.rebuildWidgets();
        }).bounds(leftX + ctrlW - 20, baseHY, 18, 18).build());

        // Height Variation Slider
        int varY = baseHY + 22;
        this.addRenderableWidget(new NumberSlider(
            leftX, varY, ctrlW - 22, 18,
            "Height Var", 1.0, 64.0, this.config.heightVariation(),
            val -> this.config.setHeightVariation(val)
        ));
        this.addRenderableWidget(Button.builder(Component.literal("↺"), btn -> {
            this.config.setHeightVariation(16.0);
            this.rebuildWidgets();
        }).bounds(leftX + ctrlW - 20, varY, 18, 18).build());

        // Smoothing Slider
        int smoothY = varY + 22;
        this.addRenderableWidget(new NumberSlider(
            leftX, smoothY, ctrlW - 22, 18,
            "Smoothing", 0.0, 1.0, this.config.smoothing(),
            val -> this.config.setSmoothing(val)
        ));
        this.addRenderableWidget(Button.builder(Component.literal("↺"), btn -> {
            this.config.setSmoothing(0.20);
            this.rebuildWidgets();
        }).bounds(leftX + ctrlW - 20, smoothY, 18, 18).build());

        // 4. Noise Settings Section
        int noiseY = smoothY + 24;
        List<String> noiseTypes = List.of("None", "Perlin", "Simplex", "Blended", "Normal");
        this.addRenderableWidget(CycleButton.<String>builder(Component::literal)
            .withValues(noiseTypes)
            .withInitialValue(this.config.noiseType())
            .create(leftX, noiseY, ctrlW, 18, Component.literal("Noise"),
                (btn, val) -> this.config.setNoiseType(val)));

        // Noise Scale X / Z sliders
        int nScaleY = noiseY + 22;
        this.addRenderableWidget(new NumberSlider(
            leftX, nScaleY, ctrlW / 2 - 2, 18,
            "Scale X", 0.0, 60.0, this.config.noiseScaleX(),
            val -> this.config.setNoiseScaleX(val)
        ));
        this.addRenderableWidget(new NumberSlider(
            leftX + ctrlW / 2 + 2, nScaleY, ctrlW / 2 - 2, 18,
            "Scale Z", 0.0, 60.0, this.config.noiseScaleZ(),
            val -> this.config.setNoiseScaleZ(val)
        ));

        // 5. Dimensional Comportment Rules
        int comportY = nScaleY + 24;
        List<String> gravities = List.of("normal", "low", "high", "inverted");
        this.addRenderableWidget(CycleButton.<String>builder(s -> Component.literal(s.toUpperCase(Locale.ROOT)))
            .withValues(gravities)
            .withInitialValue(this.config.gravityMode())
            .create(leftX, comportY, ctrlW / 2 - 2, 18, Component.literal("Gravity"),
                (btn, val) -> this.config.setGravityMode(val)));

        List<String> weathers = List.of("normal", "clear", "rain", "thunder");
        this.addRenderableWidget(CycleButton.<String>builder(s -> Component.literal(s.toUpperCase(Locale.ROOT)))
            .withValues(weathers)
            .withInitialValue(this.config.weatherMode())
            .create(leftX + ctrlW / 2 + 2, comportY, ctrlW / 2 - 2, 18, Component.literal("Weather"),
                (btn, val) -> this.config.setWeatherMode(val)));

        // 6. Footer Buttons
        int footerY = this.height - 28;
        int btnW = Math.max(70, (this.width - 38) / 4);

        this.addRenderableWidget(Button.builder(Component.literal("§a✔ Comport"), btn -> {
            applyAndClose(false);
        }).bounds(leftX, footerY, btnW, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("§b⚡ Comport & Enter"), btn -> {
            applyAndClose(true);
        }).bounds(leftX + btnW + 5, footerY, btnW, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("Reset"), btn -> {
            this.config.setFormula(HauresDimensionConfig.DEFAULT_FORMULA);
            this.config.setCoordinateScale(20.0);
            this.config.setBaseHeight(64.0);
            this.config.setHeightVariation(16.0);
            this.config.setSmoothing(0.20);
            this.config.setNoiseType("Perlin");
            this.config.setGravityMode("normal");
            this.config.setWeatherMode("normal");
            this.rebuildWidgets();
        }).bounds(leftX + (btnW + 5) * 2, footerY, btnW, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> {
            this.onClose();
        }).bounds(leftX + (btnW + 5) * 3, footerY, btnW, 20).build());

        onFormulaChanged(this.formulaBox.getValue());
    }

    private String getDimensionLabel() {
        return "requiem:world";
    }

    private void onFormulaChanged(String newFormula) {
        this.config.setFormula(newFormula);
        this.formulaValid = HauresDimensionConfig.isValidFormula(newFormula);
        if (this.formulaValid) {
            this.validationMessage = "§a✔ Formula valid";
        } else {
            this.validationMessage = "§c✖ Syntax error in formula";
        }
    }

    private void applyAndClose(boolean teleport) {
        this.config.setDimensionId(ladysnake.requiem.common.locki.HauresAbilitySystem.HAURES_DIM_ID);
        RequiemNetworking.sendHauresDimensionComportSave(this.config.toNbt(), teleport);
        this.onClose();
        if (this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.displayClientMessage(
                Component.literal("§6[Haures] §eSeparate dimension §b" + this.config.dimensionId() + " §ecomported successfully!"),
                false
            );
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics, mouseX, mouseY, partialTick);

        // Header Title
        graphics.drawString(this.font, "§6§lHaures Dimension Comportment §7(TerraMath Engine)", 14, 10, 0xFFFFFF);
        graphics.drawString(this.font, this.validationMessage, 14, 68, 0xFFFFFF);

        // Render preview panel on the right half
        renderPreviewPanel(graphics, mouseX, mouseY);

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderPreviewPanel(GuiGraphics graphics, int mouseX, int mouseY) {
        int panelLeft = Math.max(295, this.width / 2);
        int panelTop = 26;
        int panelWidth = this.width - panelLeft - 14;
        int panelHeight = this.height - 62;

        if (panelWidth < 80 || panelHeight < 60) return;

        // Background and border
        graphics.fill(panelLeft, panelTop, panelLeft + panelWidth, panelTop + panelHeight, 0xEE10121C);
        graphics.renderOutline(panelLeft, panelTop, panelWidth, panelHeight, 0xFF3E4F68);

        // Panel header & controls
        graphics.drawString(this.font, "§b3D Terrain Mesh Preview", panelLeft + 6, panelTop + 6, 0xFFFFFF);
        graphics.drawString(this.font, "§8Drag to orbit | Zoom: " + String.format(Locale.ROOT, "%.1fx", this.previewZoom), panelLeft + 6, panelTop + 18, 0xAAAAAA);

        // Zoom +/- buttons
        int zoomBtnY = panelTop + panelHeight - 20;
        int zoomInX = panelLeft + panelWidth - 48;
        int zoomOutX = panelLeft + panelWidth - 24;

        boolean hoverIn = mouseX >= zoomInX && mouseX <= zoomInX + 20 && mouseY >= zoomBtnY && mouseY <= zoomBtnY + 16;
        boolean hoverOut = mouseX >= zoomOutX && mouseX <= zoomOutX + 20 && mouseY >= zoomBtnY && mouseY <= zoomBtnY + 16;

        graphics.fill(zoomInX, zoomBtnY, zoomInX + 20, zoomBtnY + 16, hoverIn ? 0xFF35495E : 0xFF222F3E);
        graphics.renderOutline(zoomInX, zoomBtnY, 20, 16, 0xFF576574);
        graphics.drawCenteredString(this.font, "+", zoomInX + 10, zoomBtnY + 4, 0xFFFFFF);

        graphics.fill(zoomOutX, zoomBtnY, zoomOutX + 20, zoomBtnY + 16, hoverOut ? 0xFF35495E : 0xFF222F3E);
        graphics.renderOutline(zoomOutX, zoomBtnY, 20, 16, 0xFF576574);
        graphics.drawCenteredString(this.font, "-", zoomOutX + 10, zoomBtnY + 4, 0xFFFFFF);

        // Render 3D isometric wireframe / shaded mesh
        render3DMesh(graphics, panelLeft + panelWidth / 2, panelTop + panelHeight / 2 + 10, panelLeft, panelTop, panelWidth, panelHeight);
    }

    private void render3DMesh(GuiGraphics graphics, int cx, int cy, int pLeft, int pTop, int pW, int pH) {
        int gridSize = 18; // 18x18 grid
        float step = 2.0f;
        float cosY = Mth.cos(this.previewYaw * 0.017453292f);
        float sinY = Mth.sin(this.previewYaw * 0.017453292f);
        float cosP = Mth.cos(this.previewPitch * 0.017453292f);
        float sinP = Mth.sin(this.previewPitch * 0.017453292f);

        double scale = this.config.coordinateScale() <= 0 ? 1.0 : this.config.coordinateScale();
        double baseH = this.config.baseHeight();
        double varH = this.config.heightVariation();

        int[][] screenCoords = new int[gridSize][gridSize];
        int[][] heights = new int[gridSize][gridSize];

        for (int i = 0; i < gridSize; i++) {
            float gx = (i - gridSize / 2.0f) * step;
            for (int j = 0; j < gridSize; j++) {
                float gz = (j - gridSize / 2.0f) * step;

                double worldX = gx * (scale / 2.0);
                double worldZ = gz * (scale / 2.0);
                double fVal = this.config.evaluateFormula(worldX, baseH, worldZ);
                double nVal = this.config.sampleNoise(worldX, baseH, worldZ);
                double calcH = (fVal * varH * 0.1) + nVal;

                float gy = (float) calcH;

                // 3D rotation (yaw around Y, pitch around X)
                float rotX = gx * cosY - gz * sinY;
                float rotZ = gx * sinY + gz * cosY;
                float rotY = gy * cosP - rotZ * sinP;

                int sx = cx + (int) (rotX * 6.0f * this.previewZoom);
                int sy = cy - (int) (rotY * 4.5f * this.previewZoom);

                screenCoords[i][j] = (sx & 0xFFFF) | ((sy & 0xFFFF) << 16);
                heights[i][j] = (int) calcH;
            }
        }

        // Draw mesh quads / lines
        for (int i = 0; i < gridSize - 1; i++) {
            for (int j = 0; j < gridSize - 1; j++) {
                int c1 = screenCoords[i][j];
                int c2 = screenCoords[i + 1][j];
                int c3 = screenCoords[i][j + 1];

                int x1 = (short) (c1 & 0xFFFF);
                int y1 = (short) ((c1 >> 16) & 0xFFFF);
                int x2 = (short) (c2 & 0xFFFF);
                int y2 = (short) ((c2 >> 16) & 0xFFFF);
                int x3 = (short) (c3 & 0xFFFF);
                int y3 = (short) ((c3 >> 16) & 0xFFFF);

                if (x1 >= pLeft && x1 <= pLeft + pW && y1 >= pTop && y1 <= pTop + pH) {
                    int h = heights[i][j];
                    int color = getTerrainColor(h);
                    // Draw grid segment dots / lines
                    graphics.fill(x1, y1, x1 + 2, y1 + 2, color);
                    if (x2 >= pLeft && x2 <= pLeft + pW && y2 >= pTop && y2 <= pTop + pH) {
                        drawSimpleLine(graphics, x1, y1, x2, y2, color);
                    }
                    if (x3 >= pLeft && x3 <= pLeft + pW && y3 >= pTop && y3 <= pTop + pH) {
                        drawSimpleLine(graphics, x1, y1, x3, y3, color);
                    }
                }
            }
        }
    }

    private static int getTerrainColor(int h) {
        if (h > 12) return 0xFFEEEEFF; // Snow peak
        if (h > 4) return 0xFF5D7153;  // Forest / Mountain
        if (h > -4) return 0xFF558B2F; // Grass / Surface
        if (h > -10) return 0xFFC2B280;// Sand / Coast
        return 0xFF1976D2;             // Ocean / Depth
    }

    private static void drawSimpleLine(GuiGraphics graphics, int x1, int y1, int x2, int y2, int color) {
        int dx = Math.abs(x2 - x1);
        int dy = Math.abs(y2 - y1);
        int sx = x1 < x2 ? 1 : -1;
        int sy = y1 < y2 ? 1 : -1;
        int err = dx - dy;
        int cx = x1, cy = y1;
        int count = 0;
        while (count++ < 100) {
            graphics.fill(cx, cy, cx + 1, cy + 1, color);
            if (cx == x2 && cy == y2) break;
            int e2 = 2 * err;
            if (e2 > -dy) { err -= dy; cx += sx; }
            if (e2 < dx) { err += dx; cy += sy; }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int panelLeft = Math.max(295, this.width / 2);
        int panelTop = 26;
        int panelWidth = this.width - panelLeft - 14;
        int panelHeight = this.height - 62;

        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            int zoomBtnY = panelTop + panelHeight - 20;
            int zoomInX = panelLeft + panelWidth - 48;
            int zoomOutX = panelLeft + panelWidth - 24;

            if (mouseX >= zoomInX && mouseX <= zoomInX + 20 && mouseY >= zoomBtnY && mouseY <= zoomBtnY + 16) {
                this.previewZoom = Math.min(6.0f, this.previewZoom + 0.4f);
                return true;
            }
            if (mouseX >= zoomOutX && mouseX <= zoomOutX + 20 && mouseY >= zoomBtnY && mouseY <= zoomBtnY + 16) {
                this.previewZoom = Math.max(0.6f, this.previewZoom - 0.4f);
                return true;
            }

            if (mouseX >= panelLeft && mouseX <= panelLeft + panelWidth && mouseY >= panelTop && mouseY <= panelTop + panelHeight) {
                this.isDraggingPreview = true;
                this.lastMouseX = mouseX;
                this.lastMouseY = mouseY;
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            this.isDraggingPreview = false;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.isDraggingPreview) {
            float dx = (float) (mouseX - this.lastMouseX);
            float dy = (float) (mouseY - this.lastMouseY);
            this.previewYaw += dx * 0.8f;
            this.previewPitch = Mth.clamp(this.previewPitch + dy * 0.8f, -85.0f, 85.0f);
            this.lastMouseX = mouseX;
            this.lastMouseY = mouseY;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int panelLeft = Math.max(295, this.width / 2);
        if (mouseX >= panelLeft) {
            this.previewZoom = (float) Mth.clamp(this.previewZoom + scrollY * 0.25, 0.5, 7.0);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /**
     * Slider widget supporting arbitrary double ranges.
     */
    private static class NumberSlider extends AbstractSliderButton {
        private final String label;
        private final double min, max;
        private final java.util.function.Consumer<Double> onValueChange;

        public NumberSlider(int x, int y, int width, int height, String label, double min, double max, double initial, java.util.function.Consumer<Double> onValueChange) {
            super(x, y, width, height, Component.empty(), (initial - min) / (max - min));
            this.label = label;
            this.min = min;
            this.max = max;
            this.onValueChange = onValueChange;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            double current = this.min + this.value * (this.max - this.min);
            this.setMessage(Component.literal(this.label + ": " + String.format(Locale.ROOT, "%.1f", current)));
        }

        @Override
        protected void applyValue() {
            double current = this.min + this.value * (this.max - this.min);
            this.onValueChange.accept(current);
        }
    }
}
