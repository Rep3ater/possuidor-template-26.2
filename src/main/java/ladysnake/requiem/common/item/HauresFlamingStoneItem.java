package ladysnake.requiem.common.item;

import ladysnake.requiem.common.entity.HauresFlamingStoneEntity;
import ladysnake.requiem.common.limiter.AbilityLimiters;
import ladysnake.requiem.common.limiter.LimitedAbility;
import ladysnake.requiem.common.locki.HauresFlameType;
import ladysnake.requiem.common.locki.PhenexAbilitySystem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Locale;

/**
 * Throwable flaming stone forged exclusively by tossing 1 {@link FilledSoulVesselItem}
 * into a {@code pixelgore:haures_fire} block, inheriting that fire's exact chemical
 * {@link HauresFlameType}. When Phenex switches to a stone of a different flame color,
 * its damage randomizes and is divided by the directly previous flame damage.
 */
public class HauresFlamingStoneItem extends Item {
    public static final String NBT_FLAME_TYPE = "requiem:haures_flame_type";
    public static final String NBT_FLAME_DAMAGE = "requiem:haures_flame_damage";

    public HauresFlamingStoneItem(Properties properties) {
        super(properties);
    }

    public static ItemStack createForFlame(HauresFlameType flame, int count) {
        ItemStack stack = new ItemStack(RequiemItems.HAURES_FLAMING_STONE, Math.max(1, count));
        setFlameType(stack, flame != null ? flame : HauresFlameType.YELLOW);
        return stack;
    }

    public static HauresFlameType getFlameType(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return HauresFlameType.CARMINE;
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        HauresFlameType parsed = HauresFlameType.byInput(tag.getString(NBT_FLAME_TYPE));
        return parsed != null ? parsed : HauresFlameType.CARMINE;
    }

    public static void setFlameType(ItemStack stack, HauresFlameType type) {
        if (stack == null || stack.isEmpty() || type == null) return;
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(NBT_FLAME_TYPE, type.id()));
    }

    public static float getRecordedDamage(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return -1.0F;
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return tag.contains(NBT_FLAME_DAMAGE) ? tag.getFloat(NBT_FLAME_DAMAGE) : -1.0F;
    }

    public static void setRecordedDamage(ItemStack stack, float damage) {
        if (stack == null || stack.isEmpty()) return;
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putFloat(NBT_FLAME_DAMAGE, damage));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            if (!AbilityLimiters.allows(serverPlayer, LimitedAbility.PHENEX_FLAMING_STONES)) {
                serverPlayer.sendSystemMessage(Component.translatable("requiem.limiter.ability_locked"));
                return InteractionResultHolder.fail(stack);
            }
            HauresFlameType flame = PhenexAbilitySystem.resolveStoneFlame(serverPlayer, stack);
            float damage = PhenexAbilitySystem.resolveStoneDamage(serverPlayer, flame, stack);

            HauresFlamingStoneEntity projectile = new HauresFlamingStoneEntity(level, serverPlayer, flame, damage);
            projectile.setMaxBounces(AbilityLimiters.settings(serverPlayer).getFlamingStoneMaxBounces());
            projectile.shootFromRotation(serverPlayer, serverPlayer.getXRot(), serverPlayer.getYRot(), 0.0F, 1.32F, 0.55F);
            level.addFreshEntity(projectile);

            level.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
                SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.7F, 0.55F + level.getRandom().nextFloat() * 0.15F);
            level.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
                SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.65F, 1.15F);

            serverPlayer.awardStat(Stats.ITEM_USED.get(this));
            serverPlayer.getCooldowns().addCooldown(this, 8);
            if (!serverPlayer.getAbilities().instabuild) {
                stack.shrink(1);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public Component getName(ItemStack stack) {
        HauresFlameType flame = getFlameType(stack);
        return Component.translatable("item.requiem.haures_flaming_stone.typed",
            Component.translatable(flame.translationKey()));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        HauresFlameType flame = getFlameType(stack);
        int displayColor = flame == HauresFlameType.BLACK ? 0x7A7A7A : flame.rgb();
        tooltip.add(Component.translatable("item.requiem.haures_flaming_stone.flame",
            Component.translatable(flame.translationKey()).withStyle(Style.EMPTY.withColor(displayColor)))
            .withStyle(ChatFormatting.GRAY));
        float dmg = getRecordedDamage(stack);
        if (dmg > 0.0F) {
            tooltip.add(Component.translatable("item.requiem.haures_flaming_stone.damage",
                String.format(Locale.ROOT, "%.2f", dmg)).withStyle(ChatFormatting.GOLD));
        }
        tooltip.add(Component.translatable("item.requiem.haures_flaming_stone.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
