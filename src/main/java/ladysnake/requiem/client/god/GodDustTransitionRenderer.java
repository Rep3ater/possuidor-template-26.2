package ladysnake.requiem.client.god;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import ladysnake.requiem.common.god.GodAbilitySystem;
import ladysnake.requiem.common.god.GodColorUtil;
import ladysnake.requiem.common.god.GodCutsceneStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Renders 3D humanoid model-to-dust dissolution when a God player enters Spectator mode,
 * and 3D dust-to-model assembly before revealing the player when returning from Spectator to Survival.
 */
public final class GodDustTransitionRenderer {
    public static final int DISSOLVE_DURATION_TICKS = 42;
    public static final int MATERIALIZE_DURATION_TICKS = 46;
    public static final int MATERIALIZE_REVEAL_TICK = 38;
    private static final int MOTES_PER_HUMANOID = 360;

    public static final class HumanoidDustMote {
        public final float localX;
        public final float localY;
        public final float localZ;
        public final float driftOutX;
        public final float driftOutY;
        public final float driftOutZ;
        public final float swirlPhase;
        public final float staggerThreshold;
        public final float baseSize;
        public final int color;

        public HumanoidDustMote(
            float localX, float localY, float localZ,
            float driftOutX, float driftOutY, float driftOutZ,
            float swirlPhase, float staggerThreshold,
            float baseSize, int color
        ) {
            this.localX = localX;
            this.localY = localY;
            this.localZ = localZ;
            this.driftOutX = driftOutX;
            this.driftOutY = driftOutY;
            this.driftOutZ = driftOutZ;
            this.swirlPhase = swirlPhase;
            this.staggerThreshold = staggerThreshold;
            this.baseSize = baseSize;
            this.color = color;
        }
    }

    public static final class DustTransitionEffect {
        public final int entityId;
        public final boolean materializing;
        public double anchorX, anchorY, anchorZ;
        public float anchorYaw;
        public final int primaryColor;
        public final int secondaryColor;
        public final int totalTicks;
        public int elapsedTicks;
        public final List<HumanoidDustMote> motes;

        public DustTransitionEffect(
            int entityId,
            boolean materializing,
            double x, double y, double z,
            float yaw,
            int primaryColor,
            int secondaryColor
        ) {
            this.entityId = entityId;
            this.materializing = materializing;
            this.anchorX = x;
            this.anchorY = y;
            this.anchorZ = z;
            this.anchorYaw = yaw;
            this.primaryColor = primaryColor;
            this.secondaryColor = secondaryColor;
            this.totalTicks = materializing ? MATERIALIZE_DURATION_TICKS : DISSOLVE_DURATION_TICKS;
            this.elapsedTicks = 0;
            this.motes = generateHumanoidMotes(primaryColor, secondaryColor, materializing);
        }
    }

    private static final List<DustTransitionEffect> ACTIVE_TRANSITIONS = new ArrayList<>();
    private static final Map<Integer, Boolean> LAST_SPECTATOR_STATE = new HashMap<>();

    private GodDustTransitionRenderer() { }

    public static void clear() {
        ACTIVE_TRANSITIONS.clear();
        LAST_SPECTATOR_STATE.clear();
    }

