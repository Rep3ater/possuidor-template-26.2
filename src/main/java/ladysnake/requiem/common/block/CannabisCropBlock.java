package ladysnake.requiem.common.block;

import com.mojang.serialization.MapCodec;
import ladysnake.requiem.common.item.RequiemItems;
import ladysnake.requiem.common.locki.MarbasCannabisFarming;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class CannabisCropBlock extends CropBlock {
    private static final MapCodec<CannabisCropBlock> CODEC = simpleCodec(CannabisCropBlock::new);

    public CannabisCropBlock(Properties properties) {
        super(properties);
    }

    @Override
    public MapCodec<CannabisCropBlock> codec() {
        return CODEC;
    }

    @Override
    protected ItemLike getBaseSeedId() {
        return RequiemItems.CANNABIS_SEEDS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!isMaxAge(state) || !player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!MarbasCannabisFarming.canFarm(player)) {
            MarbasCannabisFarming.showDenial(player);
            return InteractionResult.FAIL;
        }
        if (!player.getAbilities().mayBuild || !player.mayInteract(level, pos)) {
            return InteractionResult.FAIL;
        }
        return MarbasCannabisFarming.harvestAndReplant(level, pos, state, player)
            ? InteractionResult.CONSUME : InteractionResult.PASS;
    }
}
