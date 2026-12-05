package ladysnake.requiem.client.render.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import ladysnake.requiem.Requiem;
import ladysnake.requiem.client.model.SmokeWraithModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.Vex;

public final class SmokeWraithRenderer extends MobRenderer<Vex, SmokeWraithModel> {
    private static final ResourceLocation VEX_TEXTURE = Requiem.id("textures/entity/smoke_wraith_body.png");
    private static final ResourceLocation CHARGING_TEXTURE = Requiem.id("textures/entity/smoke_wraith_charging.png");
    private static final ResourceLocation CREST_TEXTURE = Requiem.id("textures/entity/smoke_wraith_crest.png");
    private boolean drawingTrail;

    public SmokeWraithRenderer(EntityRendererProvider.Context context) {
        super(context, new SmokeWraithModel(context.bakeLayer(ModelLayers.VEX), context.bakeLayer(SmokeWraithModel.CREST_LAYER)), 0);
        registerPaletteTexture(VEX_TEXTURE, "vex.png");
        registerPaletteTexture(CHARGING_TEXTURE, "vex_charging.png");
        addLayer(new RenderLayer<Vex, SmokeWraithModel>(this) {
            @Override
            public void render(PoseStack pose, MultiBufferSource buffers, int light, Vex wraith,
                               float walk, float speed, float partialTick, float age, float yaw, float pitch) {
                if (!wraith.isInvisible()) {
                    getParentModel().renderCrest(pose, buffers.getBuffer(drawingTrail
                        ? RenderType.entityTranslucentEmissive(CREST_TEXTURE) : RenderType.entityCutoutNoCull(CREST_TEXTURE)), light, OverlayTexture.NO_OVERLAY);
                }
            }
        });
    }

    private static void registerPaletteTexture(ResourceLocation id, String source) {
        var textures = Minecraft.getInstance().getTextureManager();
        if (textures.getTexture(id, null) == null) {
            textures.register(id, new SmokeWraithTexture(ResourceLocation.withDefaultNamespace("textures/entity/illager/" + source)));
        }
    }

    @Override
    public ResourceLocation getTextureLocation(Vex wraith) {
        return wraith.isCharging() ? CHARGING_TEXTURE : VEX_TEXTURE;
    }

    @Override
    protected RenderType getRenderType(Vex wraith, boolean visible, boolean translucent, boolean glowing) {
        if (drawingTrail) return RenderType.entityTranslucentEmissive(getTextureLocation(wraith));
        if (visible) return RenderType.entityCutoutNoCull(getTextureLocation(wraith));
        return super.getRenderType(wraith, false, translucent, glowing);
    }

    @Override
    protected boolean shouldShowName(Vex wraith) {
        return !drawingTrail && super.shouldShowName(wraith);
    }

    @Override
    public void render(Vex wraith, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        model.setTint(-1);
        super.render(wraith, yaw, partialTick, pose, buffers, LightTexture.FULL_BRIGHT);

        var travel = wraith.position().subtract(wraith.xo, wraith.yo, wraith.zo);
        double distanceSqr = travel.lengthSqr();
        if (!wraith.isInvisible() && distanceSqr > 0.0025 && distanceSqr < 1.0) {
            float strength = Mth.clamp((float) ((Math.sqrt(distanceSqr) - 0.05) * 5), 0, 1);
            var view = entityRenderDispatcher.camera.getLookVector();
            drawingTrail = true;
            try {
                for (int sample = 3; sample >= 1; sample--) {
                    float offset = sample * (wraith.isCharging() ? 0.72F : 0.48F);
                    int alpha = (int) (82 * strength / sample);
                    pose.pushPose();
                    try {
                        // Separate overlapping faces in depth even when the wraith moves sideways.
                        double cameraTravel = travel.x * view.x() + travel.y * view.y() + travel.z * view.z();
                        double depth = Math.max(0, cameraTravel * offset) + sample * 0.025;
                        pose.translate(view.x() * depth - travel.x * offset, view.y() * depth - travel.y * offset,
                            view.z() * depth - travel.z * offset);
                        model.setTint(alpha << 24 | 0x00FFFFFF);
                        super.render(wraith, yaw, partialTick, pose, buffers, LightTexture.FULL_BRIGHT);
                    } finally {
                        pose.popPose();
                    }
                }
            } finally {
                drawingTrail = false;
                model.setTint(-1);
            }
        }
    }
}
