package ladysnake.requiem.client.gui;

import ladysnake.requiem.common.limiter.LimitedAbility;
import ladysnake.requiem.common.limiter.LimiterMenu;
import ladysnake.requiem.common.limiter.LimiterSettings;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class LimiterScreen extends AbstractContainerScreen<LimiterMenu> {
    private static final String PARAMS_TAB = "Parâmetros";
    private static final int MAX_VISIBLE_ROWS = 5;

    private final Map<LimitedAbility, Button> controls = new LinkedHashMap<>();
    private final List<LimiterSettings.IntParam> visibleParams = new ArrayList<>();
    private String activeTab = LimitedAbility.ROLES.getFirst();
    private int scrollOffset = 0;

    private LimiterScreen(LimiterMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 356;
        imageHeight = 230;
    }

    public static void register(RegisterMenuScreensEvent event) {
        event.register(LimiterMenu.TYPE.get(), LimiterScreen::new);
    }

    @Override
    protected void init() {
        super.init();
        buildControls();
    }

    private List<String> allTabs() {
        List<String> tabs = new ArrayList<>(LimitedAbility.ROLES);
        tabs.add(PARAMS_TAB);
        return tabs;
    }

    private List<LimitedAbility> abilitiesForTab(String tab) {
        return LimitedAbility.ALL.stream().filter(a -> a.role().equals(tab)).toList();
    }

    private int totalRowsInCurrentTab() {
        if (PARAMS_TAB.equals(activeTab)) {
            return LimiterSettings.IntParam.VALUES.length;
        }
        return abilitiesForTab(activeTab).size();
    }

    private int maxScroll() {
        return Math.max(0, totalRowsInCurrentTab() - MAX_VISIBLE_ROWS);
    }

    private void sendMenuClick(int buttonId) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, buttonId);
        }
    }

    private void buildControls() {
        clearWidgets();
        controls.clear();
        visibleParams.clear();
        scrollOffset = Mth.clamp(scrollOffset, 0, maxScroll());

        // 1. Top category tabs
        List<String> tabs = allTabs();
        int gap = 3;
        int usableWidth = imageWidth - 20;
        int tabWidth = (usableWidth - gap * (tabs.size() - 1)) / tabs.size();
        int tabX = leftPos + 10;
        for (String tab : tabs) {
            Button tabBtn = Button.builder(Component.literal(tab), widget -> {
                activeTab = tab;
                scrollOffset = 0;
                buildControls();
            }).bounds(tabX, topPos + 24, tabWidth, 18).build();
            tabBtn.active = !tab.equals(activeTab);
            addRenderableWidget(tabBtn);
            tabX += tabWidth + gap;
        }

        // 2. Scroll buttons if tab has more than MAX_VISIBLE_ROWS entries
        int maxScr = maxScroll();
        if (maxScr > 0) {
            Button upBtn = Button.builder(Component.literal("▲"), b -> {
                scrollOffset = Math.max(0, scrollOffset - 1);
                buildControls();
            }).bounds(leftPos + imageWidth - 22, topPos + 48, 14, 18).build();
            upBtn.active = scrollOffset > 0;
            addRenderableWidget(upBtn);

            Button downBtn = Button.builder(Component.literal("▼"), b -> {
                scrollOffset = Math.min(maxScroll(), scrollOffset + 1);
                buildControls();
            }).bounds(leftPos + imageWidth - 22, topPos + 160, 14, 18).build();
            downBtn.active = scrollOffset < maxScr;
            addRenderableWidget(downBtn);
        }

        int controlRight = maxScr > 0 ? (leftPos + imageWidth - 26) : (leftPos + imageWidth - 10);

        // 3. Rows for active tab
        if (PARAMS_TAB.equals(activeTab)) {
            LimiterSettings.IntParam[] allParams = LimiterSettings.IntParam.VALUES;
            int end = Math.min(allParams.length, scrollOffset + MAX_VISIBLE_ROWS);
            for (int i = scrollOffset; i < end; i++) {
                LimiterSettings.IntParam param = allParams[i];
                int rowIdx = visibleParams.size();
                int y = rowY(rowIdx);
                visibleParams.add(param);

                if ("bool".equals(param.unit())) {
                    addRenderableWidget(Button.builder(Component.empty(), b ->
                        sendMenuClick(LimiterMenu.paramButtonId(param, true))
                    ).bounds(controlRight - 86, y + 2, 86, 20).build());
                } else {
                    addRenderableWidget(Button.builder(Component.literal("-"), b ->
                        sendMenuClick(LimiterMenu.paramButtonId(param, false))
                    ).bounds(controlRight - 104, y + 2, 20, 20).build());

                    addRenderableWidget(Button.builder(Component.literal("+"), b ->
                        sendMenuClick(LimiterMenu.paramButtonId(param, true))
                    ).bounds(controlRight - 20, y + 2, 20, 20).build());
                }
            }
        } else {
            List<LimitedAbility> list = abilitiesForTab(activeTab);
            int end = Math.min(list.size(), scrollOffset + MAX_VISIBLE_ROWS);
            for (int i = scrollOffset; i < end; i++) {
                LimitedAbility ability = list.get(i);
                int y = rowY(controls.size());
                Button button = addRenderableWidget(Button.builder(Component.empty(), widget -> {
                    LimiterMenu.State state = menu.state(ability);
                    if (state == LimiterMenu.State.LOCKED || state == LimiterMenu.State.ENABLED) {
                        sendMenuClick(LimiterMenu.buttonId(ability, state == LimiterMenu.State.LOCKED));
                    }
                }).bounds(controlRight - 84, y + 2, 84, 20).build());
                controls.put(ability, button);
            }
        }

        // 4. Footer bulk & utility actions
        int footerY = topPos + imageHeight - 28;
        int roleIdx = LimitedAbility.ROLES.indexOf(activeTab);
        if (roleIdx >= 0) {
            addRenderableWidget(Button.builder(Component.literal("Liberar Aba"),
                b -> sendMenuClick(LimiterMenu.roleBulkButtonId(roleIdx, true)))
                .bounds(leftPos + 10, footerY, 68, 18).build());
            addRenderableWidget(Button.builder(Component.literal("Bloquear Aba"),
                b -> sendMenuClick(LimiterMenu.roleBulkButtonId(roleIdx, false)))
                .bounds(leftPos + 81, footerY, 72, 18).build());
        }
        addRenderableWidget(Button.builder(Component.literal("Liberar Tudo"),
            b -> sendMenuClick(LimiterMenu.BUTTON_ENABLE_ALL))
            .bounds(leftPos + 156, footerY, 68, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Padrão"),
            b -> sendMenuClick(LimiterMenu.BUTTON_RESET_DEFAULTS))
            .bounds(leftPos + 227, footerY, 52, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), widget -> onClose())
            .bounds(leftPos + 282, footerY, 64, 18).build());

        refreshControls();
    }

    private int rowY(int visibleIndex) {
        return topPos + 48 + 26 * visibleIndex;
    }

    private void refreshControls() {
        controls.forEach((ability, button) -> {
            LimiterMenu.State state = menu.state(ability);
            button.active = state == LimiterMenu.State.ENABLED || state == LimiterMenu.State.LOCKED;
            button.setMessage(Component.literal(switch (state) {
                case ENABLED -> "§aLiberado";
                case LOCKED -> "§cBloqueado";
                case UNAVAILABLE -> "§7Mod ausente";
                case LOADING -> "§eCarregando";
            }));
        });

        if (PARAMS_TAB.equals(activeTab)) {
            // Update any boolean toggle buttons in the parameters view
            int widgetCursor = 0;
            for (var child : renderables) {
                if (child instanceof Button btn && btn.getWidth() == 86 && widgetCursor < visibleParams.size()) {
                    for (LimiterSettings.IntParam p : visibleParams) {
                        if ("bool".equals(p.unit()) && btn.getY() == rowY(visibleParams.indexOf(p)) + 2) {
                            int v = menu.paramValue(p);
                            btn.setMessage(Component.literal(v != 0 ? "§eExigir Cargo" : "§aLivre"));
                        }
                    }
                }
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int maxScr = maxScroll();
        if (maxScr > 0) {
            int next = Mth.clamp(scrollOffset - (int) Math.signum(scrollY), 0, maxScr);
            if (next != scrollOffset) {
                scrollOffset = next;
                buildControls();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        refreshControls();
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xF21B1621);
        graphics.renderOutline(leftPos, topPos, imageWidth, imageHeight, 0xFF9C7AA8);
        graphics.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 1, topPos + 21, 0xFF2B2233);
        graphics.fill(leftPos + 10, topPos + 45, leftPos + imageWidth - 10, topPos + 46, 0xFF52445A);
        graphics.fill(leftPos + 10, topPos + imageHeight - 33, leftPos + imageWidth - 10, topPos + imageHeight - 32, 0xFF52445A);

        int rows = PARAMS_TAB.equals(activeTab) ? visibleParams.size() : controls.size();
        int rightEdge = maxScroll() > 0 ? (leftPos + imageWidth - 26) : (leftPos + imageWidth - 10);
        for (int i = 0; i < rows; i++) {
            int ry = rowY(i);
            graphics.fill(leftPos + 10, ry, rightEdge, ry + 24, (i % 2 == 0) ? 0x552A2333 : 0x33241D2C);
        }

        if (maxScroll() > 0) {
            int trackX = leftPos + imageWidth - 17;
            int trackTop = topPos + 68;
            int trackHeight = 90;
            graphics.fill(trackX, trackTop, trackX + 4, trackTop + trackHeight, 0xFF332A3B);
            int thumbH = Math.max(14, trackHeight * MAX_VISIBLE_ROWS / Math.max(1, totalRowsInCurrentTab()));
            int thumbY = trackTop + (trackHeight - thumbH) * scrollOffset / Math.max(1, maxScroll());
            graphics.fill(trackX, thumbY, trackX + 4, thumbY + thumbH, 0xFFB892C6);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, 10, 7, 0xFFF4E4D0, false);

        int enabledCount = 0;
        int availableCount = 0;
        for (LimitedAbility a : LimitedAbility.ALL) {
            LimiterMenu.State st = menu.state(a);
            if (st != LimiterMenu.State.UNAVAILABLE) {
                availableCount++;
                if (st == LimiterMenu.State.ENABLED) enabledCount++;
            }
        }
        String summary = enabledCount + "/" + availableCount + " ativos";
        graphics.drawString(font, summary, imageWidth - 12 - font.width(summary), 7, 0xFFD7B693, false);

        if (PARAMS_TAB.equals(activeTab)) {
            int controlRight = maxScroll() > 0 ? (imageWidth - 26) : (imageWidth - 10);
            for (int i = 0; i < visibleParams.size(); i++) {
                LimiterSettings.IntParam param = visibleParams.get(i);
                int y = rowY(i) - topPos;
                graphics.drawString(font, "Ajuste Global", 14, y + 3, 0xFFD7B693, false);
                graphics.drawString(font, param.label(), 14, y + 13, 0xFFF5ECF7, false);

                if (!"bool".equals(param.unit())) {
                    String formatted = param.formatValue(menu.paramValue(param));
                    int centerX = controlRight - 62;
                    graphics.drawString(font, formatted, centerX - font.width(formatted) / 2, y + 8, 0xFFFFDF88, false);
                }
            }
        } else {
            int index = 0;
            for (LimitedAbility ability : controls.keySet()) {
                int y = rowY(index++) - topPos;
                graphics.drawString(font, ability.modName(), 14, y + 3, 0xFFD7B693, false);
                graphics.drawString(font, ability.label(), 14, y + 13, 0xFFF5ECF7, false);
            }
        }
    }
}
