package ladysnake.requiem.common.item;

import ladysnake.requiem.common.entity.effect.UnsteadyAimStatusEffect;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

public final class CannabisSeasoning {
    private static final String INFUSED = "requiem:cannabis_infused";
    private static final int ONSET_TICKS = 10 * 20;

    private CannabisSeasoning() {}

    public static boolean isFlower(ItemStack stack) {
        return stack.is(RequiemItems.CANNABIS_FLOWER) || stack.is(RequiemItems.DRIED_CANNABIS_FLOWER);
    }

    public static boolean isInfused(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).contains(INFUSED);
    }

    public static boolean canInfuse(ItemStack stack) {
        return !stack.isEmpty() && stack.has(DataComponents.FOOD) && !isInfused(stack)
            && !(stack.getItem() instanceof CannabisConsumableItem);
    }

    public static ItemStack infuse(ItemStack stack) {
        ItemStack infused = stack.copy();
        CustomData.update(DataComponents.CUSTOM_DATA, infused, tag -> tag.putBoolean(INFUSED, true));
        return infused;
    }

    @SubscribeEvent
    public static void onFinishEating(LivingEntityUseItemEvent.Finish event) {
        if (!event.getEntity().level().isClientSide() && isInfused(event.getItem())) {
            UnsteadyAimStatusEffect.consumeOral(event.getEntity(), ONSET_TICKS);
        }
    }

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        if (isInfused(event.getItemStack())) {
            event.getToolTip().add(Component.translatable("item.requiem.cannabis.seasoned", ONSET_TICKS / 20)
                .withStyle(ChatFormatting.GRAY));
        }
    }
}
