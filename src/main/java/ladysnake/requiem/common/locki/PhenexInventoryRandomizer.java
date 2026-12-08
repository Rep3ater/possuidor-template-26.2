package ladysnake.requiem.common.locki;

import ladysnake.requiem.common.item.DemonSoulVesselItem;
import ladysnake.requiem.common.item.EmptySoulVesselItem;
import ladysnake.requiem.common.item.FilledSoulVesselItem;
import ladysnake.requiem.common.item.HauresDiceItem;
import ladysnake.requiem.common.item.IchorVesselItem;
import ladysnake.requiem.common.item.RequiemItems;
import ladysnake.requiem.common.item.SoulWhipItem;
import ladysnake.requiem.compat.PixelgoreCompat;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GameMasterBlock;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Preserves Phenex's entire inventory across death while randomizing each item within its
 * semantic category (e.g. Diamond Sword <-> Wooden Sword, Diamond Chestplate <-> Leather Tunic,
 * Golden Apple <-> Cooked Beef, Oak Log <-> Cherry Log).
 */
public final class PhenexInventoryRandomizer {
    private static final String NBT_SAVED_INVENTORY = "requiem:phenex_death_inventory";

    public enum ItemCategory {
        PROTECTED_RITUAL,
        SWORD,
        PICKAXE,
        AXE,
        SHOVEL,
        HOE,
        HEAD_ARMOR,
        CHEST_ARMOR,
        LEG_ARMOR,
        FOOT_ARMOR,
        RANGED_OR_SPECIAL_WEAPON,
        SHIELD,
        POTION,
        FOOD,
        LOG,
        PLANKS,
        MINERAL_OR_INGOT,
        BUILDING_BLOCK,
        UNCATEGORIZED
    }

    public record SlottedItem(int section, int slot, ItemStack stack) {}

    private static volatile Set<Item> cachedMinerals;
    private static final Map<UUID, List<SlottedItem>> PENDING_RESTORES = new ConcurrentHashMap<>();
    private static volatile Map<ItemCategory, List<Item>> cachedPools;

    private PhenexInventoryRandomizer() {}

    private static Set<Item> minerals() {
        Set<Item> local = cachedMinerals;
        if (local != null) return local;
        local = Set.of(
            Items.COAL, Items.CHARCOAL, Items.RAW_COPPER, Items.COPPER_INGOT,
            Items.RAW_IRON, Items.IRON_INGOT, Items.IRON_NUGGET,
            Items.RAW_GOLD, Items.GOLD_INGOT, Items.GOLD_NUGGET,
            Items.REDSTONE, Items.LAPIS_LAZULI, Items.QUARTZ, Items.AMETHYST_SHARD,
            Items.DIAMOND, Items.EMERALD, Items.ANCIENT_DEBRIS, Items.NETHERITE_SCRAP, Items.NETHERITE_INGOT
        );
        cachedMinerals = local;
        return local;
    }

    public static ItemCategory categorize(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return ItemCategory.UNCATEGORIZED;
        Item item = stack.getItem();

        if (isProtectedRitualItem(stack)) {
            return ItemCategory.PROTECTED_RITUAL;
        }
        if (stack.is(ItemTags.SWORDS) || item instanceof SwordItem) return ItemCategory.SWORD;
        if (stack.is(ItemTags.PICKAXES) || item instanceof PickaxeItem) return ItemCategory.PICKAXE;
        if (stack.is(ItemTags.AXES) || item instanceof AxeItem) return ItemCategory.AXE;
        if (stack.is(ItemTags.SHOVELS) || item instanceof ShovelItem) return ItemCategory.SHOVEL;
        if (stack.is(ItemTags.HOES) || item instanceof HoeItem) return ItemCategory.HOE;

        if (stack.is(ItemTags.HEAD_ARMOR) || (item instanceof ArmorItem a && a.getEquipmentSlot() == EquipmentSlot.HEAD)) {
            return ItemCategory.HEAD_ARMOR;
        }
        if (stack.is(ItemTags.CHEST_ARMOR) || (item instanceof ArmorItem a && a.getEquipmentSlot() == EquipmentSlot.CHEST)) {
            return ItemCategory.CHEST_ARMOR;
        }
        if (stack.is(ItemTags.LEG_ARMOR) || (item instanceof ArmorItem a && a.getEquipmentSlot() == EquipmentSlot.LEGS)) {
            return ItemCategory.LEG_ARMOR;
        }
        if (stack.is(ItemTags.FOOT_ARMOR) || (item instanceof ArmorItem a && a.getEquipmentSlot() == EquipmentSlot.FEET)) {
            return ItemCategory.FOOT_ARMOR;
        }

        if (item instanceof ShieldItem) return ItemCategory.SHIELD;
        if (item instanceof ProjectileWeaponItem || item instanceof TridentItem || item instanceof MaceItem) {
            return ItemCategory.RANGED_OR_SPECIAL_WEAPON;
        }
        if (item instanceof PotionItem) return ItemCategory.POTION;
        if (stack.has(DataComponents.FOOD)) return ItemCategory.FOOD;
        if (stack.is(ItemTags.LOGS)) return ItemCategory.LOG;
        if (stack.is(ItemTags.PLANKS)) return ItemCategory.PLANKS;
        if (minerals().contains(item)) return ItemCategory.MINERAL_OR_INGOT;

        if (item instanceof BlockItem blockItem) {
            if (!isOperatorOrForbiddenBlock(blockItem.getBlock())) {
                return ItemCategory.BUILDING_BLOCK;
            }
        }
        return ItemCategory.UNCATEGORIZED;
    }

