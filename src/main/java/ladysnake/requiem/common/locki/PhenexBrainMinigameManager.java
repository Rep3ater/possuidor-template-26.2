package ladysnake.requiem.common.locki;

import ladysnake.requiem.common.block.DemonicBrainBlockEntity;
import ladysnake.requiem.common.network.RequiemNetworking;
import ladysnake.requiem.compat.PixelgoreCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative session manager for Phenex's Reverse Pac-Man Demonic Brain extraction minigame.
 * Works with both {@code pixelgore:demon_brain} and {@code requiem:demonic_brain} blocks/items.
 */
public final class PhenexBrainMinigameManager {
    private static final String ORIGIN_DATA_NAME = "requiem_demonic_brain_origins";
    private static final Map<UUID, ActiveSession> SESSIONS = new ConcurrentHashMap<>();
    private static final List<PendingPlacement> PENDING_PLACEMENTS = new ArrayList<>();

    public record ActiveSession(
        UUID sessionId,
        UUID playerUuid,
        ResourceLocation dimension,
        @Nullable BlockPos blockPos,
        int itemEntityId,
        PixelgoreCompat.BrainOrigin origin,
        long seed,
        long startedTick
    ) {}

    private record PendingPlacement(
        ResourceLocation dimension,
        BlockPos clickedPos,
        BlockPos adjacentPos,
        PixelgoreCompat.BrainOrigin origin,
        long expiresTick
    ) {}

    private static final class BrainOriginSavedData extends SavedData {
        final Map<String, PixelgoreCompat.BrainOrigin> origins = new HashMap<>();

        static String key(ResourceLocation dim, BlockPos pos) {
            return dim + "|" + pos.asLong();
        }

