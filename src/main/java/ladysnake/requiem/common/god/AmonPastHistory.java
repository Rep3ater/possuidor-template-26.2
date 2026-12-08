package ladysnake.requiem.common.god;

import ladysnake.requiem.common.locki.PhenexBrainMinigameManager;
import ladysnake.requiem.common.locki.PlayerOrbitingSoulManager;
import ladysnake.requiem.common.locki.PlayerOrbitingSoulManager.PlayerSoulSnapshot;
import ladysnake.requiem.compat.PixelgoreCompat;
import ladysnake.requiem.mixin.common.AmonPastChunkMapAccessor;
import ladysnake.requiem.mixin.common.AmonPastLivingAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickContainerAccess;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiPredicate;

/** In-memory changes between consecutive samples, with block edits recorded as they happen. */
final class AmonPastHistory {
    static final int LIMIT_TICKS = 60 * 20;
    static final int SAMPLE_TICKS = 8;

    private static final TicketType<ChunkPos> HISTORY_TICKET = TicketType.create(
        "requiem_amon_past", Comparator.comparingLong(ChunkPos::toLong));

    private static final String[] VOLATILE_ENTITY_KEYS = {
        "Pos", "Motion", "Rotation", "FallDistance", "HurtTime", "HurtByTimestamp",
        "DeathTime", "Health", "AbsorptionAmount", "Air", "Fire", "PortalCooldown",
        "TicksFrozen", "UUID", "UUIDMost", "UUIDLeast"
    };

    private final Set<ChunkRef> retainedChunks = new HashSet<>();
    private final Map<ChunkRef, Integer> chunkUses = new HashMap<>();
    private final ArrayDeque<Frame> frames = new ArrayDeque<>();
    private final Map<LevelChunk, ChunkRef> chunkRefs = new WeakHashMap<>();
    private final Map<Location, BlockSnapshot> blockEdits = new HashMap<>();
    private final Set<EntityKey> loadedEntities = new HashSet<>();
    private final Set<EntityKey> unloadedEntities = new HashSet<>();
    private Sample previous;

    void beforeBlockEdit(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState next) {
        if (previous == null) return;
        BlockState old = chunk.getBlockState(pos);
        if (old == next) return;
        ChunkRef reference = ref(level, chunk);
        if (reference.get(level.getServer()) != chunk) return;
        retain(level.getServer(), reference);
        Location loc = new Location(reference, pos.immutable());
        if (!blockEdits.containsKey(loc)) {
            BlockEntity be = old.hasBlockEntity() ? chunk.getBlockEntity(pos) : null;
            blockEdits.put(loc, BlockSnapshot.capture(level, pos, old, be, null));
        }
    }

    void loadedFromDisk(Entity entity) {
        loadedEntities.add(EntityKey.of(entity));
    }

    void unloaded(Entity entity) {
        unloadedEntities.add(EntityKey.of(entity));
    }

    int lastTick() {
        return previous == null ? Integer.MIN_VALUE / 2 : previous.tick();
    }

    void clear(MinecraftServer server) {
        for (ChunkRef chunk : retainedChunks) release(server, chunk);
        retainedChunks.clear();
        chunkUses.clear();
        frames.clear();
        blockEdits.clear();
        loadedEntities.clear();
        unloadedEntities.clear();
        previous = null;
    }

    void sample(MinecraftServer server) {
        int tick = server.getTickCount();
        Sample current = capture(server, tick);
        if (previous != null) {
            Frame frame = diff(server, previous, current);
            if (tick != previous.tick() || !frame.blocks().isEmpty()
                    || !frame.entities().isEmpty() || !frame.players().isEmpty()
                    || !frame.orbitingSouls().isEmpty() || !frame.scheduledTicks().isEmpty()) {
                append(server, frame);
            }
        }
        blockEdits.clear();
        loadedEntities.clear();
        unloadedEntities.clear();
        previous = current;
        while (!frames.isEmpty() && tick - frames.peekFirst().olderTick() > LIMIT_TICKS) {
            remove(frames.removeFirst());
        }
        releaseUnused(server);
    }

