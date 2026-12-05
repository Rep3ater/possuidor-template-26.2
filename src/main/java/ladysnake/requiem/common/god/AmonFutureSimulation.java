package ladysnake.requiem.common.god;

import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.entity.RequiemEntities;
import ladysnake.requiem.common.ghost.ParmenidesProjectionEntity;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** A discarded, same-dimension timeline copied into a private remote sector. */
public final class AmonFutureSimulation {
    private static final String ACTIVE = "requiem:amon_future_active";
    private static final String RESET = "requiem:amon_future_reset";
    private static final String SESSION = "requiem:amon_future_session";
    private static final String BODY_PREFIX = "requiem:amon_future_body:";
    private static final int RADIUS = 16;
    private static final int SECTOR_SIZE = 256;
    private static final int SECTOR_BASE = 128;
    private static final int SECTOR_COUNT = 256;
    private static final int MAX_SECTOR_CANDIDATES = 32;
    private static final int SECTOR_TICKET_RADIUS = 2;
    private static final int SECTOR_TICKET_TTL_TICKS = 20 * 60;
    private static final TicketType<ChunkPos> SECTOR_TICKET = TicketType.create(
        "amon_sector", Comparator.comparingLong(ChunkPos::toLong), SECTOR_TICKET_TTL_TICKS);
    private static final Set<Integer> ACTIVE_SECTORS = new HashSet<>();
    private static final Map<ResourceKey<Level>, Set<Integer>> BLOCKED_SECTORS = new HashMap<>();

    private AmonFutureSimulation() { }

    public static boolean isActive(ServerPlayer player) {
        return player.getPersistentData().getBoolean(ACTIVE);
    }

    public static boolean isProtected(ServerPlayer player) {
        return isActive(player) || AmonPresentConstruction.isProtected(player);
    }

    /** ALT press starts the isolated sector; release restores the snapshot and discards it. */
    public static void handleInput(ServerPlayer player, boolean pressed) {
        if (AmonPastRewind.isScrubbing(player.serverLevel().getServer())) return;
        if (!isProtected(player) && AmonTemporalModes.getMode(player) == AmonTemporalModes.Mode.PAST) {
            if (pressed) AmonPastRewind.open(player);
            return;
        }
        if (AmonTemporalModes.getMode(player) == AmonTemporalModes.Mode.PRESENT
                || AmonPresentConstruction.isProtected(player)) {
            AmonPresentConstruction.handleInput(player, pressed);
            return;
        }
        if (!pressed) {
            if (isActive(player)) exit(player);
            return;
        }
        if (!isActive(player) && player.getTags().contains(AmonTemporalModes.TAG)
                && AmonTemporalModes.getMode(player) == AmonTemporalModes.Mode.FUTURE) enter(player);
    }

