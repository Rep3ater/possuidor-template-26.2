package ladysnake.requiem.common.locki;

import java.util.function.Consumer;
import ladysnake.requiem.common.block.RequiemBlocks;
import ladysnake.requiem.common.item.RequiemItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.BonemealEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

public final class MarbasCannabisFarming {
    private MarbasCannabisFarming() {}

    public static boolean canFarm(Entity entity) {
        return entity instanceof ServerPlayer player && !(player instanceof FakePlayer)
            && ladysnake.requiem.common.limiter.AbilityLimiters.allows(player, ladysnake.requiem.common.limiter.LimitedAbility.MARBAS_CANNABIS)
            && MarbasAbilitySystem.isMarbas(player);
    }

    public static void showDenial(Player player) {
        if (player instanceof ServerPlayer serverPlayer && !(player instanceof FakePlayer)) {
            serverPlayer.displayClientMessage(Component.translatable("message.requiem.cannabis.marbas_required"), true);
        }
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if ((event.getState().is(RequiemBlocks.CANNABIS) || event.getState().is(RequiemBlocks.WILD_CANNABIS))
            && !canFarm(event.getPlayer())) {
            event.setCanceled(true);
            showDenial(event.getPlayer());
        }
    }

    @SubscribeEvent
    public static void onBonemeal(BonemealEvent event) {
        if (!event.getLevel().isClientSide() && event.getState().is(RequiemBlocks.CANNABIS)
            && !canFarm(event.getPlayer())) {
            event.setCanceled(true);
            showDenial(event.getPlayer());
        }
    }

    @SubscribeEvent
    public static void onBlockDrops(BlockDropsEvent event) {
        if (!canFarm(event.getBreaker()) || !event.getLevel().getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) {
            return;
        }

        if (event.getState().is(RequiemBlocks.CANNABIS)) {
            boolean mature = RequiemBlocks.CANNABIS.isMaxAge(event.getState());
            if (mature) {
                dropMatureHarvest(event.getLevel().random, 2, stack -> addDrop(event, stack));
            } else {
                addDrop(event, new ItemStack(RequiemItems.CANNABIS_SEEDS));
            }
        } else if (event.getState().is(RequiemBlocks.WILD_CANNABIS)) {
            dropMatureHarvest(event.getLevel().random, 1, stack -> addDrop(event, stack));
        } else if (event.getState().is(Blocks.SHORT_GRASS) && event.getLevel().random.nextInt(8) == 0) {
            addDrop(event, new ItemStack(RequiemItems.CANNABIS_SEEDS));
        }
    }

    public static boolean harvestAndReplant(Level level, BlockPos pos, BlockState state, Player player) {
        BlockState replanted = RequiemBlocks.CANNABIS.getStateForAge(0);
        if (level.getBlockState(pos) != state || !level.setBlock(pos, replanted, Block.UPDATE_ALL)) {
            return false;
        }
        if (level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) {
            // One of the two seeds goes back into the farmland.
            dropMatureHarvest(level.random, 1, stack -> Block.popResource(level, pos, stack));
        }
        level.playSound(null, pos, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS, 0.8F, 1.0F);
        level.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(player, replanted));
        return true;
    }

    private static void dropMatureHarvest(RandomSource random, int seeds, Consumer<ItemStack> drop) {
        drop.accept(new ItemStack(RequiemItems.CANNABIS_SEEDS, seeds));
        int flowers = random.nextInt(8) == 0 ? 4 : 2;
        drop.accept(new ItemStack(RequiemItems.CANNABIS_FLOWER, flowers));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPickup(ItemEntityPickupEvent.Pre event) {
        if (isRestrictedHarvest(event.getItemEntity().getItem()) && !canFarm(event.getPlayer())) {
            event.setCanPickup(TriState.FALSE);
        }
    }

    public static boolean isRestrictedHarvest(ItemStack stack) {
        return stack.is(RequiemItems.CANNABIS_SEEDS) || stack.is(RequiemItems.CANNABIS_FLOWER)
            || stack.is(RequiemItems.DRIED_CANNABIS_FLOWER) || stack.is(RequiemItems.CANNABIS_CLAY_JAR);
    }

    private static void addDrop(BlockDropsEvent event, ItemStack stack) {
        BlockPos pos = event.getPos();
        ItemEntity drop = new ItemEntity(event.getLevel(), pos.getX() + 0.5, pos.getY() + 0.25, pos.getZ() + 0.5, stack);
        drop.setDefaultPickUpDelay();
        event.getDrops().add(drop);
    }
}
