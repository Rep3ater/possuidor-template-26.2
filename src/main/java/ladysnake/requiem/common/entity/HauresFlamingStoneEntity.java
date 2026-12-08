package ladysnake.requiem.common.entity;

import ladysnake.requiem.common.locki.HauresFlameType;
import ladysnake.requiem.compat.PixelgoreCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.UUID;

/**
 * Thrown flaming stone imbued with one of PixelGore's 10 Haures flames.
 * Simulates realistic rigid-stone restitution, tangential skid friction, angular spin,
 * spark bursts, and Haures chemical ignition on ground/wall bounces and entity impacts.
 */
public class HauresFlamingStoneEntity extends Projectile {
    private static final EntityDataAccessor<Integer> DATA_FLAME_ORDINAL =
        SynchedEntityData.defineId(HauresFlamingStoneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_BOUNCES =
        SynchedEntityData.defineId(HauresFlamingStoneEntity.class, EntityDataSerializers.INT);

    public static final double GRAVITY = 0.055D;
    public static final double AIR_DRAG = 0.985D;
    public static final double RESTITUTION = 0.58D;
    public static final double TANGENT_FRICTION = 0.78D;
    public static final int MAX_BOUNCES = 6;
    public static final int MAX_LIFETIME_TICKS = 140;

    private float damage = 6.0F;
    private int maxBounces = MAX_BOUNCES;
    private int lastStruckEntityId = -1;
    private int lastStruckTick = -20;

    public float prevSpinPitch;
    public float spinPitch;
    public float prevSpinRoll;
    public float spinRoll;

    public HauresFlamingStoneEntity(EntityType<? extends HauresFlamingStoneEntity> type, Level level) {
        super(type, level);
    }

    public HauresFlamingStoneEntity(Level level, LivingEntity shooter, HauresFlameType flame, float damage) {
        super(RequiemEntities.HAURES_FLAMING_STONE, level);
        this.setOwner(shooter);
        this.setPos(shooter.getX(), shooter.getEyeY() - 0.12D, shooter.getZ());
        this.setFlameType(flame);
        this.damage = Math.max(0.05F, damage);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_FLAME_ORDINAL, 0);
        builder.define(DATA_BOUNCES, 0);
    }

    public HauresFlameType getFlameType() {
        return HauresFlameType.byOrdinal(this.entityData.get(DATA_FLAME_ORDINAL));
    }

    public void setFlameType(HauresFlameType type) {
        this.entityData.set(DATA_FLAME_ORDINAL, type == null ? 0 : type.ordinal());
    }

    public int getBounces() {
        return this.entityData.get(DATA_BOUNCES);
    }

    public float getDamage() {
        return this.damage;
    }

    public void setDamage(float damage) {
        this.damage = Math.max(0.05F, damage);
    }

    public int getMaxBounces() {
        return this.maxBounces;
    }

    public void setMaxBounces(int maxBounces) {
        this.maxBounces = Mth.clamp(maxBounces, 1, 20);
    }

    /**
     * Pure deterministic stone bounce reflection across {@code surfaceNormal} with restitution
     * and tangential friction. Exposed as a static helper for unit testing.
     */
    public static Vec3 computeBounceVelocity(Vec3 incomingVelocity, Vec3 surfaceNormal, double restitution, double tangentFriction) {
        double[] res = ladysnake.requiem.common.locki.HauresPhenexMath.computeStoneBounceVelocity(
            incomingVelocity.x, incomingVelocity.y, incomingVelocity.z,
            surfaceNormal.x, surfaceNormal.y, surfaceNormal.z,
            restitution, tangentFriction
        );
        return new Vec3(res[0], res[1], res[2]);
    }

