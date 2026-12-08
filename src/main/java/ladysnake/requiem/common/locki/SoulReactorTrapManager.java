package ladysnake.requiem.common.locki;

import io.github.ladysnake.pal.Pal;
import io.github.ladysnake.pal.VanillaAbilities;
import ladysnake.requiem.api.v1.entity.MovementAlterer;
import ladysnake.requiem.api.v1.possession.PossessionComponent;
import ladysnake.requiem.api.v1.remnant.RemnantComponent;
import ladysnake.requiem.common.block.SoulReactorBlock;
import ladysnake.requiem.common.block.SoulReactorBlockEntity;
import ladysnake.requiem.common.network.RequiemNetworking;
import ladysnake.requiem.common.remnant.RemnantTypes;
import ladysnake.requiem.compat.PixelgoreCompat;
import ladysnake.requiem.core.remnant.MutableRemnantState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Manages players bound inside a Soul Reactor in first-person generator mode and their release
 * back into human form via the exact chat command {@code Release ae8a9925-8936-4627-a7e7-2926f4b780c6}.
 */
public final class SoulReactorTrapManager {
    public static final String RELEASE_COMMAND = SoulReactorMath.RELEASE_COMMAND;
    private static final String DATA_NAME = "requiem_soul_reactor_traps";

    public record TrapEntry(ResourceLocation dimension, BlockPos primaryPos, String playerName) {}

    private static final class TrapSavedData extends SavedData {
        final Map<UUID, TrapEntry> entries = new HashMap<>();

