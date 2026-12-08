package ladysnake.requiem.common.item;

import ladysnake.requiem.common.entity.WhipLashEntity;
import ladysnake.requiem.common.sound.RequiemSoundEvents;
import ladysnake.requiem.compat.PixelgoreCompat;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Soul Whip: casts out like a fishing rod onto a Soul Reactor or Homunculus,
 * then snaps back on second use to agitate reactor souls or spur homunculi faster.
 */
public class SoulWhipItem extends Item {
    public SoulWhipItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            WhipLashEntity active = WhipLashEntity.getActive(serverPlayer);
            if (active != null) {
                active.snapAndRetract(serverPlayer);
                serverPlayer.getCooldowns().addCooldown(this, 6);
            } else {
                WhipLashEntity lash = new WhipLashEntity(level, serverPlayer);
                level.addFreshEntity(lash);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 0.75F, 0.72F);
                serverPlayer.getCooldowns().addCooldown(this, 4);
            }
            serverPlayer.awardStat(Stats.ITEM_USED.get(this));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (!target.level().isClientSide() && target.level() instanceof ServerLevel sl && attacker != null) {
            Vec3 away = target.position().subtract(attacker.position());
            Vec3 dir = away.lengthSqr() < 1e-4 ? attacker.getLookAngle() : away.normalize();
            double angle = Math.atan2(dir.z, dir.x);
            PixelgoreCompat.hurtWithVoxelStyle(
                target,
                attacker instanceof Player p ? sl.damageSources().playerAttack(p) : sl.damageSources().mobAttack(attacker),
                4.5F,
                "SLASH",
                angle,
                1.45F,
                0.0F,
                0.15F,
                false,
                dir.scale(0.55D)
            );
            sl.playSound(null, target.getX(), target.getY(), target.getZ(),
                RequiemSoundEvents.PHENEX_SOUL_WHIP_CRACK, SoundSource.PLAYERS, 0.85F, 1.25F);
            sl.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY() + target.getBbHeight() * 0.55D,
                target.getZ(), 1, 0.15D, 0.15D, 0.15D, 0.0D);
        }
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.literal("Right-click to lash; right-click again to SNAP").withStyle(ChatFormatting.GRAY));
        tooltipComponents.add(Component.literal("Slashes & yanks foes; triggers Phenex Soul Lash with souls").withStyle(ChatFormatting.GOLD));
    }
}
