package ladysnake.requiem.common.god;

import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Clearable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Editable Amon timeline with conflict-checked, server-visible commit playback. */
public final class AmonPresentConstruction {
    private static final String ACTIVE = "requiem:amon_present_active";
    private static final String SESSION = "requiem:amon_present_session";
    private static final String COMMITTING = "requiem:amon_present_committing";
    private static final int RADIUS = 16;
    private static final int OPERATIONS_PER_TICK = 4;
    private static final Map<UUID, Map<Long, BlockSnapshot>> BASELINES = new HashMap<>();
    private static final Map<UUID, CommitPlan> COMMITS = new HashMap<>();

    private AmonPresentConstruction() { }

    public static boolean isInConstruction(ServerPlayer player) {
        return player.getPersistentData().getBoolean(ACTIVE);
    }

    public static boolean isCommitting(ServerPlayer player) {
        return player.getPersistentData().getBoolean(COMMITTING);
    }

    public static boolean isProtected(ServerPlayer player) {
        return isInConstruction(player) || isCommitting(player);
    }

    /** Keeps other players from invalidating positions accepted into a live timelapse. */
    public static boolean isCommitLocked(ServerLevel level, BlockPos pos) {
        for (CommitPlan plan : COMMITS.values()) {
            if (!plan.dimension().equals(level.dimension())) continue;
            if (pos.getX() >= plan.origin().getX() - RADIUS && pos.getX() <= plan.origin().getX() + RADIUS
                    && pos.getY() >= plan.origin().getY() - RADIUS && pos.getY() <= plan.origin().getY() + RADIUS
                    && pos.getZ() >= plan.origin().getZ() - RADIUS && pos.getZ() <= plan.origin().getZ() + RADIUS) return true;
        }
        return false;
    }

    /** Present is a press-to-toggle mode; releasing ALT never discards the construction. */
    public static void handleInput(ServerPlayer player, boolean pressed) {
        if (!pressed || player.getPersistentData().getBoolean(COMMITTING)) return;
        if (!player.getTags().contains(AmonTemporalModes.TAG)
                || AmonTemporalModes.getMode(player) != AmonTemporalModes.Mode.PRESENT) return;
        if (!isInConstruction(player)) {
            enter(player);
        } else if (player.isShiftKeyDown()) {
            discard(player, player.getPersistentData().getCompound(SESSION).copy());
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Present construction discarded."), true);
        } else {
            beginCommit(player);
        }
    }