        static TrapSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
            TrapSavedData data = new TrapSavedData();
            ListTag list = tag.getList("traps", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag item = list.getCompound(i);
                if (!item.hasUUID("uuid")) continue;
                UUID uuid = item.getUUID("uuid");
                ResourceLocation dim = ResourceLocation.tryParse(item.getString("dim"));
                if (dim == null) continue;
                BlockPos pos = new BlockPos(item.getInt("x"), item.getInt("y"), item.getInt("z"));
                data.entries.put(uuid, new TrapEntry(dim, pos, item.getString("name")));
            }
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag list = new ListTag();
            for (Map.Entry<UUID, TrapEntry> entry : entries.entrySet()) {
                CompoundTag item = new CompoundTag();
                item.putUUID("uuid", entry.getKey());
                item.putString("dim", entry.getValue().dimension().toString());
                item.putInt("x", entry.getValue().primaryPos().getX());
                item.putInt("y", entry.getValue().primaryPos().getY());
                item.putInt("z", entry.getValue().primaryPos().getZ());
                item.putString("name", entry.getValue().playerName());
                list.add(item);
            }
            tag.put("traps", list);
            return tag;
        }
    }

    private SoulReactorTrapManager() {}

    private static TrapSavedData getData(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
            new SavedData.Factory<>(TrapSavedData::new, TrapSavedData::load, null),
            DATA_NAME
        );
    }

    public static boolean isTrapped(@Nullable Player player) {
        if (player == null) return false;
        if (player instanceof ServerPlayer serverPlayer && serverPlayer.getServer() != null) {
            return getData(serverPlayer.getServer()).entries.containsKey(serverPlayer.getUUID());
        }
        return false;
    }

    public static @Nullable TrapEntry getTrapEntry(MinecraftServer server, UUID uuid) {
        return server != null && uuid != null ? getData(server).entries.get(uuid) : null;
    }

    public static void trapPlayer(ServerLevel reactorLevel, BlockPos primaryPos, UUID playerUuid, String playerName) {
        if (reactorLevel == null || primaryPos == null || playerUuid == null) return;
        MinecraftServer server = reactorLevel.getServer();
        TrapSavedData data = getData(server);
        data.entries.put(playerUuid, new TrapEntry(reactorLevel.dimension().location(), primaryPos.immutable(),
            playerName == null ? "" : playerName));
        data.setDirty();

        ServerPlayer online = server.getPlayerList().getPlayer(playerUuid);
        if (online != null) {
            enterReactorState(online, reactorLevel, primaryPos);
            online.sendSystemMessage(Component.literal(
                "§cYour soul has been bound inside a Soul Reactor! Speak the release phrase in chat to escape."));
        }
    }

    private static void enterReactorState(ServerPlayer player, ServerLevel reactorLevel, BlockPos primaryPos) {
        PossessionComponent possession = PossessionComponent.get(player);
        if (possession.isPossessionOngoing()) {
            possession.stopPossessing();
        }
        Vec3 center = reactorLevel.getBlockEntity(primaryPos) instanceof SoulReactorBlockEntity be
            ? be.getChamberCenter()
            : Vec3.atCenterOf(primaryPos);
        if (player.level() != reactorLevel || player.position().distanceToSqr(center) > 4.0D) {
            player.teleportTo(reactorLevel, center.x, center.y, center.z, player.getYRot(), player.getXRot());
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.setInvisible(true);
        player.setInvulnerable(true);
        player.setNoGravity(true);
        player.resetFallDistance();
    }

    public static void syncTrappedInReactor(ServerPlayer player, ServerLevel reactorLevel,
            SoulReactorBlockEntity be, SoulReactorBlockEntity.ReactorSoul soul) {
        if (!isTrapped(player)) return;
        Vec3 center = be.getChamberCenter();
        if (player.level() != reactorLevel || player.position().distanceToSqr(center) > 1.5D) {
            player.teleportTo(reactorLevel, center.x, center.y, center.z, player.getYRot(), player.getXRot());
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.setInvisible(true);
        player.setInvulnerable(true);
        player.setNoGravity(true);
        player.resetFallDistance();

        PacketDistributor.sendToPlayer(player, new RequiemNetworking.SoulReactorTrapPayload(
            true,
            center.x,
            center.y,
            center.z,
            be.getAxis() == Direction.Axis.X,
            soul.offset,
            be.getTotalAgitation(),
            be.getSouls().size()
        ));
    }

    public static void tickPlayer(ServerPlayer player) {
        if (player == null || player.getServer() == null) return;
        TrapEntry entry = getTrapEntry(player.getServer(), player.getUUID());
        if (entry == null) return;

        ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, entry.dimension());
        ServerLevel targetLevel = player.getServer().getLevel(key);
        if (targetLevel == null) {
            releasePlayer(player, false);
            return;
        }

        if (player.level() != targetLevel || player.blockPosition().distSqr(entry.primaryPos()) > 16) {
            enterReactorState(player, targetLevel, entry.primaryPos());
        }

        if (targetLevel.getBlockEntity(entry.primaryPos()) instanceof SoulReactorBlockEntity be) {
            SoulReactorBlockEntity.ReactorSoul soul = be.getTrappedSoul();
            if (soul == null || !player.getUUID().equals(soul.boundUuid)) {
                releasePlayer(player, false);
            }
        } else if (targetLevel.isLoaded(entry.primaryPos())) {
            releasePlayer(player, false);
        }
    }

    public static void clearPendingTrap(MinecraftServer server, UUID uuid) {
        if (server == null || uuid == null) return;
        TrapSavedData data = getData(server);
        if (data.entries.remove(uuid) != null) {
            data.setDirty();
        }
    }

    /** Reconciles trap entries against current SoulReactorBlockEntity states (e.g. after Amon Past rewind). */
    public static void reconcileAfterWorldRestore(MinecraftServer server) {
        if (server == null) return;
        TrapSavedData data = getData(server);
        List<UUID> toRelease = new ArrayList<>();
        for (Map.Entry<UUID, TrapEntry> entry : data.entries.entrySet()) {
            ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, entry.getValue().dimension());
            ServerLevel level = server.getLevel(key);
            if (level == null) {
                toRelease.add(entry.getKey());
                continue;
            }
            if (level.isLoaded(entry.getValue().primaryPos())) {
                if (level.getBlockEntity(entry.getValue().primaryPos()) instanceof SoulReactorBlockEntity be) {
                    SoulReactorBlockEntity.ReactorSoul soul = be.getTrappedSoul();
                    if (soul == null || !entry.getKey().equals(soul.boundUuid)) {
                        toRelease.add(entry.getKey());
                    }
                } else {
                    toRelease.add(entry.getKey());
                }
            }
        }
        for (UUID uuid : toRelease) {
            ServerPlayer online = server.getPlayerList().getPlayer(uuid);
            if (online != null) {
                releasePlayer(online, false);
            } else {
                data.entries.remove(uuid);
                data.setDirty();
            }
        }
    }

    public static boolean releasePlayer(ServerPlayer player, boolean returnToHumanForm) {
        if (player == null || player.getServer() == null) return false;
        TrapSavedData data = getData(player.getServer());
        TrapEntry entry = data.entries.remove(player.getUUID());
        if (entry != null) {
            data.setDirty();
            ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, entry.dimension());
            ServerLevel reactorLevel = player.getServer().getLevel(key);
            if (reactorLevel != null && reactorLevel.getBlockEntity(entry.primaryPos()) instanceof SoulReactorBlockEntity be) {
                be.releaseTrappedPlayer(player.getUUID());
            }
            if (reactorLevel != null) {
                Vec3 exitPos = findSafeReleasePos(reactorLevel, entry.primaryPos());
                player.teleportTo(reactorLevel, exitPos.x, exitPos.y, exitPos.z, player.getYRot(), 0.0F);
                reactorLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, exitPos.x, exitPos.y + 1.0D, exitPos.z,
                    28, 0.4D, 0.6D, 0.4D, 0.05D);
                reactorLevel.playSound(null, exitPos.x, exitPos.y, exitPos.z,
                    SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.0F, 1.2F);
            }
        }

        player.setInvisible(false);
        player.setInvulnerable(false);
        player.setNoGravity(false);
        player.setDeltaMovement(Vec3.ZERO);

        if (returnToHumanForm) {
            restoreHumanForm(player);
        }

        PacketDistributor.sendToPlayer(player, new RequiemNetworking.SoulReactorTrapPayload(
            false, player.getX(), player.getY(), player.getZ(), true, 0.0F, 0.0F, 0
        ));
        return entry != null;
    }

    public static void restoreHumanForm(ServerPlayer player) {
        PossessionComponent possession = PossessionComponent.get(player);
        if (possession.isPossessionOngoing()) {
            possession.stopPossessing();
        }
        RemnantComponent remnant = RemnantComponent.get(player);
        if (remnant.getRemnantType().isDemon() || remnant.isVagrant()) {
            remnant.become(RemnantTypes.MORTAL, true);
        }
        remnant.setVagrant(false);
        MovementAlterer.get(player).setConfig(null);
        Pal.revokeAbility(player, VanillaAbilities.INVULNERABLE, MutableRemnantState.SOUL_STATE);
        if (!player.isCreative() && !player.isSpectator()) {
            player.getAbilities().mayfly = false;
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
        player.setHealth(player.getMaxHealth());
        PixelgoreCompat.restoreBrainAfterRelease(player);
        player.sendSystemMessage(Component.literal("§aYou broke free from the Soul Reactor and returned to human form."));
    }

    private static Vec3 findSafeReleasePos(ServerLevel level, BlockPos primaryPos) {
        for (Direction dir : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP}) {
            BlockPos candidate = primaryPos.relative(dir);
            if (level.getBlockState(candidate).isAir() && level.getBlockState(candidate.above()).isAir()) {
                return new Vec3(candidate.getX() + 0.5D, candidate.getY(), candidate.getZ() + 0.5D);
            }
        }
        return new Vec3(primaryPos.getX() + 0.5D, primaryPos.getY() + 1.0D, primaryPos.getZ() + 0.5D);
    }

    public static boolean matchesReleasePhrase(String message) {
        return SoulReactorMath.matchesReleasePhrase(message);
    }

    public static void onChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        if (!isTrapped(player)) return;
        if (matchesReleasePhrase(event.getRawText())) {
            event.setCanceled(true);
            releasePlayer(player, true);
        }
    }

    public static void onPlayerLoggedIn(ServerPlayer player) {
        if (player == null || player.getServer() == null) return;
        if (isTrapped(player)) {
            tickPlayer(player);
        } else {
            PacketDistributor.sendToPlayer(player, new RequiemNetworking.SoulReactorTrapPayload(
                false, player.getX(), player.getY(), player.getZ(), true, 0.0F, 0.0F, 0
            ));
        }
    }
}
