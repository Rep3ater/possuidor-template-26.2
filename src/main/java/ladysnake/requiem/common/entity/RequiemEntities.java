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
package ladysnake.requiem.common.entity;

import baritone.api.fakeplayer.FakePlayers;
import ladysnake.requiem.common.ghost.ParmenidesProjectionEntity;
import com.google.common.collect.ImmutableMap;
import ladysnake.requiem.Requiem;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.player.Player;

public final class RequiemEntities {

    public static final EntityType<ObeliskSoulEntity> OBELISK_SOUL = EntityType.Builder.<ObeliskSoulEntity>of(ObeliskSoulEntity::new, MobCategory.MISC)
        .sized(0.25f, 0.25f)
        .clientTrackingRange(4)
        .updateInterval(10)
        .build(Requiem.id("obelisk_soul").toString());

    public static final EntityType<ReleasedSoulEntity> RELEASED_SOUL = EntityType.Builder.<ReleasedSoulEntity>of(ReleasedSoulEntity::new, MobCategory.MISC)
        .sized(0.25f, 0.25f)
        .clientTrackingRange(4)
        .updateInterval(10)
        .build(Requiem.id("released_soul").toString());

    public static final EntityType<CuredVillagerEntity> CURED_VILLAGER = EntityType.Builder.<CuredVillagerEntity>of(CuredVillagerEntity::new, MobCategory.MISC)
        .sized(0.6f, 1.95f)
        .clientTrackingRange(10)
        .updateInterval(3)
        .build(Requiem.id("cured_villager").toString());

    public static final EntityType<Piglin> CURED_PIGLIN = EntityType.Builder.<Piglin>of((entityType, level) -> {
            Piglin ret = new Piglin(entityType, level);
            ret.setImmuneToZombification(true);
            return ret;
        }, MobCategory.MONSTER)
        .sized(0.6f, 1.95f)
        .clientTrackingRange(8)
        .updateInterval(3)
        .build(Requiem.id("cured_piglin").toString());

    public static final EntityType<PiglinBrute> CURED_PIGLIN_BRUTE = EntityType.Builder.<PiglinBrute>of((entityType, level) -> {
            PiglinBrute ret = new PiglinBrute(entityType, level);
            ret.setImmuneToZombification(true);
            return ret;
        }, MobCategory.MONSTER)
        .sized(0.6f, 1.95f)
        .clientTrackingRange(8)
        .updateInterval(3)
        .build(Requiem.id("cured_piglin_brute").toString());

    public static final ImmutableMap<EntityType<? extends Mob>, EntityType<? extends Mob>> CURED_PIGLIN_VARIANTS =
        ImmutableMap.of(EntityType.PIGLIN, CURED_PIGLIN, EntityType.PIGLIN_BRUTE, CURED_PIGLIN_BRUTE);

    public static final EntityType<PlayerShellEntity> PLAYER_SHELL = EntityType.Builder.<PlayerShellEntity>of(FakePlayers.entityFactory(PlayerShellEntity::new), MobCategory.MISC)
        .sized(0.6f, 1.8f)
        .clientTrackingRange(8)
        .updateInterval(1)
        .noSummon()
        .build(Requiem.id("player_shell").toString());

    public static final EntityType<ParmenidesProjectionEntity> PARMENIDES_PROJECTION = EntityType.Builder.<ParmenidesProjectionEntity>of(
            FakePlayers.entityFactory(ParmenidesProjectionEntity::new), MobCategory.MISC)
        .sized(0.6f, 1.8f)
        .clientTrackingRange(8)
        .updateInterval(1)
        .noSummon()
        .build(Requiem.id("parmenides_projection").toString());

    public static final EntityType<SmokeWraithEntity> SMOKE_WRAITH = EntityType.Builder
        .<SmokeWraithEntity>of(SmokeWraithEntity::new, MobCategory.MONSTER)
        .sized(0.45F, 0.9F).clientTrackingRange(8).noSave().noSummon()
        .build(Requiem.id("smoke_wraith").toString());

    public static final EntityType<MorticianEntity> MORTICIAN = EntityType.Builder.<MorticianEntity>of(MorticianEntity::new, MobCategory.CREATURE)
        .sized(0.6f, 1.95f)
        .build(Requiem.id("mortician").toString());