    private static void enter(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos origin = player.blockPosition();
        int centerY = level.getMaxBuildHeight() - RADIUS - 8;
        int sector = reserveSector(level, player.getUUID(), origin, centerY);
        if (sector < 0) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("No free Future Simulation sector is available."), true);
            return;
        }
        BlockPos center = sectorCenter(sector, centerY);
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
            copyRegion(level, origin, offsetX, offsetY, offsetZ);
            copyEntities(level, origin, offsetX, offsetY, offsetZ);
            buildBoundary(level, center);
            player.getPersistentData().putBoolean(ACTIVE, true);
            player.getPersistentData().put(SESSION, session);
            if (!createStationaryBody(player, level, session)) {
                throw new IllegalStateException("Could not create the stationary Amon body");
            }
            player.teleportTo(player.getX() + offsetX, player.getY() + offsetY, player.getZ() + offsetZ);
            PacketDistributor.sendToPlayer(player, new RequiemNetworking.AmonSimulationStatePayload(RequiemNetworking.AmonVisualMode.FUTURE));
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Future Simulation entered. Release ALT to return."), true);
        } catch (Throwable failure) {
            if (isActive(player)) {
                finishSession(player, session);
            } else {
                clearSector(level, center);
                ACTIVE_SECTORS.remove(sector);
            }
            Requiem.LOGGER.error("Could not create Amon future simulation for {}", player.getGameProfile().getName(), failure);
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Future Simulation could not be prepared; you remain in reality."), true);
        }
    }

    static void copyRegion(ServerLevel level, BlockPos origin, int offsetX, int offsetY, int offsetZ) {
        BlockPos.MutableBlockPos to = new BlockPos.MutableBlockPos();
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        forEachNonAirBlock(level,
            origin.getX() - RADIUS, origin.getX() + RADIUS,
            origin.getY() - RADIUS, origin.getY() + RADIUS,
            origin.getZ() - RADIUS, origin.getZ() + RADIUS,
            (from, state) -> {
                to.set(from.getX() + offsetX, from.getY() + offsetY, from.getZ() + offsetZ);
                level.setBlock(to, state, flags);
                if (state.hasBlockEntity()) {
                    BlockEntity source = level.getBlockEntity(from);
                    BlockEntity copy = level.getBlockEntity(to);
                    if (source != null && copy != null) {
                        CompoundTag data = source.saveWithFullMetadata(level.registryAccess());
                        data.putInt("x", to.getX());
                        data.putInt("y", to.getY());
                        data.putInt("z", to.getZ());
                        copy.loadWithComponents(data, level.registryAccess());
                        copy.setChanged();
                    }
                }
                return true;
            });
    }

    static void copyEntities(ServerLevel level, BlockPos origin, int offsetX, int offsetY, int offsetZ) {
        AABB box = new AABB(origin).inflate(RADIUS);
        for (Entity original : level.getEntitiesOfClass(Entity.class, box,
                entity -> !(entity instanceof Player) && !entity.isPassenger()
                    && entity.getPassengers().isEmpty() && isSimulatable(entity))) {
            CompoundTag data = new CompoundTag();
            original.saveWithoutId(data);
            data.remove("UUID");
            data.remove("UUIDMost");
            data.remove("UUIDLeast");
            Entity copy = original.getType().create(level);
            if (copy == null) continue;
            copy.load(data);
            copy.setUUID(UUID.randomUUID());
            copy.moveTo(original.getX() + offsetX, original.getY() + offsetY, original.getZ() + offsetZ,
                original.getYRot(), original.getXRot());
            level.addFreshEntity(copy);
        }
    }

    private static boolean isSimulatable(Entity entity) {
        return entity instanceof net.minecraft.world.entity.Mob || entity instanceof Projectile
            || entity instanceof ItemEntity || entity instanceof PrimedTnt || entity instanceof FallingBlockEntity;
    }

    static BlockPos sectorCenter(int sector, int centerY) {
        return new BlockPos((SECTOR_BASE + sector) * SECTOR_SIZE + 64, centerY, 0);
    }

    /** Asynchronously warms the player's preferred simulation sector while Present/Future mode is selected. */
    public static void prewarmSector(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos origin = player.blockPosition();
        Set<Integer> blocked = BLOCKED_SECTORS.get(level.dimension());
        int start = Math.floorMod(player.getUUID().hashCode(), SECTOR_COUNT);
        for (int i = 0; i < MAX_SECTOR_CANDIDATES; i++) {
            int sector = (start + i) % SECTOR_COUNT;
            if (ACTIVE_SECTORS.contains(sector) || (blocked != null && blocked.contains(sector))) continue;
            BlockPos center = sectorCenter(sector, 0);
            if (Math.abs(center.getX() - origin.getX()) <= RADIUS * 2
                    && Math.abs(center.getZ() - origin.getZ()) <= RADIUS * 2) continue;
            ChunkPos chunkPos = new ChunkPos(center);
            level.getChunkSource().addRegionTicket(SECTOR_TICKET, chunkPos, SECTOR_TICKET_RADIUS, chunkPos);
            return;
        }
    }

    static int reserveSector(ServerLevel level, UUID uuid, BlockPos origin, int centerY) {
        int start = Math.floorMod(uuid.hashCode(), SECTOR_COUNT);
        Set<Integer> blocked = BLOCKED_SECTORS.computeIfAbsent(level.dimension(), ignored -> new HashSet<>());
        for (int i = 0; i < MAX_SECTOR_CANDIDATES; i++) {
            int sector = (start + i) % SECTOR_COUNT;
            if (ACTIVE_SECTORS.contains(sector) || blocked.contains(sector)) continue;
            BlockPos center = sectorCenter(sector, centerY);
            if (Math.abs(center.getX() - origin.getX()) <= RADIUS * 2
                    && Math.abs(center.getZ() - origin.getZ()) <= RADIUS * 2) continue;
            if (isEmptySector(level, center)) {
                ChunkPos chunkPos = new ChunkPos(center);
                level.getChunkSource().addRegionTicket(SECTOR_TICKET, chunkPos, SECTOR_TICKET_RADIUS, chunkPos);
                ACTIVE_SECTORS.add(sector);
                return sector;
            }
            blocked.add(sector);
        }
        return -1;
    }

    static void releaseSector(int sector) {
        ACTIVE_SECTORS.remove(sector);
    }

    @FunctionalInterface
    interface NonAirVisitor {
        boolean visit(BlockPos.MutableBlockPos pos, BlockState state);
    }

    /** Iterates only non-air blocks inside a world box, skipping empty 16x16x16 chunk sections in O(1). */
    static boolean forEachNonAirBlock(ServerLevel level, int minX, int maxX, int minY, int maxY,
            int minZ, int maxZ, NonAirVisitor visitor) {
        int clampedMinY = Math.max(level.getMinBuildHeight(), minY);
        int clampedMaxY = Math.min(level.getMaxBuildHeight() - 1, maxY);
        if (clampedMinY > clampedMaxY) return true;

        int minCX = minX >> 4;
        int maxCX = maxX >> 4;
        int minCZ = minZ >> 4;
        int maxCZ = maxZ >> 4;
        int minSecY = clampedMinY >> 4;
        int maxSecY = clampedMaxY >> 4;

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int cx = minCX; cx <= maxCX; cx++) {
            for (int cz = minCZ; cz <= maxCZ; cz++) {
                LevelChunk chunk = level.getChunk(cx, cz);
                int xStart = Math.max(0, minX - (cx << 4));
                int xEnd = Math.min(15, maxX - (cx << 4));
                int zStart = Math.max(0, minZ - (cz << 4));
                int zEnd = Math.min(15, maxZ - (cz << 4));
                for (int secY = minSecY; secY <= maxSecY; secY++) {
                    int secIdx = chunk.getSectionIndexFromSectionY(secY);
                    if (secIdx < 0 || secIdx >= chunk.getSectionsCount()) continue;
                    LevelChunkSection section = chunk.getSection(secIdx);
                    if (section == null || section.hasOnlyAir()) continue;
                    int yStart = Math.max(0, clampedMinY - (secY << 4));
                    int yEnd = Math.min(15, clampedMaxY - (secY << 4));
                    for (int ly = yStart; ly <= yEnd; ly++) {
                        int wy = (secY << 4) + ly;
                        for (int lx = xStart; lx <= xEnd; lx++) {
                            int wx = (cx << 4) + lx;
                            for (int lz = zStart; lz <= zEnd; lz++) {
                                BlockState state = section.getBlockState(lx, ly, lz);
                                if (!state.isAir()) {
                                    pos.set(wx, wy, (cz << 4) + lz);
                                    if (!visitor.visit(pos, state)) return false;
                                }
                            }
                        }
                    }
                }
            }
        }
        return true;
    }

    private static boolean isEmptySector(ServerLevel level, BlockPos center) {
        int minY = center.getY() - RADIUS - 1;
        int maxY = center.getY() + RADIUS + 1;
        if (minY < level.getMinBuildHeight() || maxY >= level.getMaxBuildHeight()) return false;
        boolean allAir = forEachNonAirBlock(level,
            center.getX() - RADIUS - 1, center.getX() + RADIUS + 1,
            minY, maxY,
            center.getZ() - RADIUS - 1, center.getZ() + RADIUS + 1,
            (pos, state) -> false);
        if (!allAir) return false;
        AABB bounds = new AABB(center).inflate(RADIUS + 1);
        return level.getEntitiesOfClass(Player.class, bounds, entity -> true).isEmpty();
    }

    static void buildBoundary(ServerLevel level, BlockPos center) {
        int minY = Math.max(level.getMinBuildHeight(), center.getY() - RADIUS - 1);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, center.getY() + RADIUS + 1);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockState barrier = Blocks.BARRIER.defaultBlockState();
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        for (int d = -RADIUS - 1; d <= RADIUS + 1; d++) {
            for (int y = minY; y <= maxY; y++) {
                level.setBlock(pos.set(center.getX() + d, y, center.getZ() - RADIUS - 1), barrier, flags);
                level.setBlock(pos.set(center.getX() + d, y, center.getZ() + RADIUS + 1), barrier, flags);
                level.setBlock(pos.set(center.getX() - RADIUS - 1, y, center.getZ() + d), barrier, flags);
                level.setBlock(pos.set(center.getX() + RADIUS + 1, y, center.getZ() + d), barrier, flags);
            }
            for (int z = -RADIUS; z <= RADIUS; z++) {
                level.setBlock(pos.set(center.getX() + d, center.getY() - RADIUS - 1, center.getZ() + z), barrier, flags);
                level.setBlock(pos.set(center.getX() + d, center.getY() + RADIUS + 1, center.getZ() + z), barrier, flags);
            }
        }
    }

    static boolean createStationaryBody(ServerPlayer player, ServerLevel level, CompoundTag session) {
        ParmenidesProjectionEntity body = RequiemEntities.PARMENIDES_PROJECTION.create(level);
        if (body == null) return false;
        body.setDisplayProfile(player.getGameProfile());
        body.addTag(BODY_PREFIX + player.getUUID());
        body.setNoGravity(true);
        body.noPhysics = true;
        body.setInvulnerable(true);
        body.getAbilities().invulnerable = true;
        body.moveTo(session.getInt("x") + 0.5, session.getInt("y"), session.getInt("z") + 0.5,
            session.getFloat("yaw"), session.getFloat("pitch"));
        for (EquipmentSlot slot : EquipmentSlot.values()) body.setItemSlot(slot, player.getItemBySlot(slot).copy());
        if (!level.addFreshEntity(body)) return false;
        PacketDistributor.sendToPlayersTrackingEntity(body,
            new RequiemNetworking.OutOfBodyBodyPayload(body.getId(), true));
        return true;
    }

    public static boolean requestReset(ServerPlayer player) {
        if (!isActive(player)) return false;
        player.getPersistentData().putBoolean(RESET, true);
        return true;
    }

    public static void tickPlayer(ServerPlayer player) {
        AmonPresentConstruction.tickPlayer(player);
        if (!isActive(player)) return;
        CompoundTag session = player.getPersistentData().getCompound(SESSION);
        if (player.getPersistentData().getBoolean(RESET) || !player.getTags().contains(AmonTemporalModes.TAG)) {
            exit(player);
            return;
        }
        BlockPos center = new BlockPos(session.getInt("cx"), session.getInt("cy"), session.getInt("cz"));
        if (!new AABB(center).inflate(RADIUS).contains(player.position())) {
            player.teleportTo(center.getX() + 0.5, center.getY() + 1.0, center.getZ() + 0.5);
        }
        if (player.tickCount % 10 == 0) keepBodyStationary(player, session);
    }

    private static void keepBodyStationary(ServerPlayer player, CompoundTag session) {
        ServerLevel level = player.getServer().getLevel(dimension(session));
        if (level == null) return;
        String tag = BODY_PREFIX + player.getUUID();
        BlockPos origin = new BlockPos(session.getInt("x"), session.getInt("y"), session.getInt("z"));
        ParmenidesProjectionEntity body = level.getEntitiesOfClass(ParmenidesProjectionEntity.class,
            new AABB(origin).inflate(2), entity -> entity.getTags().contains(tag)).stream().findFirst().orElse(null);
        if (body == null) {
            if (!createStationaryBody(player, level, session)) {
                Requiem.LOGGER.warn("Could not recreate Amon's stationary body for {}", player.getGameProfile().getName());
            }
            return;
        }
        body.setPos(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);
        body.setYRot(session.getFloat("yaw"));
        body.setXRot(session.getFloat("pitch"));
        body.setYHeadRot(session.getFloat("yaw"));
        body.setYBodyRot(session.getFloat("yaw"));
        body.setDeltaMovement(Vec3.ZERO);
    }

    public static void exit(ServerPlayer player) {
        if (!isActive(player)) return;
        finishSession(player, player.getPersistentData().getCompound(SESSION).copy());
    }

    private static void finishSession(ServerPlayer player, CompoundTag session) {
        MinecraftServer server = player.getServer();
        if (server == null) return;
        ServerLevel level = server.getLevel(dimension(session));
        if (level == null) level = server.overworld();
        BlockPos origin = new BlockPos(session.getInt("x"), session.getInt("y"), session.getInt("z"));
        BlockPos center = new BlockPos(session.getInt("cx"), session.getInt("cy"), session.getInt("cz"));
        try {
            removeStationaryBody(level, player.getUUID(), origin);
        } catch (Throwable failure) {
            Requiem.LOGGER.error("Could not remove Amon's stationary body for {}", player.getGameProfile().getName(), failure);
        }
        try {
            clearSector(level, center);
        } catch (Throwable failure) {
            Requiem.LOGGER.error("Could not fully clear Amon's discarded future sector for {}", player.getGameProfile().getName(), failure);
        }
        try {
            restorePlayer(player, session.getCompound("player").copy());
        } catch (Throwable failure) {
            Requiem.LOGGER.error("Could not restore Amon's player snapshot for {}", player.getGameProfile().getName(), failure);
        }
        try {
            player.teleportTo(level, player.getX(), player.getY(), player.getZ(),
                Set.of(), session.getFloat("yaw"), session.getFloat("pitch"));
        } catch (Throwable failure) {
            Requiem.LOGGER.error("Could not return Amon to the saved position for {}", player.getGameProfile().getName(), failure);
        } finally {
            ACTIVE_SECTORS.remove(session.getInt("sector"));
            player.getPersistentData().remove(ACTIVE);
            player.getPersistentData().remove(SESSION);
            player.getPersistentData().remove(RESET);
            PacketDistributor.sendToPlayer(player, new RequiemNetworking.AmonSimulationStatePayload(RequiemNetworking.AmonVisualMode.NONE));
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Future Simulation discarded. Reality restored."), true);
        }
    }

    static void restorePlayer(ServerPlayer player, CompoundTag snapshot) {
        player.closeContainer();
        player.load(snapshot);
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastFullState();
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(player.getInventory().selected));
        player.resetSentInfo();
    }

    static void clearSector(ServerLevel level, BlockPos center) {
        for (Entity entity : level.getEntitiesOfClass(Entity.class, new AABB(center).inflate(RADIUS + 2),
                candidate -> !(candidate instanceof ServerPlayer))) entity.discard();
        BlockState air = Blocks.AIR.defaultBlockState();
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        forEachNonAirBlock(level,
            center.getX() - RADIUS - 1, center.getX() + RADIUS + 1,
            center.getY() - RADIUS - 1, center.getY() + RADIUS + 1,
            center.getZ() - RADIUS - 1, center.getZ() + RADIUS + 1,
            (pos, state) -> {
                net.minecraft.world.Clearable.tryClear(level.getBlockEntity(pos));
                level.setBlock(pos, air, flags);
                return true;
            });
    }

    static ResourceKey<Level> dimension(CompoundTag session) {
        return ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(session.getString("dimension")));
    }

    static void removeStationaryBody(ServerLevel level, UUID uuid, BlockPos origin) {
        String tag = BODY_PREFIX + uuid;
        for (ParmenidesProjectionEntity body : level.getEntitiesOfClass(ParmenidesProjectionEntity.class,
                new AABB(origin).inflate(RADIUS + 4), entity -> entity.getTags().contains(tag))) {
            PacketDistributor.sendToPlayersTrackingEntity(body,
                new RequiemNetworking.OutOfBodyBodyPayload(body.getId(), false));
            body.discard();
        }
    }

    public static void onLogin(ServerPlayer player) {
        AmonPresentConstruction.onLogin(player);
        if (isActive(player)) finishSession(player, player.getPersistentData().getCompound(SESSION).copy());
    }

    public static void onLogout(ServerPlayer player) {
        AmonPresentConstruction.onLogout(player);
        if (!isActive(player)) return;
        CompoundTag session = player.getPersistentData().getCompound(SESSION).copy();
        ServerLevel level = player.getServer().getLevel(dimension(session));
        if (level != null) {
            removeStationaryBody(level, player.getUUID(), new BlockPos(session.getInt("x"), session.getInt("y"), session.getInt("z")));
            clearSector(level, new BlockPos(session.getInt("cx"), session.getInt("cy"), session.getInt("cz")));
        }
    }

    public static void onClone(ServerPlayer original, ServerPlayer clone) {
        AmonPresentConstruction.onClone(original, clone);
        if (!isActive(original)) return;
        CompoundTag session = original.getPersistentData().getCompound(SESSION).copy();
        clone.getPersistentData().putBoolean(ACTIVE, true);
        clone.getPersistentData().put(SESSION, session);
        finishSession(clone, session);
    }
}
