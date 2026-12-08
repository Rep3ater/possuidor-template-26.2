package ladysnake.requiem.client.locki;

import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Adds Phenex's "Abrir o Chat" ("Open Chat") button and inline chat input bar directly onto
 * Minecraft's {@link DeathScreen} so a dead Phenex can type {@code renascer} to resurrect
 * 2,000 blocks away in any direction.
 */
public final class PhenexDeathClient {
    private static boolean deathChatAllowed;
    private static boolean chatBarOpen;
    private static EditBox chatInput;
    private static Button sendButton;

    private PhenexDeathClient() {}

    public static void setDeathAccess(boolean allowed) {
        deathChatAllowed = allowed;
        if (!allowed) {
            chatBarOpen = false;
            chatInput = null;
            sendButton = null;
        }
    }

    public static boolean shouldKeepDeathScreen(LocalPlayer player) {
        return player != null && deathChatAllowed;
    }

    public static void clear() {
        setDeathAccess(false);
    }

    public static void onDeathScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof DeathScreen screen)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !deathChatAllowed) return;

        chatBarOpen = false;
        int btnWidth = 200;
        int btnX = screen.width / 2 - btnWidth / 2;
        int btnY = Math.min(screen.height - 54, screen.height / 4 + 120);

        Button openChatBtn = Button.builder(
            Component.translatable("requiem.phenex.open_death_chat"),
            b -> toggleChatBar(screen, true)
        ).bounds(btnX, btnY, btnWidth, 20).build();
        event.addListener(openChatBtn);

        chatInput = new EditBox(
            mc.font,
            6,
            screen.height - 22,
            Math.max(80, screen.width - 78),
            16,
            Component.translatable("requiem.phenex.death_chat_placeholder")
        );
        chatInput.setMaxLength(256);
        chatInput.setHint(Component.translatable("requiem.phenex.death_chat_placeholder"));
        chatInput.setVisible(false);
        event.addListener(chatInput);

        sendButton = Button.builder(
            Component.translatable("requiem.phenex.send_death_chat"),
            b -> submitDeathChat()
        ).bounds(screen.width - 68, screen.height - 24, 62, 20).build();
        sendButton.visible = false;
        event.addListener(sendButton);
    }

    private static void toggleChatBar(DeathScreen screen, boolean open) {
        chatBarOpen = open;
        if (chatInput != null) {
            chatInput.setVisible(open);
            chatInput.setFocused(open);
            if (open) {
                screen.setFocused(chatInput);
                // Re-apply focus on next client task because ContainerEventHandler.mouseClicked
                // overwrites focused element with the clicked Button after onPress() returns.
                Minecraft.getInstance().tell(() -> {
                    if (chatBarOpen && chatInput != null && Minecraft.getInstance().screen == screen) {
                        screen.setFocused(chatInput);
                        chatInput.setFocused(true);
                    }
                });
            }
        }
        if (sendButton != null) {
            sendButton.visible = open;
        }
    }

    private static void submitDeathChat() {
        if (chatInput == null) return;
        String text = chatInput.getValue().trim();
        if (!text.isEmpty()) {
            PacketDistributor.sendToServer(new RequiemNetworking.PhenexDeathChatPayload(text));
        }
        chatInput.setValue("");
        chatBarOpen = false;
        chatInput.setVisible(false);
        chatInput.setFocused(false);
        if (sendButton != null) {
            sendButton.visible = false;
        }
    }

    public static void onDeathScreenRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof DeathScreen screen) || !deathChatAllowed || !chatBarOpen) return;
        GuiGraphics g = event.getGuiGraphics();
        g.fill(2, screen.height - 28, screen.width - 2, screen.height - 2, 0xF0120808);
        g.renderOutline(2, screen.height - 28, screen.width - 4, 26, 0xFFFF7F2A);
        if (chatInput != null) {
            chatInput.render(g, event.getMouseX(), event.getMouseY(), event.getPartialTick());
        }
        if (sendButton != null) {
            sendButton.render(g, event.getMouseX(), event.getMouseY(), event.getPartialTick());
        }
    }

    public static void onDeathScreenKeyPressed(ScreenEvent.KeyPressed.Pre event) {
        if (!(event.getScreen() instanceof DeathScreen screen) || !deathChatAllowed) return;
        int key = event.getKeyCode();
        if (chatBarOpen && chatInput != null) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                submitDeathChat();
                event.setCanceled(true);
                return;
            }
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                toggleChatBar(screen, false);
                event.setCanceled(true);
                return;
            }
            screen.setFocused(chatInput);
            chatInput.setFocused(true);
            if (chatInput.keyPressed(key, event.getScanCode(), event.getModifiers())) {
                event.setCanceled(true);
            }
        } else if (Minecraft.getInstance().options.keyChat.matches(key, event.getScanCode())) {
            toggleChatBar(screen, true);
            event.setCanceled(true);
        }
    }

    public static void onDeathScreenCharTyped(ScreenEvent.CharacterTyped.Pre event) {
        if (!(event.getScreen() instanceof DeathScreen screen) || !deathChatAllowed) return;
        if (chatBarOpen && chatInput != null) {
            screen.setFocused(chatInput);
            chatInput.setFocused(true);
            if (chatInput.charTyped(event.getCodePoint(), event.getModifiers())) {
                event.setCanceled(true);
            }
        }
    }
}
