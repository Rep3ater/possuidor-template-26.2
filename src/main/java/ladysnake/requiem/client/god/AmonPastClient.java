package ladysnake.requiem.client.god;

import com.mojang.blaze3d.vertex.PoseStack;
import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.network.RequiemNetworking.AmonPastAction;
import ladysnake.requiem.common.network.RequiemNetworking.AmonPastInputPayload;
import ladysnake.requiem.common.network.RequiemNetworking.AmonPastTimelinePayload;
import ladysnake.requiem.common.network.RequiemNetworking.AmonPastPlayerTrace;
import ladysnake.requiem.common.network.RequiemNetworking.AmonPastTracesPayload;
import ladysnake.requiem.common.network.RequiemNetworking.AmonPastVisualPayload;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/** The Past orbit camera, red observer fusion, and timeline controls. */
public final class AmonPastClient {
    private static final ResourceLocation PIXELS = Requiem.id("textures/entity/amon_past_pixels.png");
    private static final RenderType PIXEL_LAYER = RenderType.entityCutoutNoCullZOffset(PIXELS);
    private static final DustParticleOptions RED_DUST = new DustParticleOptions(new Vector3f(1.0F, 0.06F, 0.13F), 0.75F);
    private static final int FUSION_TICKS = 28;
    private static final Map<Integer, Integer> FUSIONS = new HashMap<>();
    private static int visualTick;
    private static boolean playingBack;
    private static boolean deathAccess;
    private static TimelineScreen timeline;
    private static CameraType previousCameraType;

    private AmonPastClient() { }

    public static void acceptVisual(AmonPastVisualPayload payload) {
        if (payload.active()) FUSIONS.putIfAbsent(payload.entityId(), visualTick);
        else FUSIONS.remove(payload.entityId());
    }

    public static void acceptTimeline(AmonPastTimelinePayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (payload.open()) {
            if (minecraft.player == null) return;
            if (previousCameraType == null) previousCameraType = minecraft.options.getCameraType();
            minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            timeline = new TimelineScreen(payload.sessionId(), payload.maxTicks(), minecraft.player.getYRot(), payload.cursorTicks());
            minecraft.setScreen(timeline);
        } else if (timeline != null && timeline.sessionId == payload.sessionId()) {
            timeline.cursor = payload.cursorTicks();
            if (payload.maxTicks() == 0) close(minecraft);
        }
    }

    public static void acceptTraces(AmonPastTracesPayload payload) {
        if (timeline == null || timeline.sessionId != payload.sessionId()) return;
        Map<Integer, PlayerTrace> updated = new HashMap<>();
        for (AmonPastPlayerTrace player : payload.players()) {
            PlayerTrace previous = timeline.traces.get(player.entityId());
            Vec3 start = previous == null ? player.position() : previous.position(visualTick);
            updated.put(player.entityId(), new PlayerTrace(start, player.position(), player.yaw(), player.alive(), visualTick));
        }
        timeline.traces = updated;
        var player = Minecraft.getInstance().player;
        timeline.otherDimension = player != null && !updated.containsKey(player.getId());
    }

    public static void setDeathAccess(boolean allowed) {
        deathAccess = allowed;
    }

    public static void addDeathButton(ScreenEvent.Init.Post event) {
        if (!deathAccess || !(event.getScreen() instanceof DeathScreen screen)) return;
        event.addListener(new TimelineScreen.TimelineButton(screen.width / 2 - 56, screen.height - 30, true,
            Component.translatable("requiem.amon_past.death_button"), button ->
                PacketDistributor.sendToServer(new AmonPastInputPayload(0, 0, AmonPastAction.OPEN_FROM_DEATH))));
    }

    public static void setPlayback(boolean active) {
        playingBack = active;
    }

    public static boolean isPlayingBack() {
        return playingBack;
    }

    public static boolean isTimelineOpen() {
        return timeline != null && Minecraft.getInstance().screen == timeline;
    }

