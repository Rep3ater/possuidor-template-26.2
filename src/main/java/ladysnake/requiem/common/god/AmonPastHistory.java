package ladysnake.requiem.common.god;

import ladysnake.requiem.mixin.common.AmonPastChunkMapAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickContainerAccess;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiPredicate;

/** In-memory changes between consecutive samples, with block edits recorded as they happen. */
final class AmonPastHistory {
    static final int LIMIT_TICKS = 60 * 20;
    static final int SAMPLE_TICKS = 4;

    private static final TicketType<ChunkPos> HISTORY_TICKET = TicketType.create(
        "requiem_amon_past", Comparator.comparingLong(ChunkPos::toLong));

    private final Set<ChunkRef> retainedChunks = new HashSet<>();
    private final Map<ChunkRef, Integer> chunkUses = new HashMap<>();
    private final ArrayDeque<Frame> frames = new ArrayDeque<>();
    private final Map<LevelChunk, ChunkRef> chunkRefs = new WeakHashMap<>();
    private final Map<Location, BlockState> blockEdits = new HashMap<>();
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
        blockEdits.putIfAbsent(new Location(reference, pos.immutable()), old);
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
            if (tick != previous.tick() || !frame.blocks().isEmpty() || !frame.blockEntities().isEmpty()
                    || !frame.entities().isEmpty() || !frame.players().isEmpty() || !frame.scheduledTicks().isEmpty()) append(server, frame);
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
            var blockEntities = new HashMap<>(frame.blockEntities());
            var entities = new HashMap<>(frame.entities());
            var queues = new HashMap<>(frame.scheduledTicks());
            blocks.keySet().removeIf(location -> unavailable.contains(location.chunk()));
            blockEntities.keySet().removeIf(location -> unavailable.contains(location.chunk()));
            entities.keySet().removeIf(key -> unavailableEntities.contains(key.id()));
            queues.keySet().removeAll(unavailable);
            return new Frame(frame.olderTick(), frame.newerTick(), frame.olderGameTime(), frame.newerGameTime(),
                blocks, blockEntities, entities, frame.players(), queues, frame.olderSky(), frame.newerSky(), frame.chunks());
        }).toList();
    }

    private static boolean inUnavailableChunk(EntityState state, Set<ChunkRef> unavailable) {
        return state != null && unavailable.contains(state.chunk());
    }

    boolean hasLivingSnapshot(UUID player) {
        EntityState present = previous == null ? null : previous.players().get(player);
        if (present != null && present.data().getFloat("Health") > 0) return true;
        for (Frame frame : frames) {
            var change = frame.players().get(player);
            if (change != null && change.before().data().getFloat("Health") > 0) return true;
        }
        return false;
    }

    Map<UUID, EntityState> presentPlayers() {
        return previous.players();
    }

    Map<ChunkRef, ChunkTicks> presentTicks() {
        return previous.scheduledTicks();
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
                frame.blocks(), frame.blockEntities(), frame.entities(), frame.players(), queues,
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
            previous.players(), previous.sky(), previous.loadedChunks(), previous.scheduledTicks(), previous.gameTime());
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
        Map<Location, CompoundTag> blockEntities = new HashMap<>();
        Set<ChunkRef> loadedChunks = new HashSet<>();
        Map<ChunkRef, ChunkTicks> scheduledTicks = new HashMap<>();
        Map<EntityKey, EntityState> entities = new HashMap<>();
        Map<UUID, EntityState> players = new HashMap<>();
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
                for (BlockPos pos : chunk.getBlockEntitiesPos()) {
                    CompoundTag data = chunk.getBlockEntityNbtForSaving(pos, level.registryAccess());
                    if (data == null) continue;
                    data.remove("keepPacked");
                    Location location = new Location(ref, pos.immutable());
                    CompoundTag old = previous == null ? null : previous.blockEntities().get(location);
                    blockEntities.put(location, data.equals(old) ? old : data);
                }
            }
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof ServerPlayer || entity.isRemoved()) continue;
                String type = entity.getEncodeId();
                if (type == null) continue;
                EntityKey key = EntityKey.of(entity);
                ChunkRef chunk = ref(level, entity.chunkPosition());
                if (chunk == null) continue;
                EntityState old = previous == null ? null : previous.entities().get(key);
                entities.put(key, EntityState.capture(entity, chunk, type, old));
            }
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID id = player.getUUID();
            EntityState old = previous == null ? null : previous.players().get(id);
            players.put(id, EntityState.capture(player, ref(player.serverLevel(), player.chunkPosition()), null, old));
        }
        ServerLevel overworld = server.overworld();
        var weather = server.getWorldData().overworldData();
        SkyState sky = new SkyState(overworld.getDayTime(), overworld.getRainLevel(1), overworld.getThunderLevel(1),
            weather.isRaining(), weather.isThundering(), weather.getClearWeatherTime(),
            weather.getRainTime(), weather.getThunderTime());
        return new Sample(tick, blockEntities, entities, players, sky, loadedChunks, scheduledTicks, overworld.getGameTime());
    }

    private Frame diff(MinecraftServer server, Sample older, Sample newer) {
        Map<Location, Change<BlockState>> blocks = new HashMap<>();
        blockEdits.forEach((location, before) -> {
            LevelChunk chunk = location.chunk().get(server);
            // Unavailable chunks are excluded when a preview opens.
            BlockState after = chunk == null ? null : chunk.getBlockState(location.pos());
            if (before != after) blocks.put(location, new Change<>(before, after));
        });
        Map<Location, Change<CompoundTag>> blockEntities = diff(older.blockEntities(), newer.blockEntities(),
            (key, change) -> older.loadedChunks().contains(key.chunk()) && newer.loadedChunks().contains(key.chunk())
                || blocks.containsKey(key));
        Map<EntityKey, Change<EntityState>> entities = diff(older.entities(), newer.entities(),
            (key, change) -> (change.before() != null || !loadedEntities.contains(key))
                && (change.after() != null || !unloadedEntities.contains(key)));
        Map<ChunkRef, Change<ChunkTicks>> scheduledTicks = diff(older.scheduledTicks(), newer.scheduledTicks(),
            (chunk, change) -> older.loadedChunks().contains(chunk) && newer.loadedChunks().contains(chunk));
        Map<UUID, Change<EntityState>> players = diff(older.players(), newer.players(), (key, change) -> change.before() != null && change.after() != null);
        Set<ChunkRef> chunks = new HashSet<>();
        blocks.keySet().forEach(location -> chunks.add(location.chunk()));
        blockEntities.keySet().forEach(location -> chunks.add(location.chunk()));
        chunks.addAll(scheduledTicks.keySet());
        entities.values().forEach(change -> collectChunks(chunks, change));
        players.values().forEach(change -> collectChunks(chunks, change));
        return new Frame(older.tick(), newer.tick(), older.gameTime(), newer.gameTime(), blocks, blockEntities,
            entities, players, scheduledTicks, older.sky(), newer.sky(), chunks);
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

    private static <K, V> Map<K, Change<V>> diff(Map<K, V> older, Map<K, V> newer,
            BiPredicate<K, Change<V>> include) {
        Map<K, Change<V>> changes = new HashMap<>();
        older.forEach((key, before) -> {
            V after = newer.get(key);
            if (before != after) {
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

    record ChunkRef(ResourceKey<Level> dimension, ChunkPos pos, WeakReference<LevelChunk> chunk) {
        LevelChunk get(MinecraftServer server) {
            ServerLevel level = server.getLevel(dimension);
            LevelChunk original = chunk.get();
            if (level == null || original == null) return null;
            return level.getChunkSource().getChunkNow(pos.x, pos.z) == original ? original : null;
        }
    }

    record Location(ChunkRef chunk, BlockPos pos) { }

    record EntityKey(ResourceKey<Level> dimension, UUID id) {
        static EntityKey of(Entity entity) {
            return new EntityKey(entity.level().dimension(), entity.getUUID());
        }
    }

    record EntityState(ResourceKey<Level> dimension, ChunkRef chunk, Vec3 position, float yaw, float pitch,
            UUID vehicle, CompoundTag data) {
        static EntityState capture(Entity entity, ChunkRef chunk, String type, EntityState old) {
            CompoundTag data = entity.saveWithoutId(new CompoundTag());
            if (type != null) data.putString("id", type);
            data.remove("Passengers");
            Entity vehicle = entity.getVehicle();
            EntityState state = new EntityState(entity.level().dimension(), chunk, entity.position(),
                entity.getYRot(), entity.getXRot(), vehicle == null ? null : vehicle.getUUID(), data);
            return state.equals(old) ? old : state;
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

    private record Sample(int tick, Map<Location, CompoundTag> blockEntities, Map<EntityKey, EntityState> entities,
            Map<UUID, EntityState> players, SkyState sky, Set<ChunkRef> loadedChunks,
            Map<ChunkRef, ChunkTicks> scheduledTicks, long gameTime) { }

    record Frame(int olderTick, int newerTick, long olderGameTime, long newerGameTime,
            Map<Location, Change<BlockState>> blocks, Map<Location, Change<CompoundTag>> blockEntities,
            Map<EntityKey, Change<EntityState>> entities, Map<UUID, Change<EntityState>> players,
            Map<ChunkRef, Change<ChunkTicks>> scheduledTicks, SkyState olderSky, SkyState newerSky,
            Set<ChunkRef> chunks) {
        Frame shift(int ticks) {
            return new Frame(olderTick + ticks, newerTick + ticks, olderGameTime, newerGameTime, blocks, blockEntities,
                entities, players, scheduledTicks, olderSky, newerSky, chunks);
        }
    }
}

