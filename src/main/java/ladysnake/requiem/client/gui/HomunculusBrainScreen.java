package ladysnake.requiem.client.gui;

import ladysnake.requiem.common.locki.HomunculusProgram;
import ladysnake.requiem.common.locki.HomunculusProgram.Command;
import ladysnake.requiem.common.locki.HomunculusProgram.Group;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class HomunculusBrainScreen extends Screen {
    private static final int ROW_HEIGHT = 19;
    private static final int TEXT = 0xFFF0EAE1;
    private static final int MUTED = 0xFFABB7BC;
    private static final int GOLD = 0xFFF0CC8D;
    private static final int RED = 0xFFFFA397;
    private static final int GREEN = 0xFFAFDDC5;

    private enum Preset {
        HOME("return home; wait"),
        COMPANION("follow owner; wait for 3"),
        COLLECTOR("if empty hand; pickup; return home; store chest; wait for 3"),
        LOOKOUT("find hostile; if target; alert owner:Hostile nearby!; if target; watch target 3; wait for 2"),
        MEDIC("if hurt; report status; if health below 50; return home; wait for 5");

        private final String source;

        Preset(String source) {
            this.source = source;
        }
    }

    private final int entityId;
    private final String original;
    private final List<String> undo = new ArrayList<>();
    private String source;
    private List<String> chain = List.of();
    private List<Command> palette = List.of();
    private HomunculusProgram.Problem problem;
    private EditBox sourceBox;
    private EditBox searchBox;
    private EditBox stepBox;
    private Button replaceButton;
    private Button upButton;
    private Button downButton;
    private Button duplicateButton;
    private Button removeButton;
    private Button undoButton;
    private Button saveButton;
    private Group group;
    private Preset preset = Preset.HOME;
    private int selected = -1;
    private int chainOffset;
    private int paletteOffset;
    private int left;
    private int panelWidth;
    private int split;
    private int top;
    private int listTop;
    private int rows;
    private int listBottom;

    public HomunculusBrainScreen(int entityId, String program) {
        super(text("title"));
        this.entityId = entityId;
        this.original = program == null ? "" : program;
        this.source = this.original;
    }

    @Override
    protected void init() {
        String search = searchBox == null ? "" : searchBox.getValue();
        String draft = stepBox == null ? null : stepBox.getValue();
        panelWidth = Math.min(550, width - 16);
        left = (width - panelWidth) / 2;
        split = left + panelWidth / 2;
        top = Math.max(6, (height - 326) / 2);
        listTop = top + 87;
        rows = Math.max(1, (height - top - listTop - 75) / ROW_HEIGHT);
        listBottom = listTop + rows * ROW_HEIGHT;

        sourceBox = edit(left, top + 27, panelWidth, HomunculusProgram.MAX_LENGTH, "source");
        sourceBox.setValue(source);
        sourceBox.setResponder(this::updateSource);

        int half = panelWidth / 2 - 5;
        int categoryWidth = half / 2;
        searchBox = edit(split + 5 + categoryWidth, top + 62, half - categoryWidth, 48, "search");
        searchBox.setHint(text("search"));
        searchBox.setValue(search);
        searchBox.setResponder(value -> {
            paletteOffset = 0;
            filterPalette();
        });
        button(split + 5, top + 62, categoryWidth - 4, groupName(), pressed -> {
            Group[] groups = Group.values();
            int next = group == null ? 0 : group.ordinal() + 1;
            group = next == groups.length ? null : groups[next];
            pressed.setMessage(groupName());
            paletteOffset = 0;
            filterPalette();
        });

        stepBox = edit(left, listBottom + 4, half - 52, HomunculusProgram.MAX_LENGTH, "step");
        stepBox.setHint(text("step"));
        stepBox.setResponder(value -> updateButtons());
        replaceButton = button(split - 53, listBottom + 4, 48, text("apply"), pressed -> applyStep());
        button(split + 5, listBottom + 4, half - 53, presetName(), pressed -> {
            Preset[] presets = Preset.values();
            preset = presets[(preset.ordinal() + 1) % presets.length];
            pressed.setMessage(presetName());
        });
        button(left + panelWidth - 48, listBottom + 4, 48, text("load"), pressed -> changeSource(preset.source, 0))
                .setTooltip(Tooltip.create(text("load_help")));

        int toolbarY = listBottom + 27;
        int actionWidth = Math.min(38, (panelWidth - 116) / 5);
        upButton = actionButton(0, actionWidth, toolbarY, "↑", "up", () -> move(-1));
        downButton = actionButton(1, actionWidth, toolbarY, "↓", "down", () -> move(1));
        duplicateButton = actionButton(2, actionWidth, toolbarY, "+", "duplicate", this::duplicate);
        removeButton = actionButton(3, actionWidth, toolbarY, "−", "remove", this::remove);
        undoButton = actionButton(4, actionWidth, toolbarY, "↶", "undo", this::undo);
        saveButton = button(left + panelWidth - 110, toolbarY, 110, text("save"), pressed -> save());

        updateSource(source);
        select(selected);
        if (draft != null && selected >= 0)
            stepBox.setValue(draft);
        filterPalette();
    }

    private EditBox edit(int x, int y, int w, int limit, String key) {
        EditBox box = new EditBox(font, x, y, w, 20, text(key));
        box.setMaxLength(limit);
        return addRenderableWidget(box);
    }

    private Button button(int x, int y, int w, Component label, Button.OnPress handler) {
        return addRenderableWidget(Button.builder(label, handler).bounds(x, y, w, 20).build());
    }

    private Button actionButton(int slot, int w, int y, String icon, String key, Runnable action) {
        Button button = button(left + slot * w, y, w - 3, Component.literal(icon), pressed -> action.run());
        button.setTooltip(Tooltip.create(text(key)));
        return button;
    }

    private static Component text(String key, Object... arguments) {
        return Component.translatable("gui.requiem.marbas." + key, arguments);
    }

    private Component presetName() {
        return text("preset." + preset.name().toLowerCase(Locale.ROOT));
    }

    private Component groupName() {
        return text("group." + (group == null ? "all" : group.name().toLowerCase(Locale.ROOT)));
    }

    private static Component commandName(Command command) {
        return Component.translatable(command.key());
    }

    private void filterPalette() {
        String query = searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        palette = Arrays.stream(Command.values()).filter(command -> group == null || command.group == group)
                .filter(command -> command.example().toLowerCase(Locale.ROOT).contains(query)
                        || commandName(command).getString().toLowerCase(Locale.ROOT).contains(query))
                .toList();
        paletteOffset = Math.clamp(paletteOffset, 0, Math.max(0, palette.size() - rows));
    }

    private void updateSource(String value) {
        source = value;
        chain = HomunculusProgram.nodes(source);
        problem = HomunculusProgram.validate(source);
        if (selected >= chain.size())
            selected = chain.size() - 1;
        chainOffset = Math.clamp(chainOffset, 0, Math.max(0, chain.size() - rows));
        if (stepBox != null)
            refreshStep();
        updateButtons();
    }

    private void select(int index) {
        selected = Math.clamp(index, -1, chain.size() - 1);
        if (selected >= 0) {
            if (selected < chainOffset)
                chainOffset = selected;
            if (selected >= chainOffset + rows)
                chainOffset = selected - rows + 1;
        }
        refreshStep();
        updateButtons();
    }

    private void refreshStep() {
        stepBox.setEditable(selected >= 0);
        stepBox.setValue(selected < 0 ? "" : chain.get(selected));
    }

    private boolean hasStepDraft() {
        return selected >= 0 && !stepBox.getValue().trim().equals(chain.get(selected));
    }

    private void updateButtons() {
        if (saveButton == null)
            return;
        String draft = stepBox.getValue().trim();
        boolean validDraft = !draft.isEmpty() && !draft.contains(";");
        replaceButton.active = selected >= 0 && hasStepDraft() && validDraft
                && candidateLength(selected, draft) <= HomunculusProgram.MAX_LENGTH;
        upButton.active = selected > 0;
        downButton.active = selected >= 0 && selected + 1 < chain.size();
        duplicateButton.active = selected >= 0
                && source.length() + chain.get(selected).length() + 2 <= HomunculusProgram.MAX_LENGTH;
        removeButton.active = selected >= 0;
        undoButton.active = !undo.isEmpty();
        saveButton.active = hasStepDraft() ? replaceButton.active : problem == null || source.equals(original);
    }

    private int candidateLength(int index, String replacement) {
        List<String> nodes = new ArrayList<>(chain);
        nodes.set(index, replacement);
        return String.join("; ", nodes).length();
    }

    private void changeSource(String next, int index) {
        if (next.length() > HomunculusProgram.MAX_LENGTH)
            return;
        if (!next.equals(source)) {
            undo.add(source);
            sourceBox.setValue(next);
        }
        select(index);
    }

    private void editChain(List<String> nodes, int index) {
        changeSource(String.join("; ", nodes), index);
    }

    private void applyStep() {
        if (!replaceButton.active)
            return;
        List<String> nodes = new ArrayList<>(chain);
        nodes.set(selected, stepBox.getValue().trim());
        editChain(nodes, selected);
    }

    private boolean finishDraft() {
        if (!hasStepDraft())
            return true;
        if (!replaceButton.active)
            return false;
        applyStep();
        return true;
    }

    private void insert(Command command) {
        if (!finishDraft())
            return;
        List<String> nodes = new ArrayList<>(chain);
        int index = selected < 0 ? nodes.size() : selected + 1;
        nodes.add(index, insertionExample(command));
        editChain(nodes, index);
    }

    private String insertionExample(Command command) {
        if ((command == Command.GOTO || command == Command.STORE_AT) && minecraft.player != null) {
            var position = minecraft.player.blockPosition();
            return command.syntax + " " + position.getX() + " " + position.getY() + " " + position.getZ();
        }
        return command.example();
    }

    private void move(int offset) {
        if (!finishDraft() || selected < 0 || selected + offset < 0 || selected + offset >= chain.size())
            return;
        List<String> nodes = new ArrayList<>(chain);
        int destination = selected + offset;
        nodes.add(destination, nodes.remove(selected));
        editChain(nodes, destination);
    }

    private void duplicate() {
        if (!finishDraft() || selected < 0)
            return;
        List<String> nodes = new ArrayList<>(chain);
        nodes.add(selected + 1, nodes.get(selected));
        editChain(nodes, selected + 1);
    }

    private void remove() {
        if (selected < 0)
            return;
        List<String> nodes = new ArrayList<>(chain);
        nodes.remove(selected);
        editChain(nodes, Math.min(selected, nodes.size() - 1));
    }

    private void undo() {
        if (undo.isEmpty())
            return;
        sourceBox.setValue(undo.removeLast());
        select(selected);
    }

    private void save() {
        if (!finishDraft() || (problem != null && !source.equals(original)))
            return;
        RequiemNetworking.sendHomunculusBrain(entityId, source);
        onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0) {
                save();
                return true;
            }
            if (stepBox.isFocused() && hasStepDraft()) {
                applyStep();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && y >= listTop && y < listBottom && x >= left && x < left + panelWidth) {
            int row = (int) ((y - listTop) / ROW_HEIGHT);
            if (x < split - 4 && chainOffset + row < chain.size()) {
                if (finishDraft()) {
                    select(chainOffset + row);
                    setFocused(stepBox);
                    stepBox.moveCursorToEnd(false);
                }
                return true;
            }
            if (x >= split + 5 && paletteOffset + row < palette.size()) {
                insert(palette.get(paletteOffset + row));
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (y < listTop || y >= listBottom || x < left || x >= left + panelWidth || vertical == 0) {
            return super.mouseScrolled(x, y, horizontal, vertical);
        }
        int shift = vertical > 0 ? -2 : 2;
        if (x < split)
            chainOffset = Math.clamp(chainOffset + shift, 0, Math.max(0, chain.size() - rows));
        else
            paletteOffset = Math.clamp(paletteOffset + shift, 0, Math.max(0, palette.size() - rows));
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fillGradient(0, 0, width, height, 0xFA141724, 0xFA211923);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.fill(left, top + 21, left + panelWidth, top + 22, 0xFF6F5362);
        graphics.drawString(font, title, left, top + 6, GOLD, false);
        drawRight(graphics, text("characters", source.length(), HomunculusProgram.MAX_LENGTH), top + 6, MUTED);
        int chainWidth = split - left - 5;
        int paletteLeft = split + 5;
        int paletteWidth = left + panelWidth - paletteLeft;
        graphics.drawString(font, text("chain", chain.size()), left, top + 53, TEXT, false);
        drawRight(graphics, text("palette", palette.size()), top + 51, TEXT);

        Component hovered = null;
        for (int row = 0; row < rows; row++) {
            int y = listTop + row * ROW_HEIGHT;
            int step = chainOffset + row;
            if (step < chain.size()) {
                boolean over = mouseX >= left && mouseX < left + chainWidth && mouseY >= y && mouseY < y + ROW_HEIGHT;
                int accent = problem != null && problem.index() == step ? RED : step == selected ? GOLD : 0xFF627783;
                renderRow(graphics, left, y, chainWidth, (step + 1) + "  " + chain.get(step), accent,
                        over || step == selected);
                if (over)
                    hovered = Component.literal(chain.get(step));
            }
            int entry = paletteOffset + row;
            if (entry < palette.size()) {
                Command command = palette.get(entry);
                boolean over = mouseX >= paletteLeft && mouseX < paletteLeft + paletteWidth && mouseY >= y
                        && mouseY < y + ROW_HEIGHT;
                int accent = switch (command.group) {
                    case MOVEMENT -> 0xFF82B5C5;
                    case ITEMS -> 0xFF97BE9E;
                    case TARGETS -> 0xFFD9958D;
                    case SIGNALS -> 0xFFCEAE75;
                    case LOGIC -> 0xFFB9A2D4;
                };
                renderRow(graphics, paletteLeft, y, paletteWidth, commandName(command).getString(), accent, over);
                if (over)
                    hovered = Component.literal(insertionExample(command)).append("  ")
                            .append(Component.translatable(command.key() + ".help"));
            }
        }
        if (chain.isEmpty())
            graphics.drawString(font, text("empty"), left + 4, listTop + 5, MUTED, false);
        if (palette.isEmpty())
            graphics.drawString(font, text("no_results"), paletteLeft + 4, listTop + 5, MUTED, false);
        drawScrollbar(graphics, split - 4, chainOffset, chain.size());
        drawScrollbar(graphics, left + panelWidth - 2, paletteOffset, palette.size());

        Component status;
        int statusColor;
        if (hasStepDraft()) {
            status = replaceButton.active ? text("draft") : text("invalid_step");
            statusColor = replaceButton.active ? GOLD : RED;
        } else if (problem != null) {
            Component error = text("error." + problem.error().name().toLowerCase(Locale.ROOT));
            status = problem.index() < 0 ? error : text("step_error", problem.index() + 1, error);
            statusColor = RED;
        } else {
            status = chain.isEmpty() ? text("default_program") : text("valid");
            statusColor = GREEN;
        }
        graphics.drawWordWrap(font, status, left, listBottom + 53, panelWidth, statusColor);
        if (hovered != null)
            graphics.renderTooltip(font, font.split(hovered, Math.min(280, panelWidth)), mouseX, mouseY);
    }

    private void drawRight(GuiGraphics graphics, Component message, int y, int color) {
        graphics.drawString(font, message, left + panelWidth - font.width(message), y, color, false);
    }

    private void renderRow(GuiGraphics graphics, int x, int y, int w, String label, int accent, boolean highlight) {
        graphics.fill(x, y, x + w, y + ROW_HEIGHT - 2, highlight ? 0xFF3C3346 : 0xFF292633);
        graphics.fill(x, y, x + 2, y + ROW_HEIGHT - 2, accent);
        graphics.drawString(font, font.plainSubstrByWidth(label, w - 10), x + 6, y + 5, TEXT, false);
    }

    private void drawScrollbar(GuiGraphics graphics, int x, int offset, int total) {
        if (total <= rows)
            return;
        int height = listBottom - listTop - 2;
        int grip = Math.max(4, height * rows / total);
        int y = listTop + offset * (height - grip) / (total - rows);
        graphics.fill(x, listTop, x + 2, listTop + height, 0xFF392F43);
        graphics.fill(x, y, x + 2, y + grip, 0xFFB597BB);
    }
}
