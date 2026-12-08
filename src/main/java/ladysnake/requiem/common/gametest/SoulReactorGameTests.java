package ladysnake.requiem.common.gametest;

import ladysnake.requiem.Requiem;
import ladysnake.requiem.api.v1.remnant.RemnantComponent;
import ladysnake.requiem.common.block.RequiemBlocks;
import ladysnake.requiem.common.block.SoulReactorBlockEntity;
import ladysnake.requiem.common.entity.HomunculusEntity;
import ladysnake.requiem.common.entity.PhenexSoulEntity;
import ladysnake.requiem.common.entity.RequiemEntities;
import ladysnake.requiem.common.entity.WhipLashEntity;
import ladysnake.requiem.common.locki.MarbasAbilitySystem;
import ladysnake.requiem.common.locki.PhenexAbilitySystem;
import ladysnake.requiem.common.locki.PhenexBrainMinigameManager;
import ladysnake.requiem.common.locki.PlayerOrbitingSoulManager;
import ladysnake.requiem.common.locki.SoulColorPalette;
import ladysnake.requiem.common.locki.SoulReactorSystem;
import ladysnake.requiem.common.locki.SoulReactorTrapManager;
import ladysnake.requiem.common.remnant.RemnantTypes;
import ladysnake.requiem.compat.PixelgoreCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * Live NeoForge GameTest verification for PixelGore Demonic Brain single-soul extraction,
 * orbit-catching into bare hand, Soul Reactor FE generation, and Soul Whip snapping.
 */
