package ladysnake.requiem.client.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import ladysnake.requiem.common.block.SoulReactorBlock;
import ladysnake.requiem.common.block.SoulReactorBlockEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/**
 * Renders agitated, tint-varied pixel souls smoothly gliding inside the Soul Reactor
 * with directional simulated white fiery smoke and velocity smear.
 */
public class SoulReactorBlockEntityRenderer implements BlockEntityRenderer<SoulReactorBlockEntity> {
    public SoulReactorBlockEntityRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(SoulReactorBlockEntity be, float partialTick, PoseStack poseStack,
            MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        if (!be.isPrimary()) return;
        List<SoulReactorBlockEntity.ReactorSoul> souls = be.getSouls();
        if (souls.isEmpty()) return;

        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Quaternionf camRot = camera.rotation();
        Vector3f camRight = new Vector3f(1.0F, 0.0F, 0.0F).rotate(camRot);
        Vector3f camUp = new Vector3f(0.0F, 1.0F, 0.0F).rotate(camRot);
        Vector3f camBack = new Vector3f(0.0F, 0.0F, 1.0F).rotate(camRot);

        Direction.Axis axis = be.getAxis();
        Direction posDir = SoulReactorBlock.positiveDirection(axis);
        BlockPos blockPos = be.getBlockPos();
        float time = (be.getLevel() != null ? be.getLevel().getGameTime() : 0L) + partialTick;
        float agitation = be.getTotalAgitation();

        ExtractedSoulRenderer.bindCrispPixelAtlas();

        poseStack.pushPose();
        Matrix4f mat = poseStack.last().pose();
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);

        for (int i = 0; i < souls.size(); i++) {
            SoulReactorBlockEntity.ReactorSoul soul = souls.get(i);
            float smoothOffset = soul.renderInitialized
                ? Mth.lerp(partialTick, soul.prevRenderOffset, soul.renderOffset)
                : soul.offset;

            double dist = smoothOffset * 0.95D;
            float perpWave = 0.055F * Mth.sin(time * (0.28F + agitation * 0.08F) + i * 2.3F);
            float sx = 0.5F + posDir.getStepX() * (0.5F + (float) dist) + posDir.getStepZ() * perpWave;
            float sy = 0.5F + 0.05F * Mth.sin(time * (0.36F + agitation * 0.10F) + i * 1.9F);
            float sz = 0.5F + posDir.getStepZ() * (0.5F + (float) dist) - posDir.getStepX() * perpWave;

            double worldX = blockPos.getX() + sx;
            double worldY = blockPos.getY() + sy;
            double worldZ = blockPos.getZ() + sz;

            float scale = 0.24F + Math.min(0.05F, agitation * 0.012F);
            long simKey = (blockPos.asLong() * 31L) ^ i;

            ExtractedSoulRenderer.addSimulatedPixelSoul(buf, mat,
                sx, sy, sz,
                worldX, worldY, worldZ,
                scale, time * 0.16F + i * 1.4F, soul.tintRgb,
                simKey,
                0.0F, 0.0F, 0.0F, false,
                camRight, camUp, camBack);
        }

        MeshData mesh = buf.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
        poseStack.popPose();
        ExtractedSoulRenderer.endPixelAtlas();
    }

    @Override
    public boolean shouldRenderOffScreen(SoulReactorBlockEntity be) {
        return true;
    }

    @Override
    public AABB getRenderBoundingBox(SoulReactorBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(2.0D);
    }
}
