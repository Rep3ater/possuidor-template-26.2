package ladysnake.requiem.common.entity;

import ladysnake.requiem.api.v1.remnant.RemnantComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.joml.Vector3f;

public final class SmokeWraithEntity extends Vex {
    public static final int BUZZ_THRESHOLD = 12;
    public static final int WARNING_SECONDS = 15;
    private static final String ENCOUNTER_AT = "requiem:smoke_wraith_encounter_at";
    private static final String COOLDOWN_UNTIL = "requiem:smoke_wraith_cooldown_until";
    private static final int COOLDOWN_TICKS = 90 * 20;
    private static final int LIFETIME_TICKS = 25 * 20;
    private static final DustColorTransitionOptions WRAITH_SMOKE = new DustColorTransitionOptions(
        new Vector3f(0.52F, 0.54F, 0.22F), new Vector3f(0.27F, 0.29F, 0.17F), 0.85F);

    public SmokeWraithEntity(EntityType<? extends Vex> type, Level level) {
        super(type, level);
        xpReward = 0;
    }

    public static AttributeSupplier.Builder createWraithAttributes() {
        return Vex.createAttributes()
            .add(Attributes.MAX_HEALTH, 12)
            .add(Attributes.ATTACK_DAMAGE, 3);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        targetSelector.removeAllGoals(goal -> true);
    }

    @Override
    public void tick() {
        if (level() instanceof ServerLevel server) {
            if (!(getTarget() instanceof ServerPlayer smoker) || !smoker.isAlive() || smoker.isCreative()
                || smoker.isSpectator() || RemnantComponent.isIncorporeal(smoker) || smoker.level() != server || tickCount >= LIFETIME_TICKS
                || distanceToSqr(smoker) > 32 * 32 || server.getDifficulty() == Difficulty.PEACEFUL) {
                discard();
                return;
            }
            if (tickCount % 5 == 0) {
                server.sendParticles(WRAITH_SMOKE, getX(), getY(0.5), getZ(), 2, 0.12, 0.15, 0.12, 0.015);
            }
        }
        super.tick();
    }

    public static void tickEncounter(ServerLevel level, ServerPlayer smoker, boolean heavyBuzz) {
        var data = smoker.getPersistentData();
        if (!heavyBuzz || smoker instanceof FakePlayer || smoker.isCreative() || smoker.isSpectator()
            || RemnantComponent.isIncorporeal(smoker) || level.getDifficulty() == Difficulty.PEACEFUL
            || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) {
            data.remove(ENCOUNTER_AT);
            return;
        }
        long now = level.getServer().overworld().getGameTime();
        if (!data.contains(ENCOUNTER_AT)) {
            data.putLong(ENCOUNTER_AT, now + WARNING_SECONDS * 20L);
            if (smoker.connection != null) {
                smoker.displayClientMessage(Component.translatable("message.requiem.smoke_wraith.warning"), true);
            }
            return;
        }
        if (now < data.getLong(ENCOUNTER_AT) || now < data.getLong(COOLDOWN_UNTIL)) {
            return;
        }
        data.putLong(ENCOUNTER_AT, now + 20);
        tryAppear(level, smoker, now);
    }

    private static void tryAppear(ServerLevel level, ServerPlayer smoker, long now) {
        var wraith = RequiemEntities.SMOKE_WRAITH.create(level);
        if (wraith == null) {
            return;
        }
        var random = smoker.getRandom();
        // Search for an open pocket of air around the smoker, including underground.
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = random.nextDouble() * Math.TAU;
            double distance = 5 + random.nextDouble() * 3;
            Vec3 spot = smoker.position().add(Math.cos(angle) * distance, random.nextInt(5) - 1, Math.sin(angle) * distance);
            BlockPos pos = BlockPos.containing(spot);
            if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos) || level.isOutsideBuildHeight(pos)) {
                continue;
            }
            wraith.moveTo(spot.x, spot.y, spot.z, 0, 0);
            if (!level.noCollision(wraith) || level.containsAnyLiquid(wraith.getBoundingBox())) {
                continue;
            }
            wraith.setTarget(smoker);
            if (wraith.getTarget() != smoker) {
                return;
            }
            wraith.setBoundOrigin(pos);
            if (level.addFreshEntity(wraith)) {
                smoker.getPersistentData().putLong(COOLDOWN_UNTIL, now + COOLDOWN_TICKS);
                if (smoker.connection != null) {
                    smoker.displayClientMessage(Component.translatable("message.requiem.smoke_wraith.appeared"), true);
                }
                level.sendParticles(WRAITH_SMOKE, spot.x, spot.y + 0.5, spot.z, 15, 0.35, 0.45, 0.35, 0.03);
                level.playSound(null, pos, SoundEvents.SOUL_ESCAPE.value(), SoundSource.HOSTILE, 0.8F, 0.7F);
            }
            return;
        }
    }
}
