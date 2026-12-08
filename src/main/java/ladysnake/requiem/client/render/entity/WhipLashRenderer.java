package ladysnake.requiem.client.render.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import ladysnake.requiem.common.entity.WhipLashEntity;
import ladysnake.requiem.common.item.RequiemItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Renders the cast Soul Whip cord between the wielder's hand and the WhipLash tip,
 * matching Vanilla fishing-line curvature with a fiery plum-leather lash and bright ember tip.
 */
public class WhipLashRenderer extends EntityRenderer<WhipLashEntity> {
    public WhipLashRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(WhipLashEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        Player owner = entity.getOwnerPlayer();
        if (owner == null) return;

        poseStack.pushPose();

        // Render fiery glowing tip around the lash position
        poseStack.pushPose();
        poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
        Matrix4f tipMat = poseStack.last().pose();
        VertexConsumer tipVc = bufferSource.getBuffer(RenderType.LINES);
        float tip = entity.isLatched() ? 0.14F : 0.09F;
        int cr = entity.isLatched() ? 255 : 220;
        int cg = entity.isLatched() ? 160 : 90;
        int cb = entity.isLatched() ? 70 : 120;
        tipVc.addVertex(tipMat, -tip, 0, 0).setColor(cr, cg, cb, 255).setNormal(0, 1, 0);
        tipVc.addVertex(tipMat, tip, 0, 0).setColor(cr, cg, cb, 255).setNormal(0, 1, 0);
        tipVc.addVertex(tipMat, 0, -tip, 0).setColor(cr, cg, cb, 255).setNormal(0, 1, 0);
        tipVc.addVertex(tipMat, 0, tip, 0).setColor(cr, cg, cb, 255).setNormal(0, 1, 0);
        poseStack.popPose();

        // Compute hand anchor position (first-person vs third-person)
        Minecraft mc = Minecraft.getInstance();
        int handSign = owner.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        if (!owner.getMainHandItem().is(RequiemItems.SOUL_WHIP)) {
            handSign = -handSign;
        }
        float swing = Mth.sin(Mth.sqrt(owner.getAttackAnim(partialTick)) * Mth.PI);
        Vec3 handPos;
        if (this.entityRenderDispatcher.options.getCameraType().isFirstPerson() && owner == mc.player) {
            double fovFactor = 960.0D / (double) this.entityRenderDispatcher.options.fov().get();
            Vec3 nearPlane = this.entityRenderDispatcher.camera.getNearPlane()
                .getPointOnPlane(handSign * 0.525F, -0.1F)
                .scale(fovFactor)
                .yRot(swing * 0.5F)
                .xRot(-swing * 0.7F);
            handPos = owner.getEyePosition(partialTick).add(nearPlane);
        } else {
            float bodyYaw = Mth.lerp(partialTick, owner.yBodyRotO, owner.yBodyRot) * Mth.DEG_TO_RAD;
            double sin = Math.sin(bodyYaw);
            double cos = Math.cos(bodyYaw);
            double sideOff = handSign * 0.35D;
            double fwdOff = 0.8D;
            float crouchOff = owner.isCrouching() ? -0.1875F : 0.0F;
            handPos = new Vec3(
                Mth.lerp(partialTick, owner.xo, owner.getX()) - cos * sideOff - sin * fwdOff,
                owner.yo + owner.getEyeHeight() + (owner.getY() - owner.yo) * partialTick - 0.45D + crouchOff,
                Mth.lerp(partialTick, owner.zo, owner.getZ()) - sin * sideOff + cos * fwdOff
            );
        }

        double tipX = Mth.lerp(partialTick, entity.xo, entity.getX());
        double tipY = Mth.lerp(partialTick, entity.yo, entity.getY()) + 0.05D;
        double tipZ = Mth.lerp(partialTick, entity.zo, entity.getZ());

        float dx = (float) (handPos.x - tipX);
        float dy = (float) (handPos.y - tipY);
        float dz = (float) (handPos.z - tipZ);

        VertexConsumer lineVc = bufferSource.getBuffer(RenderType.lineStrip());
        PoseStack.Pose linePose = poseStack.last();
        int segments = 16;
        float sagFactor = entity.isLatched() ? 0.02F : 0.14F;
        for (int i = 0; i <= segments; i++) {
            float t = i / (float) segments;
            float px = dx * t;
            float py = dy * (t * t + t) * 0.5F + 0.12F - sagFactor * Mth.sin(t * Mth.PI);
            float pz = dz * t;
            float nextT = Math.min(1.0F, (i + 1) / (float) segments);
            float nx = dx * nextT - px;
            float ny = (dy * (nextT * nextT + nextT) * 0.5F + 0.12F - sagFactor * Mth.sin(nextT * Mth.PI)) - py;
            float nz = dz * nextT - pz;
            float len = Math.max(1e-4F, Mth.sqrt(nx * nx + ny * ny + nz * nz));
            int lr = i < 4 ? 225 : 78;
            int lg = i < 4 ? 110 : 38;
            int lb = i < 4 ? 50 : 48;
            lineVc.addVertex(linePose, px, py, pz)
                .setColor(lr, lg, lb, 255)
                .setNormal(linePose, nx / len, ny / len, nz / len);
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(WhipLashEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
