package ladysnake.requiem.common.entity.effect;

import java.math.BigInteger;
import ladysnake.requiem.compat.PixelgoreCompat;
import ladysnake.requiem.common.entity.SmokeWraithEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

public final class UnsteadyAimStatusEffect extends MobEffect {
    private static final int ORAL_DURATION = 60 * 20;
    private static final int INHALED_DURATION = 20 * 20;
    private static final String ACTIVE_LEVEL = "requiem:buzz_level";
    private static final String PIPE_LEVELS = "requiem:buzz_pipe_levels";
    private static final String PENDING_LEVEL = "requiem:buzz_pending";
    private static final String TRIP_COOLDOWN_UNTIL = "requiem:buzz_trip_cooldown";
    private static final BigInteger MAX_DISPLAY_LEVEL = BigInteger.valueOf(256);

    public UnsteadyAimStatusEffect() {
        super(MobEffectCategory.HARMFUL, 0x7F9760);
    }

    public static void consumeOral(LivingEntity consumer, int onsetTicks) {
        consumeOral(consumer, onsetTicks, BigInteger.ONE);
    }

    public static void consumeOral(LivingEntity consumer, int onsetTicks, BigInteger amount) {
        if (amount == null || amount.signum() <= 0) return;
        var active = consumer.getEffect(RequiemStatusEffects.UNSTEADY_AIM);
        moveLegacyOnset(consumer, active);

        var pending = consumer.getEffect(RequiemStatusEffects.CANNABIS_ONSET);
        int duration = pending == null || pending.isInfiniteDuration()
            ? onsetTicks : Math.min(pending.getDuration(), onsetTicks);
        BigInteger doses = level(consumer, pending, PENDING_LEVEL).add(amount);
        if (setEffect(consumer, RequiemStatusEffects.CANNABIS_ONSET, PENDING_LEVEL, duration, doses)) {
            announce(consumer, "message.requiem.buzz.pending", doses);
        }
    }

    public static void consumeInhaled(LivingEntity consumer) {
        moveLegacyOnset(consumer, consumer.getEffect(RequiemStatusEffects.UNSTEADY_AIM));
        raiseActiveLevel(consumer, INHALED_DURATION, BigInteger.ONE);
    }

    private static void moveLegacyOnset(LivingEntity consumer, MobEffectInstance effect) {
        if (effect == null || isActive(effect)) return;

        // Older worlds stored the onset countdown inside Unsteady Aim.
        BigInteger doses = level(consumer, effect, ACTIVE_LEVEL);
        if (consumer.removeEffect(RequiemStatusEffects.UNSTEADY_AIM)) {
            consumer.getPersistentData().remove(ACTIVE_LEVEL);
            setEffect(consumer, RequiemStatusEffects.CANNABIS_ONSET,
                PENDING_LEVEL, effect.getDuration() - ORAL_DURATION, doses);
        }
    }

