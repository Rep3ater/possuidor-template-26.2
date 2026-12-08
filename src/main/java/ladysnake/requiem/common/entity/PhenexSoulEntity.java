package ladysnake.requiem.common.entity;

import ladysnake.requiem.common.entity.effect.AttritionStatusEffect;
import ladysnake.requiem.common.locki.PhenexAbilitySystem;
import ladysnake.requiem.common.locki.SoulColorPalette;
import ladysnake.requiem.common.network.RequiemNetworking;
import ladysnake.requiem.common.sound.RequiemSoundEvents;
import ladysnake.requiem.compat.PixelgoreCompat;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Anime-styled soul projectile & singularity entity unleashed by Phenex:
 * <ul>
 *   <li>{@link #MODE_COMET}: Helix-trailed ricochet meteor chaining up to 4 targets with lightning arcs.</li>
 *   <li>{@link #MODE_SEEKER}: Staggered Gate-of-Souls homing seekers with sonic launch rings.</li>
 *   <li>{@link #MODE_VORTEX}: Spinning mid-air abyssal domain with tether beams and Soul Nova detonation.</li>
 * </ul>
 */
public class PhenexSoulEntity extends Entity {
    public static final int MODE_COMET = 0;
    public static final int MODE_SEEKER = 1;
    public static final int MODE_VORTEX = 2;

    private static final EntityDataAccessor<Integer> DATA_MODE =
        SynchedEntityData.defineId(PhenexSoulEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_TINT_RGB =
        SynchedEntityData.defineId(PhenexSoulEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_OWNER_ID =
        SynchedEntityData.defineId(PhenexSoulEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_TARGET_ID =
        SynchedEntityData.defineId(PhenexSoulEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_BOUND_SOUL =
        SynchedEntityData.defineId(PhenexSoulEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_ANCHORED =
        SynchedEntityData.defineId(PhenexSoulEntity.class, EntityDataSerializers.BOOLEAN);

    private @Nullable UUID ownerUuid;
    private @Nullable Player ownerCache;
    private final Set<Integer> hitEntityIds = new HashSet<>();
    private int lifeTicks = 0;
    private int bouncesLeft = 3;
    private int blockBouncesLeft = 1;
    private int launchDelay = 0;
    private float hoverAngle = 0.0F;
    private int anchorTicks = 0;
    private boolean launched = false;

    public PhenexSoulEntity(EntityType<? extends PhenexSoulEntity> type, Level level) {
        super(type, level);
        this.noCulling = true;
    }

    public static PhenexSoulEntity createComet(Level level, Player owner, int tintRgb, boolean boundSoul) {
        PhenexSoulEntity e = new PhenexSoulEntity(RequiemEntities.PHENEX_SOUL, level);
        e.initOwner(owner, tintRgb, boundSoul);
        e.entityData.set(DATA_MODE, MODE_COMET);
        Vec3 eye = owner.getEyePosition();
        Vec3 look = owner.getLookAngle().normalize();
        e.setPos(eye.x + look.x * 0.7D, eye.y + look.y * 0.7D - 0.08D, eye.z + look.z * 0.7D);
        e.setDeltaMovement(look.scale(1.72D));
        e.launched = true;
        return e;
    }

    public static PhenexSoulEntity createSeeker(Level level, Player owner, int tintRgb, boolean boundSoul,
            @Nullable LivingEntity initialTarget, int launchDelay, float hoverAngle) {
        PhenexSoulEntity e = new PhenexSoulEntity(RequiemEntities.PHENEX_SOUL, level);
        e.initOwner(owner, tintRgb, boundSoul);
        e.entityData.set(DATA_MODE, MODE_SEEKER);
        e.launchDelay = launchDelay;
        e.hoverAngle = hoverAngle;
        if (initialTarget != null) {
            e.entityData.set(DATA_TARGET_ID, initialTarget.getId());
        }
        Vec3 pos = computeHaloPos(owner, hoverAngle);
        e.setPos(pos.x, pos.y, pos.z);
        e.setDeltaMovement(Vec3.ZERO);
        return e;
    }

    public static PhenexSoulEntity createVortex(Level level, Player owner, int tintRgb, boolean boundSoul) {
        PhenexSoulEntity e = new PhenexSoulEntity(RequiemEntities.PHENEX_SOUL, level);
        e.initOwner(owner, tintRgb, boundSoul);
        e.entityData.set(DATA_MODE, MODE_VORTEX);
        Vec3 eye = owner.getEyePosition();
        Vec3 look = owner.getLookAngle().normalize();
        e.setPos(eye.x + look.x * 0.65D, eye.y + look.y * 0.65D - 0.1D, eye.z + look.z * 0.65D);
        e.setDeltaMovement(look.scale(0.82D));
        e.launched = true;
        return e;
    }

    private void initOwner(Player owner, int tintRgb, boolean boundSoul) {
        this.ownerUuid = owner.getUUID();
        this.ownerCache = owner;
        this.entityData.set(DATA_OWNER_ID, owner.getId());
        this.entityData.set(DATA_TINT_RGB, tintRgb == 0 ? SoulColorPalette.DEFAULT_CORE_RGB : (tintRgb & 0xFFFFFF));
        this.entityData.set(DATA_BOUND_SOUL, boundSoul);
    }

    public static Vec3 computeHaloPos(Player owner, float angleOffset) {
        float bodyYawRad = owner.yBodyRot * Mth.DEG_TO_RAD;
        double backX = Math.sin(bodyYawRad);
        double backZ = -Math.cos(bodyYawRad);
        double rightX = Math.cos(bodyYawRad);
        double rightZ = Math.sin(bodyYawRad);
        double side = Math.sin(angleOffset) * 1.45D;
        double lift = 1.55D + Math.cos(angleOffset) * 0.62D;
        return new Vec3(
            owner.getX() + backX * 0.78D + rightX * side,
            owner.getY() + lift,
            owner.getZ() + backZ * 0.78D + rightZ * side
        );
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_MODE, MODE_COMET);
        builder.define(DATA_TINT_RGB, SoulColorPalette.DEFAULT_CORE_RGB);
        builder.define(DATA_OWNER_ID, -1);
        builder.define(DATA_TARGET_ID, -1);
        builder.define(DATA_BOUND_SOUL, false);
        builder.define(DATA_ANCHORED, false);
    }

    public int getSoulMode() {
        return this.entityData.get(DATA_MODE);
    }

    public int getTintRgb() {
        return this.entityData.get(DATA_TINT_RGB);
    }

    public boolean isBoundSoul() {
        return this.entityData.get(DATA_BOUND_SOUL);
    }

    public boolean isAnchored() {
        return this.entityData.get(DATA_ANCHORED);
    }

    public @Nullable Player getOwnerPlayer() {
        int id = this.entityData.get(DATA_OWNER_ID);
        if (id >= 0) {
            Entity e = this.level().getEntity(id);
            if (e instanceof Player p) return p;
        }
        if (ownerUuid != null && this.level() instanceof ServerLevel sl) {
            Player byUuid = sl.getPlayerByUUID(ownerUuid);
            if (byUuid != null) {
                this.ownerCache = byUuid;
                return byUuid;
            }
        }
        if (this.ownerCache != null && this.ownerCache.level() == this.level()) {
            return this.ownerCache;
        }
        return null;
    }

    @Override
    public void tick() {
        super.tick();
        this.lifeTicks++;

        if (this.level().isClientSide()) {
            spawnClientTrail();
            return;
        }

        if (!(this.level() instanceof ServerLevel sl)) return;
        Player owner = getOwnerPlayer();

        switch (getSoulMode()) {
            case MODE_COMET -> tickComet(sl, owner);
            case MODE_SEEKER -> tickSeeker(sl, owner);
            case MODE_VORTEX -> tickVortex(sl, owner);
            default -> this.discard();
        }
    }

    private void spawnClientTrail() {
        SoulColorPalette.SoulColors colors = SoulColorPalette.derive(getTintRgb());
        DustParticleOptions coreDust = makeDust(colors.coreRgb(), isAnchored() ? 1.25F : 0.95F);
        this.level().addParticle(coreDust, this.getX(), this.getY(), this.getZ(), 0.0D, 0.01D, 0.0D);
        if (getSoulMode() != MODE_VORTEX || !isAnchored()) {
            double a = this.lifeTicks * 0.85D;
            double r = 0.22D;
            this.level().addParticle(makeDust(colors.haloRgb(), 0.72F),
                this.getX() + Math.cos(a) * r,
                this.getY() + Math.sin(a * 1.3D) * r,
                this.getZ() + Math.sin(a) * r,
                0.0D, 0.0D, 0.0D);
        }
    }

    private void tickComet(ServerLevel sl, @Nullable Player owner) {
        if (this.lifeTicks > 85) {
            explodeBurst(sl, owner, 3.0D, isBoundSoul() ? 5.5F : 4.0F);
            sl.playSound(null, this.getX(), this.getY(), this.getZ(),
                RequiemSoundEvents.PHENEX_SOUL_NOVA_DETONATE, SoundSource.PLAYERS, 0.65F, 1.35F);
            this.discard();
            return;
        }

        Vec3 curr = this.position();
        Vec3 motion = this.getDeltaMovement();
        Vec3 next = curr.add(motion);

        // Anime double-helix flight trail
        spawnHelixTrail(sl, curr, motion, getTintRgb(), this.lifeTicks);

        LivingEntity hit = findSweptTarget(sl, owner, curr, next, 0.65D);
        if (hit != null) {
            hitEntityIds.add(hit.getId());
            float dmg = isBoundSoul() ? 12.0F : 9.0F;
            applySoulStrike(sl, owner, hit, dmg, 5.0F, true, "PIERCE", isBoundSoul() ? 2.1F : 1.65F, true, motion);
            hit.push(motion.x * 0.5D, 0.30D, motion.z * 0.5D);
            hit.hurtMarked = true;

            Vec3 hitCenter = hit.position().add(0.0D, hit.getBbHeight() * 0.55D, 0.0D);
            sl.sendParticles(ParticleTypes.SWEEP_ATTACK, hitCenter.x, hitCenter.y, hitCenter.z, 2, 0.25D, 0.2D, 0.25D, 0.0D);
            sl.sendParticles(ParticleTypes.FLASH, hitCenter.x, hitCenter.y, hitCenter.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            RequiemNetworking.sendPhenexImpactFrame(sl, hitCenter, 22.0D, getTintRgb(), 2, 0, isBoundSoul() ? 0.92F : 0.74F);

            if (bouncesLeft > 0) {
                LivingEntity nextTarget = findNextRicochetTarget(sl, owner, hitCenter, 10.5D);
                if (nextTarget != null) {
                    bouncesLeft--;
                    Vec3 targetCenter = nextTarget.position().add(0.0D, nextTarget.getBbHeight() * 0.55D, 0.0D);
                    drawSoulLightningArc(sl, hitCenter, targetCenter, getTintRgb(), 0.22D);
                    Vec3 dir = targetCenter.subtract(hitCenter).normalize();
                    this.setPos(hitCenter.x, hitCenter.y, hitCenter.z);
                    this.setDeltaMovement(dir.scale(1.55D));
                    sl.playSound(null, hitCenter.x, hitCenter.y, hitCenter.z,
                        RequiemSoundEvents.PHENEX_SOUL_RICOCHET, SoundSource.PLAYERS, 1.0F, 1.35F - bouncesLeft * 0.1F);
                    return;
                }
            }

            explodeBurst(sl, owner, 3.2D, isBoundSoul() ? 5.5F : 4.0F);
            sl.playSound(null, hitCenter.x, hitCenter.y, hitCenter.z,
                RequiemSoundEvents.PHENEX_SOUL_NOVA_DETONATE, SoundSource.PLAYERS, 0.65F, 1.35F);
            this.discard();
            return;
        }

        BlockHitResult blockHit = sl.clip(new ClipContext(curr, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (blockHit.getType() != HitResult.Type.MISS) {
            if (blockBouncesLeft > 0) {
                blockBouncesLeft--;
                Vec3 hitPos = blockHit.getLocation();
                Direction face = blockHit.getDirection();
                Vec3 n = Vec3.atLowerCornerOf(face.getNormal());
                Vec3 reflected = motion.subtract(n.scale(2.0D * motion.dot(n))).scale(0.88D);
                this.setPos(hitPos.add(n.scale(0.18D)));
                this.setDeltaMovement(reflected);
                drawShockwaveRing(sl, hitPos, n, 1.1D, 14, getTintRgb());
                sl.playSound(null, hitPos.x, hitPos.y, hitPos.z,
                    RequiemSoundEvents.PHENEX_SOUL_RICOCHET, SoundSource.PLAYERS, 0.9F, 1.25F);
                return;
            }
            explodeBurst(sl, owner, 3.0D, isBoundSoul() ? 5.5F : 4.0F);
            sl.playSound(null, this.getX(), this.getY(), this.getZ(),
                RequiemSoundEvents.PHENEX_SOUL_NOVA_DETONATE, SoundSource.PLAYERS, 0.65F, 1.35F);
            this.discard();
            return;
        }

        this.setPos(next);
        this.setDeltaMovement(motion.scale(0.99D).add(0.0D, -0.01D, 0.0D));
    }

    private void tickSeeker(ServerLevel sl, @Nullable Player owner) {
        if (!launched) {
            if (owner != null && owner.isAlive()) {
                Vec3 haloPos = computeHaloPos(owner, hoverAngle);
                this.setPos(haloPos.x, haloPos.y, haloPos.z);
                if (this.lifeTicks % 3 == 0) {
                    Vec3 shoulder = owner.position().add(0.0D, 1.35D, 0.0D);
                    drawSoulLightningArc(sl, shoulder, haloPos, getTintRgb(), 0.06D);
                }
            }
            if (this.lifeTicks < launchDelay) {
                return;
            }
            launched = true;
            LivingEntity target = resolveSeekerTarget(sl, owner);
            Vec3 launchDir;
            if (target != null) {
                this.entityData.set(DATA_TARGET_ID, target.getId());
                Vec3 aimPoint = target.position().add(0.0D, target.getBbHeight() * 0.55D, 0.0D);
                launchDir = aimPoint.subtract(this.position()).normalize();
            } else if (owner != null) {
                launchDir = owner.getLookAngle().normalize();
            } else {
                launchDir = new Vec3(0.0D, 0.1D, 1.0D);
            }
            this.setDeltaMovement(launchDir.scale(1.28D));
            drawShockwaveRing(sl, this.position(), launchDir, 0.85D, 12, getTintRgb());
            sl.playSound(null, this.getX(), this.getY(), this.getZ(),
                RequiemSoundEvents.PHENEX_SOUL_COMET_LAUNCH, SoundSource.PLAYERS, 0.55F,
                1.35F + Math.min(0.6F, launchDelay * 0.04F));
            sl.playSound(null, this.getX(), this.getY(), this.getZ(),
                RequiemSoundEvents.PHENEX_SOUL_RICOCHET, SoundSource.PLAYERS, 0.6F,
                1.1F + Math.min(0.7F, launchDelay * 0.05F));
        }

        if (this.lifeTicks > launchDelay + 90) {
            spawnColoredBurst(sl, this.position(), 12, 0.3D);
            this.discard();
            return;
        }

        LivingEntity target = resolveSeekerTarget(sl, owner);
        Vec3 curr = this.position();
        Vec3 motion = this.getDeltaMovement();
        if (target != null) {
            Vec3 targetPos = target.position().add(0.0D, target.getBbHeight() * 0.55D, 0.0D);
            Vec3 desired = targetPos.subtract(curr).normalize().scale(1.35D);
            motion = motion.lerp(desired, 0.32D).normalize().scale(1.35D);
            this.setDeltaMovement(motion);
        }

        spawnHelixTrail(sl, curr, motion, getTintRgb(), this.lifeTicks);

        Vec3 next = curr.add(motion);
        LivingEntity hit = findSweptTarget(sl, owner, curr, next, 0.72D);
        if (hit != null) {
            float dmg = isBoundSoul() ? 8.5F : 6.5F;
            String style = (this.lifeTicks % 2 == 0) ? "PIERCE" : "STAB";
            applySoulStrike(sl, owner, hit, dmg, 3.5F, false, style, isBoundSoul() ? 1.75F : 1.35F, false, motion);
            Vec3 hitCenter = hit.position().add(0.0D, hit.getBbHeight() * 0.55D, 0.0D);
            sl.sendParticles(ParticleTypes.SWEEP_ATTACK, hitCenter.x, hitCenter.y, hitCenter.z, 1, 0.15D, 0.15D, 0.15D, 0.0D);
            sl.playSound(null, hitCenter.x, hitCenter.y, hitCenter.z,
                RequiemSoundEvents.PHENEX_SOUL_RICOCHET, SoundSource.PLAYERS, 0.85F, 1.35F);
            RequiemNetworking.sendPhenexImpactFrame(sl, hitCenter, 18.0D, getTintRgb(), 2, 0, 0.65F);
            Vec3 vel = hit.getDeltaMovement();
            hit.setDeltaMovement(vel.x + motion.x * 0.18D, Math.max(vel.y, 0.30D), vel.z + motion.z * 0.18D);
            hit.hurtMarked = true;
            this.discard();
            return;
        }

        BlockHitResult blockHit = sl.clip(new ClipContext(curr, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (blockHit.getType() != HitResult.Type.MISS) {
            explodeBurst(sl, owner, 2.2D, isBoundSoul() ? 4.0F : 3.0F);
            this.discard();
            return;
        }

        this.setPos(next);
    }

    private void tickVortex(ServerLevel sl, @Nullable Player owner) {
        if (!isAnchored()) {
            Vec3 curr = this.position();
            Vec3 motion = this.getDeltaMovement();
            Vec3 next = curr.add(motion);
            BlockHitResult blockHit = sl.clip(new ClipContext(curr, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            LivingEntity nearMob = findSweptTarget(sl, owner, curr, next, 0.65D);
            if (blockHit.getType() != HitResult.Type.MISS || nearMob != null || this.lifeTicks >= 10) {
                if (blockHit.getType() != HitResult.Type.MISS) {
                    Vec3 n = Vec3.atLowerCornerOf(blockHit.getDirection().getNormal());
                    this.setPos(blockHit.getLocation().add(n.scale(0.85D)));
                } else {
                    this.setPos(next);
                }
                this.setDeltaMovement(Vec3.ZERO);
                this.entityData.set(DATA_ANCHORED, true);
                this.anchorTicks = 0;
                sl.playSound(null, this.getX(), this.getY(), this.getZ(),
                    RequiemSoundEvents.PHENEX_SOUL_BARRAGE_CHARGE, SoundSource.PLAYERS, 1.0F, 0.9F);
                drawShockwaveRing(sl, this.position(), new Vec3(0.0D, 1.0D, 0.0D), 2.8D, 24, getTintRgb());
                spawnColoredBurst(sl, this.position(), 22, 0.55D);
                return;
            }
            this.setPos(next);
            return;
        }

        this.anchorTicks++;
        Vec3 center = this.position();
        AABB pullBox = new AABB(center, center).inflate(7.5D);
        List<LivingEntity> victims = sl.getEntitiesOfClass(LivingEntity.class, pullBox,
            e -> isValidTarget(owner, e));

        boolean zapTick = (this.anchorTicks % 8 == 0);
        for (LivingEntity victim : victims) {
            Vec3 victimCenter = victim.position().add(0.0D, victim.getBbHeight() * 0.45D, 0.0D);
            Vec3 toCenter = center.subtract(victimCenter);
            double dist = toCenter.length();
            if (dist > 0.4D) {
                double strength = 0.11D * (1.0D - Math.min(1.0D, dist / 8.5D) * 0.4D);
                Vec3 pull = toCenter.normalize().scale(strength);
                victim.setDeltaMovement(victim.getDeltaMovement().scale(0.84D).add(pull));
                victim.hurtMarked = true;
            }
            if (zapTick && dist <= 4.8D) {
                float pulseDmg = isBoundSoul() ? 3.5F : 2.5F;
                DamageSource src = owner != null ? sl.damageSources().indirectMagic(this, owner) : sl.damageSources().magic();
                Vec3 dir = toCenter.lengthSqr() < 1e-4 ? new Vec3(1.0D, 0.0D, 0.0D) : toCenter.normalize();
                PixelgoreCompat.hurtWithVoxelStyle(
                    victim,
                    src,
                    pulseDmg,
                    "SLASH",
                    this.anchorTicks * 0.65D,
                    1.35F,
                    false,
                    dir.scale(0.25D)
                );
                victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 25, 1, false, true, true));
                drawSoulLightningArc(sl, center, victimCenter, getTintRgb(), 0.18D);
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, victimCenter.x, victimCenter.y, victimCenter.z,
                    6, 0.2D, 0.2D, 0.2D, 0.03D);
            }
        }

        if (zapTick) {
            sl.playSound(null, center.x, center.y, center.z,
                RequiemSoundEvents.PHENEX_SOUL_RICOCHET, SoundSource.PLAYERS, 0.7F,
                0.85F + (this.anchorTicks / 70.0F) * 0.85F);
        }

        // Anime ritual magic circle + spiraling vortex helix
        SoulColorPalette.SoulColors colors = SoulColorPalette.derive(getTintRgb());
        DustParticleOptions coreDust = makeDust(colors.coreRgb(), 1.25F);
        DustParticleOptions haloDust = makeDust(colors.haloRgb(), 0.95F);
        double rot = this.anchorTicks * 0.24D;
        double outerRadius = 3.8D * (1.0D - (this.anchorTicks / 120.0D));
        for (int p = 0; p < 4; p++) {
            double a = rot + p * (Math.PI * 0.5D);
            double px = center.x + Math.cos(a) * outerRadius;
            double pz = center.z + Math.sin(a) * outerRadius;
            sl.sendParticles(haloDust, px, center.y - 0.15D, pz, 1, 0.02D, 0.02D, 0.02D, 0.0D);
        }
        double innerAngle = this.anchorTicks * 0.48D;
        double innerR = 1.85D * (1.0D - (this.anchorTicks / 95.0D));
        for (int arm = 0; arm < 2; arm++) {
            double a = innerAngle + arm * Math.PI;
            double px = center.x + Math.cos(a) * innerR;
            double py = center.y + Math.sin(this.anchorTicks * 0.28D + arm) * 0.35D;
            double pz = center.z + Math.sin(a) * innerR;
            sl.sendParticles(coreDust, px, py, pz, 1, 0.05D, 0.05D, 0.05D, 0.0D);
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, px, py, pz, 1, 0.04D, 0.04D, 0.04D, 0.01D);
        }

        if (this.anchorTicks >= 70) {
            float blastDmg = isBoundSoul() ? 13.0F : 9.5F;
            explodeBurst(sl, owner, 5.5D, blastDmg, isBoundSoul() ? 2.6F : 2.1F, true);
            drawShockwaveRing(sl, center, new Vec3(0.0D, 1.0D, 0.0D), 5.2D, 40, getTintRgb());
            // Vertical soul-flame pillar
            for (int y = -1; y <= 6; y++) {
                sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, center.x, center.y + y * 0.7D, center.z,
                    6, 0.35D, 0.15D, 0.35D, 0.04D);
                sl.sendParticles(coreDust, center.x, center.y + y * 0.7D, center.z,
                    4, 0.3D, 0.15D, 0.3D, 0.02D);
            }
            sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, center.x, center.y, center.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            sl.sendParticles(ParticleTypes.FLASH, center.x, center.y, center.z, 2, 0.2D, 0.2D, 0.2D, 0.0D);

            for (LivingEntity victim : sl.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(5.5D),
                    e -> isValidTarget(owner, e))) {
                Vec3 push = victim.position().subtract(center);
                Vec3 dir = push.lengthSqr() < 1e-4 ? new Vec3(0.0D, 1.0D, 0.0D) : push.normalize();
                victim.push(dir.x * 1.15D, 0.58D, dir.z * 1.15D);
                victim.hurtMarked = true;
                victim.igniteForSeconds(5.0F);
                AttritionStatusEffect.apply(victim, 1);
                PixelgoreCompat.triggerCombatRagdollIfActive(victim, dir.scale(1.1D));
            }
            sl.playSound(null, center.x, center.y, center.z,
                RequiemSoundEvents.PHENEX_SOUL_NOVA_DETONATE, SoundSource.PLAYERS, 1.25F, 1.0F);
            RequiemNetworking.sendPhenexImpactFrame(sl, center, 28.0D, getTintRgb(), 4, 2, 1.18F);
            this.discard();
        }
    }

    private void applySoulStrike(ServerLevel sl, @Nullable Player owner, LivingEntity hit,
            float damage, float fireSeconds, boolean applyAttrition,
            String woundStyle, float severMultiplier, boolean allowRagdoll, Vec3 strikeDir) {
        DamageSource src = owner != null ? sl.damageSources().indirectMagic(this, owner) : sl.damageSources().magic();
        Vec3 dir = strikeDir == null || strikeDir.lengthSqr() < 1e-4
            ? hit.position().subtract(this.position())
            : strikeDir;
        if (dir.lengthSqr() < 1e-4) dir = new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 norm = dir.normalize();
        double swingAngle = Math.atan2(norm.z, norm.x);
        PixelgoreCompat.hurtWithVoxelStyle(
            hit, src, damage, woundStyle, swingAngle, severMultiplier, 0.0F, 0.15F, allowRagdoll, norm.scale(0.8D)
        );
        hit.igniteForSeconds(fireSeconds);
        if (applyAttrition) {
            int levels = (owner instanceof ServerPlayer sp && PhenexAbilitySystem.isAbilityActive(sp, "corromper")) ? 2 : 1;
            AttritionStatusEffect.apply(hit, levels);
        }
        if (isBoundSoul()) {
            hit.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 1, false, true, true));
            hit.addEffect(new MobEffectInstance(MobEffects.GLOWING, 120, 0, false, true, true));
        }
        Vec3 p = hit.position().add(0.0D, hit.getBbHeight() * 0.55D, 0.0D);
        spawnColoredBurst(sl, p, 18, 0.36D);
        sl.playSound(null, p.x, p.y, p.z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.8F, 1.25F);
    }

    private void explodeBurst(ServerLevel sl, @Nullable Player owner, double radius, float damage) {
        explodeBurst(sl, owner, radius, damage, 1.5F, false);
    }

    private void explodeBurst(ServerLevel sl, @Nullable Player owner, double radius, float damage,
            float severMultiplier, boolean allowRagdoll) {
        Vec3 c = this.position();
        spawnColoredBurst(sl, c, 28, radius * 0.2D);
        drawShockwaveRing(sl, c, new Vec3(0.0D, 1.0D, 0.0D), radius * 0.85D, 24, getTintRgb());
        sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, c.x, c.y, c.z, 20, radius * 0.18D, 0.25D, radius * 0.18D, 0.05D);
        DamageSource src = owner != null ? sl.damageSources().indirectMagic(this, owner) : sl.damageSources().magic();
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(radius),
                cand -> isValidTarget(owner, cand) && cand.position().distanceToSqr(c) <= radius * radius)) {
            if (!hitEntityIds.contains(e.getId())) {
                Vec3 away = e.position().subtract(c);
                Vec3 dir = away.lengthSqr() < 1e-4 ? new Vec3(0.0D, 1.0D, 0.0D) : away.normalize();
                PixelgoreCompat.hurtWithVoxelStyle(
                    e, src, damage, "BLAST", Math.atan2(dir.z, dir.x), severMultiplier, allowRagdoll, dir.scale(0.9D)
                );
                e.igniteForSeconds(3.5F);
            }
        }
    }

    private void spawnColoredBurst(ServerLevel sl, Vec3 center, int count, double spread) {
        SoulColorPalette.SoulColors colors = SoulColorPalette.derive(getTintRgb());
        sl.sendParticles(makeDust(colors.coreRgb(), 1.2F), center.x, center.y, center.z,
            count, spread, spread, spread, 0.04D);
        sl.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z, Math.max(4, count / 3),
            spread * 0.65D, spread * 0.65D, spread * 0.65D, 0.05D);
        sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, center.x, center.y, center.z, Math.max(5, count / 2),
            spread * 0.7D, spread * 0.7D, spread * 0.7D, 0.03D);
    }

    private static void spawnHelixTrail(ServerLevel sl, Vec3 pos, Vec3 vel, int tintRgb, int tick) {
        SoulColorPalette.SoulColors colors = SoulColorPalette.derive(tintRgb);
        Vec3 forward = vel.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : vel.normalize();
        Vec3 upRef = Math.abs(forward.y) > 0.9D ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 right = forward.cross(upRef).normalize();
        Vec3 up = right.cross(forward).normalize();
        double angle = tick * 0.95D;
        double radius = 0.28D;
        for (int s = 0; s < 2; s++) {
            double a = angle + s * Math.PI;
            Vec3 offset = right.scale(Math.cos(a) * radius).add(up.scale(Math.sin(a) * radius));
            Vec3 p = pos.add(offset);
            sl.sendParticles(makeDust(s == 0 ? colors.coreRgb() : colors.haloRgb(), 0.95F),
                p.x, p.y, p.z, 1, 0.01D, 0.01D, 0.01D, 0.0D);
        }
        if (tick % 2 == 0) {
            sl.sendParticles(ParticleTypes.END_ROD, pos.x, pos.y, pos.z, 1, 0.02D, 0.02D, 0.02D, 0.01D);
        }
    }

    public static void drawSoulLightningArc(ServerLevel sl, Vec3 from, Vec3 to, int tintRgb, double jitter) {
        SoulColorPalette.SoulColors colors = SoulColorPalette.derive(tintRgb);
        DustParticleOptions core = makeDust(colors.coreRgb(), 1.1F);
        DustParticleOptions halo = makeDust(colors.haloRgb(), 0.85F);
        int steps = 14;
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            Vec3 p = from.lerp(to, t);
            if (i > 0 && i < steps && jitter > 0.0D) {
                double env = Math.sin(t * Math.PI);
                p = p.add(
                    (sl.random.nextDouble() - 0.5D) * 2.0D * jitter * env,
                    (sl.random.nextDouble() - 0.5D) * 2.0D * jitter * env,
                    (sl.random.nextDouble() - 0.5D) * 2.0D * jitter * env
                );
            }
            sl.sendParticles(i % 2 == 0 ? core : halo, p.x, p.y, p.z, 1, 0.01D, 0.01D, 0.01D, 0.0D);
        }
    }

    public static void drawShockwaveRing(ServerLevel sl, Vec3 center, Vec3 normal, double radius, int points, int tintRgb) {
        SoulColorPalette.SoulColors colors = SoulColorPalette.derive(tintRgb);
        Vec3 n = normal.lengthSqr() < 1e-4 ? new Vec3(0, 1, 0) : normal.normalize();
        Vec3 ref = Math.abs(n.y) > 0.9D ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = n.cross(ref).normalize();
        Vec3 v = u.cross(n).normalize();
        DustParticleOptions dust = makeDust(colors.haloRgb(), 1.1F);
        for (int i = 0; i < points; i++) {
            double a = (i / (double) points) * Math.PI * 2.0D;
            Vec3 p = center.add(u.scale(Math.cos(a) * radius)).add(v.scale(Math.sin(a) * radius));
            sl.sendParticles(dust, p.x, p.y, p.z, 1, 0.01D, 0.01D, 0.01D, 0.0D);
        }
    }

    private static DustParticleOptions makeDust(int rgb, float scale) {
        return new DustParticleOptions(new Vector3f(
            SoulColorPalette.redF(rgb),
            SoulColorPalette.greenF(rgb),
            SoulColorPalette.blueF(rgb)
        ), scale);
    }

    private @Nullable LivingEntity findSweptTarget(ServerLevel sl, @Nullable Player owner, Vec3 curr, Vec3 next, double inflate) {
        AABB sweep = new AABB(curr, next).inflate(inflate);
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity candidate : sl.getEntitiesOfClass(LivingEntity.class, sweep,
                e -> isValidTarget(owner, e) && !hitEntityIds.contains(e.getId()))) {
            double d = curr.distanceToSqr(candidate.position().add(0.0D, candidate.getBbHeight() * 0.5D, 0.0D));
            if (d < bestDist) {
                bestDist = d;
                best = candidate;
            }
        }
        return best;
    }

    private @Nullable LivingEntity findNextRicochetTarget(ServerLevel sl, @Nullable Player owner, Vec3 origin, double range) {
        AABB box = new AABB(origin, origin).inflate(range);
        return sl.getEntitiesOfClass(LivingEntity.class, box,
                e -> isValidTarget(owner, e) && !hitEntityIds.contains(e.getId()) && e.position().distanceToSqr(origin) <= range * range)
            .stream()
            .min(Comparator.comparingDouble(e -> e.position().distanceToSqr(origin)))
            .orElse(null);
    }

    private @Nullable LivingEntity resolveSeekerTarget(ServerLevel sl, @Nullable Player owner) {
        int id = this.entityData.get(DATA_TARGET_ID);
        if (id >= 0 && sl.getEntity(id) instanceof LivingEntity existing && isValidTarget(owner, existing)) {
            return existing;
        }
        Vec3 pos = this.position();
        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class,
            new AABB(pos, pos).inflate(24.0D), e -> isValidTarget(owner, e));
        LivingEntity best = candidates.stream()
            .sorted(Comparator.comparing((LivingEntity e) -> !(e instanceof Enemy))
                .thenComparingDouble(e -> e.position().distanceToSqr(pos)))
            .findFirst()
            .orElse(null);
        if (best != null) {
            this.entityData.set(DATA_TARGET_ID, best.getId());
        }
        return best;
    }

    public static boolean isValidTarget(@Nullable Player owner, Entity candidate) {
        if (!(candidate instanceof LivingEntity living)) return false;
        if (!living.isAlive() || living.isSpectator()) return false;
        if (owner != null && living == owner) return false;
        if (living instanceof ImmortalHomunculusEntity) return false;
        if (living instanceof OwnableEntity ownable && owner != null
                && owner.getUUID().equals(ownable.getOwnerUUID())) {
            return false;
        }
        if (living instanceof HomunculusEntity && owner != null
                && living.getPersistentData().hasUUID("requiem:homunculus_owner")
                && owner.getUUID().equals(living.getPersistentData().getUUID("requiem:homunculus_owner"))) {
            return false;
        }
        return true;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
