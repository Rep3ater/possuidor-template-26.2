package ladysnake.requiem.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.locki.PlayerOrbitingSoulManager;
import ladysnake.requiem.common.locki.SoulColorPalette;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders pixel-art extracted souls with directional simulated white fiery smoke
 * and velocity-based motion-blur smear for orbiting orbs, hand-held souls, and reactors.
 */
public final class ExtractedSoulRenderer {
    public static final ResourceLocation SOUL_PIXEL_ATLAS = Requiem.id("textures/misc/soul_pixel_atlas.png");
    private static final int MAX_ORBITING_ORBS = 12;

    // 4 quadrants of the 32x32 pixel atlas (GL_NEAREST)
    private static final float UV_HALF = 0.5F;

    public record OrbitEntry(
        List<Integer> tints,
        boolean hasBound,
        boolean hasHeld,
        int heldTintRgb,
        boolean heldBound,
        String heldBoundName
    ) {}

    public record OrbHitResult(int ownerEntityId, int orbIndex) {}

    private static final class FlamePuff {
        double x, y, z;
        double vx, vy, vz;
        float age;
        float maxAge;
        float seed;
        boolean active;
    }

    private static final class SoulSimState {
        double lastX, lastY, lastZ;
        boolean initialized;
        double velX, velY, velZ;
        float spawnAccum;
        long lastMillis;
        int nextPuff;
        final FlamePuff[] puffs = new FlamePuff[9];

        SoulSimState() {
            for (int i = 0; i < puffs.length; i++) {
                puffs[i] = new FlamePuff();
            }
        }
    }

    private static final Map<Integer, OrbitEntry> ORBITING = new ConcurrentHashMap<>();
    private static final Map<Long, SoulSimState> SIM_STATES = new HashMap<>();

    private ExtractedSoulRenderer() {}

    public static void acceptSync(RequiemNetworking.OrbitingSoulsSyncPayload payload) {
        if (payload.tintColors().isEmpty() && !payload.hasHeldSoul()) {
            ORBITING.remove(payload.entityId());
        } else {
            ORBITING.put(payload.entityId(), new OrbitEntry(
                List.copyOf(payload.tintColors()),
                payload.hasBoundSoul(),
                payload.hasHeldSoul(),
                payload.heldTintRgb(),
                payload.heldBound(),
                payload.heldBoundName()
            ));
        }
    }

    public static void clear() {
        ORBITING.clear();
        SIM_STATES.clear();
    }

    public static @Nullable OrbitEntry getEntry(Player player) {
        return player == null ? null : ORBITING.get(player.getId());
    }

    public static boolean isHoldingSoulClient(Player player) {
        OrbitEntry entry = getEntry(player);
        return entry != null && entry.hasHeld();
    }

    /** Finds a spinning orb targeted by the local player's bare-handed punch. */
    public static @Nullable OrbHitResult findAttackedOrbitingOrb(Minecraft mc, Vec3 eye, Vec3 look) {
        if (mc.level == null || mc.player == null) return null;
        float partialTick = mc.getTimer().getGameTimeDeltaPartialTick(false);
        Vec3 end = eye.add(look.scale(4.5D));
        OrbHitResult best = null;
        double bestDistSq = 25.0D;

        for (Player owner : mc.level.players()) {
            if (owner.isRemoved() || owner.isSpectator()) continue;
            if (owner != mc.player && owner.distanceToSqr(mc.player) > 36.0D) continue;
            OrbitEntry entry = ORBITING.get(owner.getId());
            if (entry == null || entry.tints().isEmpty()) continue;

            int visible = Math.min(entry.tints().size(), MAX_ORBITING_ORBS);
            double px = Mth.lerp(partialTick, owner.xOld, owner.getX());
            double py = Mth.lerp(partialTick, owner.yOld, owner.getY());
            double pz = Mth.lerp(partialTick, owner.zOld, owner.getZ());
            float time = owner.tickCount + partialTick;

            for (int i = 0; i < visible; i++) {
                Vec3 orbPos = PlayerOrbitingSoulManager.computeOrbWorldPos(px, py, pz, time, i, visible);
                AABB box = AABB.ofSize(orbPos, 0.85D, 0.85D, 0.85D);
                var hit = box.clip(eye, end);
                if (hit.isPresent()) {
                    double d = eye.distanceToSqr(hit.get());
                    if (d < bestDistSq) {
                        bestDistSq = d;
                        best = new OrbHitResult(owner.getId(), i);
                    }
                } else if (owner == mc.player) {
                    // For your own tightly orbiting orbs, also allow direct punch in look cone within 2.5m.
                    Vec3 toOrb = orbPos.subtract(eye);
                    double dist = toOrb.length();
                    if (dist <= 2.5D && dist > 0.05D && toOrb.normalize().dot(look) > 0.86D) {
                        if (dist * dist < bestDistSq) {
                            bestDistSq = dist * dist;
                            best = new OrbHitResult(owner.getId(), i);
                        }
                    }
                }
            }
        }
        return best;
    }