@GameTestHolder(Requiem.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulReactorGameTests {
    private SoulReactorGameTests() {}

    @GameTest(template = "derelict_obelisk_1", timeoutTicks = 200)
    public static void demonicBrainAndSoulReactorFlow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        for (int x = 0; x <= 6; x++) {
            for (int z = 0; z <= 6; z++) {
                helper.setBlock(x, 1, z, Blocks.STONE);
                for (int y = 2; y <= 4; y++) {
                    helper.setBlock(x, y, z, Blocks.AIR);
                }
            }
        }

        // 1. PixelGore demon_brain block check
        Block brainBlock = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("pixelgore", "demon_brain"))
            .orElseThrow(() -> new AssertionError("Expected pixelgore:demon_brain block to be registered"));
        BlockPos relBrain = new BlockPos(2, 2, 2);
        BlockPos absBrain = helper.absolutePos(relBrain);
        helper.setBlock(relBrain, brainBlock.defaultBlockState());

        UUID prisonerUuid = UUID.randomUUID();
        PixelgoreCompat.BrainOrigin origin = new PixelgoreCompat.BrainOrigin(prisonerUuid, "Prisoner", true, true);
        PhenexBrainMinigameManager.saveBlockOrigin(level, absBrain, origin);

        FakePlayer phenex = FakePlayerFactory.getMinecraft(level);
        phenex.addTag("phenex");
        phenex.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        phenex.setPos(absBrain.getX() + 0.5, absBrain.getY(), absBrain.getZ() + 1.5);
        helper.assertTrue(PhenexAbilitySystem.hasPhenexTag(phenex), "Expected phenex tag match");

        // 2. Break pixelgore:demon_brain bare-handed opens extraction session
        BlockEvent.BreakEvent breakEvent = new BlockEvent.BreakEvent(level, absBrain, level.getBlockState(absBrain), phenex);
        NeoForge.EVENT_BUS.post(breakEvent);
        helper.assertTrue(breakEvent.isCanceled(), "Expected demonic brain BreakEvent to cancel while minigame runs");
        helper.assertTrue(PhenexBrainMinigameManager.hasActiveSession(phenex), "Expected active minigame session for Phenex");
        PhenexBrainMinigameManager.onPlayerLogout(phenex);
        helper.setBlock(relBrain, Blocks.AIR);

        // 3. Single extracted soul orbits player and can be caught bare-handed (no items!)
        int beforeOrbit = PlayerOrbitingSoulManager.getOrbitingSouls(phenex).size();
        PlayerOrbitingSoulManager.addOrbitingSoul(phenex, origin, SoulColorPalette.fromHue(0.15F));
        helper.assertTrue(PlayerOrbitingSoulManager.getOrbitingSouls(phenex).size() == beforeOrbit + 1,
            "Expected extracted soul to spin in orbit around Phenex");
        boolean caught = PlayerOrbitingSoulManager.catchOrbitingSoul(phenex, phenex, beforeOrbit);
        helper.assertTrue(caught && PlayerOrbitingSoulManager.isHoldingSoul(phenex),
            "Expected punching orbiting soul bare-handed to catch it into hand");

        // 4. Form Soul Reactor [End Rod] [Tinted Glass] [Tinted Glass] [End Rod] using held soul
        helper.setBlock(1, 2, 2, Blocks.END_ROD);
        helper.setBlock(2, 2, 2, Blocks.TINTED_GLASS);
        helper.setBlock(3, 2, 2, Blocks.TINTED_GLASS);
        helper.setBlock(4, 2, 2, Blocks.END_ROD);

        BlockPos absGlass = helper.absolutePos(new BlockPos(2, 2, 2));
        boolean formed = SoulReactorSystem.onRightClickBlock(phenex, ItemStack.EMPTY, absGlass, Direction.UP, false);
        helper.assertTrue(formed && !PlayerOrbitingSoulManager.isHoldingSoul(phenex),
            "Expected Soul Reactor multiblock to form and consume hand-held soul");
        helper.assertBlockPresent(RequiemBlocks.SOUL_REACTOR, 2, 2, 2);
        helper.assertBlockPresent(RequiemBlocks.SOUL_REACTOR, 3, 2, 2);

        IEnergyStorage glassCap = level.getCapability(Capabilities.EnergyStorage.BLOCK, absGlass, Direction.NORTH);
        IEnergyStorage rodCap = level.getCapability(Capabilities.EnergyStorage.BLOCK, helper.absolutePos(new BlockPos(1, 2, 2)), Direction.WEST);
        helper.assertTrue(glassCap != null && rodCap != null, "Expected FE energy capability on glass and end rod");

        // 5. Whip snap on Soul Reactor and Homunculus
        WhipLashEntity reactorLash = new WhipLashEntity(level, phenex);
        reactorLash.setPos(absGlass.getX() + 0.5, absGlass.getY() + 0.5, absGlass.getZ() + 0.5);
        level.addFreshEntity(reactorLash);
        reactorLash.snapAndRetract(phenex);

        HomunculusEntity homunculus = new HomunculusEntity(RequiemEntities.HOMUNCULUS, level);
        BlockPos absHom = helper.absolutePos(new BlockPos(3, 2, 4));
        homunculus.setPos(absHom.getX() + 0.5, absHom.getY(), absHom.getZ() + 0.5);
        level.addFreshEntity(homunculus);
        WhipLashEntity homLash = new WhipLashEntity(level, phenex);
        homLash.setPos(homunculus.getX(), homunculus.getY() + 0.8D, homunculus.getZ());
        level.addFreshEntity(homLash);
        homLash.snapAndRetract(phenex);
        helper.assertTrue(homunculus.hasEffect(MobEffects.MOVEMENT_SPEED)
            && homunculus.getPersistentData().getLong(MarbasAbilitySystem.WHIP_FRENZY_UNTIL) > level.getGameTime(),
            "Expected Soul Whip snap to boost Homunculus work/movement speed");

        // 6. Verify FE generation & Release escape
        helper.runAfterDelay(20, () -> {
            SoulReactorBlockEntity be = helper.getBlockEntity(new BlockPos(2, 2, 2));
            helper.assertTrue(be != null && be.getEnergyStored() > 0 && be.getTotalAgitation() > 0.5F,
                "Expected whipped Soul Reactor to maintain high agitation and generate positive FE");

            SoulReactorTrapManager.trapPlayer(level, absGlass, phenex.getUUID(), phenex.getGameProfile().getName());
            helper.assertTrue(SoulReactorTrapManager.isTrapped(phenex), "Expected player trapped in reactor");
            SoulReactorTrapManager.releasePlayer(phenex, true);
            helper.assertTrue(!SoulReactorTrapManager.isTrapped(phenex)
                && RemnantComponent.get(phenex).getRemnantType() == RemnantTypes.MORTAL,
                "Expected released player to return to human form");
            PhenexBrainMinigameManager.takeBlockOrigin(level, absBrain);
            helper.succeed();
        });
    }

    @GameTest(template = "derelict_obelisk_1", timeoutTicks = 120)
    public static void phenexSoulAttacksAndSnapshots(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        FakePlayer phenex = FakePlayerFactory.getMinecraft(level);
        phenex.addTag("phenex");
        phenex.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        BlockPos absCenter = helper.absolutePos(new BlockPos(3, 2, 3));
        phenex.setPos(absCenter.getX() + 0.5, absCenter.getY(), absCenter.getZ() + 0.5);

        PlayerOrbitingSoulManager.applySnapshot(level.getServer(), phenex.getUUID(), null);
        PlayerOrbitingSoulManager.addOrbitingSoul(phenex, null, SoulColorPalette.fromHue(0.1F));
        PlayerOrbitingSoulManager.addOrbitingSoul(phenex, null, SoulColorPalette.fromHue(0.3F));
        PlayerOrbitingSoulManager.addOrbitingSoul(phenex, null, SoulColorPalette.fromHue(0.5F));
        PlayerOrbitingSoulManager.addOrbitingSoul(phenex, null, SoulColorPalette.fromHue(0.7F));
        PlayerOrbitingSoulManager.addOrbitingSoul(phenex, null, SoulColorPalette.fromHue(0.85F));
        PlayerOrbitingSoulManager.addOrbitingSoul(phenex, null, SoulColorPalette.fromHue(0.95F));
        var beforeSnapshot = PlayerOrbitingSoulManager.capturePlayerSnapshot(phenex);
        helper.assertTrue(beforeSnapshot.orbiting().size() == 6, "Expected 6 orbiting souls in snapshot");

        // 1. Soul Rend melee slam
        Zombie dummy = new Zombie(EntityType.ZOMBIE, level);
        dummy.setPos(absCenter.getX() + 1.5, absCenter.getY(), absCenter.getZ() + 0.5);
        level.addFreshEntity(dummy);
        float zombieHpBefore = dummy.getHealth();
        helper.assertTrue(PlayerOrbitingSoulManager.catchOrbitingSoul(phenex, phenex, 0), "Expected catch to succeed");
        helper.assertTrue(PhenexAbilitySystem.onBareHandSoulAttack(phenex, dummy), "Expected Soul Rend melee slam");
        helper.assertTrue(dummy.getHealth() < zombieHpBefore && !PlayerOrbitingSoulManager.isHoldingSoul(phenex),
            "Expected Soul Rend to damage target and consume held soul");
        helper.assertTrue(!dummy.getTags().contains("combat") && !phenex.getTags().contains("combat"),
            "Expected Soul Rend not to enable Pixelgore combat mode");
        dummy.discard();

        // 2. Soul Comet launch (standing right-click)
        helper.assertTrue(PlayerOrbitingSoulManager.catchOrbitingSoul(phenex, phenex, 0), "Expected second catch to succeed");
        helper.assertTrue(PhenexAbilitySystem.onBareHandRightClick(phenex, false), "Expected Soul Comet launch");
        helper.assertTrue(!PlayerOrbitingSoulManager.isHoldingSoul(phenex), "Expected held soul consumed");
        helper.assertTrue(!level.getEntitiesOfClass(PhenexSoulEntity.class, phenex.getBoundingBox().inflate(8.0D)).isEmpty(),
            "Expected PhenexSoulEntity comet spawned");

        // 2b. Soul Vortex (sneak + right-click with held soul)
        helper.assertTrue(PlayerOrbitingSoulManager.catchOrbitingSoul(phenex, phenex, 0), "Expected catch for vortex");
        phenex.getPersistentData().remove("requiem:phenex_soul_attack_tick");
        helper.assertTrue(PhenexAbilitySystem.onBareHandRightClick(phenex, true), "Expected Soul Vortex launch");
        helper.assertTrue(!PlayerOrbitingSoulManager.isHoldingSoul(phenex), "Expected vortex to consume held soul");

        // 2c. Soul Whip Soul Lash on living target consuming 1 orbiting soul
        phenex.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ladysnake.requiem.common.item.RequiemItems.SOUL_WHIP));
        Zombie lashTarget = new Zombie(EntityType.ZOMBIE, level);
        lashTarget.setPos(absCenter.getX() + 2.5, absCenter.getY(), absCenter.getZ() + 0.5);
        level.addFreshEntity(lashTarget);
        float lashHpBefore = lashTarget.getHealth();
        WhipLashEntity soulLash = new WhipLashEntity(level, phenex);
        soulLash.setPos(lashTarget.getX(), lashTarget.getY() + 0.8D, lashTarget.getZ());
        level.addFreshEntity(soulLash);
        soulLash.setDeltaMovement(0.0, 0.0, 0.0);
        soulLash.tick();
        soulLash.snapAndRetract(phenex);
        helper.assertTrue(lashTarget.getHealth() < lashHpBefore, "Expected Soul Whip Soul Lash to damage target");
        helper.assertTrue(!lashTarget.getTags().contains("combat") && !phenex.getTags().contains("combat"),
            "Expected Soul Whip Soul Lash not to enable Pixelgore combat mode");
        lashTarget.discard();

        // 2d. Non-Phenex Soul Whip cast/snap and melee strike also deal damage
        phenex.removeTag("phenex");
        Zombie nonPhenexTarget = new Zombie(EntityType.ZOMBIE, level);
        nonPhenexTarget.setPos(absCenter.getX() + 2.5, absCenter.getY(), absCenter.getZ() + 0.5);
        level.addFreshEntity(nonPhenexTarget);
        float basicHpBefore = nonPhenexTarget.getHealth();
        WhipLashEntity basicLash = new WhipLashEntity(level, phenex);
        basicLash.setPos(nonPhenexTarget.getX(), nonPhenexTarget.getY() + 0.8D, nonPhenexTarget.getZ());
        level.addFreshEntity(basicLash);
        basicLash.setDeltaMovement(0.0, 0.0, 0.0);
        basicLash.tick();
        float afterLatchHp = nonPhenexTarget.getHealth();
        helper.assertTrue(afterLatchHp < basicHpBefore, "Expected non-Phenex Soul Whip latch to deal stinging damage");
        basicLash.snapAndRetract(phenex);
        helper.assertTrue(nonPhenexTarget.getHealth() < afterLatchHp, "Expected non-Phenex Soul Whip snap to deal additional damage");
        nonPhenexTarget.discard();
        phenex.addTag("phenex");
        phenex.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

        // 3. Soul Constellation Barrage (sneak + right-click with remaining orbiting souls)
        phenex.getPersistentData().remove("requiem:phenex_soul_attack_tick");
        helper.assertTrue(PhenexAbilitySystem.onBareHandRightClick(phenex, true), "Expected Soul Barrage launch");
        helper.assertTrue(PlayerOrbitingSoulManager.getOrbitingSouls(phenex).isEmpty(), "Expected orbiting souls launched");

        // 4. Restore snapshot (simulating Amon Past rewind)
        PlayerOrbitingSoulManager.applySnapshot(level.getServer(), phenex.getUUID(), beforeSnapshot);
        helper.assertTrue(PlayerOrbitingSoulManager.getOrbitingSouls(phenex).size() == 6,
            "Expected Amon snapshot restore to bring back all 6 orbiting souls");
        PlayerOrbitingSoulManager.applySnapshot(level.getServer(), phenex.getUUID(), null);
        helper.succeed();
    }
}