        static BrainOriginSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
            BrainOriginSavedData data = new BrainOriginSavedData();
            ListTag list = tag.getList("origins", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag item = list.getCompound(i);
                String k = item.getString("key");
                UUID uuid = item.hasUUID("uuid") ? item.getUUID("uuid") : null;
                data.origins.put(k, new PixelgoreCompat.BrainOrigin(
                    uuid,
                    item.getString("name"),
                    item.getBoolean("live"),
                    item.getBoolean("surgery")
                ));
            }
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag list = new ListTag();
            for (Map.Entry<String, PixelgoreCompat.BrainOrigin> entry : origins.entrySet()) {
                CompoundTag item = new CompoundTag();
                item.putString("key", entry.getKey());
                PixelgoreCompat.BrainOrigin o = entry.getValue();
                if (o.sourceUuid() != null) item.putUUID("uuid", o.sourceUuid());
                if (o.sourceName() != null && !o.sourceName().isBlank()) item.putString("name", o.sourceName());
                item.putBoolean("live", o.fromLivePlayer());
                item.putBoolean("surgery", o.fromMarbasSurgery());
                list.add(item);
            }
            tag.put("origins", list);
            return tag;
        }
    }

    private PhenexBrainMinigameManager() {}

    private static BrainOriginSavedData getOriginData(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
            new SavedData.Factory<>(BrainOriginSavedData::new, BrainOriginSavedData::load, null),
            ORIGIN_DATA_NAME
        );
    }

    public static void recordPlacementAttempt(ServerLevel level, BlockPos clickedPos, Direction face, ItemStack stack) {
        if (level == null || !PixelgoreCompat.isDemonicBrainItem(stack)) return;
        PixelgoreCompat.BrainOrigin origin = PixelgoreCompat.readBrainOrigin(stack);
        if (!origin.trapsPlayer()) return;
        PENDING_PLACEMENTS.add(new PendingPlacement(
            level.dimension().location(),
            clickedPos.immutable(),
            clickedPos.relative(face).immutable(),
            origin,
            level.getServer().getTickCount() + 2L
        ));
    }

    public static void tickPendingPlacements(MinecraftServer server) {
        if (server == null || PENDING_PLACEMENTS.isEmpty()) return;
        long now = server.getTickCount();
        Iterator<PendingPlacement> it = PENDING_PLACEMENTS.iterator();
        while (it.hasNext()) {
            PendingPlacement p = it.next();
            if (now > p.expiresTick()) {
                it.remove();
                continue;
            }
            for (ServerLevel level : server.getAllLevels()) {
                if (!level.dimension().location().equals(p.dimension())) continue;
                for (BlockPos candidate : new BlockPos[]{p.adjacentPos(), p.clickedPos()}) {
                    if (PixelgoreCompat.isDemonicBrainBlock(level.getBlockState(candidate))) {
                        saveBlockOrigin(level, candidate, p.origin());
                        it.remove();
                        break;
                    }
                }
                break;
            }
        }
    }

    public static void saveBlockOrigin(ServerLevel level, BlockPos pos, PixelgoreCompat.BrainOrigin origin) {
        if (level == null || pos == null || origin == null || !origin.trapsPlayer()) return;
        BrainOriginSavedData data = getOriginData(level.getServer());
        data.origins.put(BrainOriginSavedData.key(level.dimension().location(), pos), origin);
        data.setDirty();
    }

    public static PixelgoreCompat.BrainOrigin takeBlockOrigin(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return new PixelgoreCompat.BrainOrigin(null, "", false, false);
        BrainOriginSavedData data = getOriginData(level.getServer());
        PixelgoreCompat.BrainOrigin removed = data.origins.remove(BrainOriginSavedData.key(level.dimension().location(), pos));
        if (removed != null) {
            data.setDirty();
            return removed;
        }
        return new PixelgoreCompat.BrainOrigin(null, "", false, false);
    }

    public static PixelgoreCompat.BrainOrigin getBlockOrigin(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof DemonicBrainBlockEntity brainBe) {
            PixelgoreCompat.BrainOrigin beOrigin = brainBe.getOrigin();
            if (beOrigin.trapsPlayer()) return beOrigin;
        }
        BrainOriginSavedData data = getOriginData(level.getServer());
        PixelgoreCompat.BrainOrigin saved = data.origins.get(BrainOriginSavedData.key(level.dimension().location(), pos));
        return saved != null ? saved : new PixelgoreCompat.BrainOrigin(null, "", false, false);
    }

    public static boolean hasActiveSession(ServerPlayer player) {
        return player != null && SESSIONS.containsKey(player.getUUID());
    }

    public static boolean isBlockLocked(ServerLevel level, BlockPos pos) {
        ResourceLocation dim = level.dimension().location();
        for (ActiveSession session : SESSIONS.values()) {
            if (dim.equals(session.dimension()) && pos.equals(session.blockPos())) {
                return true;
            }
        }
        return false;
    }

    /** Starts extraction from a placed Demonic Brain block broken with a bare hand by Phenex. */
    public static boolean startFromBlock(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (player == null || !PhenexAbilitySystem.hasPhenexTag(player) || !player.getMainHandItem().isEmpty()) {
            return false;
        }
        if (!PixelgoreCompat.isDemonicBrainBlock(level.getBlockState(pos))) {
            return false;
        }
        if (isBlockLocked(level, pos) || SESSIONS.containsKey(player.getUUID())) {
            return false;
        }
        if (level.getBlockEntity(pos) instanceof DemonicBrainBlockEntity brainBe) {
            brainBe.setActiveMinigame(true);
        }
        PixelgoreCompat.BrainOrigin origin = getBlockOrigin(level, pos);
        UUID sessionId = UUID.randomUUID();
        long seed = level.random.nextLong();
        ActiveSession session = new ActiveSession(
            sessionId,
            player.getUUID(),
            level.dimension().location(),
            pos.immutable(),
            -1,
            origin,
            seed,
            level.getServer().getTickCount()
        );
        SESSIONS.put(player.getUUID(), session);
        sendOpenPacket(player, session);
        return true;
    }

    /** Starts extraction from a dropped Demonic Brain ItemEntity punched with a bare hand by Phenex. */
    public static boolean startFromItemEntity(ServerPlayer player, ServerLevel level, ItemEntity itemEntity) {
        if (player == null || itemEntity == null || itemEntity.isRemoved()) return false;
        if (!PhenexAbilitySystem.hasPhenexTag(player) || !player.getMainHandItem().isEmpty()) return false;
        if (!PixelgoreCompat.isDemonicBrainItem(itemEntity.getItem())) return false;
        if (SESSIONS.containsKey(player.getUUID())) return false;
        if (player.distanceToSqr(itemEntity) > 36.0D) return false;

        UUID sessionId = UUID.randomUUID();
        long seed = level.random.nextLong();
        PixelgoreCompat.BrainOrigin origin = PixelgoreCompat.readBrainOrigin(itemEntity.getItem());
        ActiveSession session = new ActiveSession(
            sessionId,
            player.getUUID(),
            level.dimension().location(),
            null,
            itemEntity.getId(),
            origin,
            seed,
            level.getServer().getTickCount()
        );
        SESSIONS.put(player.getUUID(), session);
        sendOpenPacket(player, session);
        return true;
    }

    private static void sendOpenPacket(ServerPlayer player, ActiveSession session) {
        String sourceName = session.origin() != null && session.origin().sourceName() != null
            ? session.origin().sourceName() : "";
        boolean traps = session.origin() != null && session.origin().trapsPlayer();
        PacketDistributor.sendToPlayer(player, new RequiemNetworking.BrainMazeOpenPayload(
            session.sessionId().toString(),
            session.seed(),
            sourceName,
            traps
        ));
    }

    public static void handleCompletion(ServerPlayer player, String sessionIdStr, int claimedSouls, int elapsedTicks) {
        if (player == null || !(player.level() instanceof ServerLevel level)) return;
        ActiveSession session = SESSIONS.remove(player.getUUID());
        if (session == null || !session.sessionId().toString().equals(sessionIdStr)) {
            return;
        }

        if (session.blockPos() != null && level.dimension().location().equals(session.dimension())
                && level.getBlockEntity(session.blockPos()) instanceof DemonicBrainBlockEntity brainBe) {
            brainBe.setActiveMinigame(false);
        }

        int awarded = claimedSouls > 0 ? 1 : 0;
        if (awarded <= 0) {
            player.sendSystemMessage(Component.literal("§7Soul extraction aborted; the demonic brain remains intact."));
            return;
        }

        Vec3 burstPos = player.position().add(0.0D, 1.0D, 0.0D);
        if (session.blockPos() != null && level.dimension().location().equals(session.dimension())) {
            if (!PixelgoreCompat.isDemonicBrainBlock(level.getBlockState(session.blockPos()))) {
                return;
            }
            if (level.getBlockEntity(session.blockPos()) instanceof DemonicBrainBlockEntity brainBe) {
                brainBe.setActiveMinigame(true); // Suppress raw brain drop during removal.
            }
            takeBlockOrigin(level, session.blockPos());
            burstPos = Vec3.atCenterOf(session.blockPos());
            level.setBlock(session.blockPos(), Blocks.AIR.defaultBlockState(), 3);
        } else if (session.itemEntityId() >= 0 && level.dimension().location().equals(session.dimension())) {
            Entity entity = level.getEntity(session.itemEntityId());
            if (!(entity instanceof ItemEntity itemEntity) || itemEntity.isRemoved()) {
                return;
            }
            burstPos = itemEntity.position().add(0.0D, 0.25D, 0.0D);
            ItemStack stack = itemEntity.getItem();
            if (stack.getCount() <= 1) {
                itemEntity.discard();
            } else {
                stack.shrink(1);
                itemEntity.setItem(stack);
            }
        }

        int distinctTint = SoulColorPalette.pickDistinctCoreRgb(session.seed(), (int) (level.getGameTime() & 0xFF));
        PlayerOrbitingSoulManager.addOrbitingSoul(player, session.origin(), distinctTint);

        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, burstPos.x, burstPos.y, burstPos.z, 24, 0.35D, 0.35D, 0.35D, 0.04D);
        level.sendParticles(ParticleTypes.SMOKE, burstPos.x, burstPos.y, burstPos.z, 18, 0.3D, 0.3D, 0.3D, 0.02D);
        level.playSound(null, burstPos.x, burstPos.y, burstPos.z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.0F, 0.85F);

        if (session.origin() != null && session.origin().trapsPlayer()) {
            String targetName = session.origin().sourceName().isBlank() ? "a living soul" : session.origin().sourceName();
            player.sendSystemMessage(Component.literal("§bSoul extracted (" + targetName + ")! Punch the spinning orb bare-handed to hold it."));
        } else {
            player.sendSystemMessage(Component.literal("§bSoul extracted! Punch the spinning orb bare-handed to hold it."));
        }
    }

    public static void onPlayerLogout(ServerPlayer player) {
        if (player == null) return;
        ActiveSession session = SESSIONS.remove(player.getUUID());
        if (session != null && session.blockPos() != null && player.level() instanceof ServerLevel level
                && level.dimension().location().equals(session.dimension())
                && level.getBlockEntity(session.blockPos()) instanceof DemonicBrainBlockEntity brainBe) {
            brainBe.setActiveMinigame(false);
        }
    }
}