    public static void tickParticles() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        for (Player player : mc.level.players()) {
            OrbitEntry entry = ORBITING.get(player.getId());
            if (entry == null || entry.tints().isEmpty()) continue;
            if (player.tickCount % 4 != 0) continue;

            int visible = Math.min(entry.tints().size(), MAX_ORBITING_ORBS);
            float time = player.tickCount;
            for (int i = 0; i < Math.min(visible, 3); i++) {
                int idx = (player.tickCount / 4 + i) % visible;
                int tint = entry.tints().get(idx);
                SoulColorPalette.SoulColors colors = SoulColorPalette.derive(tint);
                Vec3 orbPos = PlayerOrbitingSoulManager.computeOrbWorldPos(player.getX(), player.getY(), player.getZ(), time, idx, visible);

                if (player.tickCount % 8 == 0) {
                    mc.level.addParticle(ParticleTypes.SMOKE, orbPos.x, orbPos.y + 0.14D, orbPos.z, 0.0D, 0.025D, 0.0D);
                    mc.level.addParticle(new DustParticleOptions(new Vector3f(
                        SoulColorPalette.redF(colors.coreRgb()),
                        SoulColorPalette.greenF(colors.coreRgb()),
                        SoulColorPalette.blueF(colors.coreRgb())
                    ), 0.72F), orbPos.x, orbPos.y, orbPos.z, 0.0D, 0.01D, 0.0D);
                }
            }
        }
    }

    /** Renders the caught soul floating right in the player's empty bare first-person hand. */
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || event.getHand() != InteractionHand.MAIN_HAND) return;
        if (!mc.player.getMainHandItem().isEmpty()) return;
        OrbitEntry entry = ORBITING.get(mc.player.getId());
        if (entry == null || !entry.hasHeld()) return;

        PoseStack pose = event.getPoseStack();
        float swing = event.getSwingProgress();
        float swingSin = Mth.sin(swing * Mth.PI);
        float time = (mc.player.tickCount + event.getPartialTick()) * 0.12F;

        bindCrispPixelAtlas();
        pose.pushPose();
        pose.translate(0.36F - swingSin * 0.16F, -0.22F - event.getEquipProgress() * 0.35F + swingSin * 0.12F, -0.62F - swingSin * 0.15F);
        Matrix4f mat = pose.last().pose();

        Vector3f camRight = new Vector3f(1.0F, 0.0F, 0.0F);
        Vector3f camUp = new Vector3f(0.0F, 1.0F, 0.0F);
        Vector3f camBack = new Vector3f(0.0F, 0.0F, 1.0F);

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        float vx = -swingSin * 1.4F;
        float vy = swingSin * 2.2F;
        addSimulatedPixelSoul(buf, mat,
            0.0F, 0.0F, 0.0F,
            0.0F, 0.0F, 0.0F,
            0.13F, time, entry.heldTintRgb(),
            (long) mc.player.getId() * 1000L + 999L,
            vx, vy, 0.0F, true,
            camRight, camUp, camBack);

        MeshData mesh = buf.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
        pose.popPose();
        endPixelAtlas();
    }

    public static void renderWorldOrbs(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        Quaternionf camRot = camera.rotation();
        Vector3f camRight = new Vector3f(1.0F, 0.0F, 0.0F).rotate(camRot);
        Vector3f camUp = new Vector3f(0.0F, 1.0F, 0.0F).rotate(camRot);
        Vector3f camBack = new Vector3f(0.0F, 0.0F, 1.0F).rotate(camRot);

        PoseStack pose = event.getPoseStack();
        bindCrispPixelAtlas();

        pose.pushPose();
        Matrix4f mat = pose.last().pose();
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        boolean any = false;

        for (Player player : mc.level.players()) {
            if (player.isRemoved() || player.isSpectator()) continue;
            OrbitEntry entry = ORBITING.get(player.getId());
            if (entry == null) continue;

            double px = Mth.lerp(partialTick, player.xOld, player.getX());
            double py = Mth.lerp(partialTick, player.yOld, player.getY());
            double pz = Mth.lerp(partialTick, player.zOld, player.getZ());
            float time = player.tickCount + partialTick;

            int visible = Math.min(entry.tints().size(), MAX_ORBITING_ORBS);
            for (int i = 0; i < visible; i++) {
                Vec3 worldPos = PlayerOrbitingSoulManager.computeOrbWorldPos(px, py, pz, time, i, visible);
                int tintRgb = entry.tints().get(i);
                long key = ((long) player.getId() << 8) | i;
                addSimulatedPixelSoul(buf, mat,
                    (float) (worldPos.x - camPos.x),
                    (float) (worldPos.y - camPos.y),
                    (float) (worldPos.z - camPos.z),
                    worldPos.x, worldPos.y, worldPos.z,
                    0.22F, time * 0.12F + i * 1.3F, tintRgb,
                    key,
                    0.0F, 0.0F, 0.0F, false,
                    camRight, camUp, camBack);
                any = true;
            }

            // Render held soul in third-person / remote players' right hand
            if (entry.hasHeld() && player.getMainHandItem().isEmpty()
                    && (player != mc.player || mc.options.getCameraType() != CameraType.FIRST_PERSON)) {
                float bodyYawRad = Mth.lerp(partialTick, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
                double forwardX = -Math.sin(bodyYawRad);
                double forwardZ = Math.cos(bodyYawRad);
                double rightX = -forwardZ;
                double rightZ = forwardX;
                double hx = px + forwardX * 0.42D + rightX * 0.34D;
                double hy = py + (player.isCrouching() ? 0.85D : 1.06D);
                double hz = pz + forwardZ * 0.42D + rightZ * 0.34D;
                long key = ((long) player.getId() << 8) | 0xFE;
                addSimulatedPixelSoul(buf, mat,
                    (float) (hx - camPos.x),
                    (float) (hy - camPos.y),
                    (float) (hz - camPos.z),
                    hx, hy, hz,
                    0.18F, time * 0.15F, entry.heldTintRgb(),
                    key,
                    0.0F, 0.0F, 0.0F, false,
                    camRight, camUp, camBack);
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
        endPixelAtlas();
    }

    public static void bindCrispPixelAtlas() {
        AbstractTexture tex = Minecraft.getInstance().getTextureManager().getTexture(SOUL_PIXEL_ATLAS);
        tex.setFilter(false, false); // Force crisp GL_NEAREST Minecraft pixel art
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, SOUL_PIXEL_ATLAS);
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    public static void endPixelAtlas() {
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    /**
     * Simulates directional white fiery smoke + velocity smear trail and draws the crisp 3-layer
     * pixel-art soul sprite (dark pixel outline -> warm cream ball -> jagged tinted core).
     */
    public static void addSimulatedPixelSoul(BufferBuilder buf, Matrix4f mat,
            float renderX, float renderY, float renderZ,
            double simWorldX, double simWorldY, double simWorldZ,
            float halfSize, float phase, int coreTintRgb,
            long simKey,
            float overrideVelX, float overrideVelY, float overrideVelZ, boolean useOverrideVel,
            Vector3f right, Vector3f up, Vector3f towardCam) {
        SoulColorPalette.SoulColors colors = SoulColorPalette.derive(coreTintRgb);

        SoulSimState sim = SIM_STATES.computeIfAbsent(simKey, k -> new SoulSimState());
        long now = Util.getMillis();
        float dt = sim.lastMillis == 0L ? 0.016F : Mth.clamp((now - sim.lastMillis) / 1000.0F, 0.002F, 0.05F);
        sim.lastMillis = now;

        if (useOverrideVel) {
            sim.velX = Mth.lerp(0.35D, sim.velX, overrideVelX);
            sim.velY = Mth.lerp(0.35D, sim.velY, overrideVelY);
            sim.velZ = Mth.lerp(0.35D, sim.velZ, overrideVelZ);
        } else if (!sim.initialized) {
            sim.lastX = simWorldX;
            sim.lastY = simWorldY;
            sim.lastZ = simWorldZ;
            sim.initialized = true;
        } else {
            double invDt = 1.0D / dt;
            double ivx = (simWorldX - sim.lastX) * invDt;
            double ivy = (simWorldY - sim.lastY) * invDt;
            double ivz = (simWorldZ - sim.lastZ) * invDt;
            // Ignore huge teleports so smear doesn't stretch across chunk reloads
            if (ivx * ivx + ivy * ivy + ivz * ivz < 1200.0D) {
                sim.velX = Mth.lerp(0.42D, sim.velX, ivx);
                sim.velY = Mth.lerp(0.42D, sim.velY, ivy);
                sim.velZ = Mth.lerp(0.42D, sim.velZ, ivz);
            }
            sim.lastX = simWorldX;
            sim.lastY = simWorldY;
            sim.lastZ = simWorldZ;
        }

        // Advance and emit directional simulated white-fiery-smoke puffs
        double speed = Math.sqrt(sim.velX * sim.velX + sim.velY * sim.velY + sim.velZ * sim.velZ);
        sim.spawnAccum += dt * (float) (20.0D + Math.min(28.0D, speed * 2.5D));
        while (sim.spawnAccum >= 1.0F) {
            sim.spawnAccum -= 1.0F;
            FlamePuff puff = sim.puffs[sim.nextPuff];
            sim.nextPuff = (sim.nextPuff + 1) % sim.puffs.length;
            puff.active = true;
            puff.age = 0.0F;
            puff.maxAge = 0.34F + ((sim.nextPuff * 37) % 10) * 0.015F;
            puff.seed = phase * 3.1F + sim.nextPuff * 1.9F;
            double invSp = speed > 0.2D ? (1.0D / speed) : 0.0D;
            double rearX = -sim.velX * invSp * halfSize * 0.35D;
            double rearY = -sim.velY * invSp * halfSize * 0.35D + halfSize * 0.55D;
            double rearZ = -sim.velZ * invSp * halfSize * 0.35D;
            puff.x = rearX + Math.sin(puff.seed) * halfSize * 0.18D;
            puff.y = rearY;
            puff.z = rearZ + Math.cos(puff.seed) * halfSize * 0.18D;
            // Trail opposite velocity + upward thermal flame lift
            puff.vx = -sim.velX * 0.44D + Math.sin(puff.seed * 1.7F) * 0.14D;
            puff.vy = -sim.velY * 0.36D + 0.72D + Math.min(0.45D, speed * 0.04D);
            puff.vz = -sim.velZ * 0.44D + Math.cos(puff.seed * 1.3F) * 0.14D;
        }

        int whiteFlameRgb = SoulColorPalette.blendRgb(0xFFFDF8, colors.coreRgb(), 0.14F);
        int midSmokeRgb = SoulColorPalette.blendRgb(0xDCD0D6, colors.wispRgb(), 0.55F);

        for (FlamePuff puff : sim.puffs) {
            if (!puff.active) continue;
            puff.age += dt;
            if (puff.age >= puff.maxAge) {
                puff.active = false;
                continue;
            }
            float t = puff.age / puff.maxAge;
            puff.vy += 1.35D * dt; // buoyancy lifts flame upward cleanly
            double curl = Math.sin(puff.age * 16.0F + puff.seed) * 0.45D * dt;
            puff.vx = puff.vx * (1.0D - 2.4D * dt) + curl;
            puff.vz = puff.vz * (1.0D - 2.4D * dt) + Math.cos(puff.age * 14.0F + puff.seed) * 0.45D * dt;
            puff.x += puff.vx * dt;
            puff.y += puff.vy * dt;
            puff.z += puff.vz * dt;

            int flameRgb;
            int alpha;
            if (t < 0.38F) {
                flameRgb = whiteFlameRgb;
                alpha = Math.round(230 * (1.0F - t * 0.25F));
            } else if (t < 0.72F) {
                flameRgb = midSmokeRgb;
                alpha = Math.round(195 * (1.0F - (t - 0.38F) * 0.5F));
            } else {
                flameRgb = colors.outlineRgb();
                alpha = Math.round(150 * (1.0F - (t - 0.72F) / 0.28F));
            }
            float puffSize = halfSize * (0.76F - 0.48F * t);
            putAtlasQuad(buf, mat,
                renderX + (float) puff.x,
                renderY + (float) puff.y,
                renderZ + (float) puff.z,
                puffSize, puffSize,
                0.5F, 0.5F, 1.0F, 1.0F,
                flameRgb, Math.max(8, alpha),
                right, up, towardCam, -0.004F * (1.0F + t));
        }

        // Motion-blur velocity smear quads behind fast-moving souls
        if (speed > 1.35D) {
            Vector3f velVec = new Vector3f((float) sim.velX, (float) sim.velY, (float) sim.velZ).normalize();
            float smearLen = Mth.clamp((float) ((speed - 1.35D) * 0.042D), 0.04F, halfSize * 3.8F);
            float vU = velVec.dot(right);
            float vV = velVec.dot(up);
            float projLen = Mth.sqrt(vU * vU + vV * vV);
            float dirU = projLen > 0.01F ? vU / projLen : 1.0F;
            float dirV = projLen > 0.01F ? vV / projLen : 0.0F;
            float stretch = 1.0F + Mth.clamp((float) ((speed - 1.35D) * 0.14D), 0.1F, 1.5F);

            for (int m = 1; m <= 5; m++) {
                float k = m / 5.0F;
                float mx = renderX - velVec.x * smearLen * k;
                float my = renderY - velVec.y * smearLen * k;
                float mz = renderZ - velVec.z * smearLen * k;
                int smearRgb = (m <= 2) ? colors.coreRgb() : colors.shellRgb();
                int smearAlpha = Math.round(135 * (1.0F - k * 0.78F));
                putStretchedAtlasQuad(buf, mat, mx, my, mz,
                    halfSize * (0.95F - k * 0.25F), stretch, dirU, dirV,
                    0.5F, 0.0F, 1.0F, 0.5F,
                    smearRgb, smearAlpha, right, up, towardCam, -0.002F * m);
            }
        }

        // Crisp 3-layer pixel orb sprite (Outline -> Warm Cream Shell -> Jagged Tinted Core)
        putAtlasQuad(buf, mat, renderX, renderY, renderZ,
            halfSize * 1.12F, halfSize * 1.12F,
            0.0F, 0.0F, UV_HALF, UV_HALF,
            colors.outlineRgb(), 250,
            right, up, towardCam, 0.002F);

        putAtlasQuad(buf, mat, renderX, renderY, renderZ,
            halfSize, halfSize,
            UV_HALF, 0.0F, 1.0F, UV_HALF,
            colors.shellRgb(), 255,
            right, up, towardCam, 0.005F);

        float corePulse = 1.0F + 0.09F * Mth.sin(phase * 3.4F);
        putAtlasQuad(buf, mat, renderX, renderY, renderZ,
            halfSize * corePulse, halfSize * corePulse,
            0.0F, UV_HALF, UV_HALF, 1.0F,
            colors.coreRgb(), 255,
            right, up, towardCam, 0.008F);
    }

    private static void putAtlasQuad(BufferBuilder buf, Matrix4f mat,
            float cx, float cy, float cz, float hw, float hh,
            float u0, float v0, float u1, float v1,
            int rgb, int alpha, Vector3f right, Vector3f up, Vector3f towardCam, float depthOffset) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        float bx = cx + towardCam.x * depthOffset;
        float by = cy + towardCam.y * depthOffset;
        float bz = cz + towardCam.z * depthOffset;

        emitTexVertex(buf, mat, bx, by, bz, -hw, -hh, u0, v1, right, up, r, g, b, alpha);
        emitTexVertex(buf, mat, bx, by, bz, hw, -hh, u1, v1, right, up, r, g, b, alpha);
        emitTexVertex(buf, mat, bx, by, bz, hw, hh, u1, v0, right, up, r, g, b, alpha);
        emitTexVertex(buf, mat, bx, by, bz, -hw, hh, u0, v0, right, up, r, g, b, alpha);
    }

    private static void putStretchedAtlasQuad(BufferBuilder buf, Matrix4f mat,
            float cx, float cy, float cz, float halfRadius, float stretchAlongDir,
            float dirU, float dirV,
            float u0, float v0, float u1, float v1,
            int rgb, int alpha, Vector3f right, Vector3f up, Vector3f towardCam, float depthOffset) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        float bx = cx + towardCam.x * depthOffset;
        float by = cy + towardCam.y * depthOffset;
        float bz = cz + towardCam.z * depthOffset;

        float perpU = -dirV;
        float perpV = dirU;
        float ax = dirU * halfRadius * stretchAlongDir;
        float ay = dirV * halfRadius * stretchAlongDir;
        float px = perpU * halfRadius * 0.85F;
        float py = perpV * halfRadius * 0.85F;

        emitTexVertex(buf, mat, bx, by, bz, -ax - px, -ay - py, u0, v1, right, up, r, g, b, alpha);
        emitTexVertex(buf, mat, bx, by, bz, ax - px, ay - py, u1, v1, right, up, r, g, b, alpha);
        emitTexVertex(buf, mat, bx, by, bz, ax + px, ay + py, u1, v0, right, up, r, g, b, alpha);
        emitTexVertex(buf, mat, bx, by, bz, -ax + px, -ay + py, u0, v0, right, up, r, g, b, alpha);
    }

    private static void emitTexVertex(BufferBuilder buf, Matrix4f mat,
            float bx, float by, float bz, float uPlane, float vPlane, float texU, float texV,
            Vector3f right, Vector3f up, int r, int g, int b, int a) {
        buf.addVertex(mat,
            bx + right.x * uPlane + up.x * vPlane,
            by + right.y * uPlane + up.y * vPlane,
            bz + right.z * uPlane + up.z * vPlane
        ).setUv(texU, texV).setColor(r, g, b, a);
    }
}