    List<Frame> usableFrames(MinecraftServer server) {
        Set<ChunkRef> unavailable = new HashSet<>();
        Set<ChunkRef> checked = new HashSet<>();
        Set<UUID> unavailableEntities = new HashSet<>();
        for (Frame frame : frames) {
            for (ChunkRef chunk : frame.chunks()) {
                if (checked.add(chunk) && chunk.get(server) == null) unavailable.add(chunk);
            }
        }
        if (unavailable.isEmpty()) return List.copyOf(frames.reversed());
        for (Frame frame : frames) {
            frame.entities().forEach((key, change) -> {
                if (inUnavailableChunk(change.before(), unavailable) || inUnavailableChunk(change.after(), unavailable)) {
                    unavailableEntities.add(key.id());
                }
            });
        }
        return frames.reversed().stream().map(frame -> {
            var blocks = new HashMap<>(frame.blocks());
            var entities = new HashMap<>(frame.entities());
            var queues = new HashMap<>(frame.scheduledTicks());
            blocks.keySet().removeIf(location -> unavailable.contains(location.chunk()));
            entities.keySet().removeIf(key -> unavailableEntities.contains(key.id()));
            queues.keySet().removeAll(unavailable);
            return new Frame(frame.olderTick(), frame.newerTick(), frame.olderGameTime(), frame.newerGameTime(),
                blocks, entities, frame.players(), frame.orbitingSouls(), queues,
                frame.olderSky(), frame.newerSky(), frame.chunks());
        }).toList();
    }

    private static boolean inUnavailableChunk(EntityState state, Set<ChunkRef> unavailable) {
        return state != null && unavailable.contains(state.chunk());
    }

    boolean hasLivingSnapshot(UUID player) {
        PlayerState present = previous == null ? null : previous.players().get(player);
        if (present != null && present.isAlive()) return true;
        for (Frame frame : frames) {
            var change = frame.players().get(player);
            if (change != null && change.before().isAlive()) return true;
        }
        return false;
    }

    Map<UUID, PlayerState> presentPlayers() {
        return previous.players();
    }

    Map<ChunkRef, ChunkTicks> presentTicks() {
        return previous.scheduledTicks();
    }

    Map<UUID, PlayerSoulSnapshot> presentOrbitingSouls() {
        return previous.orbitingSouls();
    }

    void commit(MinecraftServer server, int rewindFrames, int historicalTick, long historicalGameTime) {
        Sample current = capture(server, server.getTickCount());
        for (int i = 0; i < rewindFrames; i++) remove(frames.removeLast());
        releaseUnused(server);

        int tickOffset = current.tick() - historicalTick;
        long gameTimeOffset = current.gameTime() - historicalGameTime;
        Map<ChunkTicks, ChunkTicks> rebased = new IdentityHashMap<>();
        List<Frame> branch = new ArrayList<>(frames.size());
        for (Frame frame : frames) {
            Map<ChunkRef, Change<ChunkTicks>> queues = new HashMap<>();
            frame.scheduledTicks().forEach((chunk, change) -> queues.put(chunk, new Change<>(
                rebaseQueue(change.before(), gameTimeOffset, rebased), rebaseQueue(change.after(), gameTimeOffset, rebased))));
            branch.add(new Frame(frame.olderTick() + tickOffset, frame.newerTick() + tickOffset,
                frame.olderGameTime() + gameTimeOffset, frame.newerGameTime() + gameTimeOffset,
                frame.blocks(), frame.entities(), frame.players(), frame.orbitingSouls(), queues,
                frame.olderSky(), frame.newerSky(), frame.chunks()));
        }
        frames.clear();
        frames.addAll(branch);
        previous = current;
    }

