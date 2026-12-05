package ladysnake.requiem.common.god;

import ladysnake.requiem.Requiem;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.Unbreakable;

import java.util.List;

/**
 * Builds and identifies the God Killer's tinted Iron Axe infused with a slain God's Colorset.
 */
public final class GodTintedAxeHelper {
    public static final String TAG_GOD_KILLER_AXE = "requiem:god_killer_axe";
    public static final String TAG_PRIMARY_COLOR = "requiem:god_primary_color";
    public static final String TAG_SECONDARY_COLOR = "requiem:god_secondary_color";
    public static final String TAG_SLAIN_GOD_NAME = "requiem:slain_god_name";

    private GodTintedAxeHelper() { }

    public static ItemStack createGodKillerAxe(int primaryColor, int secondaryColor, String slainGodName) {
        ItemStack stack = new ItemStack(Items.IRON_AXE);

        CompoundTag customTag = new CompoundTag();
        customTag.putBoolean(TAG_GOD_KILLER_AXE, true);
        customTag.putInt(TAG_PRIMARY_COLOR, primaryColor | 0xFF000000);
        customTag.putInt(TAG_SECONDARY_COLOR, secondaryColor | 0xFF000000);
        customTag.putString(TAG_SLAIN_GOD_NAME, slainGodName != null ? slainGodName : "Unknown Deity");
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(customTag));

        stack.set(DataComponents.CUSTOM_NAME, buildGradientText("God Killer's Cleaver", primaryColor, secondaryColor, true));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
            buildGradientText("Forged in the flesh of " + (slainGodName != null ? slainGodName : "a God"), primaryColor, secondaryColor, false),
            Component.literal("Radiates stolen divine colorset energy").withStyle(Style.EMPTY.withColor(secondaryColor & 0xFFFFFF).withItalic(true))
        )));

        ItemAttributeModifiers modifiers = ItemAttributeModifiers.builder()
            .add(
                Attributes.ATTACK_DAMAGE,
                new AttributeModifier(Requiem.id("god_killer_damage"), 19.0D, AttributeModifier.Operation.ADD_VALUE),
                EquipmentSlotGroup.MAINHAND
            )
            .add(
                Attributes.ATTACK_SPEED,
                new AttributeModifier(Requiem.id("god_killer_speed"), -2.2D, AttributeModifier.Operation.ADD_VALUE),
                EquipmentSlotGroup.MAINHAND
            )
            .add(
                Attributes.ENTITY_INTERACTION_RANGE,
                new AttributeModifier(Requiem.id("god_killer_reach"), 1.25D, AttributeModifier.Operation.ADD_VALUE),
                EquipmentSlotGroup.MAINHAND
            )
            .build();

        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, modifiers);
        stack.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
        stack.set(DataComponents.RARITY, Rarity.EPIC);
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static boolean isGodKillerAxe(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBoolean(TAG_GOD_KILLER_AXE);
    }

    public static int getAxePrimaryColor(ItemStack stack) {
        CustomData data = stack != null ? stack.get(DataComponents.CUSTOM_DATA) : null;
        if (data == null) {
            return GodColorUtil.DEFAULT_PRIMARY_COLOR;
        }
        CompoundTag tag = data.copyTag();
        return tag.contains(TAG_PRIMARY_COLOR) ? (tag.getInt(TAG_PRIMARY_COLOR) | 0xFF000000) : GodColorUtil.DEFAULT_PRIMARY_COLOR;
    }

    public static int getAxeSecondaryColor(ItemStack stack) {
        CustomData data = stack != null ? stack.get(DataComponents.CUSTOM_DATA) : null;
        if (data == null) {
            return GodColorUtil.DEFAULT_SECONDARY_COLOR;
        }
        CompoundTag tag = data.copyTag();
        return tag.contains(TAG_SECONDARY_COLOR) ? (tag.getInt(TAG_SECONDARY_COLOR) | 0xFF000000) : GodColorUtil.DEFAULT_SECONDARY_COLOR;
    }

    /**
     * Computes the live animated tint color for the God Killer Axe in inventory and hand.
     */
    public static int getAnimatedTintColor(ItemStack stack) {
        if (!isGodKillerAxe(stack)) {
            return 0xFFFFFFFF;
        }
        int primary = getAxePrimaryColor(stack);
        int secondary = getAxeSecondaryColor(stack);
        return GodColorUtil.movingGradientRgb(primary, secondary, 0, System.currentTimeMillis());
    }

    public static MutableComponent buildGradientText(String text, int primaryColor, int secondaryColor, boolean bold) {
        MutableComponent root = Component.empty();
        int len = Math.max(1, text.length() - 1);
        for (int i = 0; i < text.length(); i++) {
            float t = i / (float) len;
            int rgb = GodColorUtil.lerpRgb(primaryColor, secondaryColor, t) & 0xFFFFFF;
            Style style = Style.EMPTY.withColor(rgb).withItalic(false).withBold(bold);
            root.append(Component.literal(String.valueOf(text.charAt(i))).withStyle(style));
        }
        return root;
    }
}
