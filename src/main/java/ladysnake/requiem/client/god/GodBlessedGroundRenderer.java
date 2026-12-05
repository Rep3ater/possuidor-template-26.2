package ladysnake.requiem.client.god;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.god.GodColorUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.List;
import java.util.Map;

/**
 * Renders visual-only gradient block overlays for God's blessed ground,
 * including cutout alpha-masked rendering for grass, flowers, and non-full blocks
 * so only visible colored pixels receive the overlay and transparent pixels are untouched.
 */
public final class GodBlessedGroundRenderer {
    private static final ResourceLocation BLESSED_GROUND_TEXTURE = Requiem.id("textures/block/blessed_ground.png");
    private static final float FACE_OUTSET = 0.0018F;
    private static final int CUTOUT_WHITEN_OVERLAY = OverlayTexture.NO_OVERLAY;

    private static final RenderType BLESSED_GROUND_RENDER_TYPE = RenderType.create(
        "requiem_blessed_ground",
        DefaultVertexFormat.NEW_ENTITY,
        VertexFormat.Mode.QUADS,
        786432,
        false,
        true,
        RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
            .setTextureState(new RenderStateShard.TextureStateShard(BLESSED_GROUND_TEXTURE, false, false))
            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
            .setCullState(RenderStateShard.CULL)
            .setLightmapState(RenderStateShard.LIGHTMAP)
            .setOverlayState(RenderStateShard.OVERLAY)
            .setLayeringState(RenderStateShard.VIEW_OFFSET_Z_LAYERING)
            .setWriteMaskState(RenderStateShard.COLOR_WRITE)
            .createCompositeState(false)
    );

