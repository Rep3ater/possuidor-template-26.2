package ladysnake.requiem.common.locki;

import ladysnake.requiem.common.block.DemonicBrainBlockEntity;
import ladysnake.requiem.common.block.RequiemBlockEntities;
import ladysnake.requiem.common.block.RequiemBlocks;
import ladysnake.requiem.common.block.SoulReactorBlock;
import ladysnake.requiem.common.block.SoulReactorBlockEntity;
import ladysnake.requiem.compat.PixelgoreCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Coordinates Demonic Brain fallback placement, Soul Reactor multiblock formation/interaction
 * with hand-caught souls, FE capability exposure, Phenex agitation, and orbiting soul sync.
 */
public final class SoulReactorSystem {
    public record ReactorLayout(Direction.Axis axis, BlockPos negRod, BlockPos primaryGlass, BlockPos secondaryGlass, BlockPos posRod) {}

    private SoulReactorSystem() {}

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
            Capabilities.EnergyStorage.BLOCK,
            RequiemBlockEntities.SOUL_REACTOR,
            (be, side) -> be.getEnergyStorage()
        );
        event.registerBlock(
            Capabilities.EnergyStorage.BLOCK,
            (level, pos, state, blockEntity, side) -> {
                SoulReactorBlockEntity primary = findReactorForEndRod(level, pos);
                return primary != null ? primary.getEnergyStorage() : null;
            },
            Blocks.END_ROD
        );
    }

    public static @Nullable SoulReactorBlockEntity findReactorForEndRod(Level level, BlockPos rodPos) {
        if (level == null) return null;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos adjacent = rodPos.relative(dir);
            BlockState adjState = level.getBlockState(adjacent);
            if (adjState.is(RequiemBlocks.SOUL_REACTOR) && adjState.getValue(SoulReactorBlock.AXIS) == dir.getAxis()) {
                if (level.getBlockEntity(adjacent) instanceof SoulReactorBlockEntity be) {
                    return be.getPrimary();
                }
            }
        }
        return null;
    }

    public static boolean isPartOfReactor(BlockPos pos, BlockPos... parts) {
        for (BlockPos part : parts) {
            if (part.equals(pos)) return true;
        }
        return false;
    }

    public static boolean isAgitationItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return stack.is(Items.FIRE_CHARGE)
            || stack.is(Items.FLINT_AND_STEEL)
            || stack.is(Items.BLAZE_ROD)
            || stack.is(Items.BLAZE_POWDER)
            || stack.is(Items.LAVA_BUCKET)
            || stack.is(Items.MAGMA_CREAM)
            || stack.is(Items.CAMPFIRE)
            || stack.is(Items.SOUL_CAMPFIRE)
            || stack.is(Items.MAGMA_BLOCK)
            || stack.is(Items.TORCH)
            || stack.is(Items.SOUL_TORCH)
            || PixelgoreCompat.isSulfurItem(stack);
    }

    public static boolean isReusableIgniter(ItemStack stack) {
        return stack != null && (stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.LAVA_BUCKET));
    }

    /** Finds a valid unformed [End Rod] [Tinted Glass] [Tinted Glass] [End Rod] layout passing through pos. */
    public static @Nullable ReactorLayout matchUnformedReactor(Level level, BlockPos clickedPos) {
        for (Direction.Axis axis : new Direction.Axis[]{Direction.Axis.X, Direction.Axis.Z}) {
            Direction posDir = SoulReactorBlock.positiveDirection(axis);
            Direction negDir = SoulReactorBlock.negativeDirection(axis);
            BlockPos[] candidatePrimaries = {
                clickedPos,
                clickedPos.relative(negDir),
                clickedPos.relative(posDir),
                clickedPos.relative(negDir, 2)
            };
            for (BlockPos primary : candidatePrimaries) {
                BlockPos negRod = primary.relative(negDir);
                BlockPos secondary = primary.relative(posDir);
                BlockPos posRod = secondary.relative(posDir);
                if (level.getBlockState(negRod).is(Blocks.END_ROD)
                        && level.getBlockState(posRod).is(Blocks.END_ROD)
                        && PixelgoreCompat.isTintedGlassBlock(level.getBlockState(primary))
                        && PixelgoreCompat.isTintedGlassBlock(level.getBlockState(secondary))) {
                    return new ReactorLayout(axis, negRod, primary, secondary, posRod);
                }
            }
        }
        return null;
    }

    /** Handles Demonic Brain fallback placement and bare-handed held-soul insertion into Soul Reactors. */
    public static boolean onRightClickBlock(ServerPlayer player, ItemStack stack, BlockPos pos, Direction face, boolean shift) {
        if (!(player.level() instanceof ServerLevel level)) return false;
        if (!ladysnake.requiem.common.limiter.AbilityLimiters.allows(player, ladysnake.requiem.common.limiter.LimitedAbility.SOUL_REACTORS)) {
            return false;
        }

        if (stack.is(RequiemBlocks.DEMONIC_BRAIN.asItem())) {
            BlockPos placePos = level.getBlockState(pos).canBeReplaced() ? pos : pos.relative(face);
            if (level.getBlockState(placePos).canBeReplaced()) {
                level.setBlock(placePos, RequiemBlocks.DEMONIC_BRAIN.defaultBlockState(), 3);
                if (level.getBlockEntity(placePos) instanceof DemonicBrainBlockEntity brainBe) {
                    brainBe.copyFromStack(stack);
                }
                if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                }
                level.playSound(null, placePos, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.BLOCKS, 0.85F, 0.85F);
                return true;
            }
        }

        // Interaction on an End Rod attached to an active Soul Reactor
        if (level.getBlockState(pos).is(Blocks.END_ROD)) {
            SoulReactorBlockEntity existing = findReactorForEndRod(level, pos);
            if (existing != null) {
                if (stack.isEmpty()) {
                    PlayerOrbitingSoulManager.OrbitingSoul held = PlayerOrbitingSoulManager.getHeldSoul(player);
                    if (held != null) {
                        if (existing.addSoul(held.origin(), held.tintRgb())) {
                            PlayerOrbitingSoulManager.consumeHeldSoul(player);
                            player.sendSystemMessage(Component.literal("§bSoul bound into the Soul Reactor ("
                                + existing.getSouls().size() + "/" + SoulReactorBlockEntity.MAX_SOULS + ")."));
                        } else {
                            player.sendSystemMessage(Component.literal("§cThis Soul Reactor is at full capacity."));
                        }
                        return true;
                    }
                }
                if (PhenexAbilitySystem.hasPhenexTag(player) && isAgitationItem(stack)) {
                    existing.addPhenexAgitation(1.15F, 20 * 25);
                    if (!player.getAbilities().instabuild && !isReusableIgniter(stack)) stack.shrink(1);
                    player.sendSystemMessage(Component.literal(String.format(
                        "§6Soul Reactor agitated! Speed boost active (Agitation: %.1fx, Output: %d FE/t).",
                        1.0F + existing.getTotalAgitation(), existing.getLastFePerTick())));
                    return true;
                }
            }
        }

        // Activate an unformed [End Rod] [Tinted Glass] [Tinted Glass] [End Rod] structure using a hand-held soul
        if (stack.isEmpty()) {
            PlayerOrbitingSoulManager.OrbitingSoul held = PlayerOrbitingSoulManager.getHeldSoul(player);
            if (held != null) {
                ReactorLayout layout = matchUnformedReactor(level, pos);
                if (layout != null) {
                    BlockState primaryState = RequiemBlocks.SOUL_REACTOR.defaultBlockState()
                        .setValue(SoulReactorBlock.AXIS, layout.axis())
                        .setValue(SoulReactorBlock.PRIMARY, true);
                    BlockState secondaryState = RequiemBlocks.SOUL_REACTOR.defaultBlockState()
                        .setValue(SoulReactorBlock.AXIS, layout.axis())
                        .setValue(SoulReactorBlock.PRIMARY, false);
                    level.setBlock(layout.primaryGlass(), primaryState, 3);
                    level.setBlock(layout.secondaryGlass(), secondaryState, 3);
                    if (level.getBlockEntity(layout.primaryGlass()) instanceof SoulReactorBlockEntity reactorBe) {
                        reactorBe.addSoul(held.origin(), held.tintRgb());
                        PlayerOrbitingSoulManager.consumeHeldSoul(player);
                        level.playSound(null, layout.primaryGlass(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.9F, 1.25F);
                        player.sendSystemMessage(Component.literal("§bSoul Reactor ignited! Connect energy transfer cables to extract FE."));
                        return true;
                    }
                }
            }
        }

        return false;
    }

    public static void agitateNearbyReactors(ServerLevel level, BlockPos targetPos, float amount, int durationTicks) {
        if (level == null || targetPos == null) return;
        for (BlockPos check : BlockPos.betweenClosed(targetPos.offset(-4, -3, -4), targetPos.offset(4, 3, 4))) {
            if (level.getBlockEntity(check) instanceof SoulReactorBlockEntity be) {
                SoulReactorBlockEntity primary = be.getPrimary();
                if (primary != null) {
                    primary.addPhenexAgitation(amount, durationTicks);
                }
            }
        }
    }

    public static void syncOrbitingSouls(ServerPlayer player) {
        PlayerOrbitingSoulManager.tickPlayer(player);
    }

    public static void onStartTracking(ServerPlayer tracker, Player target) {
        PlayerOrbitingSoulManager.syncPlayerToTracker(tracker, target);
    }

    public static void onPlayerLogout(ServerPlayer player) {
        // SavedData persists player orbiting/held state automatically.
    }
}
