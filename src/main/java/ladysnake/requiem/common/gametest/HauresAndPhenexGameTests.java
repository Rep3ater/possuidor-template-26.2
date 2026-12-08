package ladysnake.requiem.common.gametest;

import com.mojang.authlib.GameProfile;
import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.entity.HauresFlamingStoneEntity;
import ladysnake.requiem.common.entity.effect.RequiemStatusEffects;
import ladysnake.requiem.common.item.FilledSoulVesselItem;
import ladysnake.requiem.common.item.HauresFlamingStoneItem;
import ladysnake.requiem.common.item.RequiemItems;
import ladysnake.requiem.common.limiter.LimitedAbility;
import ladysnake.requiem.common.limiter.LimiterSettings;
import ladysnake.requiem.common.locki.HauresAbilitySystem;
import ladysnake.requiem.common.locki.HauresFlameType;
import ladysnake.requiem.common.locki.PhenexAbilitySystem;
import ladysnake.requiem.common.locki.PhenexInventoryRandomizer;
import ladysnake.requiem.compat.PixelgoreCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * Live server GameTests verifying:
 * 1. Haures Duke Cat Skin potion & Prince Varied Dice
 * 2. Phenex Dual-Hand Soul Mixing (2-chunk flee), Bouncing Flaming Stone & Category-Randomized Death Inventory
 * 3. Forging all 10 Phenex Flaming Stones by throwing 1 Filled Soul Vessel into Haures Fire
 * 4. Haures Fire decaying naturally off Netherrack, burning forever on Netherrack, and lighting Obsidian portals
 * 5. Expanded ae8a9925-8936-4627-a7e7-2926f4b780c6 LimiterSettings & parameters
 */
