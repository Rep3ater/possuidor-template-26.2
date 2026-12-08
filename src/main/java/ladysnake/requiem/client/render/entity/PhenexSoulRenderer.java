package ladysnake.requiem.client.render.entity;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import ladysnake.requiem.client.render.ExtractedSoulRenderer;
import ladysnake.requiem.common.entity.PhenexSoulEntity;
import ladysnake.requiem.common.locki.SoulColorPalette;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Renders {@link PhenexSoulEntity} using {@link ExtractedSoulRenderer}'s crisp pixel-art atlas,
 * directional white fiery smoke, and velocity smear trails.
 */
public class PhenexSoulRenderer extends EntityRenderer<PhenexSoulEntity> {
    public PhenexSoulRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(PhenexSoulEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        ExtractedSoulRenderer.bindCrispPixelAtlas();
        poseStack.pushPose();

        Quaternionf camRot = this.entityRenderDispatcher.cameraOrientation();
        Vector3f camRight = new Vector3f(1.0F, 0.0F, 0.0F).rotate(camRot);
        Vector3f camUp = new Vector3f(0.0F, 1.0F, 0.0F).rotate(camRot);
        Vector3f camBack = new Vector3f(0.0F, 0.0F, 1.0F).rotate(camRot);

        double wx = Mth.lerp(partialTick, entity.xOld, entity.getX());
        double wy = Mth.lerp(partialTick, entity.yOld, entity.getY());
        double wz = Mth.lerp(partialTick, entity.zOld, entity.getZ());
        float time = (entity.tickCount + partialTick) * 0.16F;

        int tint = entity.getTintRgb();
        boolean anchoredVortex = entity.getSoulMode() == PhenexSoulEntity.MODE_VORTEX && entity.isAnchored();
        float baseSize = anchoredVortex ? 0.38F : (entity.isBoundSoul() ? 0.30F : 0.25F);
        if (anchoredVortex) {
            baseSize *= 1.0F + 0.18F * Mth.sin(time * 4.2F);
        }

        Matrix4f mat = poseStack.last().pose();
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);

        ExtractedSoulRenderer.addSimulatedPixelSoul(buf, mat,
            0.0F, 0.0F, 0.0F,
            wx, wy, wz,
            baseSize, time, tint,
            2_000_000L + entity.getId() * 16L,
            0.0F, 0.0F, 0.0F, false,
            camRight, camUp, camBack);

        if (anchoredVortex) {
            int secondaryTint = SoulColorPalette.shiftCoreRgb(tint, 1);
            int tertiaryTint = SoulColorPalette.shiftCoreRgb(tint, 2);
            for (int w = 0; w < 4; w++) {
                float angle = time * 5.2F + w * (Mth.PI * 0.5F);
                float r = 0.72F;
                float ox = Mth.cos(angle) * r;
                float oy = Mth.sin(angle * 1.35F + w) * 0.28F;
                float oz = Mth.sin(angle) * r;
                ExtractedSoulRenderer.addSimulatedPixelSoul(buf, mat,
                    ox, oy, oz,
                    wx + ox, wy + oy, wz + oz,
                    0.15F, time + w * 1.7F, (w % 2 == 0) ? secondaryTint : tertiaryTint,
                    2_000_000L + entity.getId() * 16L + 1 + w,
                    0.0F, 0.0F, 0.0F, false,
                    camRight, camUp, camBack);
            }
        }

        MeshData mesh = buf.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }

        poseStack.popPose();
        ExtractedSoulRenderer.endPixelAtlas();
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(PhenexSoulEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
