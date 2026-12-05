package ladysnake.requiem.common.god;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

/** Deterministic blessed-ground circle geometry and block checks shared by server and client. */
public final class GodBlessedGroundHelper {
    public static final double MIN_RADIUS = GodBlessedMath.MIN_RADIUS;
    public static final double MAX_RADIUS = GodBlessedMath.MAX_RADIUS;

    private GodBlessedGroundHelper() { }

    public static double clampRadius(double reach) {
        return GodBlessedMath.clampRadius(reach);
    }

    public static double getReachRadius(Player player) {
        return GodBlessedMath.clampRadius(player.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE));
    }

    public static boolean isInsideCircle(int centerX, int centerZ, int blockX, int blockZ, double radius) {
        return GodBlessedMath.isInsideCircle(centerX, centerZ, blockX, blockZ, radius);
    }

    public static int minY(double godY, double radius, int levelMinY) {
        return GodBlessedMath.minY(godY, radius, levelMinY);
    }

    public static int maxY(double godY, int levelMaxY) {
        return GodBlessedMath.maxY(godY, levelMaxY);
    }

    public static float radialGradientT(int centerX, int centerZ, int blockX, int blockZ, double radius) {
        return GodBlessedMath.radialGradientT(centerX, centerZ, blockX, blockZ, radius);
    }

    public static boolean isBlessableBlock(BlockGetter level, BlockPos pos, BlockState state) {
        return !state.isAir()
            && state.getFluidState().isEmpty()
            && state.getRenderShape() == RenderShape.MODEL
            && !state.getShape(level, pos).isEmpty();
    }

    public static boolean isExposed(BlockGetter level, BlockPos pos) {
        BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
        for (Direction dir : Direction.values()) {
            neighbor.setWithOffset(pos, dir);
            if (!level.getBlockState(neighbor).isSolidRender(level, neighbor)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isBlockBlessedByPlayer(Player god, double radius, BlockGetter level, BlockPos pos, BlockState state) {
        if (god == null || god.isShiftKeyDown()) {
            return false;
        }
        if (!isBlessableBlock(level, pos, state)) {
            return false;
        }
        double clampedRadius = clampRadius(radius);
        if (!isInsideCircle(god.getBlockX(), god.getBlockZ(), pos.getX(), pos.getZ(), clampedRadius)) {
            return false;
        }
        int minY = minY(god.getY(), clampedRadius, god.level().getMinBuildHeight());
        int maxY = maxY(god.getY(), god.level().getMaxBuildHeight());
        if (pos.getY() < minY || pos.getY() > maxY) {
            return false;
        }
        return isExposed(level, pos);
    }
}