@GameTestHolder(Requiem.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HauresAndPhenexGameTests {
    private HauresAndPhenexGameTests() {}

    @GameTest(template = "derelict_obelisk_1", timeoutTicks = 120)
    public static void hauresCatPotionAndPrinceDiceFlow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        FakePlayer haures = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "HauresTester"));
        FakePlayer victim = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "CatVictim"));
        haures.addTag("Haures");
        haures.addTag("duke");

        double baseHealth = victim.getMaxHealth();
        double baseWidth = victim.getBbWidth();
        double baseHeight = victim.getBbHeight();

        HauresAbilitySystem.applyCatTransformation(haures, victim, 4, 200);
        var catEffect = victim.getEffect(RequiemStatusEffects.CAT_DISGUISE);
        helper.assertTrue(catEffect != null && catEffect.getAmplifier() == 4,
            "Expected CAT_DISGUISE temporary potion effect with tiger variant (amplifier 4)");
        helper.assertTrue(Math.abs(victim.getMaxHealth() - baseHealth) < 1e-4
                && Math.abs(victim.getBbWidth() - baseWidth) < 1e-4
                && Math.abs(victim.getBbHeight() - baseHeight) < 1e-4,
            "Cat transformation must only change vanilla skin without modifying stats or hitbox");

        haures.removeTag("duke");
        haures.addTag("prince");
        haures.removeAllEffects();
        haures.getPersistentData().remove("requiem:haures_dice_cd");
        boolean rolled = HauresAbilitySystem.rollPrinceDice(haures);
        helper.assertTrue(rolled && !haures.getActiveEffects().isEmpty(),
            "Expected Prince Haures dice roll to apply vanilla potion effect(s) to Haures");

        helper.succeed();
    }

    @GameTest(template = "derelict_obelisk_1", timeoutTicks = 120)
    public static void phenexSoulMixFleeAndBouncingStoneFlow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        for (int x = 0; x <= 6; x++) {
            for (int z = 0; z <= 6; z++) {
                helper.setBlock(x, 1, z, Blocks.STONE);
                for (int y = 2; y <= 5; y++) {
                    helper.setBlock(x, y, z, Blocks.AIR);
                }
            }
        }

        FakePlayer phenex = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhenexTester"));
        phenex.addTag("PHENEX");
        BlockPos origin = helper.absolutePos(new BlockPos(3, 2, 3));
        BlockPos isolatedPos = origin.above(80);
        phenex.setPos(isolatedPos.getX() + 0.5, isolatedPos.getY(), isolatedPos.getZ() + 0.5);

        ItemStack golemVessel = FilledSoulVesselItem.forEntityType(EntityType.IRON_GOLEM);
        ItemStack zombieVessel = FilledSoulVesselItem.forEntityType(EntityType.ZOMBIE);
        phenex.setItemInHand(InteractionHand.MAIN_HAND, golemVessel);
        phenex.setItemInHand(InteractionHand.OFF_HAND, zombieVessel);

        Pig clickedPig = EntityType.PIG.create(level);
        Cow bystanderCow = EntityType.COW.create(level);
        helper.assertTrue(clickedPig != null && bystanderCow != null, "Expected test mobs to instantiate");
        clickedPig.setNoAi(true);
        clickedPig.setNoGravity(true);
        clickedPig.setPos(isolatedPos.getX() + 1.5, isolatedPos.getY(), isolatedPos.getZ() + 0.5);
        level.addFreshEntity(clickedPig);

        bystanderCow.setNoAi(true);
        bystanderCow.setNoGravity(true);
        bystanderCow.setPos(isolatedPos.getX() + 14.5, isolatedPos.getY(), isolatedPos.getZ() + 10.5);
        level.addFreshEntity(bystanderCow);

        try {
            boolean mixed = PhenexAbilitySystem.onEntityInteract(phenex, clickedPig);
            helper.assertTrue(mixed, "Expected dual-hand Soul Mixing to consume interaction");
            helper.assertTrue(phenex.getMainHandItem().is(RequiemItems.EMPTY_SOUL_VESSEL)
                    && phenex.getOffhandItem().is(RequiemItems.EMPTY_SOUL_VESSEL),
                "Expected both main-hand and offhand Soul Vessels to empty");
            helper.assertTrue(Math.abs(clickedPig.getMaxHealth() - 10.0F) < 0.5F,
                "Clicked pig should not keep the soul because the mixed soul flees");
            helper.assertTrue(Math.abs(bystanderCow.getAttributeValue(Attributes.MAX_HEALTH) - 120.0D) < 0.5D
                    && Math.abs(bystanderCow.getHealth() - 120.0F) < 0.5F,
                "Expected mixed soul to flee to nearby cow within 2 chunks and set its HP to 100 + 20 = 120");
        } finally {
            clickedPig.discard();
            bystanderCow.discard();
        }
        phenex.setPos(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);

        ItemStack stoneStack = HauresFlamingStoneItem.createForFlame(HauresFlameType.BLUE, 4);
        float firstDmg = PhenexAbilitySystem.selectHauresFlame(phenex, HauresFlameType.BLUE, stoneStack);
        float secondDmg = PhenexAbilitySystem.selectHauresFlame(phenex, HauresFlameType.CARMINE, stoneStack);
        helper.assertTrue(firstDmg > 0.0F && secondDmg > 0.0F, "Expected positive divided Haures flame damages");

        HauresFlamingStoneEntity stone = new HauresFlamingStoneEntity(level, phenex, HauresFlameType.BLUE, secondDmg);
        BlockPos bounceSpot = helper.absolutePos(new BlockPos(3, 3, 3));
        stone.setPos(bounceSpot.getX() + 0.5, bounceSpot.getY() + 0.2, bounceSpot.getZ() + 0.5);
        stone.setDeltaMovement(new Vec3(0.15D, -0.65D, 0.0D));
        level.addFreshEntity(stone);
        for (int t = 0; t < 6 && stone.getBounces() == 0; t++) {
            stone.tick();
        }
        helper.assertTrue(stone.getBounces() >= 1 && stone.getDeltaMovement().y > 0.0D,
            "Expected Haures Flaming Stone to bounce realistically off the stone floor");
        stone.discard();

        phenex.getInventory().clearContent();
        phenex.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        PhenexAbilitySystem.onPhenexDeath(phenex);
        helper.assertTrue(phenex.getInventory().getItem(0).isEmpty(),
            "Expected inventory to clear on death to prevent ground drop duplication");

        FakePlayer rebornClone = FakePlayerFactory.get(level, phenex.getGameProfile());
        rebornClone.addTag("PHENEX");
        PhenexAbilitySystem.onPlayerClone(phenex, rebornClone, true);
        ItemStack restoredSlot0 = rebornClone.getInventory().getItem(0);
        helper.assertTrue(!restoredSlot0.isEmpty()
                && PhenexInventoryRandomizer.categorize(restoredSlot0) == PhenexInventoryRandomizer.ItemCategory.SWORD,
            "Expected slot 0 to be restored as a randomized sword after Phenex's death");

        helper.succeed();
    }

    @GameTest(template = "derelict_obelisk_1", timeoutTicks = 160)
    public static void hauresFireVesselForgingDecayAndObsidianPortalFlow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        for (int x = 0; x <= 6; x++) {
            for (int z = 0; z <= 6; z++) {
                helper.setBlock(x, 1, z, Blocks.STONE);
                for (int y = 2; y <= 7; y++) {
                    helper.setBlock(x, y, z, Blocks.AIR);
                }
            }
        }

        // 1. All 10 Phenex stone variants can be forged by throwing 1 Filled Soul Vessel into Haures Fire
        BlockPos forgePos = helper.absolutePos(new BlockPos(1, 2, 1));
        for (HauresFlameType flame : HauresFlameType.values()) {
            level.setBlock(forgePos, Blocks.AIR.defaultBlockState(), 3);
            boolean placed = PixelgoreCompat.placeHauresFire(level, forgePos, flame, null);
            helper.assertTrue(placed && PixelgoreCompat.isHauresFireBlock(level.getBlockState(forgePos)),
                "Expected pixelgore:haures_fire to place for " + flame.id());

            ItemEntity thrownVessel = new ItemEntity(
                level,
                forgePos.getX() + 0.5,
                forgePos.getY() + 0.1,
                forgePos.getZ() + 0.5,
                FilledSoulVesselItem.forEntityType(EntityType.ZOMBIE)
            );
            level.addFreshEntity(thrownVessel);
            boolean forged = PhenexAbilitySystem.tryForgeFilledVesselInHauresFire(thrownVessel);
            helper.assertTrue(forged
                    && thrownVessel.getItem().is(RequiemItems.HAURES_FLAMING_STONE)
                    && HauresFlamingStoneItem.getFlameType(thrownVessel.getItem()) == flame,
                "Expected 1 Filled Soul Vessel thrown into " + flame.id() + " Haures fire to forge " + flame.id() + " stone");
            thrownVessel.discard();
        }
        level.setBlock(forgePos, Blocks.AIR.defaultBlockState(), 3);

        // 2. Haures Fire extinguishes over time on Stone, but NEVER extinguishes on Netherrack
        BlockPos stoneFirePos = helper.absolutePos(new BlockPos(1, 2, 5));
        helper.setBlock(new BlockPos(1, 1, 5), Blocks.STONE);
        PixelgoreCompat.placeHauresFire(level, stoneFirePos, HauresFlameType.CARMINE, null);

        BlockPos netherrackFirePos = helper.absolutePos(new BlockPos(5, 2, 5));
        helper.setBlock(new BlockPos(5, 1, 5), Blocks.NETHERRACK);
        PixelgoreCompat.placeHauresFire(level, netherrackFirePos, HauresFlameType.BLUE, null);

        GameRules.BooleanValue fireTickRule = level.getGameRules().getRule(GameRules.RULE_DOFIRETICK);
        boolean prevDoFireTick = fireTickRule.get();
        fireTickRule.set(true, level.getServer());
        try {
            for (int i = 0; i < 80; i++) {
                BlockState stStone = level.getBlockState(stoneFirePos);
                if (!stStone.isAir()) {
                    stStone.tick(level, stoneFirePos, level.random);
                }
                BlockState stNetherrack = level.getBlockState(netherrackFirePos);
                if (!stNetherrack.isAir()) {
                    stNetherrack.tick(level, netherrackFirePos, level.random);
                }
            }
        } finally {
            fireTickRule.set(prevDoFireTick, level.getServer());
        }
        helper.assertTrue(level.getBlockState(stoneFirePos).isAir(),
            "Expected Haures fire on ordinary Stone to burn out over time");
        helper.assertTrue(PixelgoreCompat.isHauresFireBlock(level.getBlockState(netherrackFirePos)),
            "Expected Haures fire on Netherrack to keep burning forever");

        // 3. Haures Fire lights a 4x5 Obsidian Nether Portal frame
        // Build Obsidian frame along X=1..4 at Z=3, Y=1..5 (interior X=2..3, Y=2..4)
        for (int x = 1; x <= 4; x++) {
            helper.setBlock(x, 1, 3, Blocks.OBSIDIAN);
            helper.setBlock(x, 5, 3, Blocks.OBSIDIAN);
        }
        for (int y = 2; y <= 4; y++) {
            helper.setBlock(1, y, 3, Blocks.OBSIDIAN);
            helper.setBlock(4, y, 3, Blocks.OBSIDIAN);
            helper.setBlock(2, y, 3, Blocks.AIR);
            helper.setBlock(3, y, 3, Blocks.AIR);
        }
        BlockPos portalInterior = helper.absolutePos(new BlockPos(2, 2, 3));
        PixelgoreCompat.placeHauresFire(level, portalInterior, HauresFlameType.VIOLET, null);
        helper.assertTrue(level.getBlockState(portalInterior).is(Blocks.NETHER_PORTAL),
            "Expected Haures fire placed inside an Obsidian frame to light a Nether Portal");

        // 4. Expanded ae8a9925 LimiterSettings verification
        LimiterSettings settings = LimiterSettings.get(level.getServer());
        helper.assertTrue(LimitedAbility.ALL.size() >= 23 && LimitedAbility.ROLES.size() == 5,
            "Expected expanded LimitedAbility categories and toggles");
        int defaultDist = settings.getRebirthDistanceBlocks();
        settings.stepParam(LimiterSettings.IntParam.REBIRTH_DISTANCE, true);
        helper.assertTrue(settings.getRebirthDistanceBlocks() == defaultDist + 250,
            "Expected stepping REBIRTH_DISTANCE in LimiterSettings to increase by 250 blocks");
        settings.resetDefaults();
        helper.assertTrue(settings.getRebirthDistanceBlocks() == 2000,
            "Expected resetDefaults() to restore 2,000-block rebirth distance");

        helper.succeed();
    }
}