    private static ChunkTicks rebaseQueue(ChunkTicks ticks, long offset, Map<ChunkTicks, ChunkTicks> rebased) {
        if (ticks == null) return null;
        return rebased.computeIfAbsent(ticks, queue -> new ChunkTicks(
            rebaseTicks(queue.blocks(), offset), rebaseTicks(queue.fluids(), offset)));
    }

    private static <T> List<ScheduledTick<T>> rebaseTicks(List<ScheduledTick<T>> ticks, long offset) {
        return ticks.stream().map(tick -> new ScheduledTick<>(tick.type(), tick.pos(), tick.triggerTick() + offset,
            tick.priority(), tick.subTickOrder())).toList();
    }

    void resume(int pausedTicks) {
        if (pausedTicks <= 0 || previous == null) return;
        var shifted = frames.stream().map(frame -> frame.shift(pausedTicks)).toList();
        frames.clear();
        frames.addAll(shifted);
        previous = new Sample(previous.tick() + pausedTicks, previous.blockEntities(), previous.entities(),
            previous.players(), previous.orbitingSouls(), previous.sky(), previous.loadedChunks(),
            previous.scheduledTicks(), previous.gameTime());
    }

    private void append(MinecraftServer server, Frame frame) {
        frames.addLast(frame);
        for (ChunkRef chunk : frame.chunks()) {
            chunkUses.merge(chunk, 1, Integer::sum);
            retain(server, chunk);
        }
    }

    private void remove(Frame frame) {
        for (ChunkRef chunk : frame.chunks()) {
            chunkUses.computeIfPresent(chunk, (key, uses) -> uses == 1 ? null : uses - 1);
        }
    }

    private void retain(MinecraftServer server, ChunkRef chunk) {
        if (retainedChunks.contains(chunk) || chunk.get(server) == null) return;
        // A full-chunk ticket keeps history available without ticking the abandoned area.
        server.getLevel(chunk.dimension()).getChunkSource().addRegionTicket(HISTORY_TICKET, chunk.pos(), 0, chunk.pos());
        retainedChunks.add(chunk);
    }

    private void releaseUnused(MinecraftServer server) {
        retainedChunks.removeIf(chunk -> {
            if (chunkUses.containsKey(chunk)) return false;
            release(server, chunk);
            return true;
        });
    }

    private static void release(MinecraftServer server, ChunkRef chunk) {
        ServerLevel level = server.getLevel(chunk.dimension());
        if (level != null) level.getChunkSource().removeRegionTicket(HISTORY_TICKET, chunk.pos(), 0, chunk.pos());
    }

    private ChunkRef ref(ServerLevel level, LevelChunk chunk) {
        return chunkRefs.computeIfAbsent(chunk, key -> new ChunkRef(level.dimension(), chunk.getPos(), new WeakReference<>(key)));
    }

