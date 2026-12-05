package ladysnake.requiem.client.god;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

/** A client-only double that inspects the sector and briefly watches its owner from afar. */
final class AmonPresentObserver {
    private static final int CYCLE_TICKS = 96;
    private static final int[] HEIGHT_OFFSETS = {0, 1, -1, 2, -2};
    private static RemotePlayer avatar;
    private static Vec3 destination;
    private static boolean visible;
    private static int age;

    private AmonPresentObserver() { }

    static void tick(Minecraft minecraft, boolean flash, boolean green) {
        if (minecraft.player == null || minecraft.level == null) return;
        if (avatar == null || avatar.level() != minecraft.level) {
            clear();
            avatar = new RemotePlayer(minecraft.level, minecraft.player.getGameProfile());
        }

        int phase = age++ % CYCLE_TICKS;
        avatar.tickCount++;
        avatar.setOldPosAndRot();
        avatar.yBodyRotO = avatar.yBodyRot;
        avatar.yHeadRotO = avatar.yHeadRot;
        if (phase == 0 || flash || (!visible && phase % 8 == 0)) {
            Vec3 start = findGround(minecraft, flash ? 10 : 5, true);
            if (start == null) start = findGround(minecraft, flash ? 8 : 3, flash);
            destination = flash ? null : findGround(minecraft, 7, false);
            visible = start != null;
            if (visible) {
                avatar.setPos(start);
                avatar.setShiftKeyDown(false);
                avatar.setPose(Pose.STANDING);
                if (flash) facePlayer(minecraft);
                else face(start.add(start.subtract(minecraft.player.position())), 16.0F);
                avatar.setOldPosAndRot();
                avatar.yBodyRotO = avatar.yBodyRot;
                avatar.yHeadRotO = avatar.yHeadRot;
                avatar.walkAnimation.setSpeed(0.0F);
                DustParticleOptions dust = new DustParticleOptions(green ? new Vector3f(0.08F, 1.0F, 0.22F)
                    : new Vector3f(0.08F, 0.55F, 1.0F), 0.65F);
                for (int i = 0; i < 5; i++) {
                    minecraft.level.addParticle(dust, start.x, start.y + 0.9, start.z,
                        (minecraft.level.random.nextDouble() - 0.5) * 0.12, 0.05,
                        (minecraft.level.random.nextDouble() - 0.5) * 0.12);
                }
            }
            return;
        }
        if (!visible) return;

        boolean inspecting = phase % 40 >= 24;
        avatar.setShiftKeyDown(inspecting);
        avatar.setPose(inspecting ? Pose.CROUCHING : Pose.STANDING);
        Vec3 position = avatar.position();
        if (!inspecting && (destination == null || destination.distanceToSqr(position) < 0.25)) {
            destination = findGround(minecraft, 6, false);
        }
        if (!inspecting && destination != null) {
            Vec3 direction = destination.subtract(position);
            Vec3 step = position.add(direction.normalize().scale(Math.min(direction.length(), 0.12)));
            Vec3 toAmon = minecraft.player.position().subtract(position);
            boolean facingAmon = new Vec3(direction.x, 0.0, direction.z).normalize()
                .dot(new Vec3(toAmon.x, 0.0, toAmon.z).normalize()) > 0.9;
            if (!facingAmon && step.distanceToSqr(minecraft.player.position()) >= 9.0 && hasFooting(minecraft, step)) {
                avatar.setPos(step);
                face(destination, 10.0F);
                avatar.walkAnimation.update(0.55F, 0.4F);
                return;
            }
            destination = null;
        }
        avatar.walkAnimation.update(0.0F, 0.4F);
        avatar.setXRot(inspecting ? 36.0F + 6.0F * Mth.sin(phase * 0.35F) : 16.0F);
    }

