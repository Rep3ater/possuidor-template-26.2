package ladysnake.requiem.common.entity;

import ladysnake.requiem.common.block.SoulReactorBlockEntity;
import ladysnake.requiem.common.item.RequiemItems;
import ladysnake.requiem.common.locki.MarbasAbilitySystem;
import ladysnake.requiem.common.locki.PhenexAbilitySystem;
import ladysnake.requiem.common.locki.PlayerOrbitingSoulManager;
import ladysnake.requiem.common.locki.SoulColorPalette;
import ladysnake.requiem.common.locki.SoulReactorSystem;
import ladysnake.requiem.common.network.RequiemNetworking;
import ladysnake.requiem.common.sound.RequiemSoundEvents;
import ladysnake.requiem.compat.PixelgoreCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fishing-rod-style Soul Whip lash tip entity.
 * Casts forward, latches onto Soul Reactors or Homunculi, and snaps back on second use
 * to violently agitate reactor souls or spur homunculi to work much faster.
 */
public class WhipLashEntity extends Entity {
    private static final EntityDataAccessor<Integer> DATA_OWNER_ID =
        SynchedEntityData.defineId(WhipLashEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_LATCHED_ENTITY_ID =
        SynchedEntityData.defineId(WhipLashEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<BlockPos>> DATA_LATCHED_BLOCK =
        SynchedEntityData.defineId(WhipLashEntity.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);

    private static final Map<UUID, WhipLashEntity> ACTIVE_BY_OWNER = new ConcurrentHashMap<>();

    private @Nullable UUID ownerUuid;
    private @Nullable Player ownerCache;
    private int lifeTicks = 0;

    public WhipLashEntity(EntityType<? extends WhipLashEntity> type, Level level) {
        super(type, level);
        this.noCulling = true;
    }

    public WhipLashEntity(Level level, Player owner) {
        this(RequiemEntities.WHIP_LASH, level);
        this.ownerUuid = owner.getUUID();
        this.ownerCache = owner;
        this.entityData.set(DATA_OWNER_ID, owner.getId());

        Vec3 eye = owner.getEyePosition();
        Vec3 look = owner.getLookAngle();
        this.setPos(eye.x + look.x * 0.45D, eye.y + look.y * 0.45D - 0.12D, eye.z + look.z * 0.45D);
        this.setDeltaMovement(look.scale(1.55D));
        this.setYRot(owner.getYRot());
        this.setXRot(owner.getXRot());

        if (!level.isClientSide()) {
            WhipLashEntity old = ACTIVE_BY_OWNER.put(owner.getUUID(), this);
            if (old != null && old != this && !old.isRemoved()) {
                old.discard();
            }
        }
    }

    public static @Nullable WhipLashEntity getActive(@Nullable Player owner) {
        if (owner == null) return null;
        WhipLashEntity active = ACTIVE_BY_OWNER.get(owner.getUUID());
        if (active == null || active.isRemoved() || active.level() != owner.level()) {
            ACTIVE_BY_OWNER.remove(owner.getUUID(), active);
            return null;
        }
        return active;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_OWNER_ID, -1);
        builder.define(DATA_LATCHED_ENTITY_ID, -1);
        builder.define(DATA_LATCHED_BLOCK, Optional.empty());
    }

    public int getOwnerEntityId() {
        return this.entityData.get(DATA_OWNER_ID);
    }

    public boolean isLatched() {
        return this.entityData.get(DATA_LATCHED_ENTITY_ID) >= 0 || this.entityData.get(DATA_LATCHED_BLOCK).isPresent();
    }

    public @Nullable Player getOwnerPlayer() {
        int id = getOwnerEntityId();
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

        Player owner = getOwnerPlayer();
        if (!this.level().isClientSide()) {
            boolean holdingWhip = owner != null && (owner.getMainHandItem().is(RequiemItems.SOUL_WHIP)
                || owner.getOffhandItem().is(RequiemItems.SOUL_WHIP));
            if (owner == null || !owner.isAlive() || !holdingWhip || this.distanceToSqr(owner) > 20.0D * 20.0D || this.lifeTicks > 200) {
                this.discard();
                return;
            }
        }

        // Stick to latched Homunculus
        int latchedId = this.entityData.get(DATA_LATCHED_ENTITY_ID);
        if (latchedId >= 0) {
            Entity target = this.level().getEntity(latchedId);
            if (target != null && target.isAlive()) {
                this.setPos(target.getX(), target.getY() + target.getBbHeight() * 0.62D, target.getZ());
                this.setDeltaMovement(Vec3.ZERO);
                return;
            } else if (!this.level().isClientSide()) {
                this.entityData.set(DATA_LATCHED_ENTITY_ID, -1);
            }
        }

        // Stick to latched Soul Reactor
        Optional<BlockPos> latchedPos = this.entityData.get(DATA_LATCHED_BLOCK);
        if (latchedPos.isPresent()) {
            Vec3 c = Vec3.atCenterOf(latchedPos.get());
            this.setPos(c.x, c.y, c.z);
            this.setDeltaMovement(Vec3.ZERO);
            return;
        }

        Vec3 motion = this.getDeltaMovement();
        Vec3 curr = this.position();
        Vec3 next = curr.add(motion);

        if (!this.level().isClientSide() && owner != null) {
            // 1. Check Homunculus or LivingEntity (for Phenex Soul Lash) collision along travel box
            AABB sweep = new AABB(curr, next).inflate(0.65D);
            Entity hitMob = null;
            double bestDist = Double.MAX_VALUE;
            for (Entity candidate : this.level().getEntities(owner, sweep, MarbasAbilitySystem::isWhippableHomunculus)) {
                double d = curr.distanceToSqr(candidate.position());
                if (d < bestDist) {
                    bestDist = d;
                    hitMob = candidate;
                }
            }
            if (hitMob == null) {
                for (Entity candidate : this.level().getEntities(owner, sweep,
                        e -> PhenexSoulEntity.isValidTarget(owner, e))) {
                    double d = curr.distanceToSqr(candidate.position());
                    if (d < bestDist) {
                        bestDist = d;
                        hitMob = candidate;
                    }
                }
            }
            if (hitMob != null) {
                this.entityData.set(DATA_LATCHED_ENTITY_ID, hitMob.getId());
                this.setPos(hitMob.getX(), hitMob.getY() + hitMob.getBbHeight() * 0.62D, hitMob.getZ());
                this.setDeltaMovement(Vec3.ZERO);
                if (hitMob instanceof LivingEntity livingHit && !MarbasAbilitySystem.isWhippableHomunculus(livingHit)) {
                    Vec3 strikeDir = motion.lengthSqr() < 1e-4 ? owner.getLookAngle() : motion.normalize();
                    double swingAngle = Math.atan2(strikeDir.z, strikeDir.x);
                    PixelgoreCompat.hurtWithVoxelStyle(
                        livingHit,
                        this.level().damageSources().indirectMagic(this, owner),
                        2.5F,
                        "SLASH",
                        swingAngle,
                        1.2F,
                        0.0F,
                        0.2F,
                        false,
                        strikeDir.scale(0.35D)
                    );
                }
                playLatchEffect();
                return;
            }

            // 2. Check block / Soul Reactor collision
            BlockHitResult blockHit = this.level().clip(new ClipContext(
                curr, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (blockHit.getType() != HitResult.Type.MISS) {
                BlockPos hitPos = blockHit.getBlockPos();
                SoulReactorBlockEntity nearbyReactor = findReactorNear(hitPos);
                if (nearbyReactor != null) {
                    this.entityData.set(DATA_LATCHED_BLOCK, Optional.of(hitPos.immutable()));
                    Vec3 hitVec = blockHit.getLocation();
                    this.setPos(hitVec.x, hitVec.y, hitVec.z);
                    this.setDeltaMovement(Vec3.ZERO);
                    playLatchEffect();
                    return;
                }
                // Stop on solid block while allowing snap near target
                this.setPos(blockHit.getLocation());
                this.setDeltaMovement(Vec3.ZERO);
                this.onGround();
                return;
            }
        }

        this.setPos(next);
        this.setDeltaMovement(motion.scale(0.96D).add(0.0D, -0.045D, 0.0D));
    }

    private void playLatchEffect() {
        if (this.level() instanceof ServerLevel sl) {
            sl.playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 0.7F, 1.35F);
            sl.sendParticles(ParticleTypes.CRIT, this.getX(), this.getY(), this.getZ(), 5, 0.1D, 0.1D, 0.1D, 0.04D);
        }
    }

    private @Nullable SoulReactorBlockEntity findReactorNear(BlockPos center) {
        if (this.level().getBlockEntity(center) instanceof SoulReactorBlockEntity be) {
            return be.getPrimary();
        }
        if (this.level().getBlockState(center).is(Blocks.END_ROD)) {
            SoulReactorBlockEntity rodReactor = SoulReactorSystem.findReactorForEndRod(this.level(), center);
            if (rodReactor != null) return rodReactor;
        }
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-2, -1, -2), center.offset(2, 1, 2))) {
            if (this.level().getBlockEntity(p) instanceof SoulReactorBlockEntity be) {
                return be.getPrimary();
            }
        }
        return null;
    }

    /** Executes the whip snap: cracks loudly, sparks, and boosts hooked Reactor or Homunculus! */
    public void snapAndRetract(ServerPlayer owner) {
        if (!(this.level() instanceof ServerLevel sl)) {
            this.discard();
            return;
        }
        Vec3 tip = this.position();
        Vec3 start = owner.getEyePosition().add(owner.getLookAngle().scale(0.5D));

        // Crisp crack sound & shockwave line particles
        sl.playSound(null, tip.x, tip.y, tip.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.15F, 1.45F);
        sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 0.9F, 1.75F);
        for (int s = 1; s <= 10; s++) {
            float t = s / 10.0F;
            Vec3 p = start.lerp(tip, t);
            sl.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 1, 0.02D, 0.02D, 0.02D, 0.01D);
        }
        sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, tip.x, tip.y, tip.z, 12, 0.2D, 0.2D, 0.2D, 0.05D);

        boolean hitAny = false;

        // 1. Check latched / nearby Homunculus, or LivingEntity snap / Phenex Soul Lash
        int latchedMobId = this.entityData.get(DATA_LATCHED_ENTITY_ID);
        if (latchedMobId >= 0 && sl.getEntity(latchedMobId) instanceof LivingEntity target && MarbasAbilitySystem.isWhippableHomunculus(target)) {
            MarbasAbilitySystem.applyWhipFrenzy(target, sl, sl.getGameTime());
            owner.displayClientMessage(Component.literal("§eSnap! Homunculus spurred to 3x work speed!"), true);
            hitAny = true;
        } else if (latchedMobId >= 0 && sl.getEntity(latchedMobId) instanceof LivingEntity target
                && PhenexSoulEntity.isValidTarget(owner, target)) {
            if (PhenexAbilitySystem.hasPhenexTag(owner)) {
                applyPhenexSoulLash(owner, sl, target, start, tip);
            } else {
                applyBasicWhipSnap(owner, sl, target, start, tip);
            }
            hitAny = true;
        } else {
            AABB nearMobBox = new AABB(tip.x - 2.6D, tip.y - 2.2D, tip.z - 2.6D, tip.x + 2.6D, tip.y + 2.2D, tip.z + 2.6D);
            for (Mob mob : sl.getEntitiesOfClass(Mob.class, nearMobBox, MarbasAbilitySystem::isWhippableHomunculus)) {
                MarbasAbilitySystem.applyWhipFrenzy(mob, sl, sl.getGameTime());
                hitAny = true;
            }
            if (hitAny) {
                owner.displayClientMessage(Component.literal("§eSnap! Homunculus spurred to 3x work speed!"), true);
            }
        }

        // 2. Check latched / nearby Soul Reactor
        SoulReactorBlockEntity reactor = this.entityData.get(DATA_LATCHED_BLOCK)
            .map(this::findReactorNear)
            .orElseGet(() -> findReactorNear(BlockPos.containing(tip)));
        if (reactor != null) {
            reactor.addPhenexAgitation(1.60F, 20 * 24);
            owner.displayClientMessage(Component.literal(String.format(
                "§6Snap! Soul Reactor whipped! Agitation: %.1fx | Output: %d FE/t",
                1.0F + reactor.getTotalAgitation(), reactor.getLastFePerTick())), true);
            hitAny = true;
        }

        // 3. Fallback: snapped near any living enemy and didn't hit a homunculus or reactor
        if (!hitAny) {
            AABB nearMobBox = new AABB(tip.x - 2.8D, tip.y - 2.2D, tip.z - 2.8D, tip.x + 2.8D, tip.y + 2.2D, tip.z + 2.8D);
            LivingEntity nearest = null;
            double bestDist = Double.MAX_VALUE;
            for (LivingEntity candidate : sl.getEntitiesOfClass(LivingEntity.class, nearMobBox,
                    e -> PhenexSoulEntity.isValidTarget(owner, e))) {
                double d = candidate.position().distanceToSqr(tip);
                if (d < bestDist) {
                    bestDist = d;
                    nearest = candidate;
                }
            }
            if (nearest != null) {
                if (PhenexAbilitySystem.hasPhenexTag(owner)) {
                    applyPhenexSoulLash(owner, sl, nearest, start, tip);
                } else {
                    applyBasicWhipSnap(owner, sl, nearest, start, tip);
                }
                hitAny = true;
            }
        }

        if (!hitAny) {
            owner.displayClientMessage(Component.literal("§7*Crack!* (No target latched)"), true);
        }

        this.discard();
    }

    private static void applyBasicWhipSnap(ServerPlayer owner, ServerLevel sl, LivingEntity target, Vec3 start, Vec3 tip) {
        Vec3 pull = owner.position().subtract(target.position());
        Vec3 pullDir = pull.lengthSqr() < 1e-4 ? Vec3.ZERO : pull.normalize();
        double swingAngle = Math.atan2(pullDir.z, pullDir.x) + (Math.PI * 0.35D);
        target.invulnerableTime = 0;
        PixelgoreCompat.hurtWithVoxelStyle(
            target,
            sl.damageSources().playerAttack(owner),
            5.5F,
            "SLASH",
            swingAngle,
            1.65F,
            0.0F,
            0.2F,
            false,
            pullDir.scale(0.55D)
        );
        target.setDeltaMovement(pullDir.x * 0.62D, 0.28D, pullDir.z * 0.62D);
        target.hurtMarked = true;
        sl.sendParticles(ParticleTypes.SWEEP_ATTACK, tip.x, tip.y, tip.z, 2, 0.2D, 0.2D, 0.2D, 0.0D);
        sl.playSound(null, tip.x, tip.y, tip.z,
            RequiemSoundEvents.PHENEX_SOUL_WHIP_CRACK, SoundSource.PLAYERS, 1.05F, 1.15F);
        RequiemNetworking.sendPhenexImpactFrame(sl, tip, 18.0D, 0xFFCC70, 2, 3, 0.62F);
        owner.displayClientMessage(Component.literal("§eWhip Crack!"), true);
    }

    private static void applyPhenexSoulLash(ServerPlayer owner, ServerLevel sl, LivingEntity target, Vec3 start, Vec3 tip) {
        var souls = PlayerOrbitingSoulManager.consumeSoulsForAttack(owner, 1, false);
        Vec3 pull = owner.position().subtract(target.position());
        Vec3 pullDir = pull.lengthSqr() < 1e-4 ? Vec3.ZERO : pull.normalize();
        double swingAngle = Math.atan2(pullDir.z, pullDir.x) + (Math.PI * 0.35D);
        target.invulnerableTime = 0;
        if (!souls.isEmpty()) {
            var soul = souls.get(0);
            boolean bound = soul.origin() != null && soul.origin().trapsPlayer();
            PixelgoreCompat.hurtWithVoxelStyle(
                target,
                sl.damageSources().indirectMagic(owner, owner),
                bound ? 12.0F : 9.0F,
                "SLASH",
                swingAngle,
                bound ? 2.4F : 1.9F,
                0.0F,
                0.28F,
                true,
                pullDir.scale(0.95D)
            );
            target.igniteForSeconds(4.0F);
            target.setDeltaMovement(pullDir.x * 1.05D, 0.42D, pullDir.z * 1.05D);
            target.hurtMarked = true;

            for (LivingEntity splash : sl.getEntitiesOfClass(LivingEntity.class,
                    new AABB(tip, tip).inflate(2.8D),
                    e -> e != target && PhenexSoulEntity.isValidTarget(owner, e)
                        && e.position().distanceToSqr(tip) <= 2.8D * 2.8D)) {
                Vec3 away = splash.position().subtract(tip);
                Vec3 dir = away.lengthSqr() < 1e-4 ? new Vec3(0.0D, 1.0D, 0.0D) : away.normalize();
                PixelgoreCompat.hurtWithVoxelStyle(
                    splash,
                    sl.damageSources().indirectMagic(owner, owner),
                    4.5F,
                    "BLAST",
                    Math.atan2(dir.z, dir.x),
                    1.35F,
                    true,
                    dir.scale(0.6D)
                );
            }

            PhenexSoulEntity.drawSoulLightningArc(sl, start, tip, soul.tintRgb(), 0.22D);
            PhenexSoulEntity.drawShockwaveRing(sl, tip, pullDir, 2.0D, 20, soul.tintRgb());
            SoulColorPalette.SoulColors colors = SoulColorPalette.derive(soul.tintRgb());
            DustParticleOptions dust = new DustParticleOptions(new Vector3f(
                SoulColorPalette.redF(colors.coreRgb()),
                SoulColorPalette.greenF(colors.coreRgb()),
                SoulColorPalette.blueF(colors.coreRgb())
            ), 1.35F);
            sl.sendParticles(dust, tip.x, tip.y, tip.z, 26, 0.45D, 0.45D, 0.45D, 0.06D);
            sl.sendParticles(ParticleTypes.SWEEP_ATTACK, tip.x, tip.y, tip.z, 2, 0.2D, 0.2D, 0.2D, 0.0D);
            sl.playSound(null, tip.x, tip.y, tip.z,
                RequiemSoundEvents.PHENEX_SOUL_WHIP_CRACK, SoundSource.PLAYERS, 1.2F, 1.05F);
            sl.playSound(null, tip.x, tip.y, tip.z,
                RequiemSoundEvents.PHENEX_SOUL_RICOCHET, SoundSource.PLAYERS, 0.85F, 1.35F);
            RequiemNetworking.sendPhenexImpactFrame(sl, tip, 24.0D, soul.tintRgb(), 3, 3, 1.02F);
            owner.displayClientMessage(Component.literal("§bSoul Lash! Target cleaved through soul-fire!"), true);
        } else {
            PixelgoreCompat.hurtWithVoxelStyle(
                target,
                sl.damageSources().playerAttack(owner),
                5.5F,
                "SLASH",
                swingAngle,
                1.65F,
                0.0F,
                0.2F,
                false,
                pullDir.scale(0.55D)
            );
            target.setDeltaMovement(pullDir.x * 0.62D, 0.28D, pullDir.z * 0.62D);
            target.hurtMarked = true;
            sl.sendParticles(ParticleTypes.SWEEP_ATTACK, tip.x, tip.y, tip.z, 2, 0.2D, 0.2D, 0.2D, 0.0D);
            sl.playSound(null, tip.x, tip.y, tip.z,
                RequiemSoundEvents.PHENEX_SOUL_WHIP_CRACK, SoundSource.PLAYERS, 1.05F, 1.15F);
            RequiemNetworking.sendPhenexImpactFrame(sl, tip, 18.0D, 0xFFCC70, 2, 3, 0.62F);
            owner.displayClientMessage(Component.literal("§eWhip Crack!"), true);
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        if (ownerUuid != null) {
            ACTIVE_BY_OWNER.remove(ownerUuid, this);
        }
        super.remove(reason);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
