package ladysnake.requiem.common.item;

import ladysnake.requiem.common.locki.HauresAbilitySystem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Physical die usable by Haures (Prince) to roll varied vanilla potion buffs and debuffs on himself.
 */
public class HauresDiceItem extends Item {
    public HauresDiceItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            if (HauresAbilitySystem.rollPrinceDice(serverPlayer)) {
                int cd = ladysnake.requiem.common.limiter.AbilityLimiters.settings(serverPlayer).getPrinceDiceCooldownTicks();
                if (cd > 0) {
                    serverPlayer.getCooldowns().addCooldown(this, cd);
                }
                return InteractionResultHolder.success(stack);
            }
            return InteractionResultHolder.fail(stack);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.requiem.haures_dice.desc").withStyle(ChatFormatting.GOLD));
    }
}
