package ladysnake.requiem.common.block;

import ladysnake.requiem.common.locki.PhenexAbilitySystem;
import ladysnake.requiem.common.locki.PlayerOrbitingSoulManager;
import ladysnake.requiem.common.locki.SoulReactorSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Translucent Tinted-Glass chamber block of an active Soul Reactor.
 */
public class SoulReactorBlock extends TransparentBlock implements EntityBlock {
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    public static final BooleanProperty PRIMARY = BooleanProperty.create("primary");

    public SoulReactorBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
            .setValue(AXIS, Direction.Axis.X)
            .setValue(PRIMARY, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, PRIMARY);
    }

    public static Direction positiveDirection(Direction.Axis axis) {
        return axis == Direction.Axis.Z ? Direction.SOUTH : Direction.EAST;
    }

    public static Direction negativeDirection(Direction.Axis axis) {
        return axis == Direction.Axis.Z ? Direction.NORTH : Direction.WEST;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return false;
    }

    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return level.getMaxLightLevel();
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SoulReactorBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (type != RequiemBlockEntities.SOUL_REACTOR || !state.getValue(PRIMARY)) {
            return null;
        }
        if (level.isClientSide()) {
            return (lvl, p, st, be) -> {
                if (be instanceof SoulReactorBlockEntity reactorBe) {
                    SoulReactorBlockEntity.tickClient(lvl, p, st, reactorBe);
                }
            };
        }
        return (lvl, p, st, be) -> {
            if (be instanceof SoulReactorBlockEntity reactorBe) {
                SoulReactorBlockEntity.tickServer(lvl, p, st, reactorBe);
            }
        };
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
            return ItemInteractionResult.SUCCESS;
        }
        if (!(level.getBlockEntity(pos) instanceof SoulReactorBlockEntity be)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        SoulReactorBlockEntity primary = be.getPrimary();
        if (primary == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        if (PhenexAbilitySystem.hasPhenexTag(serverPlayer) && SoulReactorSystem.isAgitationItem(stack)) {
            primary.addPhenexAgitation(1.15F, 20 * 25);
            if (!serverPlayer.getAbilities().instabuild && !SoulReactorSystem.isReusableIgniter(stack)) {
                stack.shrink(1);
            }
            serverPlayer.sendSystemMessage(Component.literal(String.format(
                "§6Soul Reactor agitated! Speed boost active (Agitation: %.1fx, Output: %d FE/t).",
                1.0F + primary.getTotalAgitation(), primary.getLastFePerTick())));
            return ItemInteractionResult.CONSUME;
        }

        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof SoulReactorBlockEntity be) {
            SoulReactorBlockEntity primary = be.getPrimary();
            if (primary != null) {
                PlayerOrbitingSoulManager.OrbitingSoul held = PlayerOrbitingSoulManager.getHeldSoul(serverPlayer);
                if (held != null) {
                    if (primary.addSoul(held.origin(), held.tintRgb())) {
                        PlayerOrbitingSoulManager.consumeHeldSoul(serverPlayer);
                        serverPlayer.sendSystemMessage(Component.literal("§bSoul bound into the Soul Reactor ("
                            + primary.getSouls().size() + "/" + SoulReactorBlockEntity.MAX_SOULS + ")."));
                    } else {
                        serverPlayer.sendSystemMessage(Component.literal("§cThis Soul Reactor is at full capacity."));
                    }
                    return InteractionResult.SUCCESS;
                }
                serverPlayer.sendSystemMessage(Component.literal(String.format(
                    "§bSoul Reactor §7| Souls: §f%d/%d §7| Agitation: §e%.2f §7| Output: §a%d FE/t §7| Buffer: §f%d/%d FE%s",
                    primary.getSouls().size(),
                    SoulReactorBlockEntity.MAX_SOULS,
                    primary.getTotalAgitation(),
                    primary.getLastFePerTick(),
                    primary.getEnergyStored(),
                    SoulReactorBlockEntity.ENERGY_CAPACITY,
                    primary.isStructureComplete() ? "" : " §c[Missing End Rod]"
                )));
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel serverLevel) {
            if (level.getBlockEntity(pos) instanceof SoulReactorBlockEntity be) {
                be.dropAllSoulsAndRelease();
            }
            Direction partnerDir = state.getValue(PRIMARY)
                ? positiveDirection(state.getValue(AXIS))
                : negativeDirection(state.getValue(AXIS));
            BlockPos partnerPos = pos.relative(partnerDir);
            if (level.getBlockState(partnerPos).is(this)) {
                // Revert partner glass cleanly without re-dropping souls.
                level.setBlock(partnerPos, Blocks.TINTED_GLASS.defaultBlockState(), 3);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
