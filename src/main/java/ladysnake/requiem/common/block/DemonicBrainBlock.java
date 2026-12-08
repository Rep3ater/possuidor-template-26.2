package ladysnake.requiem.common.block;

import ladysnake.requiem.common.locki.PhenexAbilitySystem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Placed Demonic Brain node. Breaking it with a bare hand as Phenex launches the Reverse Pac-Man
 * maze extraction minigame; otherwise it drops the underlying Demonic Brain item intact.
 */
public class DemonicBrainBlock extends Block implements EntityBlock {
    private static final VoxelShape SHAPE = Block.box(4.0D, 0.0D, 4.0D, 12.0D, 7.0D, 12.0D);

    public DemonicBrainBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DemonicBrainBlockEntity(pos, state);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof DemonicBrainBlockEntity brainBe) {
            brainBe.copyFromStack(stack);
        }
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        // Give Phenex with an empty hand a responsive ~0.6s break time so starting extraction feels snappy.
        if (PhenexAbilitySystem.hasPhenexTag(player) && player.getMainHandItem().isEmpty()) {
            return 1.0F / 12.0F;
        }
        return super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide()
                && level.getBlockEntity(pos) instanceof DemonicBrainBlockEntity brainBe) {
            if (!brainBe.isActiveMinigame()) {
                ItemStack drop = brainBe.toBrainDropStack();
                Containers.dropItemStack(level, pos.getX() + 0.5D, pos.getY() + 0.25D, pos.getZ() + 0.5D, drop);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
