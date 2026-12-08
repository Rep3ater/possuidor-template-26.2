/*
 * Requiem
 * Copyright (C) 2017-2023 Ladysnake
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses>.
 */
package ladysnake.requiem.common.item;

import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.entity.RequiemEntities;
import ladysnake.requiem.common.block.RequiemBlocks;
import ladysnake.requiem.common.entity.effect.RequiemStatusEffects;
import ladysnake.requiem.common.item.dispensing.RequiemDispenserBehaviors;
import ladysnake.requiem.common.remnant.RemnantTypes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.ComposterBlock;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class RequiemItems {
    public static final DebugItem DEBUG_ITEM = new DebugItem(new Item.Properties());
    public static final Item TOTEM_OF_SKELETONIZATION = new Item(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    public static final EmptySoulVesselItem EMPTY_SOUL_VESSEL = new EmptySoulVesselItem(new Item.Properties().stacksTo(1));
    public static final CreativeSoulVesselItem CREATIVE_SOUL_VESSEL = new CreativeSoulVesselItem(new Item.Properties().stacksTo(1));
    public static final FilledSoulVesselItem FILLED_SOUL_VESSEL = new FilledSoulVesselItem(new Item.Properties().stacksTo(1), EMPTY_SOUL_VESSEL);
    public static final Item SHATTERED_SOUL_VESSEL = new Item(new Item.Properties().stacksTo(1));
    private static Item.Properties lockiAppleProperties(String id) {
        return new Item.Properties().stacksTo(64)
            .food(new FoodProperties.Builder().nutrition(4).saturationModifier(0.3F).build());
    }
    public static final LockiAppleItem LOCKI_APPLE = new LockiAppleItem(lockiAppleProperties("locki_apple"), 0);
    public static final LockiAppleItem LOCKI_APPLE_ROT_1 = new LockiAppleItem(lockiAppleProperties("locki_apple_rot_1"), 1);
    public static final LockiAppleItem LOCKI_APPLE_ROT_2 = new LockiAppleItem(lockiAppleProperties("locki_apple_rot_2"), 2);
    public static final LockiAppleItem LOCKI_APPLE_ROT_3 = new LockiAppleItem(lockiAppleProperties("locki_apple_rot_3"), 3);
    public static final LockiAppleItem LOCKI_APPLE_ROT_4 = new LockiAppleItem(lockiAppleProperties("locki_apple_rot_4"), 4);
    public static final DemonSoulVesselItem PURE_SOUL_VESSEL = new DemonSoulVesselItem(RemnantTypes.MORTAL, ChatFormatting.AQUA, new Item.Properties().stacksTo(1), "requiem:remnant_vessel.cure");
    public static final DemonSoulVesselItem SEALED_REMNANT_VESSEL = new DemonSoulVesselItem(RemnantTypes.REMNANT, ChatFormatting.RED, new Item.Properties().stacksTo(1), "requiem:remnant_vessel.curse");
    public static final Item PHENEX_SCROLL = new Item(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    public static final Item SOUL_LOCATOR = new Item(new Item.Properties().stacksTo(1).rarity(Rarity.RARE));
    public static final SoulWhipItem SOUL_WHIP = new SoulWhipItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    public static final HauresFlamingStoneItem HAURES_FLAMING_STONE = new HauresFlamingStoneItem(
        new Item.Properties().stacksTo(16).fireResistant().rarity(Rarity.UNCOMMON));
    public static final HauresDiceItem HAURES_DICE = new HauresDiceItem(
        new Item.Properties().stacksTo(1).rarity(Rarity.RARE));
    public static final Item SUFFERING_HEAD = new BlockItem(
        RequiemBlocks.SUFFERING_HEAD,
        new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));
    public static final Item SULFUR_CUBE = new Item(new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));
    public static final Item EMBRYO = new Item(new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));
    public static final Item VESSEL_SHARD = new Item(new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));
    public static final Item HOMUNCULUS = new Item(new Item.Properties().stacksTo(1).rarity(Rarity.RARE));
    public static final Item CANNABIS_SEEDS = new CannabisSeedsItem(RequiemBlocks.CANNABIS, new Item.Properties());
    public static final Item CANNABIS_FLOWER = new Item(new Item.Properties());
    public static final Item DRIED_CANNABIS_FLOWER = new Item(new Item.Properties());
    public static final Item CANNABIS_CLAY_JAR = new Item(new Item.Properties());
    public static final Item MATE_GOURD = new Item(new Item.Properties());
    public static final Item MARBAS_INFUSION = new CannabisConsumableItem(new Item.Properties().stacksTo(16)
        .food(new FoodProperties.Builder().nutrition(2).saturationModifier(0.3F).alwaysEdible()
            .usingConvertsTo(MATE_GOURD).build()), CannabisConsumableItem.Preparation.INFUSION);
    public static final Item HONEY_FLOWER_BISCUIT = new CannabisConsumableItem(new Item.Properties()
        .food(new FoodProperties.Builder().nutrition(6).saturationModifier(0.6F).build()),
        CannabisConsumableItem.Preparation.BISCUIT);
    public static final Item CLAY_PIPE = new Item(new Item.Properties().stacksTo(16));
    public static final Item FILLED_CLAY_PIPE = new CannabisConsumableItem(new Item.Properties().stacksTo(16)
        .food(new FoodProperties.Builder().alwaysEdible().fast().usingConvertsTo(CLAY_PIPE).build()),
        CannabisConsumableItem.Preparation.PIPE);
    public static final ResourceKey<JukeboxSong> BUZZ_REGGAE_SONG = ResourceKey.create(Registries.JUKEBOX_SONG, Requiem.id("buzz_reggae"));
    public static final Item MUSIC_DISC_BUZZ = new Item(new Item.Properties().stacksTo(1).rarity(Rarity.RARE).jukeboxPlayable(BUZZ_REGGAE_SONG));
    public static final Item MORTICIAN_SPAWN_EGG = new DeferredSpawnEggItem(() -> RequiemEntities.MORTICIAN, 0x4B3323, 0xC7B59D, new Item.Properties());

    public static final Map<MobEffect, IchorVesselItem> vesselsByEffect = new LinkedHashMap<>();

    public static IchorVesselItem getVesselByEffect(Holder<MobEffect> effect) {
        if (effect == null) return null;
        return vesselsByEffect.get(effect.value());
    }
    public static final IchorVesselItem ICHOR_VESSEL_ATTRITION = makeIchorVessel("ichor_vessel_attrition", RequiemStatusEffects.ATTRITION);
    public static final IchorVesselItem ICHOR_VESSEL_EMANCIPATION = makeIchorVessel("ichor_vessel_emancipation", RequiemStatusEffects.EMANCIPATION);
    public static final IchorVesselItem ICHOR_VESSEL_PENANCE = makeIchorVessel("ichor_vessel_penance", RequiemStatusEffects.PENANCE);
    public static final IchorVesselItem ICHOR_VESSEL_RECLAMATION = makeIchorVessel("ichor_vessel_reclamation", RequiemStatusEffects.RECLAMATION);
    public static final int ICHOR_DEFAULT_DURATION = 20 * 60 * 10;

    private static final Map<ResourceKey<CreativeModeTab>, List<ItemLike>> itemsByGroup = new LinkedHashMap<>();

    private static IchorVesselItem makeIchorVessel(String name, Holder<MobEffect> statusEffect) {
        return new IchorVesselItem(new Item.Properties().stacksTo(1), new MobEffectInstance(statusEffect, ICHOR_DEFAULT_DURATION, 0, false, false, true));
    }

    public static void register(RegisterEvent.RegisterHelper<Item> helper) {
        registerItem(helper, DEBUG_ITEM, "debug_item", null);
        registerItem(helper, TOTEM_OF_SKELETONIZATION, "totem_of_skeletonization", CreativeModeTabs.COMBAT);
        registerItem(helper, PURE_SOUL_VESSEL, "pure_soul_vessel", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, EMPTY_SOUL_VESSEL, "empty_soul_vessel", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, CREATIVE_SOUL_VESSEL, "creative_soul_vessel", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, FILLED_SOUL_VESSEL, "filled_soul_vessel", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, SHATTERED_SOUL_VESSEL, "shattered_soul_vessel", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, LOCKI_APPLE, "locki_apple", null);
        registerItem(helper, LOCKI_APPLE_ROT_1, "locki_apple_rot_1", null);
        registerItem(helper, LOCKI_APPLE_ROT_2, "locki_apple_rot_2", null);
        registerItem(helper, LOCKI_APPLE_ROT_3, "locki_apple_rot_3", null);
        registerItem(helper, LOCKI_APPLE_ROT_4, "locki_apple_rot_4", null);
        registerItem(helper, SEALED_REMNANT_VESSEL, "sealed_remnant_vessel", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, ICHOR_VESSEL_ATTRITION, "ichor_vessel_attrition", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, ICHOR_VESSEL_EMANCIPATION, "ichor_vessel_emancipation", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, ICHOR_VESSEL_PENANCE, "ichor_vessel_penance", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, ICHOR_VESSEL_RECLAMATION, "ichor_vessel_reclamation", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, PHENEX_SCROLL, "phenex_scroll", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, SOUL_LOCATOR, "soul_locator", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, SOUL_WHIP, "soul_whip", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, HAURES_FLAMING_STONE, "haures_flaming_stone", CreativeModeTabs.COMBAT);
        registerItem(helper, HAURES_DICE, "haures_dice", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, SUFFERING_HEAD, "suffering_head", CreativeModeTabs.COMBAT);
        registerItem(helper, SULFUR_CUBE, "sulfur_cube", CreativeModeTabs.INGREDIENTS);
        registerItem(helper, EMBRYO, "embryo", CreativeModeTabs.INGREDIENTS);
        registerItem(helper, VESSEL_SHARD, "vessel_shard", CreativeModeTabs.INGREDIENTS);
        registerItem(helper, HOMUNCULUS, "homunculus", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, CANNABIS_SEEDS, "cannabis_seeds", CreativeModeTabs.NATURAL_BLOCKS);
        registerItem(helper, CANNABIS_FLOWER, "cannabis_flower", CreativeModeTabs.INGREDIENTS);
        registerItem(helper, DRIED_CANNABIS_FLOWER, "dried_cannabis_flower", CreativeModeTabs.INGREDIENTS);
        registerItem(helper, CANNABIS_CLAY_JAR, "cannabis_clay_jar", CreativeModeTabs.INGREDIENTS);
        registerItem(helper, MATE_GOURD, "mate_gourd", CreativeModeTabs.INGREDIENTS);
        registerItem(helper, MARBAS_INFUSION, "marbas_infusion", CreativeModeTabs.FOOD_AND_DRINKS);
        registerItem(helper, HONEY_FLOWER_BISCUIT, "honey_flower_biscuit", CreativeModeTabs.FOOD_AND_DRINKS);
        registerItem(helper, CLAY_PIPE, "clay_pipe", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, FILLED_CLAY_PIPE, "filled_clay_pipe", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, MUSIC_DISC_BUZZ, "music_disc_buzz", CreativeModeTabs.TOOLS_AND_UTILITIES);
        registerItem(helper, MORTICIAN_SPAWN_EGG, "mortician_spawn_egg", CreativeModeTabs.SPAWN_EGGS);
    }

    public static Item getLockiApple(int stage) {
        return switch (Math.max(0, Math.min(4, stage))) {
            case 1 -> LOCKI_APPLE_ROT_1;
            case 2 -> LOCKI_APPLE_ROT_2;
            case 3 -> LOCKI_APPLE_ROT_3;
            case 4 -> LOCKI_APPLE_ROT_4;
            default -> LOCKI_APPLE;
        };
    }

    public static void postRegister() {
        ComposterBlock.COMPOSTABLES.put(CANNABIS_SEEDS, 0.3F);
        ComposterBlock.COMPOSTABLES.put(CANNABIS_FLOWER, 0.65F);
        vesselsByEffect.put(RequiemStatusEffects.ATTRITION.value(), ICHOR_VESSEL_ATTRITION);
        vesselsByEffect.put(RequiemStatusEffects.EMANCIPATION.value(), ICHOR_VESSEL_EMANCIPATION);
        vesselsByEffect.put(RequiemStatusEffects.PENANCE.value(), ICHOR_VESSEL_PENANCE);
        vesselsByEffect.put(RequiemStatusEffects.RECLAMATION.value(), ICHOR_VESSEL_RECLAMATION);
        RequiemDispenserBehaviors.registerDispenserBehaviors();
    }

    public static void init() {
        // Registered via RegisterEvent
    }

    public static void onBuildCreativeTab(BuildCreativeModeTabContentsEvent event) {
        List<ItemLike> items = itemsByGroup.get(event.getTabKey());
        if (items != null) {
            for (ItemLike item : items) {
                if (item == HAURES_FLAMING_STONE) {
                    for (ladysnake.requiem.common.locki.HauresFlameType flame : ladysnake.requiem.common.locki.HauresFlameType.values()) {
                        event.accept(HauresFlamingStoneItem.createForFlame(flame, 1));
                    }
                } else {
                    event.accept(item);
                }
            }
        }
    }

    public static void addToGroup(ResourceKey<CreativeModeTab> group, ItemLike item) {
        if (group != null) {
            itemsByGroup.computeIfAbsent(group, g -> new ArrayList<>()).add(item);
        }
    }

    private static <T extends Item> T registerItem(RegisterEvent.RegisterHelper<Item> helper, T item, String name, ResourceKey<CreativeModeTab> group) {
        helper.register(Requiem.id(name), item);
        addToGroup(group, item);
        return item;
    }
}