    private static boolean isProtectedRitualItem(ItemStack stack) {
        Item item = stack.getItem();
        return item instanceof FilledSoulVesselItem
            || item instanceof EmptySoulVesselItem
            || item instanceof DemonSoulVesselItem
            || item instanceof IchorVesselItem
            || item instanceof SoulWhipItem
            || item instanceof HauresDiceItem
            || item == RequiemItems.PHENEX_SCROLL
            || item == RequiemItems.SOUL_LOCATOR
            || item == RequiemItems.HAURES_FLAMING_STONE
            || PixelgoreCompat.isDemonicBrainItem(stack);
    }

    private static boolean isOperatorOrForbiddenBlock(Block block) {
        return block instanceof GameMasterBlock
            || block == Blocks.BARRIER
            || block == Blocks.BEDROCK
            || block == Blocks.LIGHT
            || block == Blocks.SPAWNER
            || block == Blocks.TRIAL_SPAWNER
            || block == Blocks.VAULT
            || block == Blocks.END_PORTAL_FRAME
            || block == Blocks.REINFORCED_DEEPSLATE
            || block == Blocks.AIR;
    }

    private static Map<ItemCategory, List<Item>> getOrBuildPools() {
        Map<ItemCategory, List<Item>> local = cachedPools;
        if (local != null) return local;

        Map<ItemCategory, List<Item>> built = new EnumMap<>(ItemCategory.class);
        for (ItemCategory cat : ItemCategory.values()) {
            built.put(cat, new ArrayList<>());
        }
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR) continue;
            ItemStack probe = item.getDefaultInstance();
            if (probe.isEmpty()) continue;
            ItemCategory cat = categorize(probe);
            if (cat != ItemCategory.UNCATEGORIZED && cat != ItemCategory.PROTECTED_RITUAL) {
                built.get(cat).add(item);
            }
        }
        cachedPools = built;
        return built;
    }

    /**
     * Randomizes a single ItemStack within its detected category.
     */
    public static ItemStack randomizeStack(ItemStack original, RandomSource random) {
        if (original == null || original.isEmpty()) return ItemStack.EMPTY;
        ItemCategory category = categorize(original);
        if (category == ItemCategory.PROTECTED_RITUAL || category == ItemCategory.UNCATEGORIZED) {
            ItemStack copy = original.copy();
            if (copy.is(RequiemItems.HAURES_FLAMING_STONE)) {
                HauresFlameType[] flames = HauresFlameType.values();
                ladysnake.requiem.common.item.HauresFlamingStoneItem.setFlameType(
                    copy, flames[random.nextInt(flames.length)]);
            }
            return copy;
        }

        List<Item> candidates = getOrBuildPools().get(category);
        if (candidates == null || candidates.isEmpty()) {
            return original.copy();
        }

        Item chosen = pickReplacementItem(original.getItem(), candidates, random);
        int newCount = Math.max(1, Math.min(original.getCount(), chosen.getDefaultMaxStackSize()));
        ItemStack result = new ItemStack(chosen, newCount);

        if (category == ItemCategory.POTION) {
            List<Holder.Reference<Potion>> potions = BuiltInRegistries.POTION.holders().toList();
            if (!potions.isEmpty()) {
                Holder<Potion> randomPotion = potions.get(random.nextInt(potions.size()));
                result.set(DataComponents.POTION_CONTENTS, new PotionContents(randomPotion));
            }
        }
        return result;
    }

    private static Item pickReplacementItem(Item current, List<Item> candidates, RandomSource random) {
        if (candidates.size() <= 1) {
            return candidates.getFirst();
        }
        for (int attempt = 0; attempt < 6; attempt++) {
            Item pick = candidates.get(random.nextInt(candidates.size()));
            if (pick != current) {
                return pick;
            }
        }
        return candidates.get(random.nextInt(candidates.size()));
    }

    /**
     * Captures all items from Phenex's inventory on death, randomizes each stack within its
     * category, and clears the inventory so death drops do not duplicate items on the ground.
     */
    public static void captureAndRandomizeOnDeath(ServerPlayer phenex) {
        if (phenex == null) return;
        Inventory inv = phenex.getInventory();
        RandomSource random = phenex.getRandom();
        List<SlottedItem> saved = new ArrayList<>();

        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack s = inv.items.get(i);
            if (!s.isEmpty()) {
                saved.add(new SlottedItem(0, i, randomizeStack(s, random)));
            }
        }
        for (int i = 0; i < inv.armor.size(); i++) {
            ItemStack s = inv.armor.get(i);
            if (!s.isEmpty()) {
                saved.add(new SlottedItem(1, i, randomizeStack(s, random)));
            }
        }
        for (int i = 0; i < inv.offhand.size(); i++) {
            ItemStack s = inv.offhand.get(i);
            if (!s.isEmpty()) {
                saved.add(new SlottedItem(2, i, randomizeStack(s, random)));
            }
        }

        inv.clearContent();
        PENDING_RESTORES.put(phenex.getUUID(), saved);

        HolderLookup.Provider registries = phenex.registryAccess();
        ListTag listTag = new ListTag();
        for (SlottedItem entry : saved) {
            if (entry.stack().isEmpty()) continue;
            CompoundTag itemTag = new CompoundTag();
            itemTag.putInt("sec", entry.section());
            itemTag.putInt("slot", entry.slot());
            itemTag.put("stack", entry.stack().save(registries));
            listTag.add(itemTag);
        }
        phenex.getPersistentData().put(NBT_SAVED_INVENTORY, listTag);
    }

    public static boolean hasPendingRestore(UUID playerUuid) {
        return playerUuid != null && PENDING_RESTORES.containsKey(playerUuid);
    }

    /**
     * Restores the randomized inventory onto the newly respawned Phenex player during PlayerEvent.Clone.
     */
    public static void restoreOnClone(ServerPlayer original, ServerPlayer clone) {
        if (original == null || clone == null) return;
        List<SlottedItem> saved = PENDING_RESTORES.remove(original.getUUID());
        if (saved == null && original.getPersistentData().contains(NBT_SAVED_INVENTORY, Tag.TAG_LIST)) {
            saved = new ArrayList<>();
            HolderLookup.Provider registries = clone.registryAccess();
            ListTag listTag = original.getPersistentData().getList(NBT_SAVED_INVENTORY, Tag.TAG_COMPOUND);
            for (int i = 0; i < listTag.size(); i++) {
                CompoundTag itemTag = listTag.getCompound(i);
                int sec = itemTag.getInt("sec");
                int slot = itemTag.getInt("slot");
                ItemStack stack = ItemStack.parseOptional(registries, itemTag.getCompound("stack"));
                if (!stack.isEmpty()) {
                    saved.add(new SlottedItem(sec, slot, stack));
                }
            }
        }
        original.getPersistentData().remove(NBT_SAVED_INVENTORY);
        clone.getPersistentData().remove(NBT_SAVED_INVENTORY);

        if (saved == null || saved.isEmpty()) return;
        Inventory inv = clone.getInventory();
        for (SlottedItem entry : saved) {
            ItemStack stack = entry.stack().copy();
            switch (entry.section()) {
                case 0 -> {
                    if (entry.slot() >= 0 && entry.slot() < inv.items.size()) {
                        inv.items.set(entry.slot(), stack);
                    } else if (!inv.add(stack)) {
                        clone.drop(stack, false);
                    }
                }
                case 1 -> {
                    if (entry.slot() >= 0 && entry.slot() < inv.armor.size()) {
                        inv.armor.set(entry.slot(), stack);
                    } else if (!inv.add(stack)) {
                        clone.drop(stack, false);
                    }
                }
                case 2 -> {
                    if (entry.slot() >= 0 && entry.slot() < inv.offhand.size()) {
                        inv.offhand.set(entry.slot(), stack);
                    } else if (!inv.add(stack)) {
                        clone.drop(stack, false);
                    }
                }
            }
        }
    }
}