    public static final EntityType<ladysnake.requiem.common.construct.entity.RoboticConstructEntity> ROBOTIC_CONSTRUCT = EntityType.Builder.<ladysnake.requiem.common.construct.entity.RoboticConstructEntity>of(ladysnake.requiem.common.construct.entity.RoboticConstructEntity::new, MobCategory.MISC)
        .sized(1.2f, 2.2f)
        .clientTrackingRange(10)
        .updateInterval(2)
        .build(Requiem.id("robotic_construct").toString());

    // Homunculi are created through Marbas' cauldron and stored-body mechanics. MISC keeps
    // the entity out of vanilla's natural creature spawning pools without blocking those paths.
    public static final EntityType<HomunculusEntity> HOMUNCULUS = EntityType.Builder.<HomunculusEntity>of(HomunculusEntity::new, MobCategory.MISC)
        .sized(0.6f, 1.8f).clientTrackingRange(8).updateInterval(3)
        .build(Requiem.id("homunculus").toString());

    public static final EntityType<ImmortalHomunculusEntity> IMMORTAL_HOMUNCULUS = EntityType.Builder.<ImmortalHomunculusEntity>of(ImmortalHomunculusEntity::new, MobCategory.MONSTER)
        .sized(0.7f, 2.05f).clientTrackingRange(8).updateInterval(2)
        .build(Requiem.id("immortal_homunculus").toString());

    public static final EntityType<WhipLashEntity> WHIP_LASH = EntityType.Builder.<WhipLashEntity>of(WhipLashEntity::new, MobCategory.MISC)
        .sized(0.3f, 0.3f).clientTrackingRange(8).updateInterval(1).noSave().noSummon()
        .build(Requiem.id("whip_lash").toString());

    public static final EntityType<PhenexSoulEntity> PHENEX_SOUL = EntityType.Builder.<PhenexSoulEntity>of(PhenexSoulEntity::new, MobCategory.MISC)
        .sized(0.45f, 0.45f).clientTrackingRange(10).updateInterval(1).noSave().noSummon()
        .build(Requiem.id("phenex_soul").toString());

    public static final EntityType<HauresFlamingStoneEntity> HAURES_FLAMING_STONE = EntityType.Builder
            .<HauresFlamingStoneEntity>of(HauresFlamingStoneEntity::new, MobCategory.MISC)
            .sized(0.32f, 0.32f).clientTrackingRange(8).updateInterval(2).fireImmune()
            .build(Requiem.id("haures_flaming_stone").toString());

    public static void register(RegisterEvent.RegisterHelper<EntityType<?>> helper) {
        helper.register(Requiem.id("player_shell"), PLAYER_SHELL);
        helper.register(Requiem.id("parmenides_projection"), PARMENIDES_PROJECTION);
        helper.register(Requiem.id("obelisk_soul"), OBELISK_SOUL);
        helper.register(Requiem.id("released_soul"), RELEASED_SOUL);
        helper.register(Requiem.id("cured_villager"), CURED_VILLAGER);
        helper.register(Requiem.id("cured_piglin"), CURED_PIGLIN);
        helper.register(Requiem.id("cured_piglin_brute"), CURED_PIGLIN_BRUTE);
        helper.register(Requiem.id("mortician"), MORTICIAN);
        helper.register(Requiem.id("smoke_wraith"), SMOKE_WRAITH);
        helper.register(Requiem.id("robotic_construct"), ROBOTIC_CONSTRUCT);
        helper.register(Requiem.id("homunculus"), HOMUNCULUS);
        helper.register(Requiem.id("immortal_homunculus"), IMMORTAL_HOMUNCULUS);
        helper.register(Requiem.id("whip_lash"), WHIP_LASH);
        helper.register(Requiem.id("phenex_soul"), PHENEX_SOUL);
        helper.register(Requiem.id("haures_flaming_stone"), HAURES_FLAMING_STONE);
    }

    public static void postRegister() {
        MorticianSpawner.init();
    }

    public static void init() {
        // Registered via RegisterEvent
    }
}
