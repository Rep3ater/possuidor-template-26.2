package ladysnake.requiem.client.render.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import ladysnake.requiem.common.entity.HauresFlamingStoneEntity;
import ladysnake.requiem.common.locki.HauresFlameType;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Renders {@link HauresFlamingStoneEntity} as a tumbling 3D jagged volcanic stone core
 * enveloped in glowing magma facets tinted to the active Haures chemical flame color.
 */
public class HauresFlamingStoneRenderer extends EntityRenderer<HauresFlamingStoneEntity> {
    private static final ResourceLocation ROCK_TEXTURE =
        ResourceLocation.withDefaultNamespace("textures/block/blackstone.png");
    private static final ResourceLocation MAGMA_TEXTURE =
        ResourceLocation.withDefaultNamespace("textures/block/magma.png");

    public HauresFlamingStoneRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.16F;
    }

    @Override
    public ResourceLocation getTextureLocation(HauresFlamingStoneEntity entity) {
        return ROCK_TEXTURE;
    }

    @Override
    public void render(
        HauresFlamingStoneEntity entity,
        float entityYaw,
        float partialTick,
        PoseStack poseStack,
        MultiBufferSource buffer,
        int packedLight
    ) {
        HauresFlameType flame = entity.getFlameType();
        float pitch = Mth.lerp(partialTick, entity.prevSpinPitch, entity.spinPitch);
        float roll = Mth.lerp(partialTick, entity.prevSpinRoll, entity.spinRoll);

        poseStack.pushPose();
        poseStack.translate(0.0F, 0.14F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(-entityYaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
        poseStack.mulPose(Axis.ZP.rotationDegrees(roll));

        // 1. Solid dark volcanic stone facets (two offset rotated rock chunks for jagged silhouette)
        VertexConsumer rockBuf = buffer.getBuffer(RenderType.entitySolid(ROCK_TEXTURE));
        renderBox(poseStack, rockBuf, 0.13F, 0.11F, 0.14F, 255, 255, 255, 255, packedLight);

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(37.0F));
        poseStack.mulPose(Axis.XP.rotationDegrees(28.0F));
        renderBox(poseStack, rockBuf, 0.11F, 0.13F, 0.10F, 230, 230, 235, 255, packedLight);
        poseStack.popPose();

        // 2. Full-bright emissive Haures chemical flame shell & magma veins
        int r = (flame.rgb() >> 16) & 0xFF;
        int g = (flame.rgb() >> 8) & 0xFF;
        int b = flame.rgb() & 0xFF;
        if (flame == HauresFlameType.BLACK) {
            r = 48;
            g = 24;
            b = 64;
        }
        VertexConsumer glowBuf = buffer.getBuffer(RenderType.entityTranslucentEmissive(MAGMA_TEXTURE));
        poseStack.pushPose();
        poseStack.mulPose(Axis.ZP.rotationDegrees(45.0F));
        poseStack.mulPose(Axis.YP.rotationDegrees(22.0F));
        renderBox(poseStack, glowBuf, 0.148F, 0.125F, 0.148F, r, g, b, 190, LightTexture.FULL_BRIGHT);
        poseStack.popPose();

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    private static void renderBox(
        PoseStack poseStack,
        VertexConsumer consumer,
        float hx,
        float hy,
        float hz,
        int r,
        int g,
        int b,
        int a,
        int light
    ) {
        PoseStack.Pose pose = poseStack.last();
        // +Y
        quad(pose, consumer, -hx, hy, -hz, -hx, hy, hz, hx, hy, hz, hx, hy, -hz, 0, 1, 0, r, g, b, a, light);
        // -Y
        quad(pose, consumer, -hx, -hy, hz, -hx, -hy, -hz, hx, -hy, -hz, hx, -hy, hz, 0, -1, 0, r, g, b, a, light);
        // +Z
        quad(pose, consumer, -hx, -hy, hz, hx, -hy, hz, hx, hy, hz, -hx, hy, hz, 0, 0, 1, r, g, b, a, light);
        // -Z
        quad(pose, consumer, hx, -hy, -hz, -hx, -hy, -hz, -hx, hy, -hz, hx, hy, -hz, 0, 0, -1, r, g, b, a, light);
        // +X
        quad(pose, consumer, hx, -hy, hz, hx, -hy, -hz, hx, hy, -hz, hx, hy, hz, 1, 0, 0, r, g, b, a, light);
        // -X
        quad(pose, consumer, -hx, -hy, -hz, -hx, -hy, hz, -hx, hy, hz, -hx, hy, -hz, -1, 0, 0, r, g, b, a, light);
    }

    private static void quad(
        PoseStack.Pose pose,
        VertexConsumer vc,
        float x0, float y0, float z0,
        float x1, float y1, float z1,
        float x2, float y2, float z2,
        float x3, float y3, float z3,
        float nx, float ny, float nz,
        int r, int g, int b, int a,
        int light
    ) {
        vc.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setUv(0.0F, 0.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setUv(0.0F, 1.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(r, g, b, a).setUv(1.0F, 1.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(r, g, b, a).setUv(1.0F, 0.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
