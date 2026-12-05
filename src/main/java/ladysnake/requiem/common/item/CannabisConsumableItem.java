package ladysnake.requiem.common.item;

import java.util.List;
import ladysnake.requiem.common.entity.SmokeWraithEntity;
import ladysnake.requiem.common.entity.effect.UnsteadyAimStatusEffect;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

public final class CannabisConsumableItem extends Item {
    private static final int PIPE_REVEAL_RADIUS = 12;
    private static final int PIPE_REVEAL_TICKS = 6 * 20;

    public enum Preparation {
        INFUSION(5 * 20, UseAnim.DRINK),
        BISCUIT(10 * 20, UseAnim.EAT),
        PIPE(0, UseAnim.TOOT_HORN);

        private final int onsetTicks;
        private final UseAnim animation;

        Preparation(int onsetTicks, UseAnim animation) {
            this.onsetTicks = onsetTicks;
            this.animation = animation;
        }
    }

    private final Preparation preparation;

    public CannabisConsumableItem(Properties properties, Preparation preparation) {
        super(properties);
        this.preparation = preparation;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity consumer) {
        ItemStack result = super.finishUsingItem(stack, level, consumer);
        if (level instanceof ServerLevel server) {
            if (preparation == Preparation.PIPE) {
                UnsteadyAimStatusEffect.consumeInhaled(consumer);
                consumer.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 6 * 20));
                var mouth = consumer.getEyePosition().add(consumer.getLookAngle().scale(0.28)).add(0, -0.15, 0);
                server.sendParticles(ParticleTypes.SMOKE, mouth.x, mouth.y, mouth.z, 6, 0.08, 0.06, 0.08, 0.018);
                revealUndead(server, consumer);
            } else {
                UnsteadyAimStatusEffect.consumeOral(consumer, preparation.onsetTicks);
            }
        }
        return result;
    }

    private static void revealUndead(ServerLevel level, LivingEntity consumer) {
        var area = consumer.getBoundingBox().inflate(PIPE_REVEAL_RADIUS);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area, entity -> entity != consumer
            && entity.isAlive() && entity.getType().is(EntityTypeTags.UNDEAD)
            && entity.distanceToSqr(consumer) <= PIPE_REVEAL_RADIUS * PIPE_REVEAL_RADIUS)) {
            target.addEffect(new MobEffectInstance(MobEffects.GLOWING, PIPE_REVEAL_TICKS, 0, false, false), consumer);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(getDescriptionId() + ".tooltip").withStyle(ChatFormatting.GRAY));
        if (preparation == Preparation.PIPE) {
            tooltip.add(Component.translatable("item.requiem.filled_clay_pipe.reveal", PIPE_REVEAL_RADIUS,
                PIPE_REVEAL_TICKS / 20).withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("item.requiem.cannabis.wraith", SmokeWraithEntity.BUZZ_THRESHOLD,
            SmokeWraithEntity.WARNING_SECONDS).withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.requiem.cannabis.buzz_decay").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return preparation.animation;
    }

    @Override
    public SoundEvent getEatingSound() {
        return preparation == Preparation.PIPE ? SoundEvents.CANDLE_EXTINGUISH : super.getEatingSound();
    }
}