    private static Vec3 findGround(Minecraft minecraft, int radius, boolean requireSight) {
        Vec3 player = minecraft.player.position();
        float facing = minecraft.player.getYRot() * Mth.DEG_TO_RAD;
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = facing + (minecraft.level.random.nextDouble() - 0.5) * (attempt < 5 ? 1.8 : Math.TAU);
            BlockPos base = BlockPos.containing(player.add(-Math.sin(angle) * radius, 0, Math.cos(angle) * radius));
            if (!minecraft.level.hasChunkAt(base)) continue;
            for (int dy : HEIGHT_OFFSETS) {
                Vec3 position = Vec3.atBottomCenterOf(base.above(dy));
                if (!hasFooting(minecraft, position)) continue;
                if (requireSight && minecraft.level.clip(new ClipContext(minecraft.player.getEyePosition(),
                        position.add(0, 1.5, 0), ClipContext.Block.VISUAL,
                        ClipContext.Fluid.NONE, minecraft.player)).getType() != HitResult.Type.MISS) continue;
                return position;
            }
        }
        return null;
    }

    private static boolean hasFooting(Minecraft minecraft, Vec3 position) {
        var level = minecraft.level;
        BlockPos feet = BlockPos.containing(position);
        BlockPos support = feet.below();
        return level.getBlockState(support).isFaceSturdy(level, support, Direction.UP)
            && level.getFluidState(feet).isEmpty()
            && level.noCollision(avatar, avatar.getBoundingBox().move(position.subtract(avatar.position())));
    }

    private static void facePlayer(Minecraft minecraft) {
        Vec3 eye = minecraft.player.getEyePosition();
        Vec3 offset = eye.subtract(avatar.getEyePosition());
        face(eye, (float) -Mth.atan2(offset.y, offset.horizontalDistance()) * Mth.RAD_TO_DEG);
    }

    private static void face(Vec3 point, float pitch) {
        Vec3 offset = point.subtract(avatar.position());
        float yaw = (float) Mth.atan2(-offset.x, offset.z) * Mth.RAD_TO_DEG;
        avatar.setYRot(yaw);
        avatar.setYBodyRot(yaw);
        avatar.setYHeadRot(yaw);
        avatar.setXRot(pitch);
    }

    static void render(Minecraft minecraft, RenderLevelStageEvent event, boolean green) {
        if (!visible || avatar == null || avatar.level() != minecraft.level) return;
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float yaw = Mth.rotLerp(partialTick, avatar.yRotO, avatar.getYRot()) * Mth.DEG_TO_RAD;
        float stride = Mth.sin(avatar.walkAnimation.position(partialTick) * 0.8F)
            * avatar.walkAnimation.speed(partialTick) * 0.3F;
        float height = avatar.isShiftKeyDown() ? -0.17F : 0.0F;
        renderCloud(minecraft, event, avatar.getPosition(partialTick), yaw, stride, height,
            green ? Palette.GREEN : Palette.BLUE, avatar.tickCount + partialTick);
    }

    enum Palette { BLUE, GREEN, RED }

    static void renderCloud(Minecraft minecraft, RenderLevelStageEvent event, Vec3 position, float yaw,
            float stride, float height, Palette palette, float time) {
        Vec3 relative = position.subtract(event.getCamera().getPosition());
        RenderType type = RenderType.debugQuads();
        var buffers = minecraft.renderBuffers().bufferSource();
        PoseStack pose = new PoseStack();
        pose.translate(relative.x, relative.y, relative.z);
        var modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.set(event.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(event.getProjectionMatrix(), VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.enableDepthTest();
        try {
            VertexConsumer particles = buffers.getBuffer(type);
            Vector3f right = new Vector3f(1, 0, 0).rotate(event.getCamera().rotation()).mul(0.021F);
            Vector3f up = new Vector3f(0, 1, 0).rotate(event.getCamera().rotation()).mul(0.021F);
            ParticleCloud cloud = new ParticleCloud(particles, pose.last(), right, up, yaw, palette, time);
            cloud.part(-4, 24, 8, 8, 4, height, 0);
            cloud.part(-4, 12, 8, 12, 2, height, 0);
            cloud.part(-8, 12, 4, 12, 2, height, stride);
            cloud.part(4, 12, 4, 12, 2, height, -stride);
            cloud.part(-4, 0, 4, 12, 2, 0, -stride);
            cloud.part(0, 0, 4, 12, 2, 0, stride);
            buffers.endBatch(type);
        } finally {
            RenderSystem.restoreProjectionMatrix();
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private record ParticleCloud(VertexConsumer vertices, PoseStack.Pose pose, Vector3f right,
            Vector3f up, float yaw, Palette palette, float time) {

        void part(int left, int bottom, int width, int height, int depth, float lowered, float stride) {
            float sin = Mth.sin(yaw);
            float cos = Mth.cos(yaw);
            for (int row = 0; row < height; row++) {
                for (int column = 0; column < width; column++) {
                    float drift = Mth.sin(time * 0.24F + column * 2.1F + row * 1.7F) * 0.011F;
                    float localX = (left + column + 0.5F) / 16.0F + drift;
                    float y = (bottom + row + 0.5F) / 16.0F + lowered;
                    float motion = stride * (height - row) / height;
                    for (int side = -1; side <= 1; side += 2) {
                        float localZ = side * depth / 16.0F + motion + drift;
                        point(localX * cos - localZ * sin, y, localX * sin + localZ * cos, drift);
                    }
                }
                for (int slice = 0; slice < depth * 2; slice++) {
                    float drift = Mth.sin(time * 0.26F + slice * 2.4F + row) * 0.011F;
                    float localZ = (slice - depth + 0.5F) / 16.0F + stride * (height - row) / height;
                    float y = (bottom + row + 0.5F) / 16.0F + lowered;
                    float localLeft = left / 16.0F + drift;
                    float localRight = (left + width) / 16.0F + drift;
                    point(localLeft * cos - localZ * sin, y, localLeft * sin + localZ * cos, drift);
                    point(localRight * cos - localZ * sin, y, localRight * sin + localZ * cos, drift);
                }
            }
        }

        private void point(float x, float y, float z, float shimmer) {
            int secondary = Math.round(shimmer * 2600);
            int greenChannel = switch (palette) {
                case GREEN -> 255;
                case BLUE -> 140 + secondary;
                case RED -> 50 + secondary;
            };
            int blueChannel = switch (palette) {
                case GREEN, RED -> 70 + secondary;
                case BLUE -> 255;
            };
            vertex(x, y, z, -1, -1, greenChannel, blueChannel);
            vertex(x, y, z, 1, -1, greenChannel, blueChannel);
            vertex(x, y, z, 1, 1, greenChannel, blueChannel);
            vertex(x, y, z, -1, 1, greenChannel, blueChannel);
        }

        private void vertex(float x, float y, float z, int horizontal, int vertical, int greenChannel, int blueChannel) {
            vertices.addVertex(pose,
                x + right.x * horizontal + up.x * vertical,
                y + right.y * horizontal + up.y * vertical,
                z + right.z * horizontal + up.z * vertical)
                .setColor(palette == Palette.RED ? 255 : 20, greenChannel, blueChannel, 255);
        }
    }

    static void clear() {
        avatar = null;
        destination = null;
        visible = false;
        age = 0;
    }
}
