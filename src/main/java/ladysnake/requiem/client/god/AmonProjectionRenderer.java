package ladysnake.requiem.client.god;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.List;

/** Renders server-inspected mob navigation paths as thin cyan world-space lines. */
public final class AmonProjectionRenderer {
    private static List<List<BlockPos>> paths = List.of();
    private static boolean active;

    private AmonProjectionRenderer() { }

    public static void accept(RequiemNetworking.AmonProjectionPayload payload) {
        active = payload.active();
        paths = active ? payload.paths() : List.of();
    }

    public static void clear() {
        active = false;
        paths = List.of();
    }

    public static void render(RenderLevelStageEvent event) {
        if (!active || paths.isEmpty() || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose matrix = pose.last();
        for (List<BlockPos> path : paths) {
            for (int i = 1; i < path.size(); i++) {
                BlockPos from = path.get(i - 1);
                BlockPos to = path.get(i);
                float fade = Math.max(0.25F, 1.0F - (float) i / Math.max(2, path.size()));
                addLine(lines, matrix,
                    from.getX() + 0.5F, from.getY() + 0.12F, from.getZ() + 0.5F,
                    to.getX() + 0.5F, to.getY() + 0.12F, to.getZ() + 0.5F,
                    40, 225, 255, (int) (210 * fade));
            }
            if (path.size() > 1) {
                BlockPos destination = path.get(path.size() - 1);
                float x = destination.getX() + 0.5F;
                float y = destination.getY() + 0.18F;
                float z = destination.getZ() + 0.5F;
                // A small green cross marks the pathfinder's current destination.
                addLine(lines, matrix, x - 0.22F, y, z, x + 0.22F, y, z, 130, 255, 120, 235);
                addLine(lines, matrix, x, y, z - 0.22F, x, y, z + 0.22F, 130, 255, 120, 235);
                addLine(lines, matrix, x, y - 0.12F, z, x, y + 0.32F, z, 130, 255, 120, 235);
            }
        }
        buffers.endBatch(RenderType.lines());
        pose.popPose();
    }

    private static void addLine(VertexConsumer lines, PoseStack.Pose matrix,
            float fromX, float fromY, float fromZ, float toX, float toY, float toZ,
            int red, int green, int blue, int alpha) {
        lines.addVertex(matrix, fromX, fromY, fromZ).setColor(red, green, blue, alpha).setNormal(matrix, 0, 1, 0);
        lines.addVertex(matrix, toX, toY, toZ).setColor(red, green, blue, alpha).setNormal(matrix, 0, 1, 0);
    }
}
