package ladysnake.requiem.common.god;

import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.ghost.ParmenidesProjectionEntity;
import ladysnake.requiem.common.locki.PlayerOrbitingSoulManager;
import ladysnake.requiem.common.locki.PlayerOrbitingSoulManager.PlayerSoulSnapshot;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Clearable;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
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
    public static final String FROZEN_ENTITY_TAG = "requiem:amon_present_frozen";
    private static final String ACTIVE = "requiem:amon_present_active";
    private static final String SESSION = "requiem:amon_present_session";
    private static final String COMMITTING = "requiem:amon_present_committing";
    private static final int RADIUS = 16;
    private static final int MAX_FROZEN_ENTITIES = 96;
    private static final int OPERATIONS_PER_TICK = 4;
    private static final int MAX_OPS_PER_TIMELAPSE_TICK = 16;
    private static final int MAX_RECORDED_FRAMES = 12_000;
    private static final Map<UUID, Map<Long, BlockSnapshot>> BASELINES = new HashMap<>();
    private static final Map<UUID, EditTracker> EDIT_TRACKERS = new HashMap<>();
    private static final Map<UUID, MotionTracker> MOTION_TRACKERS = new HashMap<>();
    private static final Map<UUID, CommitPlan> COMMITS = new HashMap<>();
    private static final Map<UUID, PlayerSoulSnapshot> SAVED_SOULS = new HashMap<>();
    private static final Map<UUID, List<UUID>> REAL_AGGRO_MOBS = new HashMap<>();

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

    public static boolean isFrozenEntity(Entity entity) {
        return entity != null && entity.getTags().contains(FROZEN_ENTITY_TAG);
    }

    /** Records the chronological order and frame index of an edit inside Present construction. */
    public static void recordEdit(ServerPlayer player, BlockPos simPos) {
        if (!isInConstruction(player) || simPos == null) return;
        CompoundTag session = player.getPersistentData().getCompound(SESSION);
        int ox = session.getInt("ox");
        int oy = session.getInt("oy");
        int oz = session.getInt("oz");
        BlockPos realPos = simPos.offset(-ox, -oy, -oz).immutable();
        Vec3 realPlayerPos = player.position().subtract(ox, oy, oz);
        int frameIndex = recordMotionFrame(player, session, true);
        EditTracker tracker = EDIT_TRACKERS.computeIfAbsent(player.getUUID(), id -> new EditTracker());
        tracker.records.put(realPos.asLong(), new EditRecord(tracker.nextSeq++, frameIndex, realPlayerPos, player.getYRot(), player.getXRot()));
    }

    private static int recordMotionFrame(ServerPlayer player, CompoundTag session, boolean forceForEdit) {
        MotionTracker motion = MOTION_TRACKERS.computeIfAbsent(player.getUUID(), id -> new MotionTracker());
        int ox = session.getInt("ox");
        int oy = session.getInt("oy");
        int oz = session.getInt("oz");
        Vec3 realPos = player.position().subtract(ox, oy, oz);
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        boolean crouching = player.isShiftKeyDown();
        boolean sprinting = player.isSprinting();
        boolean flying = player.getAbilities().flying;

        if (!motion.frames.isEmpty()) {
            MotionFrame last = motion.frames.get(motion.frames.size() - 1);
            boolean moved = realPos.distanceToSqr(last.pos()) > 1.0e-4;
            boolean rotated = Math.abs(Mth.wrapDegrees(yaw - last.yaw())) > 0.5F
                    || Math.abs(pitch - last.pitch()) > 0.5F;
            boolean poseChanged = crouching != last.crouching() || flying != last.flying();
            if (!moved && !rotated && !poseChanged && !forceForEdit) {
                return motion.frames.size() - 1;
            }
            if (forceForEdit && !moved && !rotated && !poseChanged) {
                return motion.frames.size() - 1;
            }
        }
        if (motion.frames.size() < MAX_RECORDED_FRAMES) {
            motion.frames.add(new MotionFrame(realPos, yaw, pitch, crouching, sprinting, flying));
        }
        return motion.frames.size() - 1;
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
        BlockPos center = AmonFutureSimulation.sectorCenter(sector, centerY);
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
        session.putDouble("sx", player.getX());
        session.putDouble("sy", player.getY());
        session.putDouble("sz", player.getZ());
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
            SAVED_SOULS.put(player.getUUID(), PlayerOrbitingSoulManager.capturePlayerSnapshot(player));
            REAL_AGGRO_MOBS.put(player.getUUID(), AmonFutureSimulation.capturePlayerAggressors(level, player, origin));
            AmonFutureSimulation.copyRegion(level, origin, offsetX, offsetY, offsetZ);
            copyFrozenEntities(level, origin, offsetX, offsetY, offsetZ);
            AmonFutureSimulation.buildBoundary(level, center);
            BASELINES.put(player.getUUID(), captureBaseline(level, center));
            EDIT_TRACKERS.put(player.getUUID(), new EditTracker());
            MotionTracker motion = new MotionTracker();
            motion.frames.add(new MotionFrame(player.position(), player.getYRot(), player.getXRot(),
                player.isShiftKeyDown(), player.isSprinting(), player.getAbilities().flying));
            MOTION_TRACKERS.put(player.getUUID(), motion);
            player.getPersistentData().putBoolean(ACTIVE, true);
            player.getPersistentData().put(SESSION, session);
            if (!AmonFutureSimulation.createStationaryBody(player, level, session)) {
                throw new IllegalStateException("Could not create the stationary Amon body");
            }
            player.teleportTo(player.getX() + offsetX, player.getY() + offsetY, player.getZ() + offsetZ);
            PacketDistributor.sendToPlayer(player, new RequiemNetworking.AmonSimulationStatePayload(RequiemNetworking.AmonVisualMode.PRESENT));
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Present construction entered. ALT commits. Sneak + ALT discards."), true);
        } catch (Throwable failure) {
            SAVED_SOULS.remove(player.getUUID());
            REAL_AGGRO_MOBS.remove(player.getUUID());
            BASELINES.remove(player.getUUID());
            EDIT_TRACKERS.remove(player.getUUID());
            MOTION_TRACKERS.remove(player.getUUID());
            discardSector(level, player.getUUID(), session, center);
            player.getPersistentData().remove(ACTIVE);
            player.getPersistentData().remove(SESSION);
            Requiem.LOGGER.error("Could not create Amon's Present construction for {}", player.getGameProfile().getName(), failure);
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Present construction could not be prepared."), true);
        }
    }

    private static void copyFrozenEntities(ServerLevel level, BlockPos origin, int offsetX, int offsetY, int offsetZ) {
        AABB box = new AABB(origin).inflate(RADIUS);
        List<Entity> candidates = level.getEntitiesOfClass(Entity.class, box,
                entity -> !(entity instanceof Player)
                        && !(entity instanceof ParmenidesProjectionEntity)
                        && !isFrozenEntity(entity)
                        && !entity.isRemoved());
        if (candidates.size() > MAX_FROZEN_ENTITIES) {
            Vec3 originVec = Vec3.atCenterOf(origin);
            candidates.sort(Comparator.comparingDouble(entity -> entity.position().distanceToSqr(originVec)));
            candidates = candidates.subList(0, MAX_FROZEN_ENTITIES);
        }
        for (Entity original : candidates) {
            CompoundTag data = new CompoundTag();
            original.saveWithoutId(data);
            data.remove("UUID");
            data.remove("UUIDMost");
            data.remove("UUIDLeast");
            data.remove("Passengers");
            data.remove("Leash");
            data.remove("leash");
            if (original instanceof HangingEntity) {
                if (data.contains("block_pos", 11)) {
                    int[] pos = data.getIntArray("block_pos");
                    if (pos.length == 3) {
                        data.putIntArray("block_pos", new int[]{pos[0] + offsetX, pos[1] + offsetY, pos[2] + offsetZ});
                    }
                }
                if (data.contains("TileX")) data.putInt("TileX", data.getInt("TileX") + offsetX);
                if (data.contains("TileY")) data.putInt("TileY", data.getInt("TileY") + offsetY);
                if (data.contains("TileZ")) data.putInt("TileZ", data.getInt("TileZ") + offsetZ);
            }
            Entity copy = original.getType().create(level);
            if (copy == null) continue;
            copy.load(data);
            copy.setUUID(UUID.randomUUID());
            copy.moveTo(original.getX() + offsetX, original.getY() + offsetY, original.getZ() + offsetZ,
                original.getYRot(), original.getXRot());
            if (copy instanceof LivingEntity living && original instanceof LivingEntity origLiving) {
                living.setYHeadRot(origLiving.getYHeadRot());
                living.setYBodyRot(origLiving.yBodyRot);
                living.yHeadRotO = origLiving.getYHeadRot();
                living.yBodyRotO = origLiving.yBodyRot;
            }
            copy.setNoGravity(true);
            copy.setSilent(true);
            copy.setInvulnerable(true);
            copy.noPhysics = true;
            copy.blocksBuilding = false;
            copy.setDeltaMovement(Vec3.ZERO);
            copy.addTag(FROZEN_ENTITY_TAG);
            if (copy instanceof Mob mob) mob.setNoAi(true);
            if (copy instanceof ItemEntity item) {
                item.setNeverPickUp();
                item.setUnlimitedLifetime();
            }
            if (copy instanceof AbstractArrow arrow) arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
            if (copy instanceof PrimedTnt tnt) tnt.setFuse(72000);
            level.addFreshEntity(copy);
        }
    }

    private static Map<Long, BlockSnapshot> captureBaseline(ServerLevel level, BlockPos origin) {
        Map<Long, BlockSnapshot> baseline = new HashMap<>();
        AmonFutureSimulation.forEachNonAirBlock(level,
            origin.getX() - RADIUS, origin.getX() + RADIUS,
            origin.getY() - RADIUS, origin.getY() + RADIUS,
            origin.getZ() - RADIUS, origin.getZ() + RADIUS,
            (pos, state) -> {
                CompoundTag be = state.hasBlockEntity() ? readBlockEntity(level, pos) : null;
                baseline.put(pos.asLong(), new BlockSnapshot(state, be));
                return true;
            });
        return baseline;
    }

    private static void beginCommit(ServerPlayer player) {
        CompoundTag session = player.getPersistentData().getCompound(SESSION).copy();
        MinecraftServer server = player.getServer();
        if (server == null) return;
        ServerLevel level = server.getLevel(AmonFutureSimulation.dimension(session));
        Map<Long, BlockSnapshot> baseline = BASELINES.get(player.getUUID());
        EditTracker tracker = EDIT_TRACKERS.get(player.getUUID());
        MotionTracker motion = MOTION_TRACKERS.get(player.getUUID());
        if (level == null || baseline == null) {
            discard(player, session);
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Construction data was unavailable; no changes were committed."), true);
            return;
        }

        List<BlockChange> changes;
        try {
            changes = collectChanges(level, session, baseline, tracker);
        } catch (ConflictException conflict) {
            discard(player, session);
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Reality changed at a modified block; Present construction was cancelled to prevent desync."), true);
            return;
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
        Vec3 startPos = session.contains("sx")
            ? new Vec3(session.getDouble("sx"), session.getDouble("sy"), session.getDouble("sz"))
            : new Vec3(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);
        BlockPos center = new BlockPos(session.getInt("cx"), session.getInt("cy"), session.getInt("cz"));
        int offsetX = session.getInt("ox");
        int offsetY = session.getInt("oy");
        int offsetZ = session.getInt("oz");
        try {
            player.closeContainer();
            Vec3 endPos = new Vec3(player.getX() - offsetX, player.getY() - offsetY, player.getZ() - offsetZ);
            float endYaw = player.getYRot();
            float endPitch = player.getXRot();
            boolean endCrouching = player.isShiftKeyDown();
            boolean endFlying = player.getAbilities().flying;

            List<MotionFrame> recordedFrames = new ArrayList<>();
            if (motion != null) {
                recordedFrames.addAll(motion.frames);
            }
            if (recordedFrames.isEmpty()) {
                recordedFrames.add(new MotionFrame(startPos, session.getFloat("yaw"), session.getFloat("pitch"),
                    false, false, false));
            }
            MotionFrame finalFrame = new MotionFrame(endPos, endYaw, endPitch, endCrouching, player.isSprinting(), endFlying);
            MotionFrame last = recordedFrames.get(recordedFrames.size() - 1);
            if (last.pos().distanceToSqr(endPos) > 1.0e-6 || Math.abs(Mth.wrapDegrees(last.yaw() - endYaw)) > 0.1F
                    || Math.abs(last.pitch() - endPitch) > 0.1F || last.crouching() != endCrouching || last.flying() != endFlying) {
                recordedFrames.add(finalFrame);
            }

            CompoundTag original = session.getCompound("player").copy();
            CompoundTag edited = new CompoundTag();
            player.saveWithoutId(edited);
            CompoundTag committed = original.copy();
            committed.put("Inventory", edited.getList("Inventory", 10));
            committed.putInt("SelectedItemSlot", edited.getInt("SelectedItemSlot"));
            if (committed.contains("abilities", 10) && edited.contains("abilities", 10)) {
                CompoundTag origAbilities = committed.getCompound("abilities");
                if (origAbilities.getBoolean("mayfly")) {
                    origAbilities.putBoolean("flying", edited.getCompound("abilities").getBoolean("flying"));
                }
            }
            applyTransformToSnapshot(committed, endPos, endYaw, endPitch);

            discardSector(level, player.getUUID(), session, center);
            AmonFutureSimulation.restorePlayer(player, original.copy());
            player.teleportTo(level, startPos.x, startPos.y, startPos.z,
                Set.of(), session.getFloat("yaw"), session.getFloat("pitch"));
            BASELINES.remove(player.getUUID());
            EDIT_TRACKERS.remove(player.getUUID());
            MOTION_TRACKERS.remove(player.getUUID());
            player.getPersistentData().remove(ACTIVE);
            player.getPersistentData().remove(SESSION);
            player.getPersistentData().putBoolean(COMMITTING, true);

            int framesPerTick = computeFramesPerTick(recordedFrames.size());
            CommitPlan plan = new CommitPlan(original, committed, origin, startPos, session.getFloat("yaw"),
                session.getFloat("pitch"), endPos, endYaw, endPitch, endCrouching, endFlying,
                level.dimension().location().toString(), changes, List.copyOf(recordedFrames), framesPerTick);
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

    private static int computeFramesPerTick(int frameCount) {
        if (frameCount <= 60) return 2;
        if (frameCount <= 240) return 4;
        return Math.max(4, (int) Math.ceil(frameCount / 80.0));
    }

    private static void applyTransformToSnapshot(CompoundTag snapshot, Vec3 pos, float yaw, float pitch) {
        ListTag posList = new ListTag();
        posList.add(DoubleTag.valueOf(pos.x));
        posList.add(DoubleTag.valueOf(pos.y));
        posList.add(DoubleTag.valueOf(pos.z));
        snapshot.put("Pos", posList);

        ListTag rotList = new ListTag();
        rotList.add(FloatTag.valueOf(yaw));
        rotList.add(FloatTag.valueOf(pitch));
        snapshot.put("Rotation", rotList);

        ListTag motionList = new ListTag();
        motionList.add(DoubleTag.valueOf(0.0));
        motionList.add(DoubleTag.valueOf(0.0));
        motionList.add(DoubleTag.valueOf(0.0));
        snapshot.put("Motion", motionList);
        snapshot.putFloat("FallDistance", 0.0F);
    }

    private static List<BlockChange> collectChanges(ServerLevel level, CompoundTag session,
            Map<Long, BlockSnapshot> baseline, EditTracker tracker) {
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

                    // Verify reality hasn't diverged at this modified position to prevent container/block item duplication.
                    BlockState realState = level.getBlockState(realPos);
                    CompoundTag realBlockEntity = readBlockEntity(level, realPos);
                    if (!same(initialCopy, realState, realBlockEntity)) {
                        throw new ConflictException("Real world changed at " + realPos);
                    }

                    EditRecord record = tracker == null ? null : tracker.records.get(realPos.asLong());
                    int seq = record != null ? record.sequence() : Integer.MAX_VALUE;
                    int frameIdx = record != null ? record.frameIndex() : Integer.MAX_VALUE;
                    Vec3 performerPos = record != null ? record.playerPos() : null;
                    changes.add(new BlockChange(realPos.immutable(), simulatedState, simulatedBlockEntity,
                        seq, frameIdx, performerPos));
                }
            }
        }
        // Replay recorded edits in exact chronological order, then any indirect changes bottom-up.
        changes.sort(Comparator.comparingInt(BlockChange::sequence)
            .thenComparing((BlockChange change) -> !change.after().isAir())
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
        if (isInConstruction(player)) {
            if (!player.getTags().contains(AmonTemporalModes.TAG)) {
                discard(player, player.getPersistentData().getCompound(SESSION).copy());
                return;
            }
            recordMotionFrame(player, player.getPersistentData().getCompound(SESSION), false);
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
            int lastFrame = plan.frames().size() - 1;
            if (plan.applied == plan.changes().size() && plan.frameCursor >= lastFrame) {
                if (plan.finishingTicks == 0) {
                    applyExactEndState(player, level, plan);
                }
                if (++plan.finishingTicks >= 3) finishCommit(player, plan);
                return;
            }

            int targetFrame = Math.min(lastFrame, plan.frameCursor + plan.framesPerTick());
            int appliedThisTick = 0;
            while (plan.applied < plan.changes().size() && appliedThisTick < MAX_OPS_PER_TIMELAPSE_TICK) {
                BlockChange change = plan.changes().get(plan.applied);
                if (change.frameIndex() > targetFrame && targetFrame < lastFrame) break;
                if (change.frameIndex() == Integer.MAX_VALUE && targetFrame < lastFrame) break;
                if (targetFrame == lastFrame && change.frameIndex() == Integer.MAX_VALUE && appliedThisTick >= OPERATIONS_PER_TICK) break;

                BlockPos pos = change.pos();
                plan.undo.add(new BlockSnapshot(level.getBlockState(pos), readBlockEntity(level, pos)));
                plan.applied++;
                appliedThisTick++;
                apply(level, change.pos(), change.after(), change.afterBlockEntity());
            }

            // If a single frame had more than MAX_OPS_PER_TIMELAPSE_TICK edits, pause frame advance at its frameIndex.
            if (plan.applied < plan.changes().size()) {
                int nextFrameIdx = plan.changes().get(plan.applied).frameIndex();
                if (nextFrameIdx < targetFrame) {
                    targetFrame = nextFrameIdx;
                }
            }
            plan.frameCursor = targetFrame;

            MotionFrame frame = plan.frames().get(plan.frameCursor);
            applyMotionFrame(player, level, frame);

            if (appliedThisTick > 0) {
                player.swing(InteractionHand.MAIN_HAND, true);
            }
            if (player.tickCount % 40 == 0) {
                int total = Math.max(1, plan.changes().size());
                int percent = plan.applied * 100 / total;
                player.displayClientMessage(net.minecraft.network.chat.Component.literal("Present timelapse " + percent + "%"), true);
            }
        } catch (Throwable failure) {
            Requiem.LOGGER.error("Amon's Present timelapse failed; rolling back {}", player.getGameProfile().getName(), failure);
            cancelCommit(player, plan);
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Timelapse failed. Applied changes were rolled back."), true);
        }
    }

    private static void applyMotionFrame(ServerPlayer player, ServerLevel level, MotionFrame frame) {
        player.setShiftKeyDown(frame.crouching());
        player.setPose(frame.crouching() ? Pose.CROUCHING : Pose.STANDING);
        player.setSprinting(frame.sprinting());
        if (player.getAbilities().mayfly) {
            player.getAbilities().flying = frame.flying();
        }
        if (hasNoSolidCollision(player, level, frame.pos())) {
            player.teleportTo(level, frame.pos().x, frame.pos().y, frame.pos().z,
                Set.of(), frame.yaw(), frame.pitch());
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0.0F;
        }
    }

    private static void applyExactEndState(ServerPlayer player, ServerLevel level, CommitPlan plan) {
        player.setShiftKeyDown(plan.endCrouching());
        player.setPose(plan.endCrouching() ? Pose.CROUCHING : Pose.STANDING);
        if (player.getAbilities().mayfly) {
            player.getAbilities().flying = plan.endFlying();
            player.onUpdateAbilities();
        }
        Vec3 endPos = plan.endPos();
        player.teleportTo(level, endPos.x, endPos.y, endPos.z, Set.of(), plan.endYaw(), plan.endPitch());
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0.0F;
    }

    private static boolean hasNoSolidCollision(ServerPlayer player, ServerLevel level, Vec3 pos) {
        AABB box = player.getBoundingBox().move(pos.subtract(player.position()));
        return level.noCollision(player, box);
    }

    private static void moveNearPosition(ServerPlayer player, ServerLevel level, BlockPos preferred, BlockPos fallbackOrigin) {
        for (BlockPos feet : BlockPos.withinManhattan(preferred, 6, 4, 6)) {
            if (!isSafeFallbackPosition(player, level, feet)) continue;
            Vec3 position = Vec3.atBottomCenterOf(feet);
            player.teleportTo(level, position.x, position.y, position.z, Set.of(), player.getYRot(), player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (!preferred.equals(fallbackOrigin)) {
            for (BlockPos feet : BlockPos.withinManhattan(fallbackOrigin, 6, 4, 6)) {
                if (!isSafeFallbackPosition(player, level, feet)) continue;
                Vec3 position = Vec3.atBottomCenterOf(feet);
                player.teleportTo(level, position.x, position.y, position.z, Set.of(), player.getYRot(), player.getXRot());
                player.setDeltaMovement(Vec3.ZERO);
                return;
            }
        }
    }

    private static boolean isSafeFallbackPosition(ServerPlayer player, ServerLevel level, BlockPos feet) {
        if (!level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                || !level.noCollision(player, player.getBoundingBox().move(Vec3.atBottomCenterOf(feet).subtract(player.position())))) {
            return false;
        }
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, 0, -1), feet.offset(1, 1, 1))) {
            BlockState state = level.getBlockState(pos);
            if (state.is(BlockTags.FIRE) || state.is(Blocks.MAGMA_BLOCK) || CampfireBlock.isLitCampfire(state)) {
                return false;
            }
        }
        return true;
    }

    private static void apply(ServerLevel level, BlockPos pos, BlockState state, CompoundTag blockEntityTag) {
        BlockState previous = level.getBlockState(pos);
        if (state.isAir() && !previous.isAir()) level.levelEvent(2001, pos, Block.getId(previous));
        if (previous.getBlock() != state.getBlock()) {
            BlockEntity oldBe = level.getBlockEntity(pos);
            Clearable.tryClear(oldBe);
            if (oldBe instanceof Container container) container.clearContent();
        }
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
        ServerLevel level = player.getServer().getLevel(plan.dimension());
        AmonFutureSimulation.restorePlayer(player, plan.committedSnapshot().copy());
        if (level != null) {
            applyExactEndState(player, level, plan);
            if (!hasNoSolidCollision(player, level, plan.endPos())) {
                moveNearPosition(player, level, BlockPos.containing(plan.endPos()), plan.origin());
            }
            AmonFutureSimulation.restorePlayerAggressors(level, player, REAL_AGGRO_MOBS.remove(player.getUUID()));
        } else {
            REAL_AGGRO_MOBS.remove(player.getUUID());
        }
        SAVED_SOULS.remove(player.getUUID());
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0.0F;
        player.clearFire();
        player.getPersistentData().remove(COMMITTING);
        COMMITS.remove(player.getUUID());
        player.displayClientMessage(net.minecraft.network.chat.Component.literal("Present construction committed."), true);
    }

    private static void restoreAfterCommit(ServerPlayer player, CompoundTag snapshot,
            net.minecraft.resources.ResourceKey<Level> dimension, Vec3 pos, float yaw, float pitch) {
        ServerLevel level = player.getServer().getLevel(dimension);
        AmonFutureSimulation.restorePlayer(player, snapshot.copy());
        if (level != null) {
            player.teleportTo(level, pos.x, pos.y, pos.z, Set.of(), yaw, pitch);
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
            restoreAfterCommit(player, plan.playerSnapshot(), plan.dimension(), plan.startPos(), plan.yaw(), plan.pitch());
            PlayerSoulSnapshot savedSouls = SAVED_SOULS.remove(player.getUUID());
            if (savedSouls != null && player.getServer() != null) {
                PlayerOrbitingSoulManager.applySnapshot(player.getServer(), player.getUUID(), savedSouls);
            }
            if (level != null) {
                AmonFutureSimulation.restorePlayerAggressors(level, player, REAL_AGGRO_MOBS.remove(player.getUUID()));
            }
        } finally {
            SAVED_SOULS.remove(player.getUUID());
            REAL_AGGRO_MOBS.remove(player.getUUID());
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
            PlayerSoulSnapshot savedSouls = SAVED_SOULS.remove(player.getUUID());
            if (savedSouls != null) {
                PlayerOrbitingSoulManager.applySnapshot(server, player.getUUID(), savedSouls);
            }
            player.teleportTo(level, player.getX(), player.getY(), player.getZ(),
                Set.of(), session.getFloat("yaw"), session.getFloat("pitch"));
            AmonFutureSimulation.restorePlayerAggressors(level, player, REAL_AGGRO_MOBS.remove(player.getUUID()));
        } catch (Throwable failure) {
            Requiem.LOGGER.error("Could not restore Amon after Present construction for {}", player.getGameProfile().getName(), failure);
        } finally {
            SAVED_SOULS.remove(player.getUUID());
            REAL_AGGRO_MOBS.remove(player.getUUID());
            player.getPersistentData().remove(ACTIVE);
            player.getPersistentData().remove(SESSION);
            BASELINES.remove(player.getUUID());
            EDIT_TRACKERS.remove(player.getUUID());
            MOTION_TRACKERS.remove(player.getUUID());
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
        SAVED_SOULS.remove(player.getUUID());
        REAL_AGGRO_MOBS.remove(player.getUUID());
        BASELINES.remove(player.getUUID());
        EDIT_TRACKERS.remove(player.getUUID());
        MOTION_TRACKERS.remove(player.getUUID());
    }

    public static void onClone(ServerPlayer original, ServerPlayer clone) {
        CommitPlan plan = COMMITS.get(original.getUUID());
        if (plan != null) {
            cancelCommit(original, plan);
            restoreAfterCommit(clone, plan.playerSnapshot(), plan.dimension(), plan.startPos(), plan.yaw(), plan.pitch());
        } else if (isInConstruction(original)) {
            discard(clone, original.getPersistentData().getCompound(SESSION).copy());
        }
    }

    private static final class ConflictException extends RuntimeException {
        private ConflictException(String message) { super(message); }
    }

    private static final class EditTracker {
        private final Map<Long, EditRecord> records = new HashMap<>();
        private int nextSeq;
    }

    private static final class MotionTracker {
        private final List<MotionFrame> frames = new ArrayList<>();
    }

    private record MotionFrame(Vec3 pos, float yaw, float pitch, boolean crouching, boolean sprinting, boolean flying) { }
    private record EditRecord(int sequence, int frameIndex, Vec3 playerPos, float yaw, float pitch) { }
    private record BlockSnapshot(BlockState state, CompoundTag blockEntity) { }
    private record BlockChange(BlockPos pos, BlockState after, CompoundTag afterBlockEntity,
            int sequence, int frameIndex, Vec3 performerPos) { }

    private static final class CommitPlan {
        private final CompoundTag playerSnapshot;
        private final CompoundTag committedSnapshot;
        private final BlockPos origin;
        private final Vec3 startPos;
        private final float yaw;
        private final float pitch;
        private final Vec3 endPos;
        private final float endYaw;
        private final float endPitch;
        private final boolean endCrouching;
        private final boolean endFlying;
        private final net.minecraft.resources.ResourceKey<Level> dimension;
        private final List<BlockChange> changes;
        private final List<MotionFrame> frames;
        private final int framesPerTick;
        private final List<BlockSnapshot> undo = new ArrayList<>();
        private int applied;
        private int frameCursor;
        private int finishingTicks;

        private CommitPlan(CompoundTag playerSnapshot, CompoundTag committedSnapshot, BlockPos origin, Vec3 startPos,
                float yaw, float pitch, Vec3 endPos, float endYaw, float endPitch, boolean endCrouching, boolean endFlying,
                String dimension, List<BlockChange> changes, List<MotionFrame> frames, int framesPerTick) {
            this.playerSnapshot = playerSnapshot;
            this.committedSnapshot = committedSnapshot;
            this.origin = origin.immutable();
            this.startPos = startPos;
            this.yaw = yaw;
            this.pitch = pitch;
            this.endPos = endPos;
            this.endYaw = endYaw;
            this.endPitch = endPitch;
            this.endCrouching = endCrouching;
            this.endFlying = endFlying;
            this.dimension = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                net.minecraft.resources.ResourceLocation.parse(dimension));
            this.changes = changes;
            this.frames = frames;
            this.framesPerTick = framesPerTick;
        }

        private CompoundTag playerSnapshot() { return playerSnapshot; }
        private CompoundTag committedSnapshot() { return committedSnapshot; }
        private BlockPos origin() { return origin; }
        private Vec3 startPos() { return startPos; }
        private float yaw() { return yaw; }
        private float pitch() { return pitch; }
        private Vec3 endPos() { return endPos; }
        private float endYaw() { return endYaw; }
        private float endPitch() { return endPitch; }
        private boolean endCrouching() { return endCrouching; }
        private boolean endFlying() { return endFlying; }
        private net.minecraft.resources.ResourceKey<Level> dimension() { return dimension; }
        private List<BlockChange> changes() { return changes; }
        private List<MotionFrame> frames() { return frames; }
        private int framesPerTick() { return framesPerTick; }
    }
}