    private static void enter(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos origin = player.blockPosition();
        int centerY = level.getMaxBuildHeight() - RADIUS - 8;
        int sector = AmonFutureSimulation.reserveSector(level, player.getUUID(), origin, centerY);
        if (sector < 0) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("No free Present construction sector is available."), true);
            return;
        }
        BlockPos center = new BlockPos(sector * 256 + 64, centerY, 0);
        int offsetX = center.getX() - origin.getX();
        int offsetY = center.getY() - origin.getY();
        int offsetZ = center.getZ() - origin.getZ();
        player.closeContainer();
        CompoundTag snapshot = new CompoundTag();
        player.saveWithoutId(snapshot);
        CompoundTag session = new CompoundTag();
        session.put("player", snapshot);
        session.putString("dimension", level.dimension().location().toString());
        session.putInt("x", origin.getX());
        session.putInt("y", origin.getY());
        session.putInt("z", origin.getZ());
        session.putFloat("yaw", player.getYRot());
        session.putFloat("pitch", player.getXRot());
        session.putInt("sector", sector);
        session.putInt("cx", center.getX());
        session.putInt("cy", center.getY());
        session.putInt("cz", center.getZ());
        session.putInt("ox", offsetX);
        session.putInt("oy", offsetY);
        session.putInt("oz", offsetZ);

        try {
            AmonFutureSimulation.copyRegion(level, origin, offsetX, offsetY, offsetZ);
            AmonFutureSimulation.buildBoundary(level, center);
            BASELINES.put(player.getUUID(), captureBaseline(level, center));
            player.getPersistentData().putBoolean(ACTIVE, true);
            player.getPersistentData().put(SESSION, session);
            if (!AmonFutureSimulation.createStationaryBody(player, level, session)) {
                throw new IllegalStateException("Could not create the stationary Amon body");
            }
            player.teleportTo(player.getX() + offsetX, player.getY() + offsetY, player.getZ() + offsetZ);
            PacketDistributor.sendToPlayer(player, new RequiemNetworking.AmonSimulationStatePayload(RequiemNetworking.AmonVisualMode.PRESENT));
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Present construction entered. ALT commits. Sneak + ALT discards."), true);
        } catch (Throwable failure) {
            BASELINES.remove(player.getUUID());
            discardSector(level, player.getUUID(), session, center);
            player.getPersistentData().remove(ACTIVE);
            player.getPersistentData().remove(SESSION);
            Requiem.LOGGER.error("Could not create Amon's Present construction for {}", player.getGameProfile().getName(), failure);
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Present construction could not be prepared."), true);
        }
    }

    private static Map<Long, BlockSnapshot> captureBaseline(ServerLevel level, BlockPos origin) {
        Map<Long, BlockSnapshot> baseline = new HashMap<>();
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dy = -RADIUS; dy <= RADIUS; dy++) {
                int y = origin.getY() + dy;
                if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) continue;
                for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                    BlockPos pos = origin.offset(dx, dy, dz);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir() && level.getBlockEntity(pos) == null) continue;
                    baseline.put(pos.asLong(), new BlockSnapshot(state, readBlockEntity(level, pos)));
                }
            }
        }
        return baseline;
    }

    private static void beginCommit(ServerPlayer player) {
        CompoundTag session = player.getPersistentData().getCompound(SESSION).copy();
        MinecraftServer server = player.getServer();
        if (server == null) return;
        ServerLevel level = server.getLevel(AmonFutureSimulation.dimension(session));
        Map<Long, BlockSnapshot> baseline = BASELINES.get(player.getUUID());
        if (level == null || baseline == null) {
            discard(player, session);
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Construction data was unavailable; no changes were committed."), true);
            return;
        }

        List<BlockChange> changes;
        try {
            changes = collectChanges(level, session, baseline);
        } catch (Throwable failure) {
            Requiem.LOGGER.error("Could not validate Amon's Present construction for {}", player.getGameProfile().getName(), failure);
            discard(player, session);
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Construction validation failed. You were returned to reality."), true);
            return;
        }

        if (changes.isEmpty()) {
            discard(player, session);
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("No construction changes to commit."), true);
            return;
        }

        BlockPos origin = new BlockPos(session.getInt("x"), session.getInt("y"), session.getInt("z"));
        BlockPos center = new BlockPos(session.getInt("cx"), session.getInt("cy"), session.getInt("cz"));
        try {
            player.closeContainer();
            CompoundTag original = session.getCompound("player").copy();
            CompoundTag edited = new CompoundTag();
            player.saveWithoutId(edited);
            CompoundTag committed = original.copy();
            committed.put("Inventory", edited.getList("Inventory", 10));
            committed.putInt("SelectedItemSlot", edited.getInt("SelectedItemSlot"));

            discardSector(level, player.getUUID(), session, center);
            AmonFutureSimulation.restorePlayer(player, original.copy());
            player.teleportTo(level, player.getX(), player.getY(), player.getZ(),
                Set.of(), session.getFloat("yaw"), session.getFloat("pitch"));
            BASELINES.remove(player.getUUID());
            player.getPersistentData().remove(ACTIVE);
            player.getPersistentData().remove(SESSION);
            player.getPersistentData().putBoolean(COMMITTING, true);
            CommitPlan plan = new CommitPlan(original, committed, origin, session.getFloat("yaw"),
                session.getFloat("pitch"), level.dimension().location().toString(), changes);
            COMMITS.put(player.getUUID(), plan);
            PacketDistributor.sendToPlayer(player, new RequiemNetworking.AmonSimulationStatePayload(RequiemNetworking.AmonVisualMode.NONE));
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Present timelapse started: " + changes.size() + " world operations."), true);
        } catch (Throwable failure) {
            Requiem.LOGGER.error("Could not start Amon's Present commit for {}", player.getGameProfile().getName(), failure);
            player.getPersistentData().remove(COMMITTING);
            discard(player, session);
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Commit could not start; construction was discarded."), true);
        }
    }

    private static List<BlockChange> collectChanges(ServerLevel level, CompoundTag session,
            Map<Long, BlockSnapshot> baseline) {
        BlockPos origin = new BlockPos(session.getInt("x"), session.getInt("y"), session.getInt("z"));
        int offsetX = session.getInt("ox");
        int offsetY = session.getInt("oy");
        int offsetZ = session.getInt("oz");
        BlockSnapshot air = new BlockSnapshot(Blocks.AIR.defaultBlockState(), null);
        List<BlockChange> changes = new ArrayList<>();
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dy = -RADIUS; dy <= RADIUS; dy++) {
                int y = origin.getY() + dy;
                if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) continue;
                for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                    BlockPos realPos = origin.offset(dx, dy, dz);
                    BlockPos simulatedPos = realPos.offset(offsetX, offsetY, offsetZ);
                    BlockSnapshot initialCopy = baseline.getOrDefault(simulatedPos.asLong(), air);
                    BlockState simulatedState = level.getBlockState(simulatedPos);
                    CompoundTag simulatedBlockEntity = readBlockEntity(level, simulatedPos);
                    if (same(initialCopy, simulatedState, simulatedBlockEntity)) continue;

                    changes.add(new BlockChange(realPos.immutable(), simulatedState, simulatedBlockEntity));
                }
            }
        }
        // Removing old supports first and rebuilding from the bottom up produces stable final structures.
        changes.sort(Comparator.comparing((BlockChange change) -> !change.after().isAir())
            .thenComparingInt(change -> change.pos().getY())
            .thenComparingInt(change -> change.pos().getX())
            .thenComparingInt(change -> change.pos().getZ()));
        return changes;
    }

    private static boolean same(BlockSnapshot expected, BlockState state, CompoundTag blockEntity) {
        return expected.state().equals(state) && equalNormalized(expected.blockEntity(), blockEntity);
    }

    private static boolean equalNormalized(CompoundTag first, CompoundTag second) {
        return normalize(first).equals(normalize(second));
    }

    private static CompoundTag normalize(CompoundTag tag) {
        if (tag == null) return new CompoundTag();
        CompoundTag normalized = tag.copy();
        normalized.remove("x");
        normalized.remove("y");
        normalized.remove("z");
        return normalized;
    }

    private static CompoundTag readBlockEntity(ServerLevel level, BlockPos pos) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        return blockEntity == null ? null : blockEntity.saveWithFullMetadata(level.registryAccess());
    }

    public static void tickPlayer(ServerPlayer player) {
        if (player.getPersistentData().getBoolean(COMMITTING)) {
            tickCommit(player);
            return;
        }
        if (isInConstruction(player) && !player.getTags().contains(AmonTemporalModes.TAG)) {
            discard(player, player.getPersistentData().getCompound(SESSION).copy());
        }
    }

    private static void tickCommit(ServerPlayer player) {
        CommitPlan plan = COMMITS.get(player.getUUID());
        if (plan == null) {
            player.getPersistentData().remove(COMMITTING);
            return;
        }
        ServerLevel level = player.getServer().getLevel(plan.dimension());
        if (level == null) {
            cancelCommit(player, plan);
            return;
        }
        try {
            player.clearFire();
            if (plan.applied == plan.changes().size()) {
                if (++plan.finishingTicks >= 5) finishCommit(player, plan);
                return;
            }
            BlockChange next = plan.changes().get(plan.applied);
            for (int i = 0; i < OPERATIONS_PER_TICK && plan.applied < plan.changes().size(); i++) {
                BlockChange change = plan.changes().get(plan.applied);
                BlockPos pos = change.pos();
                plan.undo.add(new BlockSnapshot(level.getBlockState(pos), readBlockEntity(level, pos)));
                plan.applied++;
                apply(level, change.pos(), change.after(), change.afterBlockEntity());
            }
            moveForPlayback(player, level, plan.origin(), next.pos());
            player.swing(InteractionHand.MAIN_HAND, true);
            if (player.tickCount % 40 == 0) {
                int percent = plan.applied * 100 / plan.changes().size();
                player.displayClientMessage(net.minecraft.network.chat.Component.literal("Present timelapse " + percent + "%"), true);
            }
        } catch (Throwable failure) {
            Requiem.LOGGER.error("Amon's Present timelapse failed; rolling back {}", player.getGameProfile().getName(), failure);
            cancelCommit(player, plan);
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Timelapse failed. Applied changes were rolled back."), true);
        }
    }

    private static void moveForPlayback(ServerPlayer player, ServerLevel level, BlockPos origin, BlockPos target) {
        // Keep the performer on the starting floor or above it, even for edits deep below.
        if (target.getY() >= origin.getY() - 1 && tryMoveNearEdit(player, level, origin, target)) return;
        if (!isSafePlaybackPosition(player, level, player.blockPosition())) moveNearOrigin(player, level, origin);
    }

    private static boolean tryMoveNearEdit(ServerPlayer player, ServerLevel level, BlockPos origin, BlockPos target) {
        for (net.minecraft.core.Direction direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos adjacent = target.relative(direction);
            for (int dy = 0; dy <= 1; dy++) {
                BlockPos feet = adjacent.atY(Math.max(origin.getY(), adjacent.getY()) + dy);
                if (!isSafePlaybackPosition(player, level, feet)) continue;
                Vec3 position = Vec3.atBottomCenterOf(feet);
                player.teleportTo(level, position.x, position.y, position.z, Set.of(),
                    direction.toYRot() + 180.0F, 25.0F);
                player.setDeltaMovement(Vec3.ZERO);
                return true;
            }
        }
        return false;
    }

    private static void moveNearOrigin(ServerPlayer player, ServerLevel level, BlockPos origin) {
        for (BlockPos feet : BlockPos.withinManhattan(origin, 6, 4, 6)) {
            if (feet.getY() < origin.getY() || !isSafePlaybackPosition(player, level, feet)) continue;
            Vec3 position = Vec3.atBottomCenterOf(feet);
            player.teleportTo(level, position.x, position.y, position.z, Set.of(), player.getYRot(), player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            return;
        }
    }

    private static boolean isSafePlaybackPosition(ServerPlayer player, ServerLevel level, BlockPos feet) {
        if (!level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), net.minecraft.core.Direction.UP)
                || !level.noCollision(player, player.getBoundingBox().move(Vec3.atBottomCenterOf(feet).subtract(player.position())))) {
            return false;
        }
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, -1, -1), feet.offset(1, 1, 1))) {
            BlockState state = level.getBlockState(pos);
            if (!state.getFluidState().isEmpty() || state.is(net.minecraft.tags.BlockTags.FIRE)
                    || state.is(Blocks.MAGMA_BLOCK) || net.minecraft.world.level.block.CampfireBlock.isLitCampfire(state)) {
                return false;
            }
        }
        return true;
    }

    private static void apply(ServerLevel level, BlockPos pos, BlockState state, CompoundTag blockEntityTag) {
        BlockState previous = level.getBlockState(pos);
        if (state.isAir() && !previous.isAir()) level.levelEvent(2001, pos, Block.getId(previous));
        if (previous.getBlock() != state.getBlock()) Clearable.tryClear(level.getBlockEntity(pos));
        // Replay the captured states without triggering intermediate redstone or shape changes.
        if (!level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS) && !level.getBlockState(pos).equals(state)) {
            throw new IllegalStateException("Server refused block update at " + pos);
        }
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntityTag != null) {
            if (blockEntity == null) throw new IllegalStateException("Missing block entity at " + pos);
            CompoundTag positioned = blockEntityTag.copy();
            positioned.putInt("x", pos.getX());
            positioned.putInt("y", pos.getY());
            positioned.putInt("z", pos.getZ());
            blockEntity.loadWithComponents(positioned, level.registryAccess());
            blockEntity.setChanged();
            level.sendBlockUpdated(pos, state, state, 3);
        }
        if (!state.isAir()) {
            SoundType sound = state.getSoundType();
            level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS,
                (sound.getVolume() + 1.0F) * 0.5F, sound.getPitch() * 0.8F);
        }
    }

    private static void finishCommit(ServerPlayer player, CommitPlan plan) {
        restoreAfterCommit(player, plan.committedSnapshot(), plan);
        ServerLevel level = player.serverLevel();
        if (!isSafePlaybackPosition(player, level, player.blockPosition())) moveNearOrigin(player, level, plan.origin());
        player.clearFire();
        player.getPersistentData().remove(COMMITTING);
        COMMITS.remove(player.getUUID());
        player.displayClientMessage(net.minecraft.network.chat.Component.literal("Present construction committed."), true);
    }

    private static void restoreAfterCommit(ServerPlayer player, CompoundTag snapshot, CommitPlan plan) {
        ServerLevel level = player.getServer().getLevel(plan.dimension());
        AmonFutureSimulation.restorePlayer(player, snapshot.copy());
        if (level != null) {
            player.teleportTo(level, player.getX(), player.getY(), player.getZ(), Set.of(), plan.yaw(), plan.pitch());
        }
    }

    private static void cancelCommit(ServerPlayer player, CommitPlan plan) {
        ServerLevel level = player.getServer().getLevel(plan.dimension());
        if (level != null) {
            for (int i = Math.min(plan.applied, plan.changes().size()) - 1; i >= 0; i--) {
                BlockChange change = plan.changes().get(i);
                try {
                    BlockSnapshot previous = plan.undo.get(i);
                    apply(level, change.pos(), previous.state(), previous.blockEntity());
                } catch (Throwable failure) {
                    Requiem.LOGGER.error("Could not roll back Amon's Present operation at {}", change.pos(), failure);
                }
            }
        }
        try {
            restoreAfterCommit(player, plan.playerSnapshot(), plan);
        } finally {
            player.getPersistentData().remove(COMMITTING);
            COMMITS.remove(player.getUUID());
        }
    }

    private static void discard(ServerPlayer player, CompoundTag session) {
        MinecraftServer server = player.getServer();
        if (server == null) return;
        ServerLevel level = server.getLevel(AmonFutureSimulation.dimension(session));
        if (level == null) level = server.overworld();
        BlockPos center = new BlockPos(session.getInt("cx"), session.getInt("cy"), session.getInt("cz"));
        discardSector(level, player.getUUID(), session, center);
        try {
            AmonFutureSimulation.restorePlayer(player, session.getCompound("player").copy());
            player.teleportTo(level, player.getX(), player.getY(), player.getZ(),
                Set.of(), session.getFloat("yaw"), session.getFloat("pitch"));
        } catch (Throwable failure) {
            Requiem.LOGGER.error("Could not restore Amon after Present construction for {}", player.getGameProfile().getName(), failure);
        } finally {
            player.getPersistentData().remove(ACTIVE);
            player.getPersistentData().remove(SESSION);
            BASELINES.remove(player.getUUID());
            COMMITS.remove(player.getUUID());
            PacketDistributor.sendToPlayer(player, new RequiemNetworking.AmonSimulationStatePayload(RequiemNetworking.AmonVisualMode.NONE));
        }
    }

    private static void discardSector(ServerLevel level, UUID uuid, CompoundTag session, BlockPos center) {
        BlockPos origin = new BlockPos(session.getInt("x"), session.getInt("y"), session.getInt("z"));
        try {
            AmonFutureSimulation.removeStationaryBody(level, uuid, origin);
        } catch (Throwable failure) {
            Requiem.LOGGER.error("Could not remove Amon's Present performer for {}", uuid, failure);
        }
        try {
            AmonFutureSimulation.clearSector(level, center);
        } catch (Throwable failure) {
            Requiem.LOGGER.error("Could not fully clear Amon's Present sector for {}", uuid, failure);
        } finally {
            AmonFutureSimulation.releaseSector(session.getInt("sector"));
        }
    }

    public static void onLogin(ServerPlayer player) {
        if (isInConstruction(player)) discard(player, player.getPersistentData().getCompound(SESSION).copy());
        if (player.getPersistentData().getBoolean(COMMITTING)) {
            player.getPersistentData().remove(COMMITTING);
        }
    }

    public static void onLogout(ServerPlayer player) {
        CommitPlan plan = COMMITS.get(player.getUUID());
        if (plan != null) cancelCommit(player, plan);
        if (isInConstruction(player)) discard(player, player.getPersistentData().getCompound(SESSION).copy());
    }

    public static void onClone(ServerPlayer original, ServerPlayer clone) {
        CommitPlan plan = COMMITS.get(original.getUUID());
        if (plan != null) {
            cancelCommit(original, plan);
            restoreAfterCommit(clone, plan.playerSnapshot(), plan);
        } else if (isInConstruction(original)) {
            discard(clone, original.getPersistentData().getCompound(SESSION).copy());
        }
    }

    private record BlockSnapshot(BlockState state, CompoundTag blockEntity) { }
    private record BlockChange(BlockPos pos, BlockState after, CompoundTag afterBlockEntity) { }
    private static final class CommitPlan {
        private final CompoundTag playerSnapshot;
        private final CompoundTag committedSnapshot;
        private final BlockPos origin;
        private final float yaw;
        private final float pitch;
        private final net.minecraft.resources.ResourceKey<Level> dimension;
        private final List<BlockChange> changes;
        private final List<BlockSnapshot> undo = new ArrayList<>();
        private int applied;
        private int finishingTicks;

        private CommitPlan(CompoundTag playerSnapshot, CompoundTag committedSnapshot, BlockPos origin, float yaw, float pitch,
                String dimension, List<BlockChange> changes) {
            this.playerSnapshot = playerSnapshot;
            this.committedSnapshot = committedSnapshot;
            this.origin = origin.immutable();
            this.yaw = yaw;
            this.pitch = pitch;
            this.dimension = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                net.minecraft.resources.ResourceLocation.parse(dimension));
            this.changes = changes;
        }

        private CompoundTag playerSnapshot() { return playerSnapshot; }
        private CompoundTag committedSnapshot() { return committedSnapshot; }
        private BlockPos origin() { return origin; }
        private float yaw() { return yaw; }
        private float pitch() { return pitch; }
        private net.minecraft.resources.ResourceKey<Level> dimension() { return dimension; }
        private List<BlockChange> changes() { return changes; }
    }
}