    public static void revive() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            minecraft.player.deathTime = 0;
            ((ladysnake.requiem.mixin.common.AmonPastLivingAccessor) minecraft.player).requiem$setPastDead(false);
        }
        if (minecraft.screen instanceof DeathScreen) minecraft.setScreen(null);
    }

    public static void clear() {
        close(Minecraft.getInstance());
        FUSIONS.clear();
        playingBack = false;
        deathAccess = false;
        visualTick = 0;
    }

    private static void close(Minecraft minecraft) {
        TimelineScreen old = timeline;
        timeline = null;
        if (previousCameraType != null) {
            minecraft.options.setCameraType(previousCameraType);
            previousCameraType = null;
        }
        if (old != null && minecraft.screen == old) minecraft.setScreen(null);
    }

    public static void tick(Minecraft minecraft) {
        visualTick++;
        if (minecraft.level == null) return;
        for (var fusion : FUSIONS.entrySet()) {
            int age = visualTick - fusion.getValue();
            Entity entity = minecraft.level.getEntity(fusion.getKey());
            if (!(entity instanceof AbstractClientPlayer player)) continue;
            if (age < FUSION_TICKS || (visualTick + player.getId()) % 6 == 0) {
                double angle = visualTick * 0.48 + player.getId();
                double radius = age < FUSION_TICKS ? Mth.lerp(age / (double) FUSION_TICKS, 1.5, 0.34) : 0.4;
                minecraft.level.addParticle(RED_DUST, player.getX() + Math.cos(angle) * radius,
                    player.getY() + 0.8 + Math.sin(angle * 0.9) * 0.65, player.getZ() + Math.sin(angle) * radius,
                    -Math.cos(angle) * 0.09, 0.025, -Math.sin(angle) * 0.09);
            }
        }
    }

    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
                renderer.addLayer(new PixelLayer(renderer));
            }
        }
    }

    private static final class PixelLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        PixelLayer(PlayerRenderer parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                float limbSwing, float limbAmount, float partialTick, float age, float yaw, float pitch) {
            Integer start = FUSIONS.get(player.getId());
            if (start == null || visualTick - start < FUSION_TICKS / 2 || player.isInvisible()) return;
            getParentModel().renderToBuffer(pose, buffers.getBuffer(PIXEL_LAYER), Math.max(light, 0x00A000A0),
                OverlayTexture.NO_OVERLAY, -1);
        }
    }

    public static void renderFusion(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || (timeline == null && FUSIONS.isEmpty())) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (timeline != null) {
            for (PlayerTrace trace : timeline.traces.values()) {
                if (trace.alive()) {
                    AmonPresentObserver.renderCloud(minecraft, event, trace.position(visualTick + partial),
                        trace.yaw() * Mth.DEG_TO_RAD, 0, 0, AmonPresentObserver.Palette.RED, visualTick + partial);
                }
            }
        }
        for (var fusion : FUSIONS.entrySet()) {
            float age = visualTick - fusion.getValue() + partial;
            if (age >= FUSION_TICKS || age < 0) continue;
            if (!(minecraft.level.getEntity(fusion.getKey()) instanceof AbstractClientPlayer player)) continue;
            float fraction = age / FUSION_TICKS;
            float ease = fraction * fraction * (3.0F - 2.0F * fraction);
            double angle = player.getYRot() * Mth.DEG_TO_RAD + fraction * Math.PI;
            double radius = 2.2 * (1.0 - ease);
            Vec3 world = player.getPosition(partial).add(Math.cos(angle) * radius, (1.0 - ease) * 0.18, Math.sin(angle) * radius);
            AmonPresentObserver.renderCloud(minecraft, event, world, (float) (angle + Math.PI / 2),
                (1.0F - ease) * 0.14F, player.isCrouching() ? -0.17F : 0.0F, AmonPresentObserver.Palette.RED, age);
        }
    }

    public static CameraPose camera(Entity cameraEntity, float partialTick) {
        TimelineScreen active = timeline;
        Minecraft minecraft = Minecraft.getInstance();
        if (active == null || minecraft.screen != active || minecraft.player != cameraEntity || minecraft.level == null) return null;
        PlayerTrace trace = active.traces.get(cameraEntity.getId());
        Vec3 anchor = trace == null ? active.lastCameraAnchor : trace.position(visualTick + partialTick);
        if (anchor == null) anchor = cameraEntity.getPosition(partialTick);
        active.lastCameraAnchor = anchor;
        Vec3 aim = anchor.add(0, 1.25, 0);
        double age = (System.nanoTime() - active.started) / 1_000_000_000.0;
        double angle = Math.toRadians(active.initialYaw) + age * 0.18 + active.pan;
        Vec3 desired = aim.add(Math.sin(angle) * 7.1, 3.25, -Math.cos(angle) * 7.1);
        var obstruction = minecraft.level.clip(new ClipContext(aim, desired, ClipContext.Block.VISUAL,
            ClipContext.Fluid.NONE, cameraEntity));
        Vec3 position = obstruction.getType() == HitResult.Type.MISS ? desired
            : obstruction.getLocation().subtract(desired.subtract(aim).normalize().scale(0.25));
        Vec3 view = aim.subtract(position);
        return new CameraPose(position, (float) Math.toDegrees(Mth.atan2(-view.x, view.z)),
            (float) -Math.toDegrees(Mth.atan2(view.y, view.horizontalDistance())));
    }

    public static void widenFov(ViewportEvent.ComputeFov event) {
        if (isTimelineOpen()) event.setFOV(85.0);
    }

    private record PlayerTrace(Vec3 start, Vec3 end, float yaw, boolean alive, int tick) {
        Vec3 position(float time) {
            return start.lerp(end, Mth.clamp((time - tick) / 2, 0, 1));
        }
    }

    public record CameraPose(Vec3 position, float yaw, float pitch) { }

    private static final class TimelineScreen extends Screen {
        private final int sessionId;
        private final int maxTicks;
        private final float initialYaw;
        private final long started = System.nanoTime();
        private int cursor;
        private Map<Integer, PlayerTrace> traces = Map.of();
        private int selection;
        private int sentSelection;
        private boolean finishing;
        private boolean applying;
        private boolean otherDimension;
        private Vec3 lastCameraAnchor;
        private double pan;
        private TimelineSlider slider;
        private Button apply;
        private Button cancel;

        TimelineScreen(int sessionId, int maxTicks, float initialYaw, int initialSelection) {
            super(Component.translatable("requiem.amon_past.title"));
            this.sessionId = sessionId;
            this.maxTicks = maxTicks;
            this.initialYaw = initialYaw;
            this.selection = initialSelection;
            this.sentSelection = initialSelection;
        }

        @Override
        protected void init() {
            int trackWidth = Math.min(420, width - 32);
            slider = addRenderableWidget(new TimelineSlider((width - trackWidth) / 2, height - 56, trackWidth));
            apply = addRenderableWidget(new TimelineButton(width / 2 + 4, height - 25, true,
                Component.translatable("requiem.amon_past.apply"), button -> {
                    applying = true;
                    finish(AmonPastAction.APPLY);
                }));
            cancel = addRenderableWidget(new TimelineButton(width / 2 - 116, height - 25, false,
                Component.translatable("gui.cancel"), button -> onClose()));
            refreshControls();
        }

        @Override
        public void tick() {
            if (!finishing && sentSelection != selection) {
                sentSelection = selection;
                send(AmonPastAction.SEEK, selection);
            }
            refreshControls();
        }

        private void refreshControls() {
            if (slider != null) slider.active = !finishing;
            if (apply != null) apply.active = !finishing && selection > 0;
            if (cancel != null) cancel.active = !finishing || applying;
        }

        private void finish(AmonPastAction action) {
            finishing = true;
            refreshControls();
            send(action, action == AmonPastAction.CANCEL ? 0 : selection);
        }

        private void send(AmonPastAction action, int ticks) {
            PacketDistributor.sendToServer(new AmonPastInputPayload(sessionId, ticks, action));
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        @Override
        public void onClose() {
            if (finishing && !applying) return;
            applying = false;
            finish(AmonPastAction.CANCEL);
        }

        @Override
        public void removed() {
            if (timeline == this && Minecraft.getInstance().getConnection() != null) send(AmonPastAction.CANCEL, 0);
        }

        @Override
        public boolean mouseClicked(double x, double y, int button) {
            return button == 1 || super.mouseClicked(x, y, button);
        }

        @Override
        public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
            if (button == 1) {
                pan += dx * 0.012;
                return true;
            }
            return super.mouseDragged(x, y, button, dx, dy);
        }

        @Override
        public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            graphics.fill(0, 0, width, 5, 0xf20a0709);
            graphics.fillGradient(0, 5, width, 44, 0xc512080d, 0x0012080d);
            graphics.fillGradient(0, height - 122, width, height - 88, 0x0012080d, 0xb512080d);
            graphics.fillGradient(0, height - 88, width, height, 0xb512080d, 0xff0a0709);
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            super.render(graphics, mouseX, mouseY, partialTick);
            int left = slider.getX() + 4;
            int right = slider.getX() + slider.getWidth() - 4;
            hourglass(graphics, left, height - 79, 0xffff879f);
            graphics.drawString(font, title, left + 16, height - 78, 0xffffc2c8);
            Component readout = selection == 0 ? Component.translatable("requiem.amon_past.now")
                : Component.literal("-" + formatTime(selection));
            graphics.drawString(font, readout, right - font.width(readout), height - 78, 0xffffecee);
            graphics.drawString(font, "-" + formatTime(maxTicks), left, height - 40, 0xffd1aab1);
            Component now = Component.translatable("requiem.amon_past.now");
            graphics.drawString(font, now, right - font.width(now), height - 40, 0xffd1aab1);
            Component status = finishing
                ? Component.translatable(applying ? "requiem.amon_past.applying" : "requiem.amon_past.cancelling")
                : Component.translatable(otherDimension ? "requiem.amon_past.other_dimension"
                    : "requiem.amon_past.orbit_short");
            graphics.drawCenteredString(font, status, width / 2, height - 65, 0xffcda5ae);
        }

        private class TimelineSlider extends AbstractSliderButton {
            TimelineSlider(int x, int y, int width) {
                super(x, y, width, 15, Component.empty(), 1.0 - selection / (double) maxTicks);
                updateMessage();
            }

            @Override
            public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                int left = getX() + 4;
                int right = getX() + getWidth() - 4;
                int center = getY() + getHeight() / 2;
                int preview = right - Math.round((right - left) * cursor / (float) maxTicks);
                int target = left + (int) Math.round((right - left) * value);
                graphics.fill(left, center - 1, right + 1, center + 2, 0xff58343e);
                graphics.fill(preview, center - 1, right + 1, center + 2, 0xffea4e65);
                int interval = maxTicks >= 1200 ? 300 : maxTicks >= 400 ? 100 : maxTicks >= 100 ? 20 : 10;
                for (int ticks = 0; ticks <= maxTicks; ticks += interval) {
                    int mark = right - Math.round((right - left) * ticks / (float) maxTicks);
                    graphics.fill(mark, center + 3, mark + 1, center + 6, 0xffbf929d);
                }
                graphics.fill(preview, center - 4, preview + 1, center + 5, 0xfffa7586);
                int color = isHoveredOrFocused() ? 0xfffff0f2 : 0xffffa5b2;
                for (int row = -4; row <= 4; row++) {
                    int span = 4 - Math.abs(row);
                    graphics.fill(target - span, center + row, target + span + 1, center + row + 1, color);
                }
            }

            @Override
            protected void updateMessage() {
                setMessage(selection == 0 ? Component.translatable("requiem.amon_past.now")
                    : Component.translatable("requiem.amon_past.ago", formatTime(selection)));
            }

            @Override
            protected void applyValue() {
                selection = Mth.floor((1.0 - value) * maxTicks + 0.5);
            }
        }

        private static class TimelineButton extends Button {
            private final boolean primary;

            TimelineButton(int x, int y, boolean primary, Component message, OnPress press) {
                super(x, y, 112, 19, message, press, DEFAULT_NARRATION);
                this.primary = primary;
            }

            @Override
            protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                int x = getX();
                int y = getY();
                boolean focused = active && isHoveredOrFocused();
                int fill = primary ? (focused ? 0xffcf3551 : 0xff96243b) : 0xff21171b;
                graphics.fill(x, y, x + width, y + height, active ? fill : 0xff2c2025);
                graphics.renderOutline(x, y, width, height, focused ? 0xffffb4c0 : 0xff6d3c48);
                int accent = active ? 0xffffe7eb : 0xffb68e97;
                int iconX = x + 9;
                int iconY = y + 5;
                if (primary) {
                    for (int column = 0; column < 5; column++) {
                        graphics.fill(iconX + column, iconY + 4 - column, iconX + column + 1, iconY + 5 + column, accent);
                        graphics.fill(iconX + 6 + column, iconY + 4 - column, iconX + 7 + column, iconY + 5 + column, accent);
                    }
                } else {
                    for (int pixel = 0; pixel < 7; pixel++) {
                        graphics.fill(iconX + pixel, iconY + 1 + pixel, iconX + pixel + 1, iconY + 2 + pixel, accent);
                        graphics.fill(iconX + pixel, iconY + 7 - pixel, iconX + pixel + 1, iconY + 8 - pixel, accent);
                    }
                }
                graphics.drawCenteredString(Minecraft.getInstance().font, getMessage(), x + width / 2 + 8, y + 6, accent);
            }
        }

        private static void hourglass(GuiGraphics graphics, int x, int y, int color) {
            graphics.fill(x, y, x + 9, y + 1, color);
            graphics.fill(x, y + 9, x + 9, y + 10, color);
            for (int row = 1; row < 9; row++) {
                int inset = Math.min(row - 1, 8 - row);
                graphics.fill(x + inset, y + row, x + inset + 1, y + row + 1, color);
                graphics.fill(x + 8 - inset, y + row, x + 9 - inset, y + row + 1, color);
            }
            graphics.fill(x + 3, y + 7, x + 6, y + 9, color);
        }

        private static String formatTime(int ticks) {
            int seconds = ticks / 20;
            int tenths = ticks % 20 / 2;
            return "%d:%02d.%d".formatted(seconds / 60, seconds % 60, tenths);
        }
    }
}
