package ladysnake.requiem.common.god;

import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.locki.PlayerOrbitingSoulManager;
import ladysnake.requiem.common.locki.SoulColorPalette;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Live GameTest verifying Amon's Past history capture and rewind for:
 * Phenex orbiting/held souls, container inventories, mob health, and mob aggression memory.
 */
@GameTestHolder(Requiem.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AmonPastGameTests {
    private AmonPastGameTests() {}

    @GameTest(template = "derelict_obelisk_1", timeoutTicks = 120)
    public static void pastRewindsSoulsInventoryMobHealthAndAggression(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();

        BlockPos chestRel = new BlockPos(2, 2, 2);
        BlockPos chestAbs = helper.absolutePos(chestRel);
        helper.setBlock(chestRel, Blocks.CHEST);
        ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(chestAbs);
        helper.assertTrue(chest != null, "Expected chest block entity");
        chest.setItem(0, new ItemStack(Items.DIAMOND, 12));

        FakePlayer phenex = FakePlayerFactory.getMinecraft(level);
        phenex.addTag("phenex");
        phenex.setPos(chestAbs.getX() + 1.5, chestAbs.getY(), chestAbs.getZ() + 0.5);
        PlayerOrbitingSoulManager.applySnapshot(server, phenex.getUUID(), null);
        PlayerOrbitingSoulManager.addOrbitingSoul(phenex, null, SoulColorPalette.fromHue(0.2F));

        Zombie zombie = new Zombie(EntityType.ZOMBIE, level);
        zombie.setPos(chestAbs.getX() + 2.5, chestAbs.getY(), chestAbs.getZ() + 2.5);
        level.addFreshEntity(zombie);

        IronGolem golem = new IronGolem(EntityType.IRON_GOLEM, level);
        golem.setPos(chestAbs.getX() + 3.5, chestAbs.getY(), chestAbs.getZ() + 2.5);
        level.addFreshEntity(golem);

        float initialZombieHp = zombie.getHealth();
        float initialGolemHp = golem.getHealth();

        AmonPastHistory history = new AmonPastHistory();
        try {
            // Capture T0 ("calm past")
            history.sample(server);

            // Mutate T1: loot chest, steal/catch another soul, injure & provoke zombie + golem
            chest.setItem(0, ItemStack.EMPTY);
            PlayerOrbitingSoulManager.addOrbitingSoul(phenex, null, SoulColorPalette.fromHue(0.6F));
            PlayerOrbitingSoulManager.catchOrbitingSoul(phenex, phenex, 0);

            zombie.hurt(level.damageSources().playerAttack(phenex), 8.0F);
            zombie.setTarget(phenex);
            zombie.setLastHurtByMob(phenex);

            golem.hurt(level.damageSources().playerAttack(phenex), 15.0F);
            golem.setTarget(phenex);
            golem.setLastHurtByMob(phenex);
            golem.setPersistentAngerTarget(phenex.getUUID());
            golem.setRemainingPersistentAngerTime(400);

            history.sample(server);

            List<AmonPastHistory.Frame> frames = history.usableFrames(server);
            helper.assertTrue(!frames.isEmpty(), "Expected recorded Past frame");
            AmonPastHistory.Frame frame = frames.get(0);

            // Verify frame captured chest inventory change, soul change, mob health & aggression
            var chestLoc = frame.blocks().keySet().stream()
                .filter(loc -> loc.pos().equals(chestAbs))
                .findFirst()
                .orElse(null);
            helper.assertTrue(chestLoc != null, "Expected chest inventory edit in Past frame");

            var chestChange = frame.blocks().get(chestLoc);
            var chestBefore = chestChange.before();
            helper.assertTrue(chestBefore != null && chestBefore.blockEntity() != null,
                "Expected chest BlockEntity NBT saved before looting");

            // Restore chest BlockEntity directly as AmonPastRewind.restoreBlocks does
            chest.clearContent();
            var positioned = chestBefore.blockEntity().copy();
            positioned.putInt("x", chestAbs.getX());
            positioned.putInt("y", chestAbs.getY());
            positioned.putInt("z", chestAbs.getZ());
            chest.loadWithComponents(positioned, level.registryAccess());
            helper.assertTrue(chest.getItem(0).is(Items.DIAMOND) && chest.getItem(0).getCount() == 12,
                "Expected chest diamond stack restored after rewind");

            // Restore Phenex orbiting/held souls
            var soulChange = frame.orbitingSouls().get(phenex.getUUID());
            helper.assertTrue(soulChange != null, "Expected Phenex soul change in Past frame");
            PlayerOrbitingSoulManager.applySnapshot(server, phenex.getUUID(), soulChange.before());
            helper.assertTrue(PlayerOrbitingSoulManager.getOrbitingSouls(phenex).size() == 1
                && !PlayerOrbitingSoulManager.isHoldingSoul(phenex),
                "Expected Phenex orbiting & held souls restored to T0");

            // Restore Zombie & Iron Golem health + aggression memory via AmonPastRewind.restoreEntities
            Map<AmonPastHistory.EntityKey, AmonPastHistory.EntityState> entityTargets = new HashMap<>();
            var zKey = AmonPastHistory.EntityKey.of(zombie);
            var gKey = AmonPastHistory.EntityKey.of(golem);
            helper.assertTrue(frame.entities().containsKey(zKey) && frame.entities().containsKey(gKey),
                "Expected zombie and golem changes in Past frame");
            entityTargets.put(zKey, frame.entities().get(zKey).before());
            entityTargets.put(gKey, frame.entities().get(gKey).before());
            AmonPastRewind.restoreEntitiesForTest(server, entityTargets);

            helper.assertTrue(Math.abs(zombie.getHealth() - initialZombieHp) < 0.01F,
                "Expected zombie health restored to " + initialZombieHp);
            helper.assertTrue(zombie.getTarget() == null && zombie.getLastHurtByMob() == null,
                "Expected zombie aggression memory cleared after rewind");
            helper.assertTrue(Math.abs(golem.getHealth() - initialGolemHp) < 0.01F,
                "Expected iron golem health restored to " + initialGolemHp);
            helper.assertTrue(golem.getTarget() == null && golem.getLastHurtByMob() == null
                && golem.getPersistentAngerTarget() == null && golem.getRemainingPersistentAngerTime() == 0,
                "Expected iron golem target & persistent anger cleared after rewind");
        } finally {
            history.clear(server);
            PlayerOrbitingSoulManager.applySnapshot(server, phenex.getUUID(), null);
            zombie.discard();
            golem.discard();
        }
        helper.succeed();
    }
}
