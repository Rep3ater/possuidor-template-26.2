package ladysnake.requiem.common.god;

import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.network.RequiemNetworking;
import ladysnake.requiem.common.sound.RequiemSoundEvents;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative manager for the God parabola lunge and interactive QTE cutscene combat system.
 */
public final class GodCutsceneManager {
    public static final double MAX_LUNGE_RANGE = 32.0D;
    private static final ResourceLocation GOD_KILLER_ADVANCEMENT = Requiem.id("requiem/god_killer");

    public static final class LungeSession {
        public final UUID godUuid;
        public final int targetEntityId;
        public final boolean emptyHandCutscene;
        public final int totalFlightTicks;
        public final Vec3 preLungePos;
        public final float preLungeYaw;
        public final float preLungePitch;
        public int elapsedTicks;

        public LungeSession(
            ServerPlayer god,
            int targetEntityId,
            boolean emptyHandCutscene,
            int totalFlightTicks
        ) {
            this.godUuid = god.getUUID();
            this.targetEntityId = targetEntityId;
            this.emptyHandCutscene = emptyHandCutscene;
            this.totalFlightTicks = totalFlightTicks;
            this.preLungePos = god.position();
            this.preLungeYaw = god.getYRot();
            this.preLungePitch = god.getXRot();
            this.elapsedTicks = 0;
        }
    }

    public static final class CutsceneSession {
        public final UUID godUuid;
        public final int godEntityId;
        public final int targetEntityId;
        public final boolean targetIsMob;
        public final int primaryColor;
        public final int secondaryColor;
        public final Vec3 godReturnPos;
        public final float godReturnYaw;
        public final float godReturnPitch;
        public final Vec3 targetReturnPos;
        public final float targetReturnYaw;
        public final float targetReturnPitch;
        public final Vec3 arenaCenter;
        public final float arenaYaw;

        public GodCutsceneStage stage;
        public int stageTicks;
        public int progressCount;
        public int fleeHoldTicks;
        public boolean holdingFlee;
        public boolean holdingFinishShift;

        public CutsceneSession(
            ServerPlayer god,
            LivingEntity target,
            Vec3 godReturnPos,
            float godReturnYaw,
            float godReturnPitch,
             int primaryColor,
            int secondaryColor
        ) {
            this.godUuid = god.getUUID();
            this.godEntityId = god.getId();
            this.targetEntityId = target.getId();
            this.targetIsMob = !(target instanceof Player);
            this.primaryColor = primaryColor;
            this.secondaryColor = secondaryColor;
            this.godReturnPos = godReturnPos;
            this.godReturnYaw = godReturnYaw;
            this.godReturnPitch = godReturnPitch;
            this.targetReturnPos = target.position();
            this.targetReturnYaw = target.getYRot();
            this.targetReturnPitch = target.getXRot();
            this.arenaCenter = target.position();

            double dx = target.getX() - godReturnPos.x;
            double dz = target.getZ() - godReturnPos.z;
            this.arenaYaw = (dx * dx + dz * dz > 1.0E-4D)
                ? (float) (Mth.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F
                : god.getYRot();

            this.stage = GodCutsceneStage.STAGE_0_GRAB_QTE;
            this.stageTicks = 0;
            this.progressCount = 0;
            this.fleeHoldTicks = 0;
            this.holdingFlee = false;
            this.holdingFinishShift = false;
        }
    }

    private static final Map<UUID, LungeSession> ACTIVE_LUNGES = new ConcurrentHashMap<>();
    private static final Map<UUID, CutsceneSession> ACTIVE_CUTSCENES = new ConcurrentHashMap<>();
    private static final Map<Integer, UUID> ENTITY_TO_CUTSCENE_GOD = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> GOD_COOLDOWN_UNTIL_TICK = new ConcurrentHashMap<>();

    private GodCutsceneManager() { }

    public static boolean isInCutscene(Entity entity) {
        return entity != null && ENTITY_TO_CUTSCENE_GOD.containsKey(entity.getId());
    }

    public static void onPlayerLoggedOut(ServerPlayer player) {
        ACTIVE_LUNGES.remove(player.getUUID());
        CutsceneSession session = ACTIVE_CUTSCENES.remove(player.getUUID());
        if (session != null) {
            endCutscene(player.serverLevel(), session, false);
        }
        UUID hostGod = ENTITY_TO_CUTSCENE_GOD.remove(player.getId());
        if (hostGod != null) {
            CutsceneSession byTarget = ACTIVE_CUTSCENES.remove(hostGod);
            if (byTarget != null) {
                endCutscene(player.serverLevel(), byTarget, false);
            }
        }
    }

    /**
     * Handles double-tap middle mouse button lunge request from a God player.
     */
    public static void handleLungeRequest(ServerPlayer god, int requestedTargetId) {
        if (!GodAbilitySystem.isGod(god) || god.isSpectator() || isInCutscene(god)) {
            return;
        }
        ServerLevel level = god.serverLevel();
        LivingEntity target = resolveLungeTarget(god, level, requestedTargetId);
        if (target == null || !target.isAlive() || isInCutscene(target)) {
            return;
        }

        boolean emptyHand = god.getMainHandItem().isEmpty();
        boolean eligibleForCutscene = emptyHand && (target instanceof Player || target instanceof Husk || target instanceof Mob);

        if (eligibleForCutscene) {
            long now = level.getGameTime();
            long cooldownUntil = GOD_COOLDOWN_UNTIL_TICK.getOrDefault(god.getUUID(), 0L);
            if (now < cooldownUntil) {
                int remainingSec = Math.max(1, (int) Math.ceil((cooldownUntil - now) / 20.0D));
                god.displayClientMessage(
                    Component.literal("Divine Grab on cooldown (" + remainingSec + "s)").withColor(0xFFFF5555),
                    true
                );
                return;
            }
        }

        double horizDist = Math.sqrt(god.distanceToSqr(target.getX(), god.getY(), target.getZ()));
        int flightTicks = Mth.clamp((int) Math.round(horizDist * 1.1D), 10, 26);

        double[] vel = GodCutsceneStage.computeParabolaVelocity(
            god.getX(), god.getY(), god.getZ(),
            target.getX(), target.getY(), target.getZ(),
            flightTicks
        );

        float lungeYaw = (float) (Mth.atan2(target.getZ() - god.getZ(), target.getX() - god.getX()) * (180.0D / Math.PI)) - 90.0F;
        god.setYRot(lungeYaw);
        god.setYHeadRot(lungeYaw);
        god.setDeltaMovement(vel[0], vel[1], vel[2]);
        god.hurtMarked = true;
        god.hasImpulse = true;
        god.fallDistance = 0.0F;
        god.setPose(Pose.SWIMMING);
        god.setSwimming(true);

        playSound(level, god.position(), SoundEvents.WIND_CHARGE_BURST.value(), 1.2F, 0.95F);
        playSound(level, god.position(), SoundEvents.TRIDENT_RIPTIDE_1.value(), 1.0F, 1.15F);

        LungeSession lunge = new LungeSession(god, target.getId(), eligibleForCutscene, flightTicks);
        ACTIVE_LUNGES.put(god.getUUID(), lunge);

        // Notify clients of the lunge pose & trail
        int primary = GodAbilitySystem.getPrimaryColor(god);
        int secondary = GodAbilitySystem.getSecondaryColor(god);
        syncCutsceneState(level, god, target, GodCutsceneStage.LUNGE, 0, flightTicks, 0, 0, primary, secondary);
    }