    public static void onEntityTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LivingEntity consumer) || !(consumer.level() instanceof ServerLevel server)) {
            return;
        }

        var pending = consumer.getEffect(RequiemStatusEffects.CANNABIS_ONSET);
        if (pending == null && consumer instanceof ServerPlayer && consumer.getPersistentData().contains(PENDING_LEVEL)) {
            consumer.getPersistentData().remove(PENDING_LEVEL);
        } else if (pending != null && pending.getDuration() == 1) {
            BigInteger doses = level(consumer, pending, PENDING_LEVEL);
            if (consumer.removeEffect(RequiemStatusEffects.CANNABIS_ONSET)) {
                consumer.getPersistentData().remove(PENDING_LEVEL);
                raiseActiveLevel(consumer, ORAL_DURATION, doses);
            }
        }

        var active = consumer.getEffect(RequiemStatusEffects.UNSTEADY_AIM);
        if (active == null && consumer instanceof ServerPlayer && consumer.getPersistentData().contains(ACTIVE_LEVEL)) {
            consumer.getPersistentData().remove(ACTIVE_LEVEL);
            consumer.getPersistentData().remove(PIPE_LEVELS);
        }
        if (isActive(active) && active.getDuration() == 1 && active.getAmplifier() > 0) {
            BigInteger endingLevel = level(consumer, active, ACTIVE_LEVEL);
            BigInteger nextLevel = endingLevel.subtract(BigInteger.ONE);
            var pipeLevels = consumer.getPersistentData().getCompound(PIPE_LEVELS);
            int duration = pipeLevels.contains(nextLevel.toString()) ? INHALED_DURATION : ORAL_DURATION;
            if (setEffect(consumer, RequiemStatusEffects.UNSTEADY_AIM, ACTIVE_LEVEL, duration, nextLevel)) {
                pipeLevels.remove(endingLevel.toString());
                active = consumer.getEffect(RequiemStatusEffects.UNSTEADY_AIM);
                if (consumer instanceof ServerPlayer player && player.connection != null) {
                    player.displayClientMessage(Component.translatable("message.requiem.buzz.easing",
                        nextLevel.toString(), duration / 20), true);
                    player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, player.getSoundSource(), 0.30F, 0.80F);
                }
            }
        }
        if (consumer instanceof ServerPlayer player) {
            SmokeWraithEntity.tickEncounter(server, player,
                isActive(active) && active.getAmplifier() + 1 >= SmokeWraithEntity.BUZZ_THRESHOLD);
        }
        if (isActive(active) && active.getAmplifier() >= 3
            && consumer instanceof ServerPlayer player && !player.isSpectator()) {
            applyConsequences(server, player, active);
            tryTripOnUnsteadyPlace(server, player, active);
        }
    }

    private static void raiseActiveLevel(LivingEntity consumer, int duration, BigInteger doses) {
        var current = consumer.getEffect(RequiemStatusEffects.UNSTEADY_AIM);
        boolean stacking = isActive(current);
        if (stacking) {
            doses = doses.add(level(consumer, current, ACTIVE_LEVEL));
        }

        if (setEffect(consumer, RequiemStatusEffects.UNSTEADY_AIM, ACTIVE_LEVEL, duration, doses)) {
            var data = consumer.getPersistentData();
            if (!stacking) data.remove(PIPE_LEVELS);
            if (duration == INHALED_DURATION) {
                var pipeLevels = data.getCompound(PIPE_LEVELS);
                pipeLevels.putBoolean(doses.toString(), true);
                data.put(PIPE_LEVELS, pipeLevels);
            }
            announce(consumer, "message.requiem.buzz.level", doses);
        }
    }

    private static boolean setEffect(LivingEntity consumer, Holder<MobEffect> effect, String key, int duration, BigInteger doses) {
        var instance = new MobEffectInstance(effect, duration, doses.min(MAX_DISPLAY_LEVEL).intValue() - 1,
            false, false, true);
        consumer.forceAddEffect(instance, null);
        if (consumer.getEffect(effect) != instance) return false;

        consumer.getPersistentData().putString(key, doses.toString());
        return true;
    }

    private static BigInteger level(LivingEntity consumer, MobEffectInstance effect, String key) {
        if (effect == null) return BigInteger.ZERO;
        BigInteger vanillaLevel = BigInteger.valueOf(effect.getAmplifier() + 1);
        if (effect.getAmplifier() < 255) return vanillaLevel;

        // Minecraft's status amplifier stops at 255. Keep the full count in saved entity data.
        String stored = consumer.getPersistentData().getString(key);
        try {
            return stored.isEmpty() ? vanillaLevel : new BigInteger(stored).max(vanillaLevel);
        } catch (NumberFormatException invalidLevel) {
            return vanillaLevel;
        }
    }

    private static void announce(LivingEntity consumer, String message, BigInteger doses) {
        if (consumer instanceof ServerPlayer player && player.connection != null) {
            player.displayClientMessage(Component.translatable(message, doses.toString()), true);
        }
    }

    private static void applyConsequences(ServerLevel server, ServerPlayer player, MobEffectInstance active) {
        int visibleLevel = active.getAmplifier() + 1;
        int interval = Math.max(15, 100 - 13 * Integer.numberOfTrailingZeros(Integer.highestOneBit(visibleLevel)));
        if (Math.floorMod(server.getGameTime() + player.getId(), interval) != 0) return;

        BigInteger level = level(player, active, ACTIVE_LEVEL);
        int tier = level.bitLength() - 1;
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 42, Math.min(tier - 2, 3), false, false));
        if (tier >= 3 && !player.isSleeping() && !player.isPassenger() && !player.isFallFlying() && !player.getAbilities().flying) {
            var random = player.getRandom();
            double shove = Math.min(1.8, 0.22 * (tier - 2));
            double lift = tier >= 4 && player.onGround() ? Math.min(1.1, 0.23 * (tier - 3)) : 0;
            player.push((random.nextDouble() - 0.5) * shove, lift, (random.nextDouble() - 0.5) * shove);
            player.hurtMarked = true;
            if (tier >= 7) {
                player.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 20, Math.min(tier - 7, 8), false, false));
            }
            if (tier >= 4) {
                server.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 0.8, player.getZ(),
                    12, 0.36, 0.42, 0.36, 0.025);
            }
        }
        if (tier >= 5) {
            if (player.connection != null) {
                player.playNotifySound(SoundEvents.ENDERMAN_STARE, player.getSoundSource(), 0.35F, 1.25F);
            }
            player.causeFoodExhaustion(Math.min(12, tier - 3));
        }
    }

    private static void tryTripOnUnsteadyPlace(ServerLevel server, ServerPlayer player, MobEffectInstance active) {
        if (!PixelgoreCompat.isLoaded()) return;
        if (Math.floorMod(server.getGameTime() + player.getId(), 5) != 0) return;
        if (!player.onGround() || player.isSleeping() || player.isPassenger()
            || player.isFallFlying() || player.getAbilities().flying || player.isInWater()) {
            return;
        }
        if (PixelgoreCompat.isKnockedDown(player)) return;

        long now = server.getGameTime();
        if (player.getPersistentData().getLong(TRIP_COOLDOWN_UNTIL) > now) return;

        double dx = player.getX() - player.xo;
        double dz = player.getZ() - player.zo;
        if (dx * dx + dz * dz < 0.0004) return;

        if (!isUnsteadyPlace(server, player)) return;

        BigInteger level = level(player, active, ACTIVE_LEVEL);
        int tier = level.bitLength() - 1;
        if (tier < 2) return;

        double chance = Math.min(0.45, 0.03 + 0.06 * (tier - 2));
        if (player.isSprinting()) {
            chance *= 1.6;
        }
        if (player.isShiftKeyDown()) {
            chance *= 0.25;
        }
        if (player.getRandom().nextDouble() >= chance) return;

        var random = player.getRandom();
        Vec3 moveDir = new Vec3(
            dx + (random.nextDouble() - 0.5) * 0.08,
            0.0,
            dz + (random.nextDouble() - 0.5) * 0.08
        );
        if (moveDir.lengthSqr() < 1.0e-5) {
            moveDir = player.getLookAngle();
        }
        if (PixelgoreCompat.triggerTripRagdoll(player, moveDir.normalize())) {
            player.getPersistentData().putLong(TRIP_COOLDOWN_UNTIL, now + 100L);
        }
    }

    private static boolean isUnsteadyPlace(ServerLevel level, ServerPlayer player) {
        BlockPos belowPos = player.getBlockPosBelowThatAffectsMyMovement();
        BlockState belowState = level.getBlockState(belowPos);
        if (!belowState.isAir()) {
            if (belowState.getFriction(level, belowPos, player) > 0.65F) return true;
            if (!belowState.isCollisionShapeFullBlock(level, belowPos)) return true;
            if (belowState.is(Blocks.SOUL_SAND) || belowState.is(Blocks.SOUL_SOIL)
                || belowState.is(Blocks.MUD) || belowState.is(Blocks.HONEY_BLOCK)
                || belowState.is(Blocks.MAGMA_BLOCK)) {
                return true;
            }
        }

        BlockPos feetPos = player.blockPosition();
        BlockState feetState = level.getBlockState(feetPos);
        if (!feetState.isAir() && (feetState.is(Blocks.COBWEB) || feetState.is(Blocks.POWDER_SNOW)
            || !feetState.getCollisionShape(level, feetPos).isEmpty())) {
            return true;
        }

        // Standing on the edge of a block or next to a 2+ block drop-off
        BlockPos centerSupport = BlockPos.containing(player.getX(), player.getY() - 0.1, player.getZ());
        if (level.getBlockState(centerSupport).isAir()) {
            return true;
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos side = belowPos.relative(dir);
            if (level.getBlockState(side).getCollisionShape(level, side).isEmpty()
                && level.getBlockState(side.below()).getCollisionShape(level, side.below()).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isActive(MobEffectInstance effect) {
        return effect != null && (effect.isInfiniteDuration() || effect.getDuration() <= ORAL_DURATION);
    }

    public static int intensity(LivingEntity user) {
        var effect = user.getEffect(RequiemStatusEffects.UNSTEADY_AIM);
        return isActive(effect) ? effect.getAmplifier() + 1 : 0;
    }

    public static float adjustSpread(LivingEntity shooter, float spread) {
        int intensity = intensity(shooter);
        return spread + (intensity <= 2 ? intensity : Math.min(50, 2 + 3 * (float) Math.log(intensity - 1)));
    }
}
