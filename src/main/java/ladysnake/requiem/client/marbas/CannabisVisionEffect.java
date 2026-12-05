package ladysnake.requiem.client.marbas;

import com.mojang.blaze3d.pipeline.RenderTarget;
import java.io.IOException;
import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.entity.effect.UnsteadyAimStatusEffect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

public final class CannabisVisionEffect {
    private static PostChain chain;
    private static RenderTarget chainTarget;
    private static int width;
    private static int height;
    private static boolean loadFailed;
    private static LocalPlayer viewer;
    private static float strength;
    private static float phase;
    private static boolean hasHistory;

    private CannabisVisionEffect() {}

    public static void registerReloadListener(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> reset());
    }

    public static void render(RenderGuiEvent.Pre event) {
        var minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (viewer != player) {
            viewer = player;
            clearAnimation();
        }
        if (player == null || player.isSpectator()) {
            clearAnimation();
            return;
        }

        float scale = minecraft.options.screenEffectScale().get().floatValue();
        if (scale <= 0) {
            clearAnimation();
            return;
        }

        int intensity = UnsteadyAimStatusEffect.intensity(player);
        float targetStrength = switch (intensity) {
            case 1 -> 0.76F;
            case 0 -> 0.0F;
            default -> 1.0F + 0.40F * (float) Math.log(intensity - 1);
        };
        float delta = Math.min(event.getPartialTick().getRealtimeDeltaTicks(), 2.0F);
        strength = Mth.approach(strength, targetStrength, delta * (intensity == 0 ? 0.035F : 0.14F));
        if (strength <= 0 || loadFailed) {
            clearAnimation();
            return;
        }

        RenderTarget target = minecraft.getMainRenderTarget();
        try {
            if (chain == null || chainTarget != target) {
                resetChain();
                chain = new PostChain(minecraft.getTextureManager(), minecraft.getResourceManager(), target,
                    Requiem.id("shaders/post/cannabis_vision.json"));
                chainTarget = target;
            }
            if (width != target.width || height != target.height) {
                width = target.width;
                height = target.height;
                chain.resize(width, height);
                hasHistory = false;
            }

            float visibleStrength = strength * scale;
            float chaos = Math.max(0.0F, visibleStrength - 1.0F);
            phase = (phase + delta * (0.045F + 0.027F * chaos)) % Mth.TWO_PI;
            // Keep the trail lifetime similar across framerates and skip stale frames.
            float decay = (float) Math.pow(0.21, delta);
            chain.setUniform("Strength", Math.min(visibleStrength, 1.0F));
            chain.setUniform("Chaos", chaos);
            chain.setUniform("Phase", phase);
            chain.setUniform("Trail", hasHistory ? Math.min(decay * visibleStrength, 0.93F) : 0);
            chain.process(delta);
            hasHistory = true;
        } catch (IOException | RuntimeException exception) {
            loadFailed = true;
            resetChain();
            Requiem.LOGGER.warn("Could not render the cannabis vision effect", exception);
        } finally {
            target.bindWrite(true);
        }
    }

    public static void reset() {
        resetChain();
        viewer = null;
        clearAnimation();
        loadFailed = false;
    }

    private static void clearAnimation() {
        strength = 0;
        phase = 0;
        hasHistory = false;
    }

    private static void resetChain() {
        if (chain != null) {
            chain.close();
            chain = null;
        }
        chainTarget = null;
        width = 0;
        height = 0;
        hasHistory = false;
    }
}
