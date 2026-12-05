package ladysnake.requiem.client.god;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import ladysnake.requiem.common.god.GodColorUtil;
import ladysnake.requiem.common.god.GodCutsceneStage;
import ladysnake.requiem.common.god.GodModCompatHandler;
import ladysnake.requiem.common.god.GodSeveredHeadHelper;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Renders the Domain Expansion "Desolate Sunset Void Plains" 3D environment,
 * the realistic 3D ballistic arterial blood spray & ground blood splatter pools,
 * and the 30-second (600-tick) real-game headless ragdolled corpse with diminishing
 * pulsatile carotid arterial bleeding after a kill finishes.
 */
public final class GodDomainEnvironmentRenderer {
    public static final int RAGDOLL_REAL_GAME_DURATION_TICKS = 30 * 20; // 30 seconds in real game
    private static final int MAX_BLOOD_DROPLETS = 650;
    private static final int MAX_GROUND_SPLATTERS = 280;
    private static final int MAX_DESERT_MOTES = 24;
    private static final int MAX_LENS_DROPS = 36;
    private static final ItemStack SEVERED_HEAD_STACK = new ItemStack(Items.PLAYER_HEAD);

    public static final class BloodDroplet {
        public double x, y, z;
        public double prevX, prevY, prevZ;
        public double vx, vy, vz;
        public float size;
        public int color;
        public int age;
        public int maxAge;
        public boolean isMist;
        public boolean leavesSplatter;

        public BloodDroplet(
            double x, double y, double z,
            double vx, double vy, double vz,
            float size, int color, int maxAge,
            boolean isMist, boolean leavesSplatter
        ) {
            this.x = this.prevX = x;
            this.y = this.prevY = y;
            this.z = this.prevZ = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.size = size;
            this.color = color;
            this.age = 0;
            this.maxAge = maxAge;
            this.isMist = isMist;
            this.leavesSplatter = leavesSplatter;
        }
    }

    public static final class GroundBloodSplatter {
        public final double x, y, z;
        public final float targetRadius;
        public float currentRadius;
        public final float rotationRad;
        public final int color;
        public int age;

