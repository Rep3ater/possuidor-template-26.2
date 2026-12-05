package ladysnake.requiem.mixin.common;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import ladysnake.requiem.common.god.AmonPastRewind;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class AmonPastChunkMixin {
    @Shadow
    public abstract Level getLevel();

    @Inject(method = "setBlockState", at = @At("HEAD"))
    private void requiem$recordPastBlock(BlockPos pos, BlockState next, boolean moving, CallbackInfoReturnable<BlockState> cir) {
        if (getLevel() instanceof ServerLevel level) {
            AmonPastRewind.beforeBlockEdit(level, (LevelChunk) (Object) this, pos, next);
        }
    }

    @WrapWithCondition(method = "setBlockState", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/state/BlockState;onRemove(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)V"))
    private boolean requiem$skipPastBlockRemovalEffects(BlockState old, Level level, BlockPos pos, BlockState next, boolean moving) {
        return !(level instanceof ServerLevel serverLevel && AmonPastRewind.isRestoringBlocks(serverLevel));
    }

    @WrapWithCondition(method = "setBlockState", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/state/BlockState;onPlace(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)V"))
    private boolean requiem$skipPastBlockPlacementEffects(BlockState next, Level level, BlockPos pos, BlockState old, boolean moving) {
        return !(level instanceof ServerLevel serverLevel && AmonPastRewind.isRestoringBlocks(serverLevel));
    }
}
