package ladysnake.requiem.common.god;

import ladysnake.requiem.common.sound.RequiemSoundEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;

/**
 * Creates, identifies, and handles eating of Bleeding Severed Heads picked up from decapitated corpses.
 */
public final class GodSeveredHeadHelper {
    public static final String TAG_BLEEDING_HEAD = "requiem:bleeding_severed_head";
    public static final String TAG_VICTIM_NAME = "requiem:victim_name";

    public static final FoodProperties BLEEDING_HEAD_FOOD = new FoodProperties.Builder()
        .nutrition(8)
        .saturationModifier(0.85F)
        .alwaysEdible()
        .build();

    private GodSeveredHeadHelper() { }

    public static ItemStack createBleedingSeveredHead(String victimName, boolean isMobHead) {
        ItemStack stack = new ItemStack(isMobHead ? Items.ZOMBIE_HEAD : Items.PLAYER_HEAD);
        String cleanName = (victimName != null && !victimName.isBlank()) ? victimName : "Fallen Victim";

        CompoundTag tag = new CompoundTag();
        tag.putBoolean(TAG_BLEEDING_HEAD, true);
        tag.putString(TAG_VICTIM_NAME, cleanName);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));

        stack.set(DataComponents.FOOD, BLEEDING_HEAD_FOOD);
        stack.set(
            DataComponents.CUSTOM_NAME,
            Component.literal("Bleeding Head of " + cleanName)
                .withStyle(Style.EMPTY.withColor(0xFFD9141C).withBold(true).withItalic(false))
        );
        stack.set(
            DataComponents.LORE,
            new ItemLore(List.of(
                Component.literal("Still warm and spurting pressurized arterial blood")
                    .withStyle(Style.EMPTY.withColor(0xFF9E0B12).withItalic(true)),
                Component.literal("Hold [Right-Click] to devour while blood sprays out")
                    .withStyle(Style.EMPTY.withColor(0xFFE05A5A).withItalic(false))
            ))
        );
        stack.set(DataComponents.RARITY, Rarity.RARE);
        return stack;
    }

    public static boolean isBleedingSeveredHead(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBoolean(TAG_BLEEDING_HEAD);
    }

    public static boolean isHoldingBleedingHead(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        return isBleedingSeveredHead(entity.getMainHandItem()) || isBleedingSeveredHead(entity.getOffhandItem());
    }

    public static boolean isEatingBleedingHead(LivingEntity entity) {
        if (entity == null || !entity.isUsingItem()) {
            return false;
        }
        return isBleedingSeveredHead(entity.getUseItem());
    }

    public static void handlePickupRequest(ServerPlayer player, String victimName, boolean isMobHead) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return;
        }
        ItemStack headStack = createBleedingSeveredHead(victimName, isMobHead);
        if (!player.getInventory().add(headStack)) {
            player.drop(headStack, false);
        }
        ServerLevel level = player.serverLevel();
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.9F, 0.85F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), RequiemSoundEvents.GOD_ARTERIAL_SPRAY, SoundSource.PLAYERS, 1.2F, 1.05F);
    }

    public static void onUseTick(LivingEntity entity, ItemStack stack, int remainingTicks) {
        if (!isBleedingSeveredHead(stack) || entity.level().isClientSide()) {
            return;
        }
        if (entity.level() instanceof ServerLevel level && remainingTicks % 7 == 0) {
            level.playSound(
                null,
                entity.getX(), entity.getY(), entity.getZ(),
                RequiemSoundEvents.GOD_ARTERIAL_SPRAY,
                SoundSource.PLAYERS,
                0.95F,
                0.9F + level.random.nextFloat() * 0.25F
            );
            level.playSound(
                null,
                entity.getX(), entity.getY(), entity.getZ(),
                SoundEvents.GENERIC_EAT,
                SoundSource.PLAYERS,
                1.0F,
                0.75F + level.random.nextFloat() * 0.2F
            );
        }
    }

    public static void onFinishEating(LivingEntity entity, ItemStack stack) {
        if (!isBleedingSeveredHead(stack) || entity.level().isClientSide()) {
            return;
        }
        if (entity.level() instanceof ServerLevel level) {
            level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), RequiemSoundEvents.GOD_SKULL_CRUSH, SoundSource.PLAYERS, 1.35F, 0.95F);
            level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), RequiemSoundEvents.GOD_ARTERIAL_SPRAY, SoundSource.PLAYERS, 1.4F, 0.85F);
            level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.9F, 0.75F);
        }
        entity.heal(8.0F);
        entity.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 1));
        entity.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 300, 1));
    }
}