    private ChunkRef ref(ServerLevel level, ChunkPos pos) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
        return chunk == null ? null : ref(level, chunk);
    }

    private Sample capture(MinecraftServer server, int tick) {
        Set<ChunkRef> loadedChunks = new HashSet<>();
        Map<ChunkRef, ChunkTicks> scheduledTicks = new HashMap<>();
        Map<Location, BlockSnapshot> blockEntities = new HashMap<>();
        Map<EntityKey, EntityState> entities = new HashMap<>();
        Map<UUID, PlayerState> players = new HashMap<>();
        for (ServerLevel level : server.getAllLevels()) {
            var chunkMap = (AmonPastChunkMapAccessor) level.getChunkSource().chunkMap;
            for (var holder : chunkMap.requiem$pastChunks()) {
                var result = holder.getFullChunkFuture().getNow(null);
                LevelChunk chunk = result == null ? null : result.orElse(null);
                if (chunk == null) continue;
                ChunkRef ref = ref(level, chunk);
                loadedChunks.add(ref);
                var blockTicks = readTicks(chunk.getBlockTicks());
                var fluidTicks = readTicks(chunk.getFluidTicks());
                if (!blockTicks.isEmpty() || !fluidTicks.isEmpty()) {
                    ChunkTicks ticks = new ChunkTicks(blockTicks, fluidTicks);
                    ChunkTicks old = previous == null ? null : previous.scheduledTicks().get(ref);
                    scheduledTicks.put(ref, ticks.equals(old) ? old : ticks);
                }
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be.isRemoved()) continue;
                    BlockPos bePos = be.getBlockPos();
                    Location loc = new Location(ref, bePos.immutable());
                    BlockState state = chunk.getBlockState(bePos);
                    BlockSnapshot oldSnap = previous == null ? null : previous.blockEntities().get(loc);
                    blockEntities.put(loc, BlockSnapshot.capture(level, bePos, state, be, oldSnap));
                }
            }
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof ServerPlayer || entity.isRemoved()) continue;
                if (!entity.getType().canSerialize()) continue;
                EntityKey key = EntityKey.of(entity);
                ChunkRef chunk = ref(level, entity.chunkPosition());
                if (chunk == null) continue;
                EntityState old = previous == null ? null : previous.entities().get(key);
                entities.put(key, EntityState.capture(entity, chunk, old));
            }
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID id = player.getUUID();
            PlayerState old = previous == null ? null : previous.players().get(id);
            players.put(id, PlayerState.capture(player, ref(player.serverLevel(), player.chunkPosition()), old));
        }
        Map<UUID, PlayerSoulSnapshot> orbitingSouls = PlayerOrbitingSoulManager.captureAllSnapshots(server);
        ServerLevel overworld = server.overworld();
        var weather = server.getWorldData().overworldData();
        SkyState sky = new SkyState(overworld.getDayTime(), overworld.getRainLevel(1), overworld.getThunderLevel(1),
            weather.isRaining(), weather.isThundering(), weather.getClearWeatherTime(),
            weather.getRainTime(), weather.getThunderTime());
        return new Sample(tick, blockEntities, entities, players, orbitingSouls, sky, loadedChunks,
            scheduledTicks, overworld.getGameTime());
    }

    private Frame diff(MinecraftServer server, Sample older, Sample newer) {
        Map<Location, Change<BlockSnapshot>> blocks = new HashMap<>();
        blockEdits.forEach((location, before) -> {
            LevelChunk chunk = location.chunk().get(server);
            // Unavailable chunks are excluded when a preview opens.
            if (chunk == null) {
                blocks.put(location, new Change<>(before, null));
            } else {
                ServerLevel level = server.getLevel(location.chunk().dimension());
                BlockState afterState = chunk.getBlockState(location.pos());
                BlockEntity afterBe = afterState.hasBlockEntity() ? chunk.getBlockEntity(location.pos()) : null;
                BlockSnapshot after = level == null
                    ? new BlockSnapshot(afterState, null, null)
                    : BlockSnapshot.capture(level, location.pos(), afterState, afterBe, null);
                if (!before.equals(after)) {
                    blocks.put(location, new Change<>(before, after));
                }
            }
        });
        older.blockEntities().forEach((loc, before) -> {
            if (blocks.containsKey(loc)) return;
            BlockSnapshot after = newer.blockEntities().get(loc);
            if (after != null && before != after && !before.equals(after)
                    && older.loadedChunks().contains(loc.chunk()) && newer.loadedChunks().contains(loc.chunk())) {
                blocks.put(loc, new Change<>(before, after));
            }
        });
        Map<EntityKey, Change<EntityState>> entities = diff(older.entities(), newer.entities(),
            (key, change) -> (change.before() != null || !loadedEntities.contains(key))
                && (change.after() != null || !unloadedEntities.contains(key)));
        Map<ChunkRef, Change<ChunkTicks>> scheduledTicks = diff(older.scheduledTicks(), newer.scheduledTicks(),
            (chunk, change) -> older.loadedChunks().contains(chunk) && newer.loadedChunks().contains(chunk));
        Map<UUID, Change<PlayerState>> players = diff(older.players(), newer.players(),
            (key, change) -> change.before() != null && change.after() != null);
        Map<UUID, Change<PlayerSoulSnapshot>> orbitingSouls = diff(older.orbitingSouls(), newer.orbitingSouls(),
            (key, change) -> !Objects.equals(change.before(), change.after()));
        Set<ChunkRef> chunks = new HashSet<>();
        blocks.keySet().forEach(location -> chunks.add(location.chunk()));
        chunks.addAll(scheduledTicks.keySet());
        entities.values().forEach(change -> collectChunks(chunks, change));
        players.values().forEach(change -> collectPlayerChunks(chunks, change));
        return new Frame(older.tick(), newer.tick(), older.gameTime(), newer.gameTime(), blocks,
            entities, players, orbitingSouls, scheduledTicks, older.sky(), newer.sky(), chunks);
    }

    private static <T> List<ScheduledTick<T>> readTicks(TickContainerAccess<T> access) {
        LevelChunkTicks<T> ticks = (LevelChunkTicks<T>) access;
        if (ticks.count() == 0) return List.of();
        return ticks.getAll().sorted(ScheduledTick.DRAIN_ORDER).toList();
    }

    private static void collectChunks(Set<ChunkRef> chunks, Change<EntityState> change) {
        if (change.before() != null && change.before().chunk() != null) chunks.add(change.before().chunk());
        if (change.after() != null && change.after().chunk() != null) chunks.add(change.after().chunk());
    }

    private static void collectPlayerChunks(Set<ChunkRef> chunks, Change<PlayerState> change) {
        if (change.before() != null && change.before().chunk() != null) chunks.add(change.before().chunk());
        if (change.after() != null && change.after().chunk() != null) chunks.add(change.after().chunk());
    }

    private static <K, V> Map<K, Change<V>> diff(Map<K, V> older, Map<K, V> newer,
            BiPredicate<K, Change<V>> include) {
        Map<K, Change<V>> changes = new HashMap<>();
        older.forEach((key, before) -> {
            V after = newer.get(key);
            if (!Objects.equals(before, after)) {
                Change<V> change = new Change<>(before, after);
                if (include.test(key, change)) changes.put(key, change);
            }
        });
        newer.forEach((key, after) -> {
            if (!older.containsKey(key)) {
                Change<V> change = new Change<>(null, after);
                if (include.test(key, change)) changes.put(key, change);
            }
        });
        return changes;
    }

    static @Nullable CompoundTag captureNormalizedEntityNbt(Entity entity) {
        CompoundTag tag = new CompoundTag();
        entity.saveWithoutId(tag);
        for (String key : VOLATILE_ENTITY_KEYS) {
            tag.remove(key);
        }
        return tag;
    }

    record ChunkRef(ResourceKey<Level> dimension, ChunkPos pos, WeakReference<LevelChunk> chunk) {
        LevelChunk get(MinecraftServer server) {
            ServerLevel level = server.getLevel(dimension);
            LevelChunk original = chunk.get();
            if (level == null || original == null) return null;
            return level.getChunkSource().getChunkNow(pos.x, pos.z) == original ? original : null;
        }
    }

    record Location(ChunkRef chunk, BlockPos pos) { }

    record BlockSnapshot(BlockState state, @Nullable CompoundTag blockEntity, @Nullable PixelgoreCompat.BrainOrigin brainOrigin) {
        static BlockSnapshot capture(ServerLevel level, BlockPos pos, BlockState state,
                @Nullable BlockEntity be, @Nullable BlockSnapshot old) {
            CompoundTag beTag = be == null ? null : be.saveWithFullMetadata(level.registryAccess());
            PixelgoreCompat.BrainOrigin origin = PixelgoreCompat.isDemonicBrainBlock(state)
                ? PhenexBrainMinigameManager.getBlockOrigin(level, pos) : null;
            if (origin != null && !origin.trapsPlayer()) origin = null;
            if (old != null && old.state() == state
                    && Objects.equals(old.blockEntity(), beTag)
                    && Objects.equals(old.brainOrigin(), origin)) {
                return old;
            }
            return new BlockSnapshot(state, beTag, origin);
        }
    }

    record EntityKey(ResourceKey<Level> dimension, UUID id) {
        static EntityKey of(Entity entity) {
            return new EntityKey(entity.level().dimension(), entity.getUUID());
        }
    }

    record AggressionState(
            @Nullable UUID targetUuid,
            boolean aggressive,
            @Nullable UUID lastHurtByMobUuid,
            int hurtByMobAgeTicks,
            @Nullable UUID lastHurtByPlayerUuid,
            int lastHurtByPlayerTime,
            int angerTime,
            @Nullable UUID angerTarget,
            @Nullable UUID brainAttackTarget,
            long brainAttackTargetExpiry,
            @Nullable UUID brainAngryAt,
            long brainAngryAtExpiry,
            @Nullable UUID brainHurtByEntity,
            long brainHurtByEntityExpiry,
            @Nullable UUID brainAvoidTarget,
            long brainAvoidTargetExpiry,
            boolean brainUniversalAnger) {

        static AggressionState capture(LivingEntity living, @Nullable AggressionState old) {
            UUID targetUuid = null;
            boolean aggressive = false;
            if (living instanceof Mob mob) {
                LivingEntity target = mob.getTarget();
                targetUuid = target == null ? null : target.getUUID();
                aggressive = mob.isAggressive();
            }
            AmonPastLivingAccessor acc = (AmonPastLivingAccessor) living;
            LivingEntity lastHurtByMob = living.getLastHurtByMob();
            UUID lastHurtByMobUuid = lastHurtByMob == null ? null : lastHurtByMob.getUUID();
            int hurtByMobAge = lastHurtByMob == null ? -1 : Math.max(0, living.tickCount - acc.requiem$getLastHurtByMobTimestamp());
            var lastHurtByPlayer = acc.requiem$getLastHurtByPlayer();
            UUID lastHurtByPlayerUuid = lastHurtByPlayer == null ? null : lastHurtByPlayer.getUUID();
            int lastHurtByPlayerTime = lastHurtByPlayer == null ? 0 : acc.requiem$getLastHurtByPlayerTime();

            int angerTime = 0;
            UUID angerTarget = null;
            if (living instanceof NeutralMob neutral) {
                angerTime = neutral.getRemainingPersistentAngerTime();
                angerTarget = neutral.getPersistentAngerTarget();
            }

            UUID brainAttackTarget = null;
            long brainAttackExpiry = 0L;
            UUID brainAngryAt = null;
            long brainAngryAtExpiry = 0L;
            UUID brainHurtByEntity = null;
            long brainHurtByExpiry = 0L;
            UUID brainAvoidTarget = null;
            long brainAvoidExpiry = 0L;
            boolean brainUniversalAnger = false;

            Brain<?> brain = living.getBrain();
            if (brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_PRESENT)) {
                LivingEntity e = brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
                if (e != null) {
                    brainAttackTarget = e.getUUID();
                    brainAttackExpiry = brain.getTimeUntilExpiry(MemoryModuleType.ATTACK_TARGET);
                }
            }
            if (brain.checkMemory(MemoryModuleType.ANGRY_AT, MemoryStatus.VALUE_PRESENT)) {
                brainAngryAt = brain.getMemory(MemoryModuleType.ANGRY_AT).orElse(null);
                if (brainAngryAt != null) {
                    brainAngryAtExpiry = brain.getTimeUntilExpiry(MemoryModuleType.ANGRY_AT);
                }
            }
            if (brain.checkMemory(MemoryModuleType.HURT_BY_ENTITY, MemoryStatus.VALUE_PRESENT)) {
                LivingEntity e = brain.getMemory(MemoryModuleType.HURT_BY_ENTITY).orElse(null);
                if (e != null) {
                    brainHurtByEntity = e.getUUID();
                    brainHurtByExpiry = brain.getTimeUntilExpiry(MemoryModuleType.HURT_BY_ENTITY);
                }
            }
            if (brain.checkMemory(MemoryModuleType.AVOID_TARGET, MemoryStatus.VALUE_PRESENT)) {
                LivingEntity e = brain.getMemory(MemoryModuleType.AVOID_TARGET).orElse(null);
                if (e != null) {
                    brainAvoidTarget = e.getUUID();
                    brainAvoidExpiry = brain.getTimeUntilExpiry(MemoryModuleType.AVOID_TARGET);
                }
            }
            if (brain.checkMemory(MemoryModuleType.UNIVERSAL_ANGER, MemoryStatus.VALUE_PRESENT)) {
                brainUniversalAnger = Boolean.TRUE.equals(brain.getMemory(MemoryModuleType.UNIVERSAL_ANGER).orElse(false));
            }

            AggressionState state = new AggressionState(
                targetUuid, aggressive, lastHurtByMobUuid, hurtByMobAge,
                lastHurtByPlayerUuid, lastHurtByPlayerTime, angerTime, angerTarget,
                brainAttackTarget, brainAttackExpiry, brainAngryAt, brainAngryAtExpiry,
                brainHurtByEntity, brainHurtByExpiry, brainAvoidTarget, brainAvoidExpiry,
                brainUniversalAnger
            );
            return state.equals(old) ? old : state;
        }
    }

    record EntityState(
            ResourceKey<Level> dimension,
            ChunkRef chunk,
            EntityType<?> type,
            Vec3 position,
            Vec3 velocity,
            float yaw,
            float pitch,
            float headYaw,
            float bodyYaw,
            float health,
            float absorption,
            int hurtTime,
            int hurtDuration,
            int deathTime,
            int invulnerableTime,
            int fireTicks,
            int airSupply,
            boolean dead,
            @Nullable UUID vehicle,
            @Nullable CompoundTag nbt,
            @Nullable AggressionState aggression) {

        static EntityState capture(Entity entity, ChunkRef chunk, @Nullable EntityState old) {
            Entity vehicle = entity.getVehicle();
            float health = entity instanceof LivingEntity living ? living.getHealth() : 1.0F;
            float absorption = entity instanceof LivingEntity living ? living.getAbsorptionAmount() : 0.0F;
            int hurtTime = entity instanceof LivingEntity living ? living.hurtTime : 0;
            int hurtDuration = entity instanceof LivingEntity living ? living.hurtDuration : 0;
            int deathTime = entity instanceof LivingEntity living ? living.deathTime : 0;
            float headYaw = entity instanceof LivingEntity living ? living.getYHeadRot() : entity.getYRot();
            float bodyYaw = entity instanceof LivingEntity living ? living.yBodyRot : entity.getYRot();
            boolean dead = entity instanceof LivingEntity living && living.isDeadOrDying();

            CompoundTag rawNbt = captureNormalizedEntityNbt(entity);
            CompoundTag nbt = (old != null && Objects.equals(old.nbt(), rawNbt)) ? old.nbt() : rawNbt;
            AggressionState aggression = entity instanceof LivingEntity living
                ? AggressionState.capture(living, old == null ? null : old.aggression()) : null;

            EntityState state = new EntityState(
                entity.level().dimension(),
                chunk,
                entity.getType(),
                entity.position(),
                entity.getDeltaMovement(),
                entity.getYRot(),
                entity.getXRot(),
                headYaw,
                bodyYaw,
                health,
                absorption,
                hurtTime,
                hurtDuration,
                deathTime,
                entity.invulnerableTime,
                entity.getRemainingFireTicks(),
                entity.getAirSupply(),
                dead,
                vehicle == null ? null : vehicle.getUUID(),
                nbt,
                aggression
            );
            return state.equals(old) ? old : state;
        }
    }

    record PlayerState(
            ResourceKey<Level> dimension,
            ChunkRef chunk,
            Vec3 position,
            Vec3 velocity,
            float yaw,
            float pitch,
            float health,
            float absorption,
            int hurtTime,
            int hurtDuration,
            int deathTime,
            int invulnerableTime,
            int fireTicks,
            int airSupply,
            boolean dead,
            @Nullable UUID vehicle,
            ListTag inventoryTag,
            int selectedSlot,
            ListTag enderChestTag,
            CompoundTag foodTag,
            int xpLevel,
            float xpProgress,
            int totalXp,
            ListTag effectsTag) {

        static PlayerState capture(ServerPlayer player, ChunkRef chunk, @Nullable PlayerState old) {
            Entity vehicle = player.getVehicle();
            ListTag inv = player.getInventory().save(new ListTag());
            ListTag ender = player.getEnderChestInventory().createTag(player.registryAccess());
            CompoundTag food = new CompoundTag();
            player.getFoodData().addAdditionalSaveData(food);
            ListTag effects = new ListTag();
            for (MobEffectInstance inst : player.getActiveEffects()) {
                Tag saved = inst.save();
                effects.add(saved);
            }

            ListTag keptInv = (old != null && old.inventoryTag().equals(inv)) ? old.inventoryTag() : inv;
            ListTag keptEnder = (old != null && old.enderChestTag().equals(ender)) ? old.enderChestTag() : ender;
            CompoundTag keptFood = (old != null && old.foodTag().equals(food)) ? old.foodTag() : food;
            ListTag keptEffects = (old != null && old.effectsTag().equals(effects)) ? old.effectsTag() : effects;

            PlayerState state = new PlayerState(
                player.level().dimension(),
                chunk,
                player.position(),
                player.getDeltaMovement(),
                player.getYRot(),
                player.getXRot(),
                player.getHealth(),
                player.getAbsorptionAmount(),
                player.hurtTime,
                player.hurtDuration,
                player.deathTime,
                player.invulnerableTime,
                player.getRemainingFireTicks(),
                player.getAirSupply(),
                player.isDeadOrDying(),
                vehicle == null ? null : vehicle.getUUID(),
                keptInv,
                player.getInventory().selected,
                keptEnder,
                keptFood,
                player.experienceLevel,
                player.experienceProgress,
                player.totalExperience,
                keptEffects
            );
            return state.equals(old) ? old : state;
        }

        boolean isAlive() {
            return !dead && health > 0.0F;
        }
    }

    record Change<T>(T before, T after) {
        T at(boolean backwards) {
            return backwards ? before : after;
        }
    }

    record SkyState(long time, float rain, float thunder, boolean raining, boolean thundering,
            int clearWeatherTime, int rainTime, int thunderTime) { }

    record ChunkTicks(List<ScheduledTick<Block>> blocks, List<ScheduledTick<Fluid>> fluids) { }

    private record Sample(
            int tick,
            Map<Location, BlockSnapshot> blockEntities,
            Map<EntityKey, EntityState> entities,
            Map<UUID, PlayerState> players,
            Map<UUID, PlayerSoulSnapshot> orbitingSouls,
            SkyState sky,
            Set<ChunkRef> loadedChunks,
            Map<ChunkRef, ChunkTicks> scheduledTicks,
            long gameTime) { }

    record Frame(
            int olderTick,
            int newerTick,
            long olderGameTime,
            long newerGameTime,
            Map<Location, Change<BlockSnapshot>> blocks,
            Map<EntityKey, Change<EntityState>> entities,
            Map<UUID, Change<PlayerState>> players,
            Map<UUID, Change<PlayerSoulSnapshot>> orbitingSouls,
            Map<ChunkRef, Change<ChunkTicks>> scheduledTicks,
            SkyState olderSky,
            SkyState newerSky,
            Set<ChunkRef> chunks) {
        Frame shift(int ticks) {
            return new Frame(olderTick + ticks, newerTick + ticks, olderGameTime, newerGameTime, blocks,
                entities, players, orbitingSouls, scheduledTicks, olderSky, newerSky, chunks);
        }
    }
}