    @SuppressWarnings("deprecation")
    private static final RenderType BLESSED_CUTOUT_RENDER_TYPE = RenderType.create(
        "requiem_blessed_cutout",
        DefaultVertexFormat.NEW_ENTITY,
        VertexFormat.Mode.QUADS,
        786432,
        false,
        true,
        RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
            .setTextureState(new RenderStateShard.TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, false))
            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
            .setCullState(RenderStateShard.NO_CULL)
            .setLightmapState(RenderStateShard.LIGHTMAP)
            .setOverlayState(RenderStateShard.OVERLAY)
            .setLayeringState(RenderStateShard.VIEW_OFFSET_Z_LAYERING)
            .setWriteMaskState(RenderStateShard.COLOR_WRITE)
            .createCompositeState(false)
    );

    private static final MultiBufferSource.BufferSource SOLID_BUFFERS =
        MultiBufferSource.immediate(new ByteBufferBuilder(262144));
    private static final MultiBufferSource.BufferSource CUTOUT_BUFFERS =
        MultiBufferSource.immediate(new ByteBufferBuilder(262144));

    private GodBlessedGroundRenderer() { }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            return;
        }
        if (GodCutsceneClientState.isCutsceneActive()
                && GodCutsceneClientState.isLocalPlayerParticipant()
                && GodCutsceneClientState.stage().isInVoidDomain()) {
            return;
        }
        Map<BlockPos, GodClientState.BlessedBlockEntry> entries = GodClientState.blessedBlocks();
        if (entries.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        PoseStack pose = event.getPoseStack();
        if (pose == null) {
            return;
        }

        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        VertexConsumer solidConsumer = SOLID_BUFFERS.getBuffer(BLESSED_GROUND_RENDER_TYPE);
        VertexConsumer cutoutConsumer = CUTOUT_BUFFERS.getBuffer(BLESSED_CUTOUT_RENDER_TYPE);
        BlockPos.MutableBlockPos neighborPos = new BlockPos.MutableBlockPos();
        RandomSource modelRandom = RandomSource.create();
        boolean renderedSolid = false;
        boolean renderedCutout = false;

        for (Map.Entry<BlockPos, GodClientState.BlessedBlockEntry> mapEntry : entries.entrySet()) {
            BlockPos pos = mapEntry.getKey();
            GodClientState.BlessedBlockEntry entry = mapEntry.getValue();
            float alpha = Mth.clamp(Mth.lerp(partialTick, entry.prevAlpha, entry.alpha), 0.0F, 1.0F);
            if (alpha <= 0.01F) {
                continue;
            }
            if (!event.getFrustum().isVisible(new AABB(pos))) {
                continue;
            }

            BlockState state = mc.level.getBlockState(pos);
            if (state.isAir() || state.getRenderShape() != RenderShape.MODEL) {
                continue;
            }

            int rgb = GodColorUtil.lerpRgb(entry.primaryColor, entry.secondaryColor, entry.gradientT);
            int r = (rgb >> 16) & 0xFF;
            int g = (rgb >> 8) & 0xFF;
            int b = rgb & 0xFF;

            pose.pushPose();
            Vec3 offset = state.getOffset(mc.level, pos);
            pose.translate(
                pos.getX() - camera.x + offset.x,
                pos.getY() - camera.y + offset.y,
                pos.getZ() - camera.z + offset.z
            );
            PoseStack.Pose last = pose.last();

            if (state.isSolidRender(mc.level, pos) && state.isCollisionShapeFullBlock(mc.level, pos)) {
                int a = Math.round(alpha * 255.0F);
                renderFullBlockFaces(mc.level, pos, neighborPos, last, solidConsumer, r, g, b, a);
                renderedSolid = true;
            } else {
                // Non-full or cutout blocks (short grass, tall grass, flowers, leaves, slabs, stairs, etc.):
                // render using the block's actual baked model quads and atlas UVs so alpha testing discards
                // all invisible pixels and only colors the visible parts of the texture.
                int a = Math.min(255, Math.round(alpha * 235.0F));
                int light = boostedLight(mc.level, pos);
                if (renderBakedModelCutoutQuads(mc, mc.level, pos, state, neighborPos, modelRandom, last, cutoutConsumer, r, g, b, a, light)) {
                    renderedCutout = true;
                }
            }
            pose.popPose();
        }

        if (renderedSolid) {
            SOLID_BUFFERS.endBatch(BLESSED_GROUND_RENDER_TYPE);
        }
        if (renderedCutout) {
            CUTOUT_BUFFERS.endBatch(BLESSED_CUTOUT_RENDER_TYPE);
        }
    }

    @SuppressWarnings("deprecation")
    private static boolean renderBakedModelCutoutQuads(
        Minecraft mc,
        Level level,
        BlockPos pos,
        BlockState state,
        BlockPos.MutableBlockPos neighborPos,
        RandomSource rand,
        PoseStack.Pose pose,
        VertexConsumer consumer,
        int r, int g, int b, int a,
        int light
    ) {
        BakedModel model = mc.getBlockRenderer().getBlockModel(state);
        if (model == null) {
            return false;
        }
        long seed = state.getSeed(pos);
        boolean any = false;

        for (Direction dir : Direction.values()) {
            neighborPos.setWithOffset(pos, dir);
            if (level.getBlockState(neighborPos).isSolidRender(level, neighborPos)) {
                continue;
            }
            rand.setSeed(seed);
            List<BakedQuad> quads = model.getQuads(state, dir, rand);
            for (BakedQuad quad : quads) {
                emitBakedQuad(pose, consumer, quad, r, g, b, a, light, false);
                any = true;
            }
        }

        rand.setSeed(seed);
        List<BakedQuad> unculled = model.getQuads(state, null, rand);
        for (BakedQuad quad : unculled) {
            emitBakedQuad(pose, consumer, quad, r, g, b, a, light, true);
            any = true;
        }
        return any;
    }

    private static void emitBakedQuad(
        PoseStack.Pose pose,
        VertexConsumer consumer,
        BakedQuad quad,
        int r, int g, int b, int a,
        int light,
        boolean doubleSidedOutset
    ) {
        int[] vertices = quad.getVertices();
        if (vertices.length < 32) {
            return;
        }

        float[] vx = new float[4];
        float[] vy = new float[4];
        float[] vz = new float[4];
        float[] vu = new float[4];
        float[] vv = new float[4];

        for (int i = 0; i < 4; i++) {
            int base = i * 8;
            vx[i] = Float.intBitsToFloat(vertices[base]);
            vy[i] = Float.intBitsToFloat(vertices[base + 1]);
            vz[i] = Float.intBitsToFloat(vertices[base + 2]);
            vu[i] = Float.intBitsToFloat(vertices[base + 4]);
            vv[i] = Float.intBitsToFloat(vertices[base + 5]);
        }

        // Compute geometric normal of the quad
        float ax = vx[1] - vx[0];
        float ay = vy[1] - vy[0];
        float az = vz[1] - vz[0];
        float bx = vx[2] - vx[0];
        float by = vy[2] - vy[0];
        float bz = vz[2] - vz[0];
        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;
        float len = Mth.sqrt(nx * nx + ny * ny + nz * nz);
        if (len > 1.0E-5F) {
            nx /= len;
            ny /= len;
            nz /= len;
        } else {
            Direction dir = quad.getDirection();
            nx = dir.getStepX();
            ny = dir.getStepY();
            nz = dir.getStepZ();
        }

        for (int i = 0; i < 4; i++) {
            consumer.addVertex(pose, vx[i] + nx * FACE_OUTSET, vy[i] + ny * FACE_OUTSET, vz[i] + nz * FACE_OUTSET)
                .setColor(r, g, b, a)
                .setUv(vu[i], vv[i])
                .setOverlay(CUTOUT_WHITEN_OVERLAY)
                .setLight(light)
                .setNormal(pose, nx, ny, nz);
        }

        if (doubleSidedOutset) {
            // For 2D cross-quads (grass, flowers, saplings), also emit the reverse side outset
            // along -normal so the overlay sits cleanly in front when viewed from the back side.
            for (int i = 3; i >= 0; i--) {
                consumer.addVertex(pose, vx[i] - nx * FACE_OUTSET, vy[i] - ny * FACE_OUTSET, vz[i] - nz * FACE_OUTSET)
                    .setColor(r, g, b, a)
                    .setUv(vu[i], vv[i])
                    .setOverlay(CUTOUT_WHITEN_OVERLAY)
                    .setLight(light)
                    .setNormal(pose, -nx, -ny, -nz);
            }
        }
    }

    private static void renderFullBlockFaces(
        Level level,
        BlockPos pos,
        BlockPos.MutableBlockPos neighborPos,
        PoseStack.Pose pose,
        VertexConsumer consumer,
        int r, int g, int b, int a
    ) {
        for (Direction dir : Direction.values()) {
            neighborPos.setWithOffset(pos, dir);
            BlockState neighbor = level.getBlockState(neighborPos);
            if (neighbor.isSolidRender(level, neighborPos)) {
                continue;
            }
            int light = boostedLight(level, neighborPos);
            emitFace(pose, consumer, dir, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, FACE_OUTSET, r, g, b, a, light);
        }
    }

    private static int boostedLight(Level level, BlockPos pos) {
        int packed = LevelRenderer.getLightColor(level, pos);
        int block = Math.max(LightTexture.block(packed), 12);
        int sky = Math.max(LightTexture.sky(packed), 12);
        return LightTexture.pack(block, sky);
    }

    private static void emitFace(
        PoseStack.Pose pose,
        VertexConsumer consumer,
        Direction dir,
        float x0, float y0, float z0,
        float x1, float y1, float z1,
        float outset,
        int r, int g, int b, int a,
        int light
    ) {
        switch (dir) {
            case UP -> {
                float y = y1 + outset;
                quad(pose, consumer, x0, y, z0, x0, y, z1, x1, y, z1, x1, y, z0, 0, 1, 0, r, g, b, a, light);
            }
            case DOWN -> {
                float y = y0 - outset;
                quad(pose, consumer, x0, y, z1, x0, y, z0, x1, y, z0, x1, y, z1, 0, -1, 0, r, g, b, a, light);
            }
            case NORTH -> {
                float z = z0 - outset;
                quad(pose, consumer, x1, y1, z, x1, y0, z, x0, y0, z, x0, y1, z, 0, 0, -1, r, g, b, a, light);
            }
            case SOUTH -> {
                float z = z1 + outset;
                quad(pose, consumer, x0, y1, z, x0, y0, z, x1, y0, z, x1, y1, z, 0, 0, 1, r, g, b, a, light);
            }
            case WEST -> {
                float x = x0 - outset;
                quad(pose, consumer, x, y1, z0, x, y0, z0, x, y0, z1, x, y1, z1, -1, 0, 0, r, g, b, a, light);
            }
            case EAST -> {
                float x = x1 + outset;
                quad(pose, consumer, x, y1, z1, x, y0, z1, x, y0, z0, x, y1, z0, 1, 0, 0, r, g, b, a, light);
            }
        }
    }

    private static void quad(
        PoseStack.Pose pose,
        VertexConsumer consumer,
        float x0, float y0, float z0,
        float x1, float y1, float z1,
        float x2, float y2, float z2,
        float x3, float y3, float z3,
        float nx, float ny, float nz,
        int r, int g, int b, int a,
        int light
    ) {
        vertex(pose, consumer, x0, y0, z0, 0.0F, 0.0F, nx, ny, nz, r, g, b, a, light);
        vertex(pose, consumer, x1, y1, z1, 0.0F, 1.0F, nx, ny, nz, r, g, b, a, light);
        vertex(pose, consumer, x2, y2, z2, 1.0F, 1.0F, nx, ny, nz, r, g, b, a, light);
        vertex(pose, consumer, x3, y3, z3, 1.0F, 0.0F, nx, ny, nz, r, g, b, a, light);
    }

    private static void vertex(
        PoseStack.Pose pose,
        VertexConsumer consumer,
        float x, float y, float z,
        float u, float v,
        float nx, float ny, float nz,
        int r, int g, int b, int a,
        int light
    ) {
        consumer.addVertex(pose, x, y, z)
            .setColor(r, g, b, a)
            .setUv(u, v)
            .setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(light)
            .setNormal(pose, nx, ny, nz);
    }
}