    @Override
    public void tick() {
        super.tick();

        Vec3 vel = this.getDeltaMovement();
        float speed = (float) vel.length();

        this.prevSpinPitch = this.spinPitch;
        this.prevSpinRoll = this.spinRoll;
        this.spinPitch += 14.0F + speed * 42.0F;
        this.spinRoll += 9.0F + speed * 29.0F;

        if (this.level().isClientSide()) {
            spawnClientTrailParticles();
            Vec3 next = this.position().add(vel);
            this.setPos(next.x, next.y, next.z);
            this.setDeltaMovement(vel.x * AIR_DRAG, (vel.y - GRAVITY) * AIR_DRAG, vel.z * AIR_DRAG);
            return;
        }

        if (this.tickCount > MAX_LIFETIME_TICKS) {
            shatterAndExpire();
            return;
        }

        if (this.isInWaterOrBubble()) {
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.55F, 1.4F);
            if (this.level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.SMOKE, this.getX(), this.getY(), this.getZ(), 10, 0.15D, 0.15D, 0.15D, 0.02D);
            }
            this.discard();
            return;
        }

        Vec3 start = this.position();
        Vec3 end = start.add(vel);

        BlockHitResult blockHit = this.level().clip(new ClipContext(
            start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 entityCheckEnd = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : end;

        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
            this.level(), this, start, entityCheckEnd,
            this.getBoundingBox().expandTowards(vel).inflate(0.3D),
            this::canStrikeEntity
        );

        if (entityHit != null) {
            onHitLivingOrEntity(entityHit);
            return;
        }

        if (blockHit.getType() != HitResult.Type.MISS) {
            handleRealisticBlockBounce(blockHit, vel);
        } else {
            this.setPos(end.x, end.y, end.z);
            Vec3 updated = new Vec3(vel.x * AIR_DRAG, (vel.y - GRAVITY) * AIR_DRAG, vel.z * AIR_DRAG);
            this.setDeltaMovement(updated);
            this.updateRotation();
        }
    }

    private boolean canStrikeEntity(Entity candidate) {
        if (!this.canHitEntity(candidate)) return false;
        if (candidate == this.getOwner() && this.tickCount < 6) return false;
        if (candidate.getId() == this.lastStruckEntityId && (this.tickCount - this.lastStruckTick) < 8) return false;
        return true;
    }

    private void onHitLivingOrEntity(EntityHitResult hitResult) {
        Entity target = hitResult.getEntity();
        this.lastStruckEntityId = target.getId();
        this.lastStruckTick = this.tickCount;

        HauresFlameType flame = getFlameType();
        Entity owner = this.getOwner();
        UUID ownerUuid = owner != null ? owner.getUUID() : null;
        Vec3 vel = this.getDeltaMovement();
        Vec3 pushDir = vel.lengthSqr() > 1e-4 ? vel.normalize() : new Vec3(0.0D, 0.2D, 0.0D);

        if (target instanceof LivingEntity living) {
            PixelgoreCompat.hurtWithVoxelStyle(
                living,
                this.damageSources().thrown(this, owner),
                this.damage,
                "CRUSH",
                Math.atan2(pushDir.z, pushDir.x),
                1.35F,
                true,
                pushDir.scale(0.55D)
            );
            PixelgoreCompat.applyHauresFlame(living, flame, ownerUuid, 140);
        } else {
            target.hurt(this.damageSources().thrown(this, owner), this.damage);
        }

        if (this.level() instanceof ServerLevel sl) {
            PixelgoreCompat.spawnHauresFlameParticles(sl, hitResult.getLocation(), flame, 18, 0.25D);
            sl.playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.DEEPSLATE_HIT, SoundSource.PLAYERS, 0.9F, 1.1F);
            sl.playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.7F, 1.2F);
        }

        int nextBounces = getBounces() + 1;
        this.entityData.set(DATA_BOUNCES, nextBounces);
        if (nextBounces >= this.maxBounces) {
            shatterAndExpire();
            return;
        }

        // Ricochet off the struck entity
        Vec3 ricochet = new Vec3(-vel.x * 0.36D, Math.max(0.14D, -vel.y * 0.3D + 0.12D), -vel.z * 0.36D);
        this.setDeltaMovement(ricochet);
        this.hurtMarked = true;
    }

    private void handleRealisticBlockBounce(BlockHitResult blockHit, Vec3 incomingVel) {
        Direction face = blockHit.getDirection();
        Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
        Vec3 bounced = computeBounceVelocity(incomingVel, normal, RESTITUTION, TANGENT_FRICTION);

        // Subtle natural stone-facet scatter on brisk impacts
        double impactSpeed = Math.abs(incomingVel.dot(normal));
        if (impactSpeed > 0.15D) {
            double jitter = 0.025D * impactSpeed;
            bounced = bounced.add(
                (this.random.nextDouble() - 0.5D) * jitter,
                (this.random.nextDouble() - 0.5D) * jitter * 0.5D,
                (this.random.nextDouble() - 0.5D) * jitter
            );
        }

        Vec3 contact = blockHit.getLocation().add(normal.scale(0.09D));
        this.setPos(contact.x, contact.y, contact.z);

        int nextBounces = getBounces() + 1;
        this.entityData.set(DATA_BOUNCES, nextBounces);

        HauresFlameType flame = getFlameType();
        UUID ownerUuid = this.getOwner() != null ? this.getOwner().getUUID() : null;

        if (this.level() instanceof ServerLevel sl) {
            float vol = Mth.clamp((float) incomingVel.length() * 0.85F, 0.22F, 1.0F);
            float pitch = Mth.clamp(0.85F + nextBounces * 0.11F, 0.8F, 1.65F);
            sl.playSound(null, contact.x, contact.y, contact.z,
                SoundEvents.DEEPSLATE_HIT, SoundSource.BLOCKS, vol, pitch);
            sl.playSound(null, contact.x, contact.y, contact.z,
                SoundEvents.BLAZE_SHOOT, SoundSource.BLOCKS, vol * 0.35F, 1.5F);
            PixelgoreCompat.spawnHauresFlameParticles(sl, contact, flame, 8, 0.14D);
            sl.sendParticles(ParticleTypes.CRIT, contact.x, contact.y, contact.z, 4, 0.08D, 0.06D, 0.08D, 0.05D);

            if (face == Direction.UP && (nextBounces >= this.maxBounces || bounced.length() < 0.14D || this.random.nextFloat() < 0.35F)) {
                BlockPos firePos = blockHit.getBlockPos().above();
                PixelgoreCompat.placeHauresFire(sl, firePos, flame, ownerUuid);
            }
        }

        if (nextBounces >= this.maxBounces || bounced.length() < 0.12D) {
            shatterAndExpire();
            return;
        }

        this.setDeltaMovement(bounced);
        this.hurtMarked = true;
        this.updateRotation();
    }

    private void shatterAndExpire() {
        if (this.level() instanceof ServerLevel sl) {
            HauresFlameType flame = getFlameType();
            UUID ownerUuid = this.getOwner() != null ? this.getOwner().getUUID() : null;
            PixelgoreCompat.spawnHauresFlameParticles(sl, this.position(), flame, 18, 0.28D);
            sl.sendParticles(ParticleTypes.LAVA, this.getX(), this.getY(), this.getZ(), 4, 0.1D, 0.1D, 0.1D, 0.02D);
            sl.playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.BASALT_BREAK, SoundSource.BLOCKS, 0.75F, 1.1F);
            PixelgoreCompat.placeHauresFire(sl, this.blockPosition(), flame, ownerUuid);
        }
        this.discard();
    }

    private void spawnClientTrailParticles() {
        HauresFlameType flame = getFlameType();
        this.level().addParticle(
            new DustParticleOptions(new Vector3f(flame.redF(), flame.greenF(), flame.blueF()), 1.05F),
            this.getX(), this.getY() + 0.08D, this.getZ(),
            0.0D, 0.015D, 0.0D
        );
        if (this.tickCount % 2 == 0) {
            this.level().addParticle(
                flame == HauresFlameType.BLUE || flame == HauresFlameType.VIOLET
                    ? ParticleTypes.SOUL_FIRE_FLAME
                    : ParticleTypes.SMALL_FLAME,
                this.getX(), this.getY() + 0.08D, this.getZ(),
                0.0D, 0.01D, 0.0D
            );
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putString("FlameType", getFlameType().id());
        compound.putFloat("FlameDamage", this.damage);
        compound.putInt("Bounces", getBounces());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        HauresFlameType parsed = HauresFlameType.byInput(compound.getString("FlameType"));
        if (parsed != null) setFlameType(parsed);
        if (compound.contains("FlameDamage")) this.damage = compound.getFloat("FlameDamage");
        if (compound.contains("Bounces")) this.entityData.set(DATA_BOUNCES, compound.getInt("Bounces"));
    }
}
