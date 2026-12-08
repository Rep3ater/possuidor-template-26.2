package ladysnake.requiem.common.item;

import java.math.BigInteger;
import ladysnake.requiem.common.entity.effect.UnsteadyAimStatusEffect;
import ladysnake.requiem.common.locki.MarbasAbilitySystem;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.ItemStackedOnOtherEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;

public final class CannabisSeasoning {
    private static final String INFUSED = "requiem:cannabis_infused";
    private static final String DOSES = "requiem:cannabis_doses";
    private static final int ONSET_TICKS = 10 * 20;

    private CannabisSeasoning() {}

    public static boolean isFlower(ItemStack stack) {
        return stack.is(RequiemItems.CANNABIS_FLOWER) || stack.is(RequiemItems.DRIED_CANNABIS_FLOWER);
    }

    public static boolean isDriedCannabis(ItemStack stack) {
        return stack.is(RequiemItems.DRIED_CANNABIS_FLOWER);
    }

    public static BigInteger getDoses(ItemStack stack) {
        if (stack.isEmpty()) return BigInteger.ZERO;
        CustomData data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        if (data.contains(DOSES)) {
            String raw = data.copyTag().getString(DOSES);
            try {
                BigInteger parsed = new BigInteger(raw);
                if (parsed.signum() > 0) return parsed;
            } catch (NumberFormatException ignored) {}
        }
        return data.contains(INFUSED) ? BigInteger.ONE : BigInteger.ZERO;
    }

    public static boolean isInfused(ItemStack stack) {
        return getDoses(stack).signum() > 0;
    }

    public static boolean canInfuse(ItemStack stack) {
        if (stack.isEmpty() || stack.getItem() instanceof CannabisConsumableItem) return false;
        UseAnim anim = stack.getUseAnimation();
        return stack.has(DataComponents.FOOD) || anim == UseAnim.EAT || anim == UseAnim.DRINK;
    }

    public static ItemStack infuse(ItemStack stack) {
        return infuse(stack, BigInteger.ONE);
    }

    public static ItemStack infuse(ItemStack stack, BigInteger amount) {
        if (amount == null || amount.signum() <= 0) return stack.copy();
        BigInteger total = getDoses(stack).add(amount);
        ItemStack infused = stack.copy();
        CustomData.update(DataComponents.CUSTOM_DATA, infused, tag -> {
            tag.putString(DOSES, total.toString());
            tag.remove(INFUSED);
        });
        return infused;
    }

    @SubscribeEvent
    public static void onItemStackedOnOther(ItemStackedOnOtherEvent event) {
        Player player = event.getPlayer();
        if (!MarbasAbilitySystem.isMarbas(player) || !event.getSlot().allowModification(player)) return;

        ItemStack carried = event.getCarriedItem();
        ItemStack stackedOn = event.getStackedOnItem();
        if (carried.isEmpty() || stackedOn.isEmpty()) return;

        boolean secondary = event.getClickAction() == ClickAction.SECONDARY;
        if (isDriedCannabis(carried) && canInfuse(stackedOn)) {
            int amount = secondary ? 1 : carried.getCount();
            if (amount <= 0) return;

            if (stackedOn.getCount() == 1) {
                event.getSlot().set(infuse(stackedOn, BigInteger.valueOf(amount)));
            } else {
                ItemStack single = stackedOn.split(1);
                event.getSlot().set(stackedOn);
                giveInfusedItem(player, infuse(single, BigInteger.valueOf(amount)));
            }
            carried.shrink(amount);
            event.getCarriedSlotAccess().set(carried.isEmpty() ? ItemStack.EMPTY : carried);
            playBundleSound(player);
            event.setCanceled(true);
        } else if (canInfuse(carried) && isDriedCannabis(stackedOn)) {
            int amount = secondary ? 1 : stackedOn.getCount();
            if (amount <= 0) return;

            if (carried.getCount() == 1) {
                event.getCarriedSlotAccess().set(infuse(carried, BigInteger.valueOf(amount)));
            } else {
                ItemStack single = carried.split(1);
                event.getCarriedSlotAccess().set(carried);
                giveInfusedItem(player, infuse(single, BigInteger.valueOf(amount)));
            }
            stackedOn.shrink(amount);
            event.getSlot().set(stackedOn.isEmpty() ? ItemStack.EMPTY : stackedOn);
            playBundleSound(player);
            event.setCanceled(true);
        }
    }

    private static void giveInfusedItem(Player player, ItemStack infused) {
        if (!player.getInventory().add(infused) && !player.level().isClientSide()) {
            player.drop(infused, false);
        }
    }

    private static void playBundleSound(Player player) {
        if (player.level().isClientSide()) {
            player.playSound(SoundEvents.BUNDLE_INSERT, 0.8F, 0.8F + player.level().getRandom().nextFloat() * 0.4F);
        }
    }

    @SubscribeEvent
    public static void onFinishEating(LivingEntityUseItemEvent.Finish event) {
        if (!event.getEntity().level().isClientSide()) {
            BigInteger doses = getDoses(event.getItem());
            if (doses.signum() > 0) {
                UnsteadyAimStatusEffect.consumeOral(event.getEntity(), ONSET_TICKS, doses);
            }
        }
    }
}
