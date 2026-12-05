package ladysnake.requiem.client.god;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import ladysnake.requiem.common.network.RequiemNetworking.AmonVisualMode;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;

/** Client presentation state for the server-authoritative Future Simulation. */
public final class AmonFutureSimulationClient {
    private static final ResourceLocation EFFECT = Requiem.id("shaders/post/dichromatic.json");
    private static final ResourceLocation PRESENT_EFFECT = Requiem.id("shaders/post/amon_present.json");
    private static AmonVisualMode mode = AmonVisualMode.NONE;
    private static TextureTarget depthCopy;
    private static boolean loadFailed;
    private static PostChain filter;
    private static int width;
    private static int height;
    private static int realWorldFlash;
    private static AmonVisualMode flashMode = AmonVisualMode.NONE;

    private AmonFutureSimulationClient() { }

    public static boolean isPresentMode() {
        return mode == AmonVisualMode.PRESENT;
    }

    public static void accept(RequiemNetworking.AmonSimulationStatePayload payload) {
        if (mode == payload.mode()) return;
        AmonVisualMode previous = mode;
        clear();
        mode = payload.mode();
        if (mode == AmonVisualMode.NONE) {
            flashMode = previous;
            realWorldFlash = 40;
        }
    }

    public static void tick(Minecraft minecraft) {
        if (mode != AmonVisualMode.NONE) {
            AmonPresentObserver.tick(minecraft, false, mode == AmonVisualMode.PRESENT);
        } else if (realWorldFlash > 0) {
            int remaining = --realWorldFlash;
            if (remaining == 20) AmonPresentObserver.tick(minecraft, true, flashMode == AmonVisualMode.PRESENT);
            else if (remaining == 17) AmonPresentObserver.clear();
        }
    }

    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (mode != AmonVisualMode.NONE && prepareFilter(minecraft, mode == AmonVisualMode.PRESENT ? PRESENT_EFFECT : EFFECT)) {
            var target = minecraft.getMainRenderTarget();
            if (depthCopy == null) depthCopy = new TextureTarget(width, height, true, Minecraft.ON_OSX);
            else if (depthCopy.width != width || depthCopy.height != height) depthCopy.resize(width, height, Minecraft.ON_OSX);
            depthCopy.copyDepthFrom(target);
            process(event.getPartialTick().getGameTimeDeltaTicks());
            target.copyDepthFrom(depthCopy);
            target.bindWrite(true);
        }
        AmonVisualMode observerMode = mode == AmonVisualMode.NONE ? flashMode : mode;
        AmonPresentObserver.render(minecraft, event, observerMode == AmonVisualMode.PRESENT);
    }

    private static boolean prepareFilter(Minecraft minecraft, ResourceLocation effect) {
        if (loadFailed) return false;
        var target = minecraft.getMainRenderTarget();
        if (filter == null) {
            try {
                filter = new PostChain(minecraft.getTextureManager(), minecraft.getResourceManager(), target, effect);
                width = 0;
                height = 0;
            } catch (IOException exception) {
                loadFailed = true;
                Requiem.LOGGER.error("Could not load Amon's simulation filter", exception);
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

    private static void process(float partialTick) {
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.resetTextureMatrix();
        filter.process(partialTick);
    }

    public static void clear() {
        mode = AmonVisualMode.NONE;
        realWorldFlash = 0;
        flashMode = AmonVisualMode.NONE;
        AmonPresentObserver.clear();
        if (depthCopy != null) {
            depthCopy.destroyBuffers();
            depthCopy = null;
        }
        loadFailed = false;
        if (filter != null) {
            filter.close();
            filter = null;
        }
    }
}