    public static void startTransition(
        int entityId,
        boolean materializing,
        double x, double y, double z,
        float yaw,
        int primaryColor,
        int secondaryColor
    ) {
        ACTIVE_TRANSITIONS.removeIf(e -> e.entityId == entityId);
        ACTIVE_TRANSITIONS.add(new DustTransitionEffect(
            entityId, materializing, x, y, z, yaw, primaryColor, secondaryColor
        ));
        LAST_SPECTATOR_STATE.put(entityId, !materializing);

        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            mc.level.playLocalSound(
                x, y + 1.0D, z,
                materializing ? SoundEvents.RESPAWN_ANCHOR_CHARGE : SoundEvents.SOUL_ESCAPE.value(),
                SoundSource.PLAYERS,
                1.1F,
                materializing ? 1.15F : 0.78F,
                false
            );
            mc.level.playLocalSound(
                x, y + 1.0D, z,
                SoundEvents.SAND_STEP,
                SoundSource.PLAYERS,
                0.9F,
                0.75F,
                false
            );
        }
    }

    /**
     * Returns true while a God player is re-materializing from Spectator into Survival
     * and the dust particles are still assembling the 3D humanoid silhouette prior to revealing the player.
     */
    public static boolean shouldHidePlayerDuringMaterialize(int entityId) {
        for (DustTransitionEffect effect : ACTIVE_TRANSITIONS) {
            if (effect.entityId == entityId && effect.materializing && effect.elapsedTicks < MATERIALIZE_REVEAL_TICK) {
                return true;
            }
        }
        return false;
    }

    private static List<HumanoidDustMote> generateHumanoidMotes(
        int primaryColor,
        int secondaryColor,
        boolean materializing
    ) {
        List<HumanoidDustMote> list = new ArrayList<>(MOTES_PER_HUMANOID);
        RandomSource rand = RandomSource.create(0x60D0D57L ^ System.nanoTime());

        // 6 anatomical humanoid bounding boxes in local player space:
        // [0] Head (64), [1] Torso (84), [2] Right Arm (52), [3] Left Arm (52), [4] Right Leg (54), [5] Left Leg (54)
        float[][] boxes = new float[][] {
            { -0.25F, 1.40F, -0.25F,  0.25F, 1.90F,  0.25F, 64 },
            { -0.25F, 0.70F, -0.14F,  0.25F, 1.40F,  0.14F, 84 },
            { -0.50F, 0.70F, -0.14F, -0.25F, 1.40F,  0.14F, 52 },
            {  0.25F, 0.70F, -0.14F,  0.50F, 1.40F,  0.14F, 52 },
            { -0.25F, 0.02F, -0.14F,  0.00F, 0.70F,  0.14F, 54 },
            {  0.00F, 0.02F, -0.14F,  0.25F, 0.70F,  0.14F, 54 }
        };

        for (float[] b : boxes) {
            int count = Math.round(b[6]);
            for (int i = 0; i < count; i++) {
                float lx = Mth.lerp(rand.nextFloat(), b[0], b[3]);
                float ly = Mth.lerp(rand.nextFloat(), b[1], b[4]);
                float lz = Mth.lerp(rand.nextFloat(), b[2], b[5]);

                double angle = rand.nextDouble() * Math.PI * 2.0D;
                float radius = 1.25F + rand.nextFloat() * 1.85F;
                float dx = (float) Math.cos(angle) * radius;
                float dy = (rand.nextFloat() - 0.15F) * 1.55F;
                float dz = (float) Math.sin(angle) * radius;

                float heightFrac = Mth.clamp(ly / 1.90F, 0.0F, 1.0F);
                // Dissolve erodes from head/top downward; Materialize builds from feet/bottom upward
                float stagger = materializing
                    ? (heightFrac * 0.42F + rand.nextFloat() * 0.08F)
                    : ((1.0F - heightFrac) * 0.42F + rand.nextFloat() * 0.08F);

                int color = GodColorUtil.lerpRgb(primaryColor, secondaryColor, heightFrac);
                float size = 0.032F + rand.nextFloat() * 0.024F;
                list.add(new HumanoidDustMote(
                    lx, ly, lz,
                    dx, dy, dz,
                    rand.nextFloat() * ((float) Math.PI * 2.0F),
                    stagger,
                    size,
                    color
                ));
            }
        }
        return list;
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            clear();
            return;
        }

        // Detect Spectator <-> Survival transitions on all loaded God players
        for (Player player : mc.level.players()) {
            boolean isGod = GodClientState.isGod(player.getId()) || player.getTags().contains(GodAbilitySystem.TAG);
            if (!isGod) {
                LAST_SPECTATOR_STATE.remove(player.getId());
                continue;
            }
            boolean nowSpec = player.isSpectator();
            Boolean prevSpec = LAST_SPECTATOR_STATE.put(player.getId(), nowSpec);
            if (prevSpec != null && prevSpec != nowSpec) {
                int primary = GodClientState.primaryColor(player.getId());
                int secondary = GodClientState.secondaryColor(player.getId());
                startTransition(
                    player.getId(),
                    !nowSpec,
                    player.getX(), player.getY(), player.getZ(),
                    player.getYRot(),
                    primary, secondary
                );
            }
        }

        Iterator<DustTransitionEffect> it = ACTIVE_TRANSITIONS.iterator();
        while (it.hasNext()) {
            DustTransitionEffect effect = it.next();
            effect.elapsedTicks++;
            if (effect.elapsedTicks >= effect.totalTicks) {
                it.remove();
                continue;
            }

            if (effect.materializing) {
                Entity live = mc.level.getEntity(effect.entityId);
                if (live != null) {
                    effect.anchorX = live.getX();
                    effect.anchorY = live.getY();
                    effect.anchorZ = live.getZ();
                    effect.anchorYaw = live.getYRot();
                }
            }

            // Emit a few vanilla DustParticleOptions wisp accents around the forming/dissolving statue
            if (effect.elapsedTicks % 2 == 0) {
                RandomSource rand = mc.level.random;
                for (int i = 0; i < 3; i++) {
                    int rgb = (i % 2 == 0) ? effect.primaryColor : effect.secondaryColor;
                    mc.level.addParticle(
                        new DustParticleOptions(GodColorUtil.toRgbVector(rgb), 0.78F),
                        effect.anchorX + (rand.nextDouble() - 0.5D) * 0.8D,
                        effect.anchorY + rand.nextDouble() * 1.8D,
                        effect.anchorZ + (rand.nextDouble() - 0.5D) * 0.8D,
                        0.0D, 0.02D, 0.0D
                    );
                }
            }
        }
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || ACTIVE_TRANSITIONS.isEmpty()) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camPos = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        pose.pushPose();
        Matrix4f mat = pose.last().pose();
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean any = false;

        for (DustTransitionEffect effect : ACTIVE_TRANSITIONS) {
            float overallT = Mth.clamp((effect.elapsedTicks + partialTick) / (float) effect.totalTicks, 0.0F, 1.0F);
            float yawRad = (float) Math.toRadians(effect.anchorYaw);
            float cosY = Mth.cos(yawRad);
            float sinY = Mth.sin(yawRad);

            for (HumanoidDustMote m : effect.motes) {
                // Local-to-world body part position
                float bodyX = m.localX * cosY - m.localZ * sinY;
                float bodyY = m.localY;
                float bodyZ = m.localX * sinY + m.localZ * cosY;

                float mx;
                float my;
                float mz;
                float alphaFrac;

                if (!effect.materializing) {
                    // Dissolve into Spectator: hold 3D player model silhouette until staggerThreshold, then blow away into dust
                    float localProgress = GodCutsceneStage.subPhase(overallT, m.staggerThreshold, 1.0F);
                    float drift = GodCutsceneStage.easeInOutCubic(localProgress);
                    float swirl = drift * 1.85F;
                    mx = bodyX + m.driftOutX * drift + Mth.cos(m.swirlPhase + swirl) * 0.18F * drift;
                    my = bodyY + m.driftOutY * drift + drift * 0.35F;
                    mz = bodyZ + m.driftOutZ * drift + Mth.sin(m.swirlPhase + swirl) * 0.18F * drift;
                    alphaFrac = 1.0F - localProgress * localProgress;
                } else {
                    // Materialize into Survival: converge from scattered dust cloud into 3D player model silhouette
                    float convergeEnd = Mth.clamp(m.staggerThreshold + 0.44F, 0.45F, 0.84F);
                    float localProgress = GodCutsceneStage.subPhase(overallT, m.staggerThreshold * 0.5F, convergeEnd);
                    float inv = 1.0F - GodCutsceneStage.easeInOutCubic(localProgress);
                    float swirl = inv * 2.2F;
                    mx = bodyX + m.driftOutX * inv + Mth.cos(m.swirlPhase + swirl) * 0.22F * inv;
                    my = bodyY + m.driftOutY * inv;
                    mz = bodyZ + m.driftOutZ * inv + Mth.sin(m.swirlPhase + swirl) * 0.22F * inv;

                    if (overallT < 0.82F) {
                        alphaFrac = Mth.clamp(overallT * 3.2F, 0.15F, 1.0F);
                    } else {
                        // Smooth dissipate as the solid player is revealed out of the dust statue
                        alphaFrac = 1.0F - ((overallT - 0.82F) / 0.18F);
                    }
                }

                int alpha = Mth.clamp(Math.round(alphaFrac * 245.0F), 0, 245);
                if (alpha <= 4) {
                    continue;
                }

                float wx = (float) (effect.anchorX + mx - camPos.x);
                float wy = (float) (effect.anchorY + my - camPos.y);
                float wz = (float) (effect.anchorZ + mz - camPos.z);
                float s = m.baseSize;

                // Render crossed 3D dust cubelet/quads
                putVertex(buf, mat, wx - s, wy - s, wz, m.color, alpha);
                putVertex(buf, mat, wx + s, wy - s, wz, m.color, alpha);
                putVertex(buf, mat, wx + s, wy + s, wz, m.color, alpha);
                putVertex(buf, mat, wx - s, wy + s, wz, m.color, alpha);

                putVertex(buf, mat, wx, wy - s, wz - s, m.color, alpha);
                putVertex(buf, mat, wx, wy - s, wz + s, m.color, alpha);
                putVertex(buf, mat, wx, wy + s, wz + s, m.color, alpha);
                putVertex(buf, mat, wx, wy + s, wz - s, m.color, alpha);
                any = true;
            }
        }

        if (any) {
            MeshData mesh = buf.build();
            if (mesh != null) {
                BufferUploader.drawWithShader(mesh);
            }
        }

        pose.popPose();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void putVertex(BufferBuilder buf, Matrix4f mat, float x, float y, float z, int rgb, int alpha) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        buf.addVertex(mat, x, y, z).setColor(r, g, b, alpha);
    }
}
