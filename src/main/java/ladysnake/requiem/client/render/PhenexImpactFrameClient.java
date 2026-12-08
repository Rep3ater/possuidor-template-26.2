package ladysnake.requiem.client.render;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.io.IOException;

/**
 * Client-side anime impact frame post-shader + snappy FOV/camera punch for Phenex's soul & whip strikes.
 */
public final class PhenexImpactFrameClient {
    public static final int STYLE_SLASH_FLASH = 0;
    public static final int STYLE_BLACK_FLASH = 1;
    public static final int STYLE_NOVA_BLAST = 2;
    public static final int STYLE_WHIP_CRACK = 3;

    private static final ResourceLocation EFFECT = Requiem.id("shaders/post/phenex_impact.json");

    private static PostChain filter;
    private static TextureTarget depthCopy;
    private static boolean loadFailed;
    private static int width;
    private static int height;

    private static int remainingTicks;
    private static int totalTicks;
    private static int elapsedTicks;
    private static int tintRgb = 0x4CE4FF;
    private static int style;
    private static float intensity;
    private static float shakeSeed;

    private PhenexImpactFrameClient() {}

    public static void accept(RequiemNetworking.PhenexImpactFramePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        double distScale = 1.0D;
        if (mc.player != null) {
            double dist = mc.player.position().distanceTo(new Vec3(payload.x(), payload.y(), payload.z()));
            if (dist > 28.0D) {
                return;
            }
            distScale = Mth.clamp(1.0D - (dist / 32.0D) * 0.65D, 0.35D, 1.0D);
        }
        float scaledIntensity = (float) Mth.clamp(payload.intensity() * distScale, 0.25D, 1.35D);
        int ticks = Math.max(1, Math.min(8, payload.durationTicks()));
        if (remainingTicks > 0 && scaledIntensity < intensity * 0.85F) {
            // Do not let a tiny background spark override a bigger active climax frame
            return;
        }
        remainingTicks = ticks;
        totalTicks = ticks;
        elapsedTicks = 0;
        tintRgb = payload.tintRgb() & 0xFFFFFF;
        style = payload.style();
        intensity = scaledIntensity;
        shakeSeed = mc.level != null ? (mc.level.getGameTime() % 1000L) * 0.37F : 1.7F;
    }

    public static void tick(Minecraft mc) {
        if (mc.isPaused()) return;
        if (remainingTicks > 0) {
            remainingTicks--;
            elapsedTicks++;
        }
    }

    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (remainingTicks <= 0 || totalTicks <= 0) return;

        Minecraft mc = Minecraft.getInstance();
        if (!prepareFilter(mc)) return;

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float progress = Mth.clamp((elapsedTicks + partial) / (float) totalTicks, 0.0F, 1.0F);
        // Sub-tick high-contrast black/white polarity alternation for authentic anime impact frames
        int subFrame = (int) Math.floor((elapsedTicks + partial) * 2.0F);
        float invert = (subFrame % 2 == 0) ? 1.0F : 0.0F;

        float r = ((tintRgb >> 16) & 0xFF) / 255.0F;
        float g = ((tintRgb >> 8) & 0xFF) / 255.0F;
        float b = (tintRgb & 0xFF) / 255.0F;

        filter.setUniform("TintR", r);
        filter.setUniform("TintG", g);
        filter.setUniform("TintB", b);
        filter.setUniform("Phase", progress);
        filter.setUniform("Invert", invert);
        filter.setUniform("Intensity", intensity);
        filter.setUniform("Style", (float) style);

        var target = mc.getMainRenderTarget();
        if (depthCopy == null) {
            depthCopy = new TextureTarget(width, height, true, Minecraft.ON_OSX);
        } else if (depthCopy.width != width || depthCopy.height != height) {
            depthCopy.resize(width, height, Minecraft.ON_OSX);
        }
        depthCopy.copyDepthFrom(target);

        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.resetTextureMatrix();
        filter.process(event.getPartialTick().getGameTimeDeltaTicks());

        target.copyDepthFrom(depthCopy);
        target.bindWrite(true);
    }

    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (remainingTicks <= 0 || totalTicks <= 0) return;
        float partial = (float) event.getPartialTick();
        float progress = Mth.clamp((elapsedTicks + partial) / (float) totalTicks, 0.0F, 1.0F);
        // Snappy inward pull on frame 0 followed by explosive outward kick
        float curve = progress < 0.35F
            ? -Mth.sin((progress / 0.35F) * Mth.HALF_PI)
            : Mth.sin(((progress - 0.35F) / 0.65F) * Mth.PI) * 0.75F;
        float fovDelta = curve * 6.5F * intensity;
        event.setFOV(Math.max(30.0D, event.getFOV() + fovDelta));
    }

    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (remainingTicks <= 0 || totalTicks <= 0) return;
        float partial = (float) event.getPartialTick();
        float progress = Mth.clamp((elapsedTicks + partial) / (float) totalTicks, 0.0F, 1.0F);
        float trauma = (1.0F - progress) * intensity;
        float t = (elapsedTicks + partial) * 4.2F + shakeSeed;
        float rollKick = Mth.sin(t * 1.9F) * 2.6F * trauma;
        float pitchKick = Mth.cos(t * 2.7F) * 1.85F * trauma;
        float yawKick = Mth.sin(t * 3.1F) * 1.65F * trauma;
        event.setRoll(event.getRoll() + rollKick);
        event.setPitch(event.getPitch() + pitchKick);
        event.setYaw(event.getYaw() + yawKick);
    }

    private static boolean prepareFilter(Minecraft mc) {
        if (loadFailed) return false;
        var target = mc.getMainRenderTarget();
        if (filter == null) {
            try {
                filter = new PostChain(mc.getTextureManager(), mc.getResourceManager(), target, EFFECT);
                width = 0;
                height = 0;
            } catch (IOException exception) {
                loadFailed = true;
                Requiem.LOGGER.error("Could not load Phenex impact frame shader", exception);
                return false;
            }
        }
        if (width != target.width || height != target.height) {
            width = target.width;
            height = target.height;
            filter.resize(width, height);
        }
        return true;
    }

    public static void clear() {
        remainingTicks = 0;
        totalTicks = 0;
        elapsedTicks = 0;
        intensity = 0.0F;
        loadFailed = false;
        if (depthCopy != null) {
            depthCopy.destroyBuffers();
            depthCopy = null;
        }
        if (filter != null) {
            filter.close();
            filter = null;
        }
    }
}