    @Nullable
    private static LivingEntity resolveLungeTarget(ServerPlayer god, ServerLevel level, int requestedTargetId) {
        if (requestedTargetId >= 0) {
            Entity direct = level.getEntity(requestedTargetId);
            if (direct instanceof LivingEntity living && living != god && living.isAlive()
                    && living.distanceToSqr(god) <= (MAX_LUNGE_RANGE + 4.0D) * (MAX_LUNGE_RANGE + 4.0D)) {
                return living;
            }
        }
        Vec3 eye = god.getEyePosition();
        Vec3 look = god.getViewVector(1.0F).normalize();
        AABB searchBox = god.getBoundingBox().expandTowards(look.scale(MAX_LUNGE_RANGE)).inflate(3.0D);
        List<LivingEntity> candidates = level.getEntitiesOfClass(
            LivingEntity.class,
            searchBox,
            e -> e != god && e.isAlive() && !e.isSpectator()
        );
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity candidate : candidates) {
            Vec3 toTarget = candidate.getBoundingBox().getCenter().subtract(eye);
            double dist = toTarget.length();
            if (dist < 0.5D || dist > MAX_LUNGE_RANGE) {
                continue;
            }
            double dot = look.dot(toTarget.scale(1.0D / dist));
            if (dot < 0.88D) {
                continue;
            }
            double perpSq = dist * dist * (1.0D - dot * dot);
            double score = perpSq * 4.0D + dist;
            if (score < bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    public static void tickPlayer(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        LungeSession lunge = ACTIVE_LUNGES.get(player.getUUID());
        if (lunge != null) {
            tickLunge(level, player, lunge);
        }

        CutsceneSession session = ACTIVE_CUTSCENES.get(player.getUUID());
        if (session != null) {
            tickCutscene(level, player, session);
        }
    }

    private static void tickLunge(ServerLevel level, ServerPlayer god, LungeSession lunge) {
        lunge.elapsedTicks++;
        god.fallDistance = 0.0F;
        god.setPose(Pose.SWIMMING);
        god.setSwimming(true);

        int primary = GodAbilitySystem.getPrimaryColor(god);
        int secondary = GodAbilitySystem.getSecondaryColor(god);
        spawnParabolaTrailParticles(level, god, primary, secondary, lunge.elapsedTicks, lunge.totalFlightTicks);

        Entity rawTarget = level.getEntity(lunge.targetEntityId);
        if (!(rawTarget instanceof LivingEntity target) || !target.isAlive()) {
            finishLungeOnly(level, god, null);
            return;
        }

        double dist = god.distanceTo(target);
        boolean arrived = dist <= 2.75D || (lunge.elapsedTicks >= lunge.totalFlightTicks && dist <= 6.5D);
        if (arrived) {
            ACTIVE_LUNGES.remove(god.getUUID());
            if (lunge.emptyHandCutscene && god.getMainHandItem().isEmpty()) {
                startCutscene(level, god, target, lunge, primary, secondary);
            } else {
                finishLungeOnly(level, god, target);
            }
            return;
        }

        if (lunge.elapsedTicks > lunge.totalFlightTicks + 12 || (lunge.elapsedTicks > 6 && god.onGround())) {
            finishLungeOnly(level, god, target);
        }
    }

    private static void finishLungeOnly(ServerLevel level, ServerPlayer god, @Nullable LivingEntity target) {
        ACTIVE_LUNGES.remove(god.getUUID());
        restoreStandingPose(god);
        int primary = GodAbilitySystem.getPrimaryColor(god);
        int secondary = GodAbilitySystem.getSecondaryColor(god);
        syncCutsceneState(level, god, target != null ? target : god, GodCutsceneStage.NONE, 0, 0, 0, 0, primary, secondary);
    }

    private static void restoreStandingPose(LivingEntity entity) {
        entity.setSwimming(false);
        entity.setShiftKeyDown(false);
        entity.setPose(Pose.STANDING);
        entity.setXRot(0.0F);
        entity.fallDistance = 0.0F;
    }

    private static void spawnParabolaTrailParticles(
        ServerLevel level,
        ServerPlayer god,
        int primary,
        int secondary,
        int elapsed,
        int total
    ) {
        float t = Mth.clamp(elapsed / (float) Math.max(1, total), 0.0F, 1.0F);
        int rgb = GodColorUtil.lerpRgb(primary, secondary, t);
        DustParticleOptions mainDust = new DustParticleOptions(GodColorUtil.toRgbVector(rgb), 1.05F);
        Vec3 pos = god.position().add(0.0D, 0.45D, 0.0D);
        level.sendParticles(mainDust, pos.x, pos.y, pos.z, 2, 0.10D, 0.08D, 0.10D, 0.005D);
    }

    private static void startCutscene(
        ServerLevel level,
        ServerPlayer god,
        LivingEntity target,
        LungeSession lunge,
        int primary,
        int secondary
    ) {
        god.setSwimming(false);
        god.setPose(Pose.STANDING);
        god.setDeltaMovement(Vec3.ZERO);
        god.hurtMarked = true;
        target.setDeltaMovement(Vec3.ZERO);
        target.hurtMarked = true;

        if (target instanceof Mob mob) {
            mob.setNoAi(true);
        }

        CutsceneSession session = new CutsceneSession(
            god,
            target,
            lunge.preLungePos,
            lunge.preLungeYaw,
            lunge.preLungePitch,
            primary,
            secondary
        );

        ACTIVE_CUTSCENES.put(god.getUUID(), session);
        ENTITY_TO_CUTSCENE_GOD.put(god.getId(), god.getUUID());
        ENTITY_TO_CUTSCENE_GOD.put(target.getId(), god.getUUID());

        enterStage(level, god, target, session, GodCutsceneStage.STAGE_0_GRAB_QTE);
    }

    private static void enterStage(
        ServerLevel level,
        ServerPlayer god,
        LivingEntity target,
        CutsceneSession session,
        GodCutsceneStage nextStage
    ) {
        session.stage = nextStage;
        session.stageTicks = 0;
        session.progressCount = 0;
        session.fleeHoldTicks = 0;
        session.holdingFlee = false;
        session.holdingFinishShift = false;

        Vec3 center = session.arenaCenter;
        switch (nextStage) {
            case STAGE_0_GRAB_QTE -> {
                playSound(level, center, SoundEvents.RAVAGER_ATTACK, 1.2F, 0.85F);
                playSound(level, center, SoundEvents.IRON_GOLEM_DAMAGE, 1.0F, 0.9F);
                playSound(level, center, RequiemSoundEvents.GOD_SLOWMO_HEARTBEAT, 1.4F, 1.0F);
                spawnColorBurst(level, center.add(0, 1.1, 0), session.primaryColor, session.secondaryColor, 18, 1.7F);
            }
            case STAGE_0_EVADED -> {
                playSound(level, center, SoundEvents.PLAYER_ATTACK_SWEEP, 1.1F, 1.2F);
                playSound(level, center, SoundEvents.SHIELD_BLOCK, 1.0F, 1.15F);
                GOD_COOLDOWN_UNTIL_TICK.put(god.getUUID(), level.getGameTime() + GodCutsceneStage.COOLDOWN_TICKS);
                teleportEntity(god, session.godReturnPos, session.godReturnYaw, session.godReturnPitch);
                teleportEntity(target, session.targetReturnPos, session.targetReturnYaw, session.targetReturnPitch);
            }
            case DOMAIN_EXPANSION -> {
                playSound(level, center, RequiemSoundEvents.GOD_DOMAIN_BRAAM, 1.6F, 1.0F);
                playSound(level, center, RequiemSoundEvents.GOD_DESERT_WIND, 1.3F, 1.0F);
                playSound(level, center, SoundEvents.END_PORTAL_SPAWN, 0.7F, 0.55F);
                playSound(level, center, SoundEvents.TRIAL_SPAWNER_OMINOUS_ACTIVATE, 1.1F, 0.6F);
                spawnDomainRingParticles(level, center, session.primaryColor, session.secondaryColor, 3.5D);
            }
            case STAGE_1_AXE_INTRO -> {
                playSound(level, center, SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.2F, 0.7F);
                playSound(level, center, SoundEvents.TRIAL_SPAWNER_SPAWN_ITEM, 1.2F, 0.75F);
                playSound(level, center, RequiemSoundEvents.GOD_DESERT_WIND, 1.0F, 0.95F);
                spawnColorBurst(level, god.position().add(0, 1.3, 0), session.primaryColor, session.secondaryColor, 22, 1.8F);
            }
            case STAGE_1_AXE_QTE -> {
                playSound(level, center, SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.6F);
                playSound(level, center, SoundEvents.MACE_SMASH_AIR, 1.2F, 0.75F);
                playSound(level, center, RequiemSoundEvents.GOD_SLOWMO_HEARTBEAT, 1.5F, 1.0F);
            }
            case STAGE_1_DEATH_DECAPITATION -> {
                // Act I: Moment of tense anticipation and wind before the lethal cleave at tick 28
                playSound(level, center, RequiemSoundEvents.GOD_DESERT_WIND, 1.2F, 0.85F);
                playSound(level, center, SoundEvents.BREEZE_INHALE, 1.1F, 0.65F);
            }
            case STAGE_1_DISARM -> {
                playSound(level, center, SoundEvents.SHIELD_BLOCK, 1.2F, 1.3F);
                playSound(level, center, SoundEvents.ANVIL_PLACE, 0.85F, 1.65F);
                playSound(level, center, SoundEvents.ITEM_PICKUP, 1.1F, 0.9F);
                spawnColorBurst(level, center.add(0, 1.2, 0), session.primaryColor, session.secondaryColor, 16, 1.4F);
            }
            case STAGE_2_SMASH_INTRO -> {
                playSound(level, center, SoundEvents.RAVAGER_ROAR, 1.2F, 0.7F);
                playSound(level, center, SoundEvents.WARDEN_ANGRY, 1.1F, 0.85F);
                playSound(level, center, RequiemSoundEvents.GOD_DESERT_WIND, 1.1F, 1.0F);
            }
            case STAGE_2_SMASH_QTE -> {
                playSound(level, center, SoundEvents.WARDEN_SONIC_CHARGE, 1.2F, 0.75F);
                playSound(level, center, RequiemSoundEvents.GOD_SLOWMO_HEARTBEAT, 1.5F, 0.95F);
            }
            case STAGE_2_DEATH_HEAD_CRUSH -> {
                // Act I: Visceral skull compression begins; custom skull_crush sound builds into collapse
                playSound(level, center, RequiemSoundEvents.GOD_SKULL_CRUSH, 1.6F, 1.0F);
                playSound(level, center, RequiemSoundEvents.GOD_DESERT_WIND, 1.1F, 0.8F);
            }
            case STAGE_2_STOMACH_KICK -> {
                playSound(level, center, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.4F, 0.75F);
                playSound(level, center, SoundEvents.MACE_SMASH_GROUND, 1.2F, 0.9F);
                playSound(level, center, SoundEvents.RAVAGER_HURT, 1.2F, 0.7F);
                spawnColorBurst(level, god.position().add(0, 1.0, 0), session.primaryColor, session.secondaryColor, 24, 1.6F);
            }
            case STAGE_3_EXPLODE_INTRO -> {
                playSound(level, center, SoundEvents.SCULK_SHRIEKER_SHRIEK, 1.2F, 0.65F);
                playSound(level, center, SoundEvents.WARDEN_SONIC_CHARGE, 1.3F, 0.65F);
                playSound(level, center, RequiemSoundEvents.GOD_DESERT_WIND, 1.2F, 0.9F);
            }
            case STAGE_3_EXPLODE_QTE -> {
                playSound(level, center, RequiemSoundEvents.GOD_SLOWMO_HEARTBEAT, 1.6F, 0.9F);
                playSound(level, center, SoundEvents.PORTAL_TRIGGER, 0.8F, 1.35F);
            }
            case STAGE_3_DEATH_BODY_EXPLODE -> {
                // Act I: Telekinetic internal pressure charge leading into Act II detonation
                playSound(level, center, RequiemSoundEvents.GOD_BODY_DETONATE, 1.6F, 1.0F);
            }
            case STAGE_3_AXE_THROW -> {
                playSound(level, center, SoundEvents.TRIDENT_THROW.value(), 1.4F, 0.8F);
                playSound(level, center, SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.75F);
            }
            case STAGE_4_DECISION_QTE -> {
                playSound(level, center, RequiemSoundEvents.GOD_SLOWMO_HEARTBEAT, 1.4F, 0.95F);
                playSound(level, center, RequiemSoundEvents.GOD_DESERT_WIND, 1.1F, 0.95F);
            }
            case STAGE_4_FLEE_CLEAN -> {
                playSound(level, center, SoundEvents.GRINDSTONE_USE, 1.2F, 0.7F);
                playSound(level, center, SoundEvents.IRON_GOLEM_HURT, 1.1F, 0.75F);
                GOD_COOLDOWN_UNTIL_TICK.put(god.getUUID(), level.getGameTime() + GodCutsceneStage.COOLDOWN_TICKS);
            }
            case STAGE_4_FLEE_LATE_THROW -> {
                playSound(level, center, SoundEvents.GRINDSTONE_USE, 1.2F, 0.7F);
                playSound(level, center, SoundEvents.TRIDENT_THROW.value(), 1.3F, 0.85F);
                playSound(level, center, SoundEvents.TRIDENT_HIT_GROUND, 1.2F, 0.9F);
                GOD_COOLDOWN_UNTIL_TICK.put(god.getUUID(), level.getGameTime() + GodCutsceneStage.COOLDOWN_TICKS);
            }
            case STAGE_5_FINISH_LEAP -> {
                playSound(level, center, SoundEvents.BREEZE_JUMP, 1.4F, 0.85F);
                playSound(level, center, SoundEvents.WIND_CHARGE_BURST.value(), 1.3F, 1.05F);
            }
            case STAGE_5_DEEPEN_1 -> {
                playSound(level, center, SoundEvents.ANVIL_HIT, 1.2F, 0.75F);
                playSound(level, center, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.3F, 0.85F);
                playSound(level, center, RequiemSoundEvents.GOD_ARTERIAL_SPRAY, 1.1F, 0.9F);
            }
            case STAGE_6_DEEPEN_2 -> {
                playSound(level, center, SoundEvents.ANVIL_HIT, 1.3F, 0.95F);
                playSound(level, center, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.4F, 1.15F);
                playSound(level, center, RequiemSoundEvents.GOD_ARTERIAL_SPRAY, 1.2F, 1.0F);
            }
            case STAGE_7_DEEPEN_3 -> {
                playSound(level, center, SoundEvents.ANVIL_HIT, 1.4F, 1.2F);
                playSound(level, center, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.5F, 1.45F);
                playSound(level, center, RequiemSoundEvents.GOD_ARTERIAL_SPRAY, 1.3F, 1.1F);
            }
            case STAGE_8_CLIMAX_KILL -> {
                // Custom high-pitched tinnitus ringing + sub-bass impact frame shock
                playSound(level, center, RequiemSoundEvents.GOD_CLIMAX_TINNITUS, 1.7F, 1.0F);
                playSound(level, center, RequiemSoundEvents.GOD_DOMAIN_BRAAM, 1.4F, 0.85F);
                playSound(level, center, RequiemSoundEvents.GOD_ARTERIAL_SPRAY, 1.5F, 0.9F);
                playSound(level, center, SoundEvents.MACE_SMASH_GROUND_HEAVY, 1.4F, 0.8F);
                spawnColorBurst(level, god.position().add(0, 1.0, 0), session.primaryColor, session.secondaryColor, 90, 2.2F);
            }
            default -> { }
        }

        syncCutsceneState(
            level, god, target,
            session.stage,
            session.stageTicks,
            session.stage.durationTicks(),
            session.progressCount,
            session.stage.requiredGoalCount(),
            session.primaryColor,
            session.secondaryColor
        );
    }

    private static void tickCutscene(ServerLevel level, ServerPlayer god, CutsceneSession session) {
        Entity rawTarget = level.getEntity(session.targetEntityId);
        if (!(rawTarget instanceof LivingEntity target)
                || (!target.isAlive() && session.stage != GodCutsceneStage.STAGE_8_CLIMAX_KILL)) {
            endCutscene(level, session, false);
            return;
        }

        session.stageTicks++;
        god.fallDistance = 0.0F;
        target.fallDistance = 0.0F;

        // Choreograph combatant positions and orientations for the current stage
        choreographEntities(level, god, target, session);

        // Emit stage-specific continuous particles and sound beats
        tickStageEffects(level, god, target, session);

        // Process active hold inputs (Flee hold S or Deepen hold Shift)
        if (session.stage == GodCutsceneStage.STAGE_4_DECISION_QTE && session.holdingFlee) {
            session.fleeHoldTicks++;
            if (session.fleeHoldTicks >= GodCutsceneStage.FLEE_HOLD_TICKS_REQUIRED) {
                enterStage(level, god, target, session, GodCutsceneStage.STAGE_4_FLEE_CLEAN);
                return;
            }
        } else if (session.stage.isDeepenShiftStage() && session.holdingFinishShift) {
            session.progressCount++;
            if (session.progressCount % 5 == 0) {
                float merge = session.stage.axeMergeProgress(session.progressCount);
                playSound(level, god.position(), SoundEvents.GRINDSTONE_USE, 0.9F, 0.75F + merge * 0.65F);
                playSound(level, god.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 0.85F + merge * 0.85F);
                spawnTinyBossFountainParticles(level, god.position().add(0, 1.1, 0), session.primaryColor, session.secondaryColor, 12);
            }
            if (session.progressCount >= GodCutsceneStage.SHIFT_HOLD_TICKS_REQUIRED) {
                advancePassedQteStage(level, god, target, session);
                return;
            }
        }

        // Sync live progress every 2 ticks during hold/QTE stages
        if (session.stageTicks % 2 == 0) {
            syncCutsceneState(
                level, god, target,
                session.stage,
                session.stageTicks,
                session.stage.durationTicks(),
                session.progressCount,
                session.stage.requiredGoalCount(),
                session.primaryColor,
                session.secondaryColor
            );
        }

        // Handle stage duration completion
        if (session.stageTicks >= session.stage.durationTicks()) {
            onStageTimerComplete(level, god, target, session);
        }
    }

    private static void choreographEntities(
        ServerLevel level,
        ServerPlayer god,
        LivingEntity target,
        CutsceneSession session
    ) {
        if (session.stage == GodCutsceneStage.STAGE_0_EVADED) {
            return;
        }
        Vec3 forward = Vec3.directionFromRotation(0.0F, session.arenaYaw).normalize();
        Vec3 center = session.arenaCenter;
        float godYaw = session.arenaYaw;
        float targetYaw = Mth.wrapDegrees(session.arenaYaw + 180.0F);
        float progress = Mth.clamp(session.stageTicks / (float) Math.max(1, session.stage.durationTicks()), 0.0F, 1.0F);

        Vec3 godPos = center.subtract(forward.scale(1.05D));
        Vec3 targetPos = center;
        float godPitch = 0.0F;
        float targetPitch = 0.0F;

        switch (session.stage) {
            case STAGE_0_GRAB_QTE -> {
                godPos = center.subtract(forward.scale(0.92D));
                targetPos = center;
            }
            case DOMAIN_EXPANSION, STAGE_1_AXE_INTRO, STAGE_1_AXE_QTE -> {
                // Holding victim up by the neck in the void domain
                godPos = center.subtract(forward.scale(0.95D));
                double lift = (session.stage == GodCutsceneStage.DOMAIN_EXPANSION)
                    ? Mth.lerp(Math.min(1.0F, progress * 1.6F), 0.0D, 0.52D)
                    : 0.52D;
                targetPos = center.add(0.0D, lift, 0.0D);
                targetPitch = 14.0F;
            }
            case STAGE_1_DEATH_DECAPITATION -> {
                godPos = center.subtract(forward.scale(0.96D));
                if (progress < 0.19F) {
                    // Act I: Victim still held up by the neck during anticipation wind-up
                    targetPos = center.add(0.0D, 0.52D, 0.0D);
                    targetPitch = 14.0F;
                } else {
                    // Act II-IV: Head severed; headless body drops to desert floor and ragdolls
                    float fallP = GodCutsceneStage.subPhase(progress, 0.19F, 0.68F);
                    double dropY = Mth.lerp(GodCutsceneStage.easeInQuart(Math.min(1.0F, fallP * 2.2F)), 0.52D, 0.0D);
                    targetPos = center.add(forward.scale(GodCutsceneStage.easeOutQuint(fallP) * 1.35D)).add(0.0D, dropY, 0.0D);
                    targetPitch = 78.0F * fallP;
                }
            }
            case STAGE_1_DISARM, STAGE_2_SMASH_INTRO, STAGE_2_SMASH_QTE -> {
                godPos = center.subtract(forward.scale(0.95D));
                targetPos = center;
            }
            case STAGE_2_DEATH_HEAD_CRUSH -> {
                // Act I-III: Omni-Man head crush; Act IV (progress >= 0.72): God steps on top of the corpse in mockery
                float stepP = GodCutsceneStage.easeInOutCubic(GodCutsceneStage.subPhase(progress, 0.70F, 0.88F));
                double stepForward = stepP * 0.82D;
                godPos = center.subtract(forward.scale(0.92D - stepForward));
                godPitch = Mth.lerp(stepP, 18.0F, 34.0F);
                targetPos = center;
                targetPitch = 85.0F * GodCutsceneStage.subPhase(progress, 0.30F, 0.65F);
            }
            case STAGE_2_STOMACH_KICK -> {
                // Victim kicks God back with anticipation and heavy deceleration
                float kickMove = GodCutsceneStage.easeOutQuint(GodCutsceneStage.subPhase(progress, 0.18F, 0.85F));
                double knockback = Mth.lerp(kickMove, 0.95D, 3.15D);
                godPos = center.subtract(forward.scale(knockback));
                godPitch = 24.0F * kickMove;
                targetPos = center;
            }
            case STAGE_3_EXPLODE_INTRO, STAGE_3_EXPLODE_QTE -> {
                godPos = center.subtract(forward.scale(3.15D));
                godPitch = 16.0F;
                targetPos = center;
            }
            case STAGE_3_DEATH_BODY_EXPLODE -> {
                godPos = center.subtract(forward.scale(3.15D));
                // Act I: Telekinetic lift off the desert floor before Act II detonation at progress = 0.27
                double lift = (progress < 0.27F)
                    ? GodCutsceneStage.easeInOutCubic(progress / 0.27F) * 0.65D
                    : 0.0D;
                targetPos = center.add(0.0D, lift, 0.0D);
            }
            case STAGE_3_AXE_THROW, STAGE_4_DECISION_QTE -> {
                godPos = center.subtract(forward.scale(3.25D));
                godPitch = -18.0F;
                targetPos = center;
                targetPitch = -10.0F;
            }
            case STAGE_4_FLEE_CLEAN, STAGE_4_FLEE_LATE_THROW -> {
                if (progress > 0.65F) {
                    teleportEntity(god, session.godReturnPos, session.godReturnYaw, session.godReturnPitch);
                    teleportEntity(target, session.targetReturnPos, session.targetReturnYaw, session.targetReturnPitch);
                    return;
                }
                godPos = center.subtract(forward.scale(3.25D));
                targetPos = center.add(forward.scale(progress * 2.2D));
            }
            case STAGE_5_FINISH_LEAP -> {
                godPos = center.subtract(forward.scale(3.25D));
                godPitch = -42.0F;
                // High parabolic jump with anticipation crouch [0, 0.18] and aerial drop onto the axe
                float leapP = GodCutsceneStage.subPhase(progress, 0.16F, 0.78F);
                Vec3 landPos = godPos.add(forward.scale(0.42D)).add(0.0D, 0.85D, 0.0D);
                Vec3 horiz = center.lerp(landPos, GodCutsceneStage.easeInOutCubic(leapP));
                double jumpArc = Math.sin(leapP * Math.PI) * 4.8D;
                targetPos = new Vec3(horiz.x, horiz.y + jumpArc, horiz.z);
                targetPitch = 38.0F * leapP;
            }
            case STAGE_5_DEEPEN_1, STAGE_6_DEEPEN_2, STAGE_7_DEEPEN_3 -> {
                godPos = center.subtract(forward.scale(3.25D));
                godPitch = -55.0F;
                targetPos = godPos.add(forward.scale(0.38D)).add(0.0D, 0.78D, 0.0D);
                targetPitch = 45.0F;
            }
            case STAGE_8_CLIMAX_KILL -> {
                godPos = center.subtract(forward.scale(3.25D));
                godPitch = -62.0F;
                // Act I-II: Perched on God's chest; Act III-IV: Wrenches cleaver free and steps back onto desert floor
                float dismountP = GodCutsceneStage.easeInOutCubic(GodCutsceneStage.subPhase(progress, 0.58F, 0.82F));
                Vec3 perchPos = godPos.add(forward.scale(0.38D)).add(0.0D, 0.78D, 0.0D);
                Vec3 standPos = godPos.add(forward.scale(1.65D));
                targetPos = perchPos.lerp(standPos, dismountP);
                targetPitch = Mth.lerp(dismountP, 45.0F, 12.0F);
            }
            default -> { }
        }

        teleportEntity(god, godPos, godYaw, 0.0F);
        teleportEntity(target, targetPos, targetYaw, 0.0F);
    }

    private static void teleportEntity(LivingEntity entity, Vec3 pos, float yaw, float pitch) {
        entity.setDeltaMovement(Vec3.ZERO);
        entity.setPos(pos.x, pos.y, pos.z);
        entity.setYRot(yaw);
        entity.yRotO = yaw;
        entity.setYHeadRot(yaw);
        entity.yHeadRotO = yaw;
        entity.setYBodyRot(yaw);
        entity.yBodyRotO = yaw;
        entity.setXRot(pitch);
        entity.xRotO = pitch;
        if (entity instanceof ServerPlayer sp) {
            sp.connection.teleport(pos.x, pos.y, pos.z, yaw, pitch);
        }
    }

    private static void tickStageEffects(
        ServerLevel level,
        ServerPlayer god,
        LivingEntity target,
        CutsceneSession session
    ) {
        Vec3 center = session.arenaCenter;

        if (session.stage.isQteActive() && session.stageTicks % 16 == 0) {
            playSound(level, center, RequiemSoundEvents.GOD_SLOWMO_HEARTBEAT, 1.35F, 0.95F);
        }

        switch (session.stage) {
            case DOMAIN_EXPANSION -> {
                double radius = 1.5D + (session.stageTicks / (double) session.stage.durationTicks()) * 12.0D;
                spawnDomainRingParticles(level, center, session.primaryColor, session.secondaryColor, radius);
            }
            case STAGE_1_DEATH_DECAPITATION -> {
                // Act II (tick 26): Visceral blade cleave & arterial spray eruption
                if (session.stageTicks == 26) {
                    playSound(level, center, RequiemSoundEvents.GOD_BLADE_DECAPITATE, 1.7F, 1.0F);
                    playSound(level, center, RequiemSoundEvents.GOD_ARTERIAL_SPRAY, 1.6F, 1.0F);
                    spawnBloodAndDarknessBurst(level, target.getEyePosition(), 55);
                } else if (session.stageTicks == 45 || session.stageTicks == 68) {
                    playSound(level, center, RequiemSoundEvents.GOD_ARTERIAL_SPRAY, 1.2F, 0.9F);
                }
                if (session.stageTicks >= 26 && session.stageTicks <= 95) {
                    spawnBloodAndDarknessBurst(level, target.position().add(0, 1.25, 0), 8);
                    spawnColorBurst(level, god.position().add(0, 1.1, 0), session.primaryColor, session.secondaryColor, 6, 1.5F);
                }
            }
            case STAGE_2_DEATH_HEAD_CRUSH -> {
                // Act II (tick 45): Skull collapses under Omni-Man pressure
                if (session.stageTicks == 45) {
                    playSound(level, center, RequiemSoundEvents.GOD_ARTERIAL_SPRAY, 1.7F, 0.95F);
                    playSound(level, center, SoundEvents.MACE_SMASH_GROUND_HEAVY, 1.5F, 0.7F);
                    spawnBloodAndDarknessBurst(level, target.getEyePosition(), 65);
                } else if (session.stageTicks == 112) {
                    // Act IV: God steps boot onto the fallen corpse in mockery
                    playSound(level, center, SoundEvents.ANVIL_FALL, 0.85F, 0.65F);
                    playSound(level, center, RequiemSoundEvents.GOD_ARTERIAL_SPRAY, 1.0F, 0.8F);
                }
                if (session.stageTicks >= 45 && session.stageTicks <= 95) {
                    spawnBloodAndDarknessBurst(level, target.position().add(0, 1.1, 0), 10);
                }
            }
            case STAGE_3_EXPLODE_INTRO -> {
                if (session.stageTicks == 24) {
                    playSound(level, target.position(), SoundEvents.WARDEN_NEARBY_CLOSEST, 1.3F, 0.55F);
                }
            }
            case STAGE_3_DEATH_BODY_EXPLODE -> {
                // Act II (tick 42): Internal detonation erupts
                if (session.stageTicks == 42) {
                    playSound(level, center, RequiemSoundEvents.GOD_ARTERIAL_SPRAY, 1.7F, 0.9F);
                    playSound(level, center, SoundEvents.WARDEN_SONIC_BOOM, 1.3F, 0.7F);
                    spawnBloodAndDarknessBurst(level, target.position().add(0, 1.0, 0), 85);
                } else if (session.stageTicks == 82) {
                    // Act III: God wipes blood off face
                    playSound(level, god.position(), SoundEvents.HONEY_BLOCK_SLIDE, 1.2F, 0.7F);
                } else if (session.stageTicks == 118) {
                    // Act IV: God lets out a deep, tired sigh
                    playSound(level, god.position(), SoundEvents.RAVAGER_AMBIENT, 1.1F, 0.52F);
                    playSound(level, god.position(), RequiemSoundEvents.GOD_DESERT_WIND, 1.2F, 0.9F);
                }
                if (session.stageTicks >= 42 && session.stageTicks <= 75) {
                    spawnBloodAndDarknessBurst(level, target.position().add(0, 1.0, 0), 12);
                }
            }
            case STAGE_3_AXE_THROW -> {
                if (session.stageTicks == 20) {
                    // Axe impacts and lodges into God's chest!
                    playSound(level, god.position(), SoundEvents.ANVIL_LAND, 1.1F, 0.9F);
                    playSound(level, god.position(), SoundEvents.MACE_SMASH_GROUND_HEAVY, 1.4F, 0.85F);
                    playSound(level, god.position(), RequiemSoundEvents.GOD_ARTERIAL_SPRAY, 1.5F, 1.05F);
                }
                if (session.stageTicks >= 20) {
                    spawnTinyBossFountainParticles(level, god.position().add(0, 1.15, 0), session.primaryColor, session.secondaryColor, 18);
                }
            }
            case STAGE_4_DECISION_QTE -> {
                if (session.stageTicks % 2 == 0) {
                    spawnTinyBossFountainParticles(level, god.position().add(0, 1.15, 0), session.primaryColor, session.secondaryColor, 8);
                }
            }
            case STAGE_5_FINISH_LEAP -> {
                if (session.stageTicks == 34) {
                    playSound(level, god.position(), SoundEvents.ANVIL_HIT, 1.3F, 0.8F);
                    playSound(level, god.position(), SoundEvents.MACE_SMASH_GROUND, 1.3F, 0.85F);
                    playSound(level, god.position(), RequiemSoundEvents.GOD_ARTERIAL_SPRAY, 1.4F, 1.0F);
                    spawnTinyBossFountainParticles(level, god.position().add(0, 1.15, 0), session.primaryColor, session.secondaryColor, 26);
                }
            }
            case STAGE_5_DEEPEN_1, STAGE_6_DEEPEN_2, STAGE_7_DEEPEN_3 -> {
                spawnTinyBossFountainParticles(level, god.position().add(0, 1.15, 0), session.primaryColor, session.secondaryColor, 7);
            }
            case STAGE_8_CLIMAX_KILL -> {
                if (session.stageTicks < 90 && session.stageTicks % 2 == 0) {
                    spawnTinyBossFountainParticles(level, god.position().add(0, 1.15, 0), session.primaryColor, session.secondaryColor, 16);
                }
                if (session.stageTicks == 95) {
                    // Act III: Player wrenches the newly-forged God Killer's Cleaver from the God's chest!
                    playSound(level, god.position(), SoundEvents.ANVIL_USE, 1.3F, 1.25F);
                    playSound(level, god.position(), RequiemSoundEvents.GOD_ARTERIAL_SPRAY, 1.4F, 0.95F);
                }
            }
            default -> { }
        }
    }

    /**
     * Handles QTE input packets from the victim player (or from the God player when testing on a Husk/Mob).
     */
    public static void handleCutsceneInput(ServerPlayer sender, int actionType) {
        UUID godUuid = ENTITY_TO_CUTSCENE_GOD.get(sender.getId());
        if (godUuid == null) {
            return;
        }
        CutsceneSession session = ACTIVE_CUTSCENES.get(godUuid);
        if (session == null) {
            return;
        }
        ServerLevel level = sender.serverLevel();
        Entity rawGod = level.getEntity(session.godEntityId);
        Entity rawTarget = level.getEntity(session.targetEntityId);
        if (!(rawGod instanceof ServerPlayer god) || !(rawTarget instanceof LivingEntity target)) {
            return;
        }

        // Debug hotkeys [1] (Pass) and [2] (Fail) when testing against a Husk/Mob (or triggered by God in debug)
        if (actionType == RequiemNetworking.GodCutsceneInputPayload.ACTION_DEBUG_PASS_1) {
            if (session.targetIsMob || sender == god) {
                if (session.stage.isQteActive()) {
                    advancePassedQteStage(level, god, target, session);
                }
            }
            return;
        }
        if (actionType == RequiemNetworking.GodCutsceneInputPayload.ACTION_DEBUG_FAIL_2) {
            if (session.targetIsMob || sender == god) {
                if (session.stage.isQteActive()) {
                    advanceFailedQteStage(level, god, target, session);
                }
            }
            return;
        }

        // Normal QTE inputs: only the victim player (or God if target is a mob) can drive the defense prompts
        boolean authorized = (sender.getId() == session.targetEntityId) || (session.targetIsMob && sender == god);
        if (!authorized || !session.stage.isQteActive()) {
            return;
        }

        switch (actionType) {
            case RequiemNetworking.GodCutsceneInputPayload.ACTION_TAP_DEFENSE -> {
                if (!session.stage.isDeepenShiftStage()) {
                    session.progressCount++;
                    playSound(level, target.position(), SoundEvents.UI_BUTTON_CLICK.value(), 0.55F, 1.35F + session.progressCount * 0.05F);
                    if (session.progressCount >= session.stage.requiredGoalCount()) {
                        advancePassedQteStage(level, god, target, session);
                    } else {
                        syncCutsceneState(
                            level, god, target,
                            session.stage, session.stageTicks, session.stage.durationTicks(),
                            session.progressCount, session.stage.requiredGoalCount(),
                            session.primaryColor, session.secondaryColor
                        );
                    }
                }
            }
            case RequiemNetworking.GodCutsceneInputPayload.ACTION_HOLD_FLEE_S -> {
                if (session.stage == GodCutsceneStage.STAGE_4_DECISION_QTE) {
                    session.holdingFlee = true;
                }
            }
            case RequiemNetworking.GodCutsceneInputPayload.ACTION_HOLD_FINISH_SHIFT -> {
                if (session.stage.isDeepenShiftStage()) {
                    session.holdingFinishShift = true;
                }
            }
            default -> { }
        }
    }

    private static void advancePassedQteStage(
        ServerLevel level,
        ServerPlayer god,
        LivingEntity target,
        CutsceneSession session
    ) {
        switch (session.stage) {
            case STAGE_0_GRAB_QTE -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_0_EVADED);
            case STAGE_1_AXE_QTE -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_1_DISARM);
            case STAGE_2_SMASH_QTE -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_2_STOMACH_KICK);
            case STAGE_3_EXPLODE_QTE -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_3_AXE_THROW);
            case STAGE_4_DECISION_QTE -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_5_FINISH_LEAP);
            case STAGE_5_DEEPEN_1 -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_6_DEEPEN_2);
            case STAGE_6_DEEPEN_2 -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_7_DEEPEN_3);
            case STAGE_7_DEEPEN_3 -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_8_CLIMAX_KILL);
            default -> { }
        }
    }

    private static void advanceFailedQteStage(
        ServerLevel level,
        ServerPlayer god,
        LivingEntity target,
        CutsceneSession session
    ) {
        switch (session.stage) {
            case STAGE_0_GRAB_QTE -> enterStage(level, god, target, session, GodCutsceneStage.DOMAIN_EXPANSION);
            case STAGE_1_AXE_QTE -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_1_DEATH_DECAPITATION);
            case STAGE_2_SMASH_QTE -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_2_DEATH_HEAD_CRUSH);
            case STAGE_3_EXPLODE_QTE -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_3_DEATH_BODY_EXPLODE);
            case STAGE_4_DECISION_QTE, STAGE_5_DEEPEN_1, STAGE_6_DEEPEN_2, STAGE_7_DEEPEN_3 ->
                enterStage(level, god, target, session, GodCutsceneStage.STAGE_4_FLEE_LATE_THROW);
            default -> { }
        }
    }

    private static void onStageTimerComplete(
        ServerLevel level,
        ServerPlayer god,
        LivingEntity target,
        CutsceneSession session
    ) {
        if (session.stage.isQteActive()) {
            advanceFailedQteStage(level, god, target, session);
            return;
        }

        switch (session.stage) {
            case STAGE_0_EVADED, STAGE_4_FLEE_CLEAN, STAGE_4_FLEE_LATE_THROW -> {
                teleportEntity(god, session.godReturnPos, session.godReturnYaw, session.godReturnPitch);
                teleportEntity(target, session.targetReturnPos, session.targetReturnYaw, session.targetReturnPitch);
                endCutscene(level, session, false);
            }
            case DOMAIN_EXPANSION -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_1_AXE_INTRO);
            case STAGE_1_AXE_INTRO -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_1_AXE_QTE);
            case STAGE_1_DISARM -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_2_SMASH_INTRO);
            case STAGE_2_SMASH_INTRO -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_2_SMASH_QTE);
            case STAGE_2_STOMACH_KICK -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_3_EXPLODE_INTRO);
            case STAGE_3_EXPLODE_INTRO -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_3_EXPLODE_QTE);
            case STAGE_3_AXE_THROW -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_4_DECISION_QTE);
            case STAGE_5_FINISH_LEAP -> enterStage(level, god, target, session, GodCutsceneStage.STAGE_5_DEEPEN_1);
            case STAGE_1_DEATH_DECAPITATION, STAGE_2_DEATH_HEAD_CRUSH, STAGE_3_DEATH_BODY_EXPLODE -> {
                executeVictimDeath(level, god, target);
                endCutscene(level, session, false);
            }
            case STAGE_8_CLIMAX_KILL -> {
                rewardGodKillerAndExecuteClimax(level, god, target, session);
                endCutscene(level, session, true);
            }
            default -> endCutscene(level, session, false);
        }
    }

    private static void executeVictimDeath(ServerLevel level, ServerPlayer god, LivingEntity target) {
        if (target instanceof Mob mob) {
            mob.setNoAi(false);
            mob.die(level.damageSources().playerAttack(god));
            // Discard the mob entity so vanilla's 20-tick upright death tilt & white smoke puff do not play over our 30s ragdoll corpse
            mob.discard();
            return;
        }
        restoreStandingPose(target);
        target.invulnerableTime = 0;
        target.hurt(level.damageSources().playerAttack(god), 100000.0F);
        if (target.isAlive()) {
            target.setHealth(0.0F);
            target.die(level.damageSources().playerAttack(god));
        }
    }

    private static void rewardGodKillerAndExecuteClimax(
        ServerLevel level,
        ServerPlayer god,
        LivingEntity target,
        CutsceneSession session
    ) {
        // Determine who receives the God Killer's Cleaver and [God Killer] advancement:
        // If target is a Player, the victim Player who overcame the God gets it;
        // If target is a Husk/Mob (singleplayer debug mode), the God player gets it for testing!
        ServerPlayer recipient = (target instanceof ServerPlayer victimPlayer) ? victimPlayer : god;
        String slainName = (target instanceof ServerPlayer) ? god.getGameProfile().getName() : target.getName().getString();

        ItemStack tintedAxe = GodTintedAxeHelper.createGodKillerAxe(
            session.primaryColor,
            session.secondaryColor,
            slainName
        );
        if (!recipient.getInventory().add(tintedAxe)) {
            recipient.drop(tintedAxe, false);
        }

        grantGodKillerAdvancement(recipient);

        // Execute the slain entity
        if (target instanceof ServerPlayer victimPlayer) {
            restoreStandingPose(god);
            god.invulnerableTime = 0;
            god.hurt(level.damageSources().playerAttack(victimPlayer), 100000.0F);
            if (god.isAlive()) {
                god.setHealth(0.0F);
                god.die(level.damageSources().playerAttack(victimPlayer));
            }
        } else {
            // Husk / Mob testing target dies in the climax; discard so vanilla's white smoke puff doesn't play over our 30s ragdoll corpse
            if (target instanceof Mob mob) {
                mob.setNoAi(false);
                mob.die(level.damageSources().playerAttack(god));
                mob.discard();
            } else {
                target.invulnerableTime = 0;
                target.hurt(level.damageSources().playerAttack(god), 100000.0F);
                if (target.isAlive()) {
                    target.setHealth(0.0F);
                    target.die(level.damageSources().playerAttack(god));
                }
            }
        }
    }

    private static void grantGodKillerAdvancement(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        AdvancementHolder holder = server.getAdvancements().get(GOD_KILLER_ADVANCEMENT);
        if (holder == null) {
            return;
        }
        AdvancementProgress progress = player.getAdvancements().getOrStartProgress(holder);
        if (!progress.isDone()) {
            for (String criterion : progress.getRemainingCriteria()) {
                player.getAdvancements().award(holder, criterion);
            }
        }
    }

    private static void endCutscene(ServerLevel level, CutsceneSession session, boolean climaxCompleted) {
        ACTIVE_CUTSCENES.remove(session.godUuid);
        ENTITY_TO_CUTSCENE_GOD.remove(session.godEntityId);
        ENTITY_TO_CUTSCENE_GOD.remove(session.targetEntityId);

        Entity rawGod = level.getEntity(session.godEntityId);
        Entity rawTarget = level.getEntity(session.targetEntityId);
        if (rawTarget instanceof LivingEntity targetLiving && targetLiving.isAlive()) {
            if (targetLiving instanceof Mob mob) {
                mob.setNoAi(false);
            }
            restoreStandingPose(targetLiving);
            teleportEntity(targetLiving, new Vec3(targetLiving.getX(), session.arenaCenter.y, targetLiving.getZ()), targetLiving.getYRot(), 0.0F);
        }
        if (rawGod instanceof ServerPlayer god) {
            restoreStandingPose(god);
            if (god.isAlive()) {
                teleportEntity(god, new Vec3(god.getX(), session.arenaCenter.y, god.getZ()), god.getYRot(), 0.0F);
            }
            syncCutsceneState(
                level,
                god,
                (rawTarget instanceof LivingEntity le) ? le : god,
                GodCutsceneStage.NONE,
                0, 0, 0, 0,
                session.primaryColor,
                session.secondaryColor
            );
        }
    }

    private static void syncCutsceneState(
        ServerLevel level,
        ServerPlayer god,
        LivingEntity target,
        GodCutsceneStage stage,
        int stageTicks,
        int stageDuration,
        int progressCount,
        int requiredCount,
        int primaryColor,
        int secondaryColor
    ) {
        RequiemNetworking.GodCutsceneStatePayload payload = new RequiemNetworking.GodCutsceneStatePayload(
            god.getId(),
            target.getId(),
            stage.id(),
            stageTicks,
            stageDuration,
            progressCount,
            requiredCount,
            primaryColor,
            secondaryColor,
            !(target instanceof Player)
        );
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(god, payload);
        if (target instanceof ServerPlayer targetPlayer && targetPlayer != god) {
            PacketDistributor.sendToPlayer(targetPlayer, payload);
        }
    }

    private static void playSound(ServerLevel level, Vec3 pos, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    private static void spawnColorBurst(
        ServerLevel level,
        Vec3 pos,
        int primary,
        int secondary,
        int count,
        float scale
    ) {
        // Excess vanilla dust particles removed for clean cinematic presentation
    }

    private static void spawnTinyBossFountainParticles(
        ServerLevel level,
        Vec3 chestPos,
        int primary,
        int secondary,
        int count
    ) {
        // Replaced by client-side 3D ballistic arterial blood jets
    }

    private static void spawnDomainRingParticles(
        ServerLevel level,
        Vec3 center,
        int primary,
        int secondary,
        double radius
    ) {
        // Replaced by 3D Desolate Sunset Void Plains environment
    }

    private static void spawnBloodAndDarknessBurst(ServerLevel level, Vec3 pos, int count) {
        // Replaced by client-side 3D ballistic arterial blood & ground splatter system
    }
}
