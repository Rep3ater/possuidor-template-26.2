package ladysnake.requiem.client.locki;

import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/**
 * Client-side controller for a player trapped inside a Soul Reactor.
 * Locks the camera into first-person inside the reactor and moves it back and forth
 * with the bouncing soul while letting the player look around and open chat to escape.
 */
public final class SoulReactorTrapClientState {
    private static boolean trapped;
    private static double centerX;
    private static double centerY;
    private static double centerZ;
    private static boolean axisX = true;
    private static float prevSoulOffset;
    private static float soulOffset;
    private static float agitation;
    private static int soulCount;
    private static CameraType savedCameraType;

    private SoulReactorTrapClientState() {}

    public static void accept(RequiemNetworking.SoulReactorTrapPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (!payload.trapped()) {
            clear();
            return;
        }
        if (!trapped && mc.options != null) {
            savedCameraType = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
        trapped = true;
        centerX = payload.centerX();
        centerY = payload.centerY();
        centerZ = payload.centerZ();
        axisX = payload.axisX();
        prevSoulOffset = soulOffset;
        soulOffset = payload.soulOffset();
        agitation = payload.agitation();
        soulCount = payload.soulCount();
    }

    public static void clear() {
        trapped = false;
        prevSoulOffset = 0.0F;
        soulOffset = 0.0F;
        agitation = 0.0F;
        soulCount = 0;
        Minecraft mc = Minecraft.getInstance();
        if (savedCameraType != null && mc.options != null) {
            mc.options.setCameraType(savedCameraType);
            savedCameraType = null;
        }
    }

    public static boolean isTrapped() {
        return trapped;
    }

    public static Vec3 desiredCameraPos(float partialTick) {
        float interp = Mth.lerp(partialTick, prevSoulOffset, soulOffset);
        double dist = interp * 0.95D;
        return new Vec3(
            centerX + (axisX ? dist : 0.0D),
            centerY,
            centerZ + (axisX ? 0.0D : dist)
        );
    }

    public static void tick() {
        if (!trapped) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            clear();
            return;
        }
        if (mc.options != null && mc.options.getCameraType() != CameraType.FIRST_PERSON) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
    }

    public static void onRenderHand(RenderHandEvent event) {
        if (trapped) {
            event.setCanceled(true);
        }
    }

    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (trapped && mc.player != null && event.getEntity() == mc.player) {
            event.setCanceled(true);
        }
    }

    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!trapped) return;
        event.getInput().forwardImpulse = 0.0F;
        event.getInput().leftImpulse = 0.0F;
        event.getInput().up = false;
        event.getInput().down = false;
        event.getInput().left = false;
        event.getInput().right = false;
        event.getInput().jumping = false;
        event.getInput().shiftKeyDown = false;
    }

    public static void onKeyInput(InputEvent.Key event) {
        if (!trapped) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) return; // Allow typing in chat or pause screen
        if (mc.options != null && mc.options.keyTogglePerspective.matches(event.getKey(), event.getScanCode())) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
    }

    public static void onMouseButtonPre(InputEvent.MouseButton.Pre event) {
        if (!trapped) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null) {
            event.setCanceled(true);
        }
    }

    public static void renderHudOverlay(GuiGraphics graphics) {
        if (!trapped) return;
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        // Subtle smoky-teal containment vignette around screen borders
        int edgeColor = 0x55125A4D;
        graphics.fill(0, 0, w, 6, edgeColor);
        graphics.fill(0, h - 6, w, h, edgeColor);
        graphics.fill(0, 6, 6, h - 6, edgeColor);
        graphics.fill(w - 6, 6, w, h - 6, edgeColor);

        Minecraft mc = Minecraft.getInstance();
        String banner = String.format("§bSoul Reactor Containment §7| §eAgitation %.1fx §7| §aSouls: %d",
            1.0F + agitation, soulCount);
        graphics.drawCenteredString(mc.font, banner, w / 2, 14, 0xFFEAF7F3);
    }
}