        public GroundBloodSplatter(double x, double y, double z, float targetRadius, float rotationRad, int color) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.targetRadius = targetRadius;
            this.currentRadius = targetRadius * 0.35F;
            this.rotationRad = rotationRad;
            this.color = color;
            this.age = 0;
        }
    }

    public static final class DesertMote {
        public double x, y, z;
        public double prevX, prevY, prevZ;
        public double vx, vy, vz;
        public float size;
        public int color;
        public int age;
        public int maxAge;
        public boolean isSmokeWisp;
    }

    public static final class LensBloodDrop {
        public final float normX;
        public float normY;
        public final float radiusPx;
        public final int color;
        public int age;
        public final int maxAge;

        public LensBloodDrop(float normX, float normY, float radiusPx, int color, int maxAge) {
            this.normX = normX;
            this.normY = normY;
            this.radiusPx = radiusPx;
            this.color = color;
            this.age = 0;
            this.maxAge = maxAge;
        }
    }

    /**
     * Persistent 3D ragdolled corpse that stays on the ground for 30 seconds (600 ticks)
     * in the real game after a kill, headless and spraying diminishing pulsatile arterial blood.
     */
    public static final class RagdollCorpseEntry {
        public final int sourceEntityId;
        public final String victimName;
        public final boolean isMobHead;
        public double x, y, z;
        public float bodyYaw;
        public final boolean headless;
        public final boolean hasSeveredHeadProp;
        public boolean headPickedUp;
        public final ResourceLocation texture;
        public final HumanoidModel<?> model;
        public boolean activeInRealGame;
        public int realGameAgeTicks;

        public RagdollCorpseEntry(
            int sourceEntityId,
            String victimName,
            boolean isMobHead,
            double x, double y, double z,
            float bodyYaw,
            boolean headless,
            boolean hasSeveredHeadProp,
            ResourceLocation texture,
            HumanoidModel<?> model
        ) {
            this.sourceEntityId = sourceEntityId;
            this.victimName = victimName;
            this.isMobHead = isMobHead;
            this.x = x;
            this.y = y;
            this.z = z;
            this.bodyYaw = bodyYaw;
            this.headless = headless;
            this.hasSeveredHeadProp = hasSeveredHeadProp;
            this.headPickedUp = false;
            this.texture = texture;
            this.model = model;
            this.activeInRealGame = false;
            this.realGameAgeTicks = 0;
        }

        public Vec3 severedHeadWorldPos() {
            Vec3 forward = Vec3.directionFromRotation(0.0F, bodyYaw).normalize();
            Vec3 right = new Vec3(-forward.z, 0.0D, forward.x);
            return new Vec3(
                x + forward.x * 1.65D + right.x * 0.55D,
                y + 0.26D,
                z + forward.z * 1.65D + right.z * 0.55D
            );
        }
    }

    private static final List<BloodDroplet> BLOOD_DROPLETS = new ArrayList<>();
    private static final List<GroundBloodSplatter> GROUND_SPLATTERS = new ArrayList<>();
    private static final List<DesertMote> DESERT_MOTES = new ArrayList<>();
    private static final List<LensBloodDrop> LENS_DROPS = new ArrayList<>();
    private static final List<RagdollCorpseEntry> RAGDOLL_CORPSES = new ArrayList<>();

    private static double arenaCenterX = 0.0D;
    private static double arenaBaseY = 64.0D;
    private static double arenaCenterZ = 0.0D;
    private static float arenaYaw = 0.0F;
    private static boolean arenaAnchored = false;
    private static float domainExpansionAlpha = 0.0F;

    private GodDomainEnvironmentRenderer() { }

    public static void clear() {
        BLOOD_DROPLETS.clear();
        GROUND_SPLATTERS.clear();
        DESERT_MOTES.clear();
        LENS_DROPS.clear();
        RAGDOLL_CORPSES.clear();
        arenaAnchored = false;
        domainExpansionAlpha = 0.0F;
    }

    public static double arenaBaseY() {
        return arenaBaseY;
    }

    /**
     * Captures the victim's 3D model, skin texture, and ground position at the start of a fatal kill stage
     * so that when the cutscene ends and returns to the real game, the ragdolled body remains on the ground
     * for 30 full seconds (600 ticks) with its head off and spraying arterial blood.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void captureRagdollCorpseForKillStage(
        GodCutsceneStage killStage,
        int godEntityId,
        int targetEntityId
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        int slainId = (killStage == GodCutsceneStage.STAGE_8_CLIMAX_KILL && !GodCutsceneClientState.isTargetMobDebug())
            ? godEntityId
            : targetEntityId;
        Entity raw = mc.level.getEntity(slainId);
        if (!(raw instanceof LivingEntity victim)) {
            return;
        }

        EntityRenderer<? super LivingEntity> renderer = mc.getEntityRenderDispatcher().getRenderer(victim);
        if (!(renderer instanceof LivingEntityRenderer livingRenderer)) {
            return;
        }
        if (!(livingRenderer.getModel() instanceof HumanoidModel<?> humanoidModel)) {
            return;
        }
        ResourceLocation tex = renderer.getTextureLocation(victim);
        if (tex == null) {
            return;
        }

        boolean headless = (killStage == GodCutsceneStage.STAGE_1_DEATH_DECAPITATION
            || killStage == GodCutsceneStage.STAGE_2_DEATH_HEAD_CRUSH);
        boolean hasHeadProp = (killStage == GodCutsceneStage.STAGE_1_DEATH_DECAPITATION
            || killStage == GodCutsceneStage.STAGE_8_CLIMAX_KILL);
        String victimName = victim.getName().getString();
        boolean isMobHead = !(victim instanceof Player);

        RAGDOLL_CORPSES.removeIf(c -> c.sourceEntityId == slainId);
        RAGDOLL_CORPSES.add(new RagdollCorpseEntry(
            slainId,
            victimName,
            isMobHead,
            victim.getX(),
            arenaAnchored ? arenaBaseY : victim.getY(),
            victim.getZ(),
            victim.getYRot(),
            headless,
            hasHeadProp,
            tex,
            humanoidModel
        ));
    }

    /**
     * Picks up a nearby decapitated severed head from the ground into the player's inventory
     * so they can eat it while arterial blood is still spraying out.
     */
    public static boolean tryPickupNearbySeveredHead(Player player, double maxDist) {
        if (player == null || player.isSpectator() || RAGDOLL_CORPSES.isEmpty()) {
            return false;
        }
        double maxDistSq = maxDist * maxDist;
        for (RagdollCorpseEntry corpse : RAGDOLL_CORPSES) {
            if (!corpse.activeInRealGame || !corpse.hasSeveredHeadProp || corpse.headPickedUp) {
                continue;
            }
            Vec3 headPos = corpse.severedHeadWorldPos();
            if (player.position().distanceToSqr(headPos) <= maxDistSq
                    || player.getEyePosition().distanceToSqr(headPos) <= maxDistSq) {
                corpse.headPickedUp = true;
                spawnArterialBloodJet(headPos, new Vec3(0.0D, 0.85D, 0.0D), 0.38F, 0.14D, 0.34D, 24, false);
                PacketDistributor.sendToServer(new RequiemNetworking.GodPickupSeveredHeadPayload(
                    corpse.victimName,
                    corpse.isMobHead
                ));
                return true;
            }
        }
        return false;
    }

    public static double computeDesertHeightOffset(double worldX, double worldZ) {
        double dx = worldX - arenaCenterX;
        double dz = worldZ - arenaCenterZ;
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist <= 5.2D) {
            return 0.0D;
        }
        double blend = Mth.clamp((dist - 5.2D) / 9.0D, 0.0D, 1.0D);
        blend = blend * blend * (3.0D - 2.0D * blend);

        double dune1 = Math.sin(worldX * 0.075D + Math.cos(worldZ * 0.055D) * 1.4D) * 1.65D;
        double dune2 = Math.cos(worldZ * 0.095D - worldX * 0.045D) * 1.15D;
        double ridge = Math.abs(Math.sin(worldX * 0.032D + worldZ * 0.028D)) * 2.4D;

        double mesa = 0.0D;
        if (dist > 28.0D) {
            double mFactor = Mth.clamp((dist - 28.0D) / 32.0D, 0.0D, 1.0D);
            double rawMesa = Math.sin(Math.atan2(dz, dx) * 5.0D) * 0.5D + 0.5D;
            mesa = Math.pow(rawMesa, 2.0D) * 11.5D * mFactor;
        }
        return (dune1 + dune2 + ridge) * blend + mesa;
    }

    /**
     * Spawns a pressurized directional arterial blood jet with realistic velocity spread,
     * gravity droplets, and fine aerosolized crimson mist.
     */
    public static void spawnArterialBloodJet(
        Vec3 origin,
        Vec3 direction,
        float coneSpread,
        double minSpeed,
        double maxSpeed,
        int dropletCount,
        boolean splashCameraLens
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        RandomSource rand = mc.level.random;
        Vec3 dir = direction.lengthSqr() > 1.0E-5D ? direction.normalize() : new Vec3(0.0D, 1.0D, 0.0D);

        int[] palette = new int[] {
            0xFFB80C12, // Bright oxygenated arterial blood
            0xFF8C0408, // Deep arterial crimson
            0xFF630205, // Dark venous crimson
            0xFF3E0103  // Coagulated dark blood
        };

        for (int i = 0; i < dropletCount; i++) {
            if (BLOOD_DROPLETS.size() >= MAX_BLOOD_DROPLETS) {
                BLOOD_DROPLETS.remove(0);
            }
            double rx = (rand.nextDouble() - 0.5D) * 2.0D * coneSpread;
            double ry = (rand.nextDouble() - 0.5D) * 2.0D * coneSpread;
            double rz = (rand.nextDouble() - 0.5D) * 2.0D * coneSpread;
            Vec3 ray = new Vec3(dir.x + rx, dir.y + ry, dir.z + rz).normalize();
            double speed = Mth.lerp(rand.nextDouble(), minSpeed, maxSpeed);

            boolean isMist = (i % 6 == 0);
            float size = isMist
                ? (0.055F + rand.nextFloat() * 0.055F)
                : (0.022F + rand.nextFloat() * 0.034F);
            int color = palette[rand.nextInt(palette.length)];
            int maxAge = isMist ? (14 + rand.nextInt(12)) : (35 + rand.nextInt(30));

            BLOOD_DROPLETS.add(new BloodDroplet(
                origin.x + (rand.nextDouble() - 0.5D) * 0.12D,
                origin.y + (rand.nextDouble() - 0.5D) * 0.12D,
                origin.z + (rand.nextDouble() - 0.5D) * 0.12D,
                ray.x * speed,
                ray.y * speed,
                ray.z * speed,
                size,
                color,
                maxAge,
                isMist,
                !isMist && (i % 2 == 0)
            ));
        }

        if (splashCameraLens) {
            int drops = 3 + rand.nextInt(4);
            for (int i = 0; i < drops; i++) {
                if (LENS_DROPS.size() >= MAX_LENS_DROPS) {
                    LENS_DROPS.remove(0);
                }
                LENS_DROPS.add(new LensBloodDrop(
                    0.08F + rand.nextFloat() * 0.84F,
                    0.08F + rand.nextFloat() * 0.78F,
                    6.0F + rand.nextFloat() * 16.0F,
                    palette[rand.nextInt(3)],
                    65 + rand.nextInt(45)
                ));
            }
        }
    }

    /**
     * Ticks persistent post-cutscene effects in the real game (30-second ragdolled corpses,
     * diminishing pulsatile carotid arterial bleeding, airborne blood droplets, and ground blood pools).
     */
    public static void tickPersistentEffects() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            clear();
            return;
        }
        DESERT_MOTES.clear();
        arenaAnchored = false;
        domainExpansionAlpha = 0.0F;

        // Activate and tick any ragdoll corpses in the real game for 30 seconds (600 ticks)
        Iterator<RagdollCorpseEntry> cit = RAGDOLL_CORPSES.iterator();
        while (cit.hasNext()) {
            RagdollCorpseEntry corpse = cit.next();
            corpse.activeInRealGame = true;
            corpse.realGameAgeTicks++;
            if (corpse.realGameAgeTicks > RAGDOLL_REAL_GAME_DURATION_TICKS) {
                cit.remove();
                continue;
            }

            // Diminishing Pulsatile Arterial Bleed Decay Curve (Windkessel physiological decay over 30s)
            float timeSec = corpse.realGameAgeTicks / 20.0F;
            float pressureDecay = (float) Math.exp(-timeSec / 11.5D);
            float pulseFreqHz = Mth.lerp(Math.min(1.0F, timeSec / 24.0F), 2.1F, 0.72F);
            float systole = 0.5F + 0.5F * Mth.sin(timeSec * pulseFreqHz * (float) Math.PI * 2.0F);

            if (pressureDecay > 0.07F && systole > 0.42F) {
                Vec3 forward = Vec3.directionFromRotation(0.0F, corpse.bodyYaw).normalize();
                Vec3 right = new Vec3(-forward.z, 0.0D, forward.x);
                // Neck stump or cleaved chest wound origin on the prone ragdolled body
                double woundOffset = corpse.headless ? 0.85D : 0.48D;
                Vec3 woundOrigin = new Vec3(
                    corpse.x + forward.x * woundOffset,
                    corpse.y + 0.22D,
                    corpse.z + forward.z * woundOffset
                );
                Vec3 jetDir = new Vec3(
                    forward.x * 0.42D + right.x * 0.24D,
                    0.65D + systole * 0.45D,
                    forward.z * 0.42D + right.z * 0.24D
                );
                double maxSpurtSpeed = (0.14D + 0.28D * pressureDecay * systole);
                int count = Math.max(2, Math.round(9 * pressureDecay * systole));
                spawnArterialBloodJet(woundOrigin, jetDir, 0.24F, 0.08D, maxSpurtSpeed, count, false);
            }

            // Also spraying blood from the severed head resting on the ground while it is still fresh
            if (corpse.hasSeveredHeadProp && !corpse.headPickedUp && pressureDecay > 0.12F && systole > 0.52F) {
                Vec3 headPos = corpse.severedHeadWorldPos();
                spawnArterialBloodJet(headPos, new Vec3(0.0D, 0.65D, 0.0D), 0.32F, 0.06D, 0.18D * pressureDecay, 3, false);
            }
        }

        // Automatically pick up a severed head when walking directly over it, and spray blood when holding/eating it
        tryPickupNearbySeveredHead(mc.player, 1.35D);
        tickHeldAndEatingBleedingHeads(mc);

        // Prune old ground splatters once all ragdoll corpses have expired
        if (RAGDOLL_CORPSES.isEmpty() && !GROUND_SPLATTERS.isEmpty()) {
            GROUND_SPLATTERS.removeIf(s -> s.age > RAGDOLL_REAL_GAME_DURATION_TICKS + 40);
        }

        tickBloodAndLensPhysics(false);
    }

    private static void tickHeldAndEatingBleedingHeads(Minecraft mc) {
        if (mc.level == null) {
            return;
        }
        for (Player player : mc.level.players()) {
            if (!player.isAlive() || player.isSpectator()) {
                continue;
            }
            if (GodSeveredHeadHelper.isEatingBleedingHead(player)) {
                Vec3 look = player.getViewVector(1.0F).normalize();
                Vec3 mouthOrigin = player.getEyePosition().add(look.scale(0.38D)).add(0.0D, -0.16D, 0.0D);
                boolean splashSelfLens = (player == mc.player && player.getUseItemRemainingTicks() % 6 == 0);
                spawnArterialBloodJet(
                    mouthOrigin,
                    look.scale(-0.35D).add(0.0D, 0.45D, 0.0D),
                    0.55F,
                    0.12D,
                    0.34D,
                    10,
                    splashSelfLens
                );
            } else if (GodSeveredHeadHelper.isHoldingBleedingHead(player) && player.tickCount % 4 == 0) {
                Vec3 look = player.getViewVector(1.0F).normalize();
                Vec3 right = new Vec3(-look.z, 0.0D, look.x);
                boolean inMain = GodSeveredHeadHelper.isBleedingSeveredHead(player.getMainHandItem());
                Vec3 handOrigin = player.position()
                    .add(0.0D, 1.05D, 0.0D)
                    .add(look.scale(0.35D))
                    .add(right.scale(inMain ? 0.32D : -0.32D));
                spawnArterialBloodJet(
                    handOrigin,
                    new Vec3(look.x * 0.25D, 0.35D, look.z * 0.25D),
                    0.32F,
                    0.06D,
                    0.16D,
                    4,
                    false
                );
            }
        }
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !GodCutsceneClientState.isCutsceneActive()) {
            tickPersistentEffects();
            return;
        }

        GodCutsceneStage stage = GodCutsceneClientState.stage();
        Entity rawGod = mc.level.getEntity(GodCutsceneClientState.godEntityId());
        Entity rawTarget = mc.level.getEntity(GodCutsceneClientState.targetEntityId());

        if (rawGod instanceof LivingEntity god && rawTarget instanceof LivingEntity target) {
            if (!arenaAnchored) {
                Vec3 mid = god.position().lerp(target.position(), 0.5D);
                arenaCenterX = mid.x;
                arenaBaseY = Math.min(god.getY(), target.getY());
                arenaCenterZ = mid.z;
                arenaYaw = god.getYRot();
                arenaAnchored = true;
            }
            arenaBaseY = Mth.lerp(0.15D, arenaBaseY, Math.min(god.getY(), target.getY()));
            tickStageBloodEmitters(mc.level.random, god, target, stage, GodCutsceneClientState.stageTicks());

            // Keep any captured ragdoll corpse position updated to the victim's resting coordinates
            for (RagdollCorpseEntry corpse : RAGDOLL_CORPSES) {
                if (!corpse.activeInRealGame) {
                    LivingEntity ref = (corpse.sourceEntityId == god.getId()) ? god : target;
                    corpse.x = ref.getX();
                    corpse.y = arenaBaseY;
                    corpse.z = ref.getZ();
                    corpse.bodyYaw = ref.getYRot();
                }
            }
        }

        if (stage.isInVoidDomain()) {
            domainExpansionAlpha = Math.min(1.0F, domainExpansionAlpha + 0.065F);
            tickDesertEnvironmentMotes(mc.level.random);
        } else {
            domainExpansionAlpha = Math.max(0.0F, domainExpansionAlpha - 0.1F);
        }

        tickBloodAndLensPhysics(true);
    }

    private static void tickBloodAndLensPhysics(boolean inCutsceneDomain) {
        Iterator<BloodDroplet> bit = BLOOD_DROPLETS.iterator();
        while (bit.hasNext()) {
            BloodDroplet d = bit.next();
            d.prevX = d.x;
            d.prevY = d.y;
            d.prevZ = d.z;
            d.age++;
            if (d.age >= d.maxAge) {
                bit.remove();
                continue;
            }

            d.x += d.vx;
            d.y += d.vy;
            d.z += d.vz;

            if (d.isMist) {
                d.vx *= 0.86D;
                d.vy = d.vy * 0.86D - 0.006D;
                d.vz *= 0.86D;
                d.size *= 1.035F;
            } else {
                d.vy -= 0.048D;
                d.vx *= 0.965D;
                d.vz *= 0.965D;

                double floorY = inCutsceneDomain
                    ? (arenaBaseY + computeDesertHeightOffset(d.x, d.z))
                    : resolveRealWorldGroundY(d.x, d.y, d.z);
                if (d.y <= floorY + 0.02D) {
                    if (d.leavesSplatter) {
                        if (GROUND_SPLATTERS.size() >= MAX_GROUND_SPLATTERS) {
                            GROUND_SPLATTERS.remove(0);
                        }
                        float rad = 0.09F + (float) Math.min(0.28D, Math.sqrt(d.vx * d.vx + d.vy * d.vy + d.vz * d.vz) * 0.45D);
                        GROUND_SPLATTERS.add(new GroundBloodSplatter(
                            d.x,
                            floorY + 0.012D,
                            d.z,
                            rad,
                            (float) (d.x * 13.7D + d.z * 7.3D),
                            d.color
                        ));
                    }
                    bit.remove();
                }
            }
        }

        for (GroundBloodSplatter s : GROUND_SPLATTERS) {
            s.age++;
            s.currentRadius = Mth.lerp(0.22F, s.currentRadius, s.targetRadius);
        }

        Iterator<LensBloodDrop> lit = LENS_DROPS.iterator();
        while (lit.hasNext()) {
            LensBloodDrop l = lit.next();
            l.age++;
            l.normY += 0.0018F;
            if (l.age >= l.maxAge) {
                lit.remove();
            }
        }
    }

    private static double resolveRealWorldGroundY(double x, double currentY, double z) {
        if (!RAGDOLL_CORPSES.isEmpty()) {
            return RAGDOLL_CORPSES.get(RAGDOLL_CORPSES.size() - 1).y;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return arenaBaseY;
        }
        BlockPos pos = BlockPos.containing(x, currentY, z);
        for (int dy = 0; dy <= 3; dy++) {
            BlockPos check = pos.below(dy);
            if (!mc.level.getBlockState(check).getCollisionShape(mc.level, check).isEmpty()) {
                return check.getY() + 1.0D;
            }
        }
        return arenaBaseY;
    }

    private static void tickStageBloodEmitters(
        RandomSource rand,
        LivingEntity god,
        LivingEntity target,
        GodCutsceneStage stage,
        int ticks
    ) {
        Vec3 forward = Vec3.directionFromRotation(0.0F, arenaYaw).normalize();
        Vec3 right = new Vec3(-forward.z, 0.0D, forward.x);

        switch (stage) {
            case STAGE_1_DEATH_DECAPITATION -> {
                if (ticks == 26) {
                    Vec3 neck = target.position().add(0.0D, 1.38D, 0.0D);
                    spawnArterialBloodJet(neck, new Vec3(right.x * 0.6D, 0.85D, right.z * 0.6D), 0.35F, 0.28D, 0.68D, 95, true);
                } else if (ticks > 26) {
                    float pulse = 0.5F + 0.5F * Mth.sin((ticks - 26) * 0.42F);
                    if (pulse > 0.35F) {
                        double bodyDrop = GodCutsceneStage.subPhase(ticks / (float) stage.durationTicks(), 0.19F, 0.68F);
                        Vec3 neck = target.position().add(forward.scale(bodyDrop * 0.65D)).add(0.0D, Mth.lerp(bodyDrop, 1.35D, 0.24D), 0.0D);
                        Vec3 spurtDir = new Vec3(forward.x * 0.35D + right.x * 0.32D, 0.72D + pulse * 0.42D, forward.z * 0.35D + right.z * 0.32D);
                        spawnArterialBloodJet(neck, spurtDir, 0.22F, 0.14D, 0.36D * pulse + 0.12D, 12, false);
                    }
                }
            }
            case STAGE_2_DEATH_HEAD_CRUSH -> {
                if (ticks >= 14 && ticks < 45 && ticks % 3 == 0) {
                    Vec3 head = target.position().add(0.0D, 1.52D, 0.0D);
                    spawnArterialBloodJet(head, new Vec3(0.0D, -0.4D, 0.0D), 0.45F, 0.05D, 0.14D, 5, false);
                } else if (ticks == 45) {
                    Vec3 head = target.position().add(0.0D, 1.52D, 0.0D);
                    spawnArterialBloodJet(head, right, 0.55F, 0.26D, 0.72D, 75, true);
                    spawnArterialBloodJet(head, right.scale(-1.0D), 0.55F, 0.26D, 0.72D, 75, true);
                    spawnArterialBloodJet(head, forward.scale(-1.0D).add(0.0D, 0.25D, 0.0D), 0.45F, 0.22D, 0.55D, 45, false);
                } else if (ticks > 45) {
                    float fallP = GodCutsceneStage.subPhase(ticks / (float) stage.durationTicks(), 0.30F, 0.68F);
                    Vec3 stump = target.position().add(forward.scale(fallP * 0.65D)).add(0.0D, Mth.lerp(fallP, 1.42D, 0.22D), 0.0D);
                    float pulse = 0.5F + 0.5F * Mth.sin((ticks - 45) * 0.44F);
                    if (pulse > 0.38F) {
                        spawnArterialBloodJet(stump, new Vec3(forward.x * 0.3D, 0.78D, forward.z * 0.3D), 0.28F, 0.10D, 0.28D * pulse + 0.08D, 10, false);
                    }
                    if (ticks == 112) {
                        Vec3 corpse = target.position().add(0.0D, 0.22D, 0.0D);
                        spawnArterialBloodJet(corpse, new Vec3(0.0D, 0.45D, 0.0D), 0.85F, 0.14D, 0.34D, 36, false);
                    }
                }
            }
            case STAGE_3_DEATH_BODY_EXPLODE -> {
                if (ticks == 42) {
                    Vec3 torso = target.position().add(0.0D, 1.15D, 0.0D);
                    spawnArterialBloodJet(torso, new Vec3(0.0D, 0.85D, 0.0D), 1.15F, 0.28D, 0.82D, 180, true);
                    spawnArterialBloodJet(torso, forward.scale(-1.0D).add(0.0D, 0.35D, 0.0D), 0.55F, 0.32D, 0.68D, 55, true);
                } else if (ticks > 42 && ticks <= 65 && ticks % 2 == 0) {
                    Vec3 torso = target.position().add(0.0D, 1.45D, 0.0D);
                    spawnArterialBloodJet(torso, new Vec3(0.0D, 0.6D, 0.0D), 0.95F, 0.15D, 0.42D, 16, false);
                } else if (ticks >= 82 && ticks <= 105 && ticks % 3 == 0) {
                    Vec3 godFace = god.position().add(forward.scale(0.35D)).add(0.0D, 1.48D, 0.0D);
                    spawnArterialBloodJet(godFace, right.add(0.0D, -0.5D, 0.0D), 0.25F, 0.08D, 0.18D, 6, false);
                }
            }
            case STAGE_3_AXE_THROW -> {
                if (ticks == 20) {
                    Vec3 chest = god.position().add(0.0D, 1.22D, 0.0D);
                    spawnArterialBloodJet(chest, forward.add(0.0D, 0.45D, 0.0D), 0.42F, 0.20D, 0.48D, 45, false);
                }
            }
            case STAGE_5_FINISH_LEAP -> {
                if (ticks == 34) {
                    Vec3 chest = god.position().add(0.0D, 0.95D, 0.0D);
                    spawnArterialBloodJet(chest, new Vec3(0.0D, 0.75D, 0.0D), 0.55F, 0.18D, 0.44D, 40, false);
                }
            }
            case STAGE_5_DEEPEN_1, STAGE_6_DEEPEN_2, STAGE_7_DEEPEN_3 -> {
                if (ticks % 4 == 0) {
                    Vec3 chest = god.position().add(0.0D, 0.88D, 0.0D);
                    spawnArterialBloodJet(chest, new Vec3(0.0D, 0.75D, 0.0D), 0.45F, 0.10D, 0.26D, 8, false);
                }
            }
            case STAGE_8_CLIMAX_KILL -> {
                if (ticks == 2 || ticks == 95) {
                    Vec3 chest = god.position().add(0.0D, 0.88D, 0.0D);
                    spawnArterialBloodJet(chest, new Vec3(0.0D, 0.9D, 0.0D), 0.65F, 0.25D, 0.65D, 75, true);
                }
            }
            default -> { }
        }
    }

    private static void tickDesertEnvironmentMotes(RandomSource rand) {
        Vec3 windDir = Vec3.directionFromRotation(0.0F, arenaYaw + 65.0F).normalize();
        while (DESERT_MOTES.size() < MAX_DESERT_MOTES) {
            DesertMote m = new DesertMote();
            double ox = (rand.nextDouble() - 0.5D) * 44.0D;
            double oz = (rand.nextDouble() - 0.5D) * 44.0D;
            double floorY = arenaBaseY + computeDesertHeightOffset(arenaCenterX + ox, arenaCenterZ + oz);
            m.isSmokeWisp = (rand.nextInt(3) == 0);
            m.x = m.prevX = arenaCenterX + ox;
            m.y = m.prevY = floorY + (m.isSmokeWisp ? (0.15D + rand.nextDouble() * 1.2D) : (0.2D + rand.nextDouble() * 6.5D));
            m.z = m.prevZ = arenaCenterZ + oz;
            double speed = m.isSmokeWisp ? (0.04D + rand.nextDouble() * 0.05D) : (0.10D + rand.nextDouble() * 0.18D);
            m.vx = windDir.x * speed;
            m.vy = m.isSmokeWisp ? (0.006D + rand.nextDouble() * 0.012D) : ((rand.nextDouble() - 0.45D) * 0.02D);
            m.vz = windDir.z * speed;
            m.size = m.isSmokeWisp ? (0.32F + rand.nextFloat() * 0.35F) : (0.035F + rand.nextFloat() * 0.045F);
            m.color = (rand.nextBoolean()) ? GodCutsceneClientState.primaryColor() : GodCutsceneClientState.secondaryColor();
            m.age = 0;
            m.maxAge = 45 + rand.nextInt(55);
            DESERT_MOTES.add(m);
        }

        Iterator<DesertMote> it = DESERT_MOTES.iterator();
        while (it.hasNext()) {
            DesertMote m = it.next();
            m.prevX = m.x;
            m.prevY = m.y;
            m.prevZ = m.z;
            m.age++;
            if (m.age >= m.maxAge) {
                it.remove();
                continue;
            }
            m.x += m.vx;
            m.y += m.vy;
            m.z += m.vz;
        }
    }

    /**
     * Hooked to RenderLevelStageEvent:
     * 1. At AFTER_CUTOUT_BLOCKS (during active cutscene in Void Domain): replaces original terrain with
     *    the 3D Desolate Sunset Void Plains & glowing colored-out sunset skybox.
     * 2. At AFTER_ENTITIES (both during the cutscene AND for 30 seconds in the real game after a kill):
     *    renders the 30-second headless ragdolled corpses, ballistic arterial blood jets, and ground blood pools.
     */
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        boolean inCutscene = GodCutsceneClientState.isCutsceneActive() && GodCutsceneClientState.isLocalPlayerParticipant();
        GodCutsceneStage stage = GodCutsceneClientState.stage();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camPos = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();

        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) {
            if (inCutscene && stage.isInVoidDomain()) {
                renderDesolateSunsetVoidScenario(pose, camPos, stage, partialTick);
            }
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            if (!inCutscene && !RAGDOLL_CORPSES.isEmpty()) {
                renderPersistentRagdollCorpses(pose, camPos, partialTick);
            }
            if (inCutscene || !BLOOD_DROPLETS.isEmpty() || !GROUND_SPLATTERS.isEmpty()) {
                renderBallisticBloodAndAtmosphere(pose, camPos, inCutscene ? stage : GodCutsceneStage.NONE, partialTick);
            }
        }
    }

    private static void renderPersistentRagdollCorpses(PoseStack pose, Vec3 camPos, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        for (RagdollCorpseEntry corpse : RAGDOLL_CORPSES) {
            if (!corpse.activeInRealGame || corpse.model == null || corpse.texture == null) {
                continue;
            }

            float age = corpse.realGameAgeTicks + partialTick;
            float fadeOut = (age > RAGDOLL_REAL_GAME_DURATION_TICKS - 60.0F)
                ? Mth.clamp((RAGDOLL_REAL_GAME_DURATION_TICKS - age) / 60.0F, 0.0F, 1.0F)
                : 1.0F;
            int alpha = Mth.clamp(Math.round(fadeOut * 255.0F), 0, 255);
            if (alpha <= 4) {
                continue;
            }
            int argb = (alpha << 24) | 0x00FFFFFF;
            BlockPos lightPos = BlockPos.containing(corpse.x, corpse.y + 0.5D, corpse.z);
            int light = LevelRenderer.getLightColor(mc.level, lightPos);

            // If MaxHenkel's Corpse mod ("corpse:corpse") hasn't already placed its own corpse mesh here, render our 3D ragdoll
            if (!GodModCompatHandler.hasCorpseModEntityAt(mc.level, corpse.x, corpse.y, corpse.z)) {
                HumanoidModel<?> m = corpse.model;
                GodCutsceneRenderer.captureAndResetModel(m);
                try {
                    float twitch = (age < 45.0F) ? (GodCutsceneStage.dampedSpring(age * 0.25F, 8.0F, 1.8F) * 0.18F) : 0.0F;
                    m.head.visible = !corpse.headless;
                    m.hat.visible = !corpse.headless;
                    m.body.xRot = 0.08F;
                    m.body.yRot = 0.22F;
                    m.body.zRot = -0.12F;
                    m.rightArm.xRot = -0.45F + twitch;
                    m.rightArm.yRot = 0.28F;
                    m.rightArm.zRot = 1.18F;
                    m.leftArm.xRot = 0.35F - twitch;
                    m.leftArm.yRot = -0.24F;
                    m.leftArm.zRot = -0.82F;
                    m.rightLeg.xRot = -0.32F + twitch * 0.6F;
                    m.rightLeg.yRot = 0.18F;
                    m.rightLeg.zRot = 0.26F;
                    m.leftLeg.xRot = 0.22F;
                    m.leftLeg.yRot = -0.22F;
                    m.leftLeg.zRot = -0.36F;
                    GodCutsceneRenderer.syncOverlays(m);

                    pose.pushPose();
                    pose.translate(corpse.x - camPos.x, corpse.y + 0.16D - camPos.y, corpse.z - camPos.z);
                    pose.mulPose(Axis.YP.rotationDegrees(180.0F - corpse.bodyYaw));
                    pose.mulPose(Axis.XP.rotationDegrees(88.0F));
                    pose.mulPose(Axis.ZP.rotationDegrees(7.5F));
                    pose.scale(-1.0F, -1.0F, 1.0F);
                    pose.translate(0.0F, -0.75F, 0.0F);

                    VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(corpse.texture));
                    m.renderToBuffer(pose, vc, light, OverlayTexture.NO_OVERLAY, argb);
                    pose.popPose();
                } finally {
                    GodCutsceneRenderer.restoreSnapshottedModel(m);
                }
            }

            // If decapitated and not yet picked up, render the severed head resting on the ground nearby
            if (corpse.hasSeveredHeadProp && !corpse.headPickedUp) {
                Vec3 headPos = corpse.severedHeadWorldPos();
                pose.pushPose();
                pose.translate(headPos.x - camPos.x, headPos.y - camPos.y, headPos.z - camPos.z);
                pose.mulPose(Axis.YP.rotationDegrees(corpse.bodyYaw + 125.0F));
                pose.mulPose(Axis.XP.rotationDegrees(32.0F));
                pose.mulPose(Axis.ZP.rotationDegrees(24.0F));
                pose.scale(0.95F, 0.95F, 0.95F);
                mc.getItemRenderer().renderStatic(
                    SEVERED_HEAD_STACK,
                    ItemDisplayContext.FIXED,
                    light,
                    OverlayTexture.NO_OVERLAY,
                    pose,
                    buffers,
                    mc.level,
                    corpse.sourceEntityId
                );
                pose.popPose();
            }
        }
        buffers.endBatch();
    }

    private static void renderDesolateSunsetVoidScenario(
        PoseStack pose,
        Vec3 camPos,
        GodCutsceneStage stage,
        float partialTick
    ) {
        boolean shadersActive = GodModCompatHandler.isShaderPackInUse();
        if (!shadersActive) {
            // Only clear GL_DEPTH_BUFFER_BIT in vanilla pipeline; when Iris/Oculus shaders are active,
            // RenderSectionMixin already hid all chunk sections and preserving G-buffer depth keeps
            // deferred shader shadows, bloom, and depth-of-field working natively!
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        }

        int primary = GodCutsceneClientState.primaryColor();
        int secondary = GodCutsceneClientState.secondaryColor();
        int sunsetHorizon = GodColorUtil.lerpRgb(primary, 0xFFFF6E28, shadersActive ? 0.36F : 0.28F);
        int sunsetGlow = GodColorUtil.lerpRgb(secondary, 0xFFFFD460, shadersActive ? 0.42F : 0.32F);
        int zenithVoid = GodColorUtil.lerpRgb(primary, 0xFF04030A, 0.88F);

        if (stage == GodCutsceneStage.STAGE_1_DEATH_DECAPITATION) {
            zenithVoid = 0xFF020205;
        }

        float sunAzimuthRad = (float) Math.toRadians(arenaYaw + 180.0F);
        double sunDirX = -Math.sin(sunAzimuthRad);
        double sunDirZ = Math.cos(sunAzimuthRad);

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        pose.pushPose();
        Matrix4f mat = pose.last().pose();

        // Render Sky Dome with depthMask(false) when shaders are active so sky depth stays at far plane for shader DoF/fog
        RenderSystem.depthMask(!shadersActive);
        renderSunsetSkyDome(mat, camPos, sunDirX, sunDirZ, zenithVoid, sunsetHorizon, sunsetGlow);

        RenderSystem.depthMask(true);
        renderDesolatePlainsTerrain(mat, camPos, sunDirX, sunDirZ, zenithVoid, sunsetHorizon, sunsetGlow);
        renderHorizonMonoliths(mat, camPos, sunDirX, sunDirZ, zenithVoid, sunsetHorizon);

        RenderSystem.depthMask(false);
        renderSunAndVolumetricRays(mat, camPos, sunDirX, sunDirZ, sunsetHorizon, sunsetGlow, partialTick);
        renderCombatantSunsetShadows(mat, camPos, sunDirX, sunDirZ, partialTick);

        pose.popPose();

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void renderSunsetSkyDome(
        Matrix4f mat,
        Vec3 camPos,
        double sunDirX,
        double sunDirZ,
        int zenithVoid,
        int sunsetHorizon,
        int sunsetGlow
    ) {
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        double radius = 92.0D;
        int azSteps = 32;
        int elSteps = 10;

        for (int e = -2; e < elSteps; e++) {
            double el0 = (e / (double) elSteps) * (Math.PI * 0.5D);
            double el1 = ((e + 1) / (double) elSteps) * (Math.PI * 0.5D);
            double y0 = Math.sin(el0) * radius;
            double y1 = Math.sin(el1) * radius;
            double r0 = Math.cos(el0) * radius;
            double r1 = Math.cos(el1) * radius;

            float hFrac0 = Mth.clamp((float) (e / (double) elSteps), 0.0F, 1.0F);
            float hFrac1 = Mth.clamp((float) ((e + 1) / (double) elSteps), 0.0F, 1.0F);

            for (int a = 0; a < azSteps; a++) {
                double az0 = (a / (double) azSteps) * Math.PI * 2.0D;
                double az1 = ((a + 1) / (double) azSteps) * Math.PI * 2.0D;

                double x00 = Math.cos(az0), z00 = Math.sin(az0);
                double x10 = Math.cos(az1), z10 = Math.sin(az1);

                int c00 = computeSkyVertexColor(x00, z00, hFrac0, sunDirX, sunDirZ, zenithVoid, sunsetHorizon, sunsetGlow);
                int c10 = computeSkyVertexColor(x10, z10, hFrac0, sunDirX, sunDirZ, zenithVoid, sunsetHorizon, sunsetGlow);
                int c11 = computeSkyVertexColor(x10, z10, hFrac1, sunDirX, sunDirZ, zenithVoid, sunsetHorizon, sunsetGlow);
                int c01 = computeSkyVertexColor(x00, z00, hFrac1, sunDirX, sunDirZ, zenithVoid, sunsetHorizon, sunsetGlow);

                putColorVertex(buf, mat, (float) (x00 * r0), (float) y0, (float) (z00 * r0), c00, 255);
                putColorVertex(buf, mat, (float) (x10 * r0), (float) y0, (float) (z10 * r0), c10, 255);
                putColorVertex(buf, mat, (float) (x10 * r1), (float) y1, (float) (z10 * r1), c11, 255);
                putColorVertex(buf, mat, (float) (x00 * r1), (float) y1, (float) (z00 * r1), c01, 255);
            }
        }
        MeshData mesh = buf.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    private static int computeSkyVertexColor(
        double dirX,
        double dirZ,
        float elevationFrac,
        double sunDirX,
        double sunDirZ,
        int zenithVoid,
        int sunsetHorizon,
        int sunsetGlow
    ) {
        float sunAlign = (float) Math.max(0.0D, (dirX * sunDirX + dirZ * sunDirZ) * 0.5D + 0.5D);
        float sunFocus = (float) Math.pow(sunAlign, 2.4D);
        float horizonBand = (float) Math.pow(1.0F - elevationFrac, 2.2D);
        int horizonColor = GodColorUtil.lerpRgb(sunsetHorizon, sunsetGlow, sunFocus);
        return GodColorUtil.lerpRgb(zenithVoid, horizonColor, horizonBand * (0.48F + 0.52F * sunAlign));
    }

    private static void renderDesolatePlainsTerrain(
        Matrix4f mat,
        Vec3 camPos,
        double sunDirX,
        double sunDirZ,
        int zenithVoid,
        int sunsetHorizon,
        int sunsetGlow
    ) {
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        int gridRadius = 22;
        double step = 3.2D;

        int darkSand = GodColorUtil.lerpRgb(zenithVoid, sunsetHorizon, 0.16F);
        int rimLitSand = GodColorUtil.lerpRgb(sunsetHorizon, sunsetGlow, 0.45F);

        for (int gx = -gridRadius; gx < gridRadius; gx++) {
            double x0 = arenaCenterX + gx * step;
            double x1 = x0 + step;
            for (int gz = -gridRadius; gz < gridRadius; gz++) {
                double z0 = arenaCenterZ + gz * step;
                double z1 = z0 + step;

                double y00 = arenaBaseY + computeDesertHeightOffset(x0, z0);
                double y10 = arenaBaseY + computeDesertHeightOffset(x1, z0);
                double y11 = arenaBaseY + computeDesertHeightOffset(x1, z1);
                double y01 = arenaBaseY + computeDesertHeightOffset(x0, z1);

                double slopeX = (y10 - y00) / step;
                double slopeZ = (y01 - y00) / step;
                float sunSlope = (float) Mth.clamp(-(slopeX * sunDirX + slopeZ * sunDirZ) * 0.65D + 0.25D, 0.0D, 1.0D);

                double midX = (x0 + x1) * 0.5D - arenaCenterX;
                double midZ = (z0 + z1) * 0.5D - arenaCenterZ;
                double dist = Math.sqrt(midX * midX + midZ * midZ);
                float horizonFog = Mth.clamp((float) (dist / (gridRadius * step)), 0.0F, 1.0F);

                float ripple = ((gx + gz) & 1) == 0 ? 0.04F : 0.0F;
                int duneColor = GodColorUtil.lerpRgb(darkSand, rimLitSand, Mth.clamp(sunSlope * 0.65F + ripple, 0.0F, 1.0F));
                int finalColor = GodColorUtil.lerpRgb(duneColor, sunsetHorizon, horizonFog * horizonFog * 0.78F);

                putColorVertex(buf, mat, (float) (x0 - camPos.x), (float) (y00 - camPos.y), (float) (z0 - camPos.z), finalColor, 255);
                putColorVertex(buf, mat, (float) (x0 - camPos.x), (float) (y01 - camPos.y), (float) (z1 - camPos.z), finalColor, 255);
                putColorVertex(buf, mat, (float) (x1 - camPos.x), (float) (y11 - camPos.y), (float) (z1 - camPos.z), finalColor, 255);
                putColorVertex(buf, mat, (float) (x1 - camPos.x), (float) (y10 - camPos.y), (float) (z0 - camPos.z), finalColor, 255);
            }
        }

        MeshData mesh = buf.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    private static void renderHorizonMonoliths(
        Matrix4f mat,
        Vec3 camPos,
        double sunDirX,
        double sunDirZ,
        int zenithVoid,
        int sunsetHorizon
    ) {
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        int silhouetteBase = GodColorUtil.lerpRgb(zenithVoid, 0xFF050408, 0.85F);
        int rimEdge = GodColorUtil.lerpRgb(silhouetteBase, sunsetHorizon, 0.42F);

        int count = 18;
        for (int i = 0; i < count; i++) {
            double angle = (i / (double) count) * Math.PI * 2.0D + 0.23D;
            double dist = 24.0D + (i % 3) * 11.0D;
            double mx = arenaCenterX + Math.cos(angle) * dist - camPos.x;
            double mz = arenaCenterZ + Math.sin(angle) * dist - camPos.z;
            double baseY = arenaBaseY + computeDesertHeightOffset(arenaCenterX + Math.cos(angle) * dist, arenaCenterZ + Math.sin(angle) * dist) - camPos.y;
            double height = 5.5D + (i % 4) * 3.8D;
            double halfW = 0.85D + (i % 3) * 0.45D;

            emitVerticalQuad(buf, mat, mx - halfW, baseY, mz, mx + halfW, baseY + height, mz, silhouetteBase, rimEdge);
            emitVerticalQuad(buf, mat, mx, baseY, mz - halfW, mx, baseY + height, mz + halfW, silhouetteBase, rimEdge);
        }

        MeshData mesh = buf.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    private static void renderSunAndVolumetricRays(
        Matrix4f mat,
        Vec3 camPos,
        double sunDirX,
        double sunDirZ,
        int sunsetHorizon,
        int sunsetGlow,
        float partialTick
    ) {
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        double sunDist = 78.0D;
        double sunX = sunDirX * sunDist;
        double sunY = 14.5D;
        double sunZ = sunDirZ * sunDist;

        double rightX = -sunDirZ;
        double rightZ = sunDirX;

        float time = (GodCutsceneClientState.stageTicks() + partialTick) * 0.04F;
        double[] radii = new double[] { 24.0D, 14.5D, 8.2D, 4.4D };
        int[] alphas = new int[] { 42, 85, 165, 240 };
        int[] colors = new int[] { sunsetHorizon, sunsetGlow, GodColorUtil.lerpRgb(sunsetGlow, 0xFFFFFFFF, 0.55F), 0xFFFFF8E8 };

        for (int layer = 0; layer < radii.length; layer++) {
            double r = radii[layer] * (1.0D + 0.03D * Math.sin(time + layer));
            int col = colors[layer];
            int alpha = alphas[layer];
            putColorVertex(buf, mat, (float) (sunX - rightX * r), (float) (sunY - r), (float) (sunZ - rightZ * r), col, alpha);
            putColorVertex(buf, mat, (float) (sunX + rightX * r), (float) (sunY - r), (float) (sunZ + rightZ * r), col, alpha);
            putColorVertex(buf, mat, (float) (sunX + rightX * r), (float) (sunY + r), (float) (sunZ + rightZ * r), col, alpha);
            putColorVertex(buf, mat, (float) (sunX - rightX * r), (float) (sunY + r), (float) (sunZ - rightZ * r), col, alpha);
        }

        int rayCount = 12;
        for (int i = 0; i < rayCount; i++) {
            double angle = (i / (double) rayCount) * Math.PI - (Math.PI * 0.5D) + Math.sin(time * 0.5D + i) * 0.04D;
            double dirR = Math.sin(angle);
            double dirU = Math.cos(angle);
            double len = 52.0D + (i % 3) * 14.0D;
            double widthStart = 1.2D;
            double widthEnd = 7.5D;

            double perpR = dirU;
            double perpU = -dirR;

            double ex = sunX + rightX * (dirR * len) - sunDirX * 18.0D;
            double ey = sunY + dirU * len * 0.65D - 8.0D;
            double ez = sunZ + rightZ * (dirR * len) - sunDirZ * 18.0D;

            int rayAlpha = 26 + (i % 2) * 14;
            putColorVertex(buf, mat, (float) (sunX - rightX * perpR * widthStart), (float) (sunY - perpU * widthStart), (float) (sunZ - rightZ * perpR * widthStart), sunsetGlow, rayAlpha);
            putColorVertex(buf, mat, (float) (sunX + rightX * perpR * widthStart), (float) (sunY + perpU * widthStart), (float) (sunZ + rightZ * perpR * widthStart), sunsetGlow, rayAlpha);
            putColorVertex(buf, mat, (float) (ex + rightX * perpR * widthEnd), (float) (ey + perpU * widthEnd), (float) (ez + rightZ * perpR * widthEnd), sunsetHorizon, 0);
            putColorVertex(buf, mat, (float) (ex - rightX * perpR * widthEnd), (float) (ey - perpU * widthEnd), (float) (ez - rightZ * perpR * widthEnd), sunsetHorizon, 0);
        }

        MeshData mesh = buf.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    private static void renderCombatantSunsetShadows(
        Matrix4f mat,
        Vec3 camPos,
        double sunDirX,
        double sunDirZ,
        float partialTick
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Entity god = mc.level.getEntity(GodCutsceneClientState.godEntityId());
        Entity target = mc.level.getEntity(GodCutsceneClientState.targetEntityId());
        if (god == null && target == null) {
            return;
        }

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        if (god != null) {
            emitLongSunsetShadow(buf, mat, god.getPosition(partialTick), camPos, sunDirX, sunDirZ);
        }
        if (target != null) {
            emitLongSunsetShadow(buf, mat, target.getPosition(partialTick), camPos, sunDirX, sunDirZ);
        }

        MeshData mesh = buf.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    private static void emitLongSunsetShadow(
        BufferBuilder buf,
        Matrix4f mat,
        Vec3 entityPos,
        Vec3 camPos,
        double sunDirX,
        double sunDirZ
    ) {
        double y = arenaBaseY + 0.015D - camPos.y;
        double sx = entityPos.x - camPos.x;
        double sz = entityPos.z - camPos.z;
        double ex = sx - sunDirX * 5.8D;
        double ez = sz - sunDirZ * 5.8D;
        double rightX = -sunDirZ * 0.42D;
        double rightZ = sunDirX * 0.42D;

        putColorVertex(buf, mat, (float) (sx - rightX), (float) y, (float) (sz - rightZ), 0xFF000000, 145);
        putColorVertex(buf, mat, (float) (sx + rightX), (float) y, (float) (sz + rightZ), 0xFF000000, 145);
        putColorVertex(buf, mat, (float) (ex + rightX * 1.8D), (float) y, (float) (ez + rightZ * 1.8D), 0xFF000000, 0);
        putColorVertex(buf, mat, (float) (ex - rightX * 1.8D), (float) y, (float) (ez - rightZ * 1.8D), 0xFF000000, 0);
    }

    private static void renderBallisticBloodAndAtmosphere(
        PoseStack pose,
        Vec3 camPos,
        GodCutsceneStage stage,
        float partialTick
    ) {
        if (BLOOD_DROPLETS.isEmpty() && GROUND_SPLATTERS.isEmpty() && DESERT_MOTES.isEmpty()) {
            return;
        }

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

        // 1. Persistent Ground Blood Splatter Pools
        for (GroundBloodSplatter s : GROUND_SPLATTERS) {
            float rx = (float) (s.x - camPos.x);
            float ry = (float) (s.y - camPos.y);
            float rz = (float) (s.z - camPos.z);
            float r = s.currentRadius;
            float cos = Mth.cos(s.rotationRad) * r;
            float sin = Mth.sin(s.rotationRad) * r;
            int alpha = Mth.clamp(230 - s.age / 3, 55, 230);

            putColorVertex(buf, mat, rx - cos + sin, ry, rz - sin - cos, s.color, alpha);
            putColorVertex(buf, mat, rx + cos + sin, ry, rz + sin - cos, s.color, alpha);
            putColorVertex(buf, mat, rx + cos - sin, ry, rz + sin + cos, s.color, alpha);
            putColorVertex(buf, mat, rx - cos - sin, ry, rz - sin + cos, s.color, alpha);
            any = true;
        }

        // 2. Airborne Ballistic Arterial Blood Streaks & Mist
        for (BloodDroplet d : BLOOD_DROPLETS) {
            double x = Mth.lerp(partialTick, d.prevX, d.x) - camPos.x;
            double y = Mth.lerp(partialTick, d.prevY, d.y) - camPos.y;
            double z = Mth.lerp(partialTick, d.prevZ, d.z) - camPos.z;

            float lifeFrac = d.age / (float) Math.max(1, d.maxAge);
            int alpha = d.isMist
                ? Math.round((1.0F - lifeFrac) * 115.0F)
                : Math.round((1.0F - lifeFrac * 0.45F) * 245.0F);

            double tailX = d.isMist ? 0.0D : (-d.vx * 1.75D);
            double tailY = d.isMist ? (d.size * 1.4D) : (-d.vy * 1.75D);
            double tailZ = d.isMist ? 0.0D : (-d.vz * 1.75D);
            if (!d.isMist && (tailX * tailX + tailY * tailY + tailZ * tailZ) < 0.002D) {
                tailY = d.size * 1.6D;
            }

            float s = d.size;
            putColorVertex(buf, mat, (float) (x - s), (float) y, (float) z, d.color, alpha);
            putColorVertex(buf, mat, (float) (x + s), (float) y, (float) z, d.color, alpha);
            putColorVertex(buf, mat, (float) (x + tailX + s * 0.5F), (float) (y + tailY), (float) (z + tailZ), d.color, alpha / 2);
            putColorVertex(buf, mat, (float) (x + tailX - s * 0.5F), (float) (y + tailY), (float) (z + tailZ), d.color, alpha / 2);

            putColorVertex(buf, mat, (float) x, (float) y, (float) (z - s), d.color, alpha);
            putColorVertex(buf, mat, (float) x, (float) y, (float) (z + s), d.color, alpha);
            putColorVertex(buf, mat, (float) (x + tailX), (float) (y + tailY), (float) (z + tailZ + s * 0.5F), d.color, alpha / 2);
            putColorVertex(buf, mat, (float) (x + tailX), (float) (y + tailY), (float) (z + tailZ - s * 0.5F), d.color, alpha / 2);
            any = true;
        }

        // 3. Subtle Horizon Wind Wisps (only in Void Domain)
        if (stage.isInVoidDomain()) {
            for (DesertMote m : DESERT_MOTES) {
                double x = Mth.lerp(partialTick, m.prevX, m.x) - camPos.x;
                double y = Mth.lerp(partialTick, m.prevY, m.y) - camPos.y;
                double z = Mth.lerp(partialTick, m.prevZ, m.z) - camPos.z;
                float life = m.age / (float) Math.max(1, m.maxAge);
                float env = Mth.sin(life * (float) Math.PI);
                int alpha = Math.round(env * (m.isSmokeWisp ? 28.0F : 95.0F));
                float s = m.size;
                double streakX = -m.vx * 2.2D;
                double streakZ = -m.vz * 2.2D;

                putColorVertex(buf, mat, (float) x, (float) (y - s), (float) z, m.color, alpha);
                putColorVertex(buf, mat, (float) x, (float) (y + s), (float) z, m.color, alpha);
                putColorVertex(buf, mat, (float) (x + streakX), (float) (y + s), (float) (z + streakZ), m.color, 0);
                putColorVertex(buf, mat, (float) (x + streakX), (float) (y - s), (float) (z + streakZ), m.color, 0);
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

    public static void renderLensBloodSplatter(GuiGraphics graphics, int width, int height) {
        if (LENS_DROPS.isEmpty()) {
            return;
        }
        for (LensBloodDrop drop : LENS_DROPS) {
            float life = drop.age / (float) Math.max(1, drop.maxAge);
            int alpha = Mth.clamp(Math.round((1.0F - life * life) * 185.0F), 0, 185);
            int argb = (alpha << 24) | (drop.color & 0xFFFFFF);
            int cx = Math.round(drop.normX * width);
            int cy = Math.round(drop.normY * height);
            int r = Math.max(2, Math.round(drop.radiusPx));
            graphics.fill(cx - r, cy - r, cx + r, cy + r, argb);
            int dripLen = Math.round(r * (1.2F + life * 2.4F));
            int dripAlpha = alpha * 2 / 3;
            graphics.fill(cx - Math.max(1, r / 3), cy + r, cx + Math.max(1, r / 3), cy + r + dripLen, (dripAlpha << 24) | (drop.color & 0xFFFFFF));
        }
    }

    private static void emitVerticalQuad(
        BufferBuilder buf,
        Matrix4f mat,
        double x0, double y0, double z0,
        double x1, double y1, double z1,
        int bottomColor,
        int topColor
    ) {
        putColorVertex(buf, mat, (float) x0, (float) y0, (float) z0, bottomColor, 255);
        putColorVertex(buf, mat, (float) x1, (float) y0, (float) z1, bottomColor, 255);
        putColorVertex(buf, mat, (float) x1, (float) y1, (float) z1, topColor, 255);
        putColorVertex(buf, mat, (float) x0, (float) y1, (float) z0, topColor, 255);
    }

    private static void putColorVertex(
        BufferBuilder buf,
        Matrix4f mat,
        float x, float y, float z,
        int rgb,
        int alpha
    ) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        buf.addVertex(mat, x, y, z).setColor(r, g, b, alpha);
    }
}
