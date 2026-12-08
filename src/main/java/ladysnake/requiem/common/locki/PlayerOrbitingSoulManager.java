package ladysnake.requiem.common.locki;

import ladysnake.requiem.common.network.RequiemNetworking;
import ladysnake.requiem.compat.PixelgoreCompat;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Server-authoritative storage and world-sync for extracted souls that orbit a player
 * and can only be held in a bare hand by punching an orbiting orb directly.
 */
public final class PlayerOrbitingSoulManager {
    private static final String DATA_NAME = "requiem_orbiting_souls";
    public static final int MAX_ORBITING_PER_PLAYER = 12;

    public record OrbitingSoul(UUID soulId, PixelgoreCompat.BrainOrigin origin, int tintRgb) {
        public CompoundTag toNbt() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("soul_id", soulId);
            tag.putInt("tint", tintRgb);
            if (origin != null) {
                if (origin.sourceUuid() != null) tag.putUUID("source_uuid", origin.sourceUuid());
                if (origin.sourceName() != null && !origin.sourceName().isBlank()) tag.putString("source_name", origin.sourceName());
                tag.putBoolean("live", origin.fromLivePlayer());
                tag.putBoolean("surgery", origin.fromMarbasSurgery());
            }
            return tag;
        }

        public static OrbitingSoul fromNbt(CompoundTag tag) {
            UUID id = tag.hasUUID("soul_id") ? tag.getUUID("soul_id") : UUID.randomUUID();
            int tint = tag.contains("tint") ? (tag.getInt("tint") & 0xFFFFFF) : SoulColorPalette.DEFAULT_CORE_RGB;
            UUID sourceUuid = tag.hasUUID("source_uuid") ? tag.getUUID("source_uuid") : null;
            String sourceName = tag.getString("source_name");
            boolean live = tag.getBoolean("live");
            boolean surgery = tag.getBoolean("surgery");
            return new OrbitingSoul(id, new PixelgoreCompat.BrainOrigin(sourceUuid, sourceName, live, surgery), tint);
        }
    }

    public record PlayerSoulSnapshot(List<OrbitingSoul> orbiting, @Nullable OrbitingSoul held) {
        public static final PlayerSoulSnapshot EMPTY = new PlayerSoulSnapshot(List.of(), null);

        public boolean isEmpty() {
            return orbiting.isEmpty() && held == null;
        }
    }

    private static final class PlayerState {
        final List<OrbitingSoul> orbiting = new ArrayList<>();
        @Nullable OrbitingSoul held;
    }

    private static final class OrbitSavedData extends SavedData {
        final Map<UUID, PlayerState> players = new HashMap<>();

        static OrbitSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
            OrbitSavedData data = new OrbitSavedData();
            ListTag playerList = tag.getList("players", Tag.TAG_COMPOUND);
            for (int i = 0; i < playerList.size(); i++) {
                CompoundTag pt = playerList.getCompound(i);
                if (!pt.hasUUID("uuid")) continue;
                UUID playerUuid = pt.getUUID("uuid");
                PlayerState state = new PlayerState();
                ListTag orbs = pt.getList("orbiting", Tag.TAG_COMPOUND);
                for (int j = 0; j < orbs.size(); j++) {
                    state.orbiting.add(OrbitingSoul.fromNbt(orbs.getCompound(j)));
                }
                if (pt.contains("held", Tag.TAG_COMPOUND)) {
                    state.held = OrbitingSoul.fromNbt(pt.getCompound("held"));
                }
                if (!state.orbiting.isEmpty() || state.held != null) {
                    data.players.put(playerUuid, state);
                }
            }
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag playerList = new ListTag();
            for (Map.Entry<UUID, PlayerState> entry : players.entrySet()) {
                PlayerState st = entry.getValue();
                if (st.orbiting.isEmpty() && st.held == null) continue;
                CompoundTag pt = new CompoundTag();
                pt.putUUID("uuid", entry.getKey());
                ListTag orbs = new ListTag();
                for (OrbitingSoul soul : st.orbiting) {
                    orbs.add(soul.toNbt());
                }
                pt.put("orbiting", orbs);
                if (st.held != null) {
                    pt.put("held", st.held.toNbt());
                }
                playerList.add(pt);
            }
            tag.put("players", playerList);
            return tag;
        }
    }

    private PlayerOrbitingSoulManager() {}

    private static OrbitSavedData getData(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
            new SavedData.Factory<>(OrbitSavedData::new, OrbitSavedData::load, null),
            DATA_NAME
        );
    }

    private static PlayerState getOrCreateState(OrbitSavedData data, UUID uuid) {
        return data.players.computeIfAbsent(uuid, k -> new PlayerState());
    }

    /** Shared deterministic orbit calculation used by both client rendering/raycast and server validation. */
    public static Vec3 computeOrbWorldPos(double px, double py, double pz, float timeTicks, int index, int totalCount) {
        int n = Math.max(1, totalCount);
        float t = timeTicks * 0.092F;
        float angle = t + (index * Mth.TWO_PI / n);
        double radius = 1.08D + 0.12D * Math.sin(t * 0.72F + index);
        double ox = px + Math.cos(angle) * radius;
        double oy = py + 1.05D + 0.20D * Math.sin(t * 1.45F + index * 1.7F);
        double oz = pz + Math.sin(angle) * radius;
        return new Vec3(ox, oy, oz);
    }

    public static void addOrbitingSoul(ServerPlayer player, @Nullable PixelgoreCompat.BrainOrigin origin, int tintRgb) {
        if (player == null || player.getServer() == null) return;
        OrbitSavedData data = getData(player.getServer());
        PlayerState state = getOrCreateState(data, player.getUUID());
        int distinctTint = tintRgb;
        for (int i = 0; i < state.orbiting.size(); i++) {
            if (state.orbiting.get(i).tintRgb() == distinctTint) {
                distinctTint = SoulColorPalette.shiftCoreRgb(distinctTint, state.orbiting.size() + 1);
            }
        }
        if (state.orbiting.size() >= MAX_ORBITING_PER_PLAYER) {
            state.orbiting.remove(0);
        }
        state.orbiting.add(new OrbitingSoul(UUID.randomUUID(), origin, distinctTint));
        data.setDirty();
        syncToTracking(player);
    }

    public static List<OrbitingSoul> getOrbitingSouls(ServerPlayer player) {
        if (player == null || player.getServer() == null) return Collections.emptyList();
        PlayerState st = getData(player.getServer()).players.get(player.getUUID());
        return st == null ? Collections.emptyList() : Collections.unmodifiableList(st.orbiting);
    }

    public static @Nullable OrbitingSoul getHeldSoul(ServerPlayer player) {
        if (player == null || player.getServer() == null) return null;
        PlayerState st = getData(player.getServer()).players.get(player.getUUID());
        return st == null ? null : st.held;
    }

    public static boolean isHoldingSoul(ServerPlayer player) {
        return getHeldSoul(player) != null;
    }

    public static @Nullable OrbitingSoul consumeHeldSoul(ServerPlayer player) {
        if (player == null || player.getServer() == null) return null;
        OrbitSavedData data = getData(player.getServer());
        PlayerState st = data.players.get(player.getUUID());
        if (st == null || st.held == null) return null;
        OrbitingSoul consumed = st.held;
        st.held = null;
        data.setDirty();
        syncToTracking(player);
        return consumed;
    }

    public static boolean releaseHeldToOrbit(ServerPlayer player) {
        if (player == null || player.getServer() == null) return false;
        OrbitSavedData data = getData(player.getServer());
        PlayerState st = data.players.get(player.getUUID());
        if (st == null || st.held == null) return false;
        if (st.orbiting.size() >= MAX_ORBITING_PER_PLAYER) {
            st.orbiting.remove(0);
        }
        st.orbiting.add(st.held);
        st.held = null;
        data.setDirty();
        syncToTracking(player);
        return true;
    }

    /** Consumes up to {@code maxCount} souls for Phenex barrage/attacks, prioritizing non-bound souls first. */
    public static List<OrbitingSoul> consumeSoulsForAttack(ServerPlayer player, int maxCount, boolean includeHeld) {
        if (player == null || player.getServer() == null || maxCount <= 0) return List.of();
        OrbitSavedData data = getData(player.getServer());
        PlayerState st = data.players.get(player.getUUID());
        if (st == null || (st.orbiting.isEmpty() && (!includeHeld || st.held == null))) return List.of();

        List<OrbitingSoul> consumed = new ArrayList<>();
        if (includeHeld && st.held != null && consumed.size() < maxCount) {
            consumed.add(st.held);
            st.held = null;
        }
        // First take non-bound souls so bound player hostages are preserved when possible.
        for (int pass = 0; pass < 2 && consumed.size() < maxCount; pass++) {
            boolean takeBound = pass == 1;
            var it = st.orbiting.iterator();
            while (it.hasNext() && consumed.size() < maxCount) {
                OrbitingSoul soul = it.next();
                boolean isBound = soul.origin() != null && soul.origin().trapsPlayer();
                if (isBound == takeBound) {
                    consumed.add(soul);
                    it.remove();
                }
            }
        }
        if (!consumed.isEmpty()) {
            data.setDirty();
            syncToTracking(player);
        }
        return consumed;
    }

    public static Map<UUID, PlayerSoulSnapshot> captureAllSnapshots(MinecraftServer server) {
        if (server == null) return Map.of();
        OrbitSavedData data = getData(server);
        Map<UUID, PlayerSoulSnapshot> snapshots = new HashMap<>();
        for (Map.Entry<UUID, PlayerState> entry : data.players.entrySet()) {
            PlayerState st = entry.getValue();
            if (!st.orbiting.isEmpty() || st.held != null) {
                snapshots.put(entry.getKey(), new PlayerSoulSnapshot(List.copyOf(st.orbiting), st.held));
            }
        }
        return snapshots;
    }

    public static PlayerSoulSnapshot capturePlayerSnapshot(ServerPlayer player) {
        if (player == null || player.getServer() == null) return PlayerSoulSnapshot.EMPTY;
        PlayerState st = getData(player.getServer()).players.get(player.getUUID());
        if (st == null || (st.orbiting.isEmpty() && st.held == null)) {
            return PlayerSoulSnapshot.EMPTY;
        }
        return new PlayerSoulSnapshot(List.copyOf(st.orbiting), st.held);
    }

    public static void applySnapshot(MinecraftServer server, UUID playerUuid, @Nullable PlayerSoulSnapshot snapshot) {
        if (server == null || playerUuid == null) return;
        OrbitSavedData data = getData(server);
        if (snapshot == null || snapshot.isEmpty()) {
            if (data.players.remove(playerUuid) != null) {
                data.setDirty();
            }
        } else {
            PlayerState st = getOrCreateState(data, playerUuid);
            st.orbiting.clear();
            st.orbiting.addAll(snapshot.orbiting());
            st.held = snapshot.held();
            data.setDirty();
        }
        ServerPlayer online = server.getPlayerList().getPlayer(playerUuid);
        if (online != null) {
            syncToTracking(online);
        }
    }

    /** Catches a specific orbiting soul from {@code owner} into {@code catcher}'s bare hand. */
    public static boolean catchOrbitingSoul(ServerPlayer catcher, ServerPlayer owner, int orbIndex) {
        if (catcher == null || owner == null || catcher.getServer() == null) return false;
        if (!catcher.getMainHandItem().isEmpty()) return false;
        if (catcher.level() != owner.level() || catcher.distanceToSqr(owner) > 36.0D) return false;

        OrbitSavedData data = getData(catcher.getServer());
        PlayerState ownerState = data.players.get(owner.getUUID());
        if (ownerState == null || orbIndex < 0 || orbIndex >= ownerState.orbiting.size()) {
            return false;
        }

        PlayerState catcherState = getOrCreateState(data, catcher.getUUID());
        if (catcherState.held != null) {
            if (catcherState.orbiting.size() >= MAX_ORBITING_PER_PLAYER) {
                catcherState.orbiting.remove(0);
            }
            catcherState.orbiting.add(catcherState.held);
            catcherState.held = null;
        }

        OrbitingSoul caught = ownerState.orbiting.remove(orbIndex);
        catcherState.held = caught;
        data.setDirty();

        if (owner.level() instanceof ServerLevel level) {
            Vec3 orbPos = computeOrbWorldPos(owner.getX(), owner.getY(), owner.getZ(), owner.tickCount, orbIndex, ownerState.orbiting.size() + 1);
            SoulColorPalette.SoulColors colors = SoulColorPalette.derive(caught.tintRgb());
            level.sendParticles(new DustParticleOptions(new Vector3f(
                SoulColorPalette.redF(colors.coreRgb()),
                SoulColorPalette.greenF(colors.coreRgb()),
                SoulColorPalette.blueF(colors.coreRgb())
            ), 1.0F), orbPos.x, orbPos.y, orbPos.z, 10, 0.14D, 0.14D, 0.14D, 0.02D);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, orbPos.x, orbPos.y, orbPos.z, 5, 0.1D, 0.1D, 0.1D, 0.02D);
            level.playSound(null, catcher.getX(), catcher.getY(), catcher.getZ(),
                SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.85F, 1.35F);
        }

        if (caught.origin() != null && caught.origin().trapsPlayer()) {
            String target = caught.origin().sourceName().isBlank() ? "a living soul" : caught.origin().sourceName();
            catcher.displayClientMessage(Component.literal("§bHolding bound soul (" + target + ") — Right-click: Comet / Reactor | Sneak+Right: Vortex | Punch: Rend"), true);
        } else {
            catcher.displayClientMessage(Component.literal("§bCaught soul — Right-click: Comet / Reactor | Sneak+Right: Vortex | Punch: Rend"), true);
        }

        syncToTracking(owner);
        if (owner != catcher) {
            syncToTracking(catcher);
        }
        return true;
    }

    public static void tickPlayer(ServerPlayer player) {
        if (player == null || player.getServer() == null) return;
        OrbitSavedData data = getData(player.getServer());
        PlayerState st = data.players.get(player.getUUID());
        if (st == null) return;

        // If the player switches to holding an item in their main hand, return the soul to spin around them.
        if (st.held != null && !player.getMainHandItem().isEmpty()) {
            releaseHeldToOrbit(player);
            player.displayClientMessage(Component.literal("§7Soul returned to orbit (bare hand required to hold)."), true);
        } else if (player.tickCount % 40 == 0 && (!st.orbiting.isEmpty() || st.held != null)) {
            syncToTracking(player);
        }
    }

    public static void syncToTracking(ServerPlayer player) {
        if (player == null || player.getServer() == null) return;
        OrbitSavedData data = getData(player.getServer());
        PlayerState st = data.players.get(player.getUUID());
        List<Integer> orbitTints = new ArrayList<>();
        boolean hasBound = false;
        boolean hasHeld = false;
        int heldTint = SoulColorPalette.DEFAULT_CORE_RGB;
        boolean heldBound = false;
        String heldName = "";

        if (st != null) {
            for (OrbitingSoul soul : st.orbiting) {
                orbitTints.add(soul.tintRgb());
                if (soul.origin() != null && soul.origin().trapsPlayer()) hasBound = true;
            }
            if (st.held != null) {
                hasHeld = true;
                heldTint = st.held.tintRgb();
                if (st.held.origin() != null && st.held.origin().trapsPlayer()) {
                    heldBound = true;
                    heldName = st.held.origin().sourceName() == null ? "" : st.held.origin().sourceName();
                }
            }
        }

        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player,
            new RequiemNetworking.OrbitingSoulsSyncPayload(
                player.getId(), orbitTints, hasBound, hasHeld, heldTint, heldBound, heldName));
    }

    public static void syncPlayerToTracker(ServerPlayer tracker, Player target) {
        if (tracker == null || target == null || tracker.getServer() == null) return;
        OrbitSavedData data = getData(tracker.getServer());
        PlayerState st = data.players.get(target.getUUID());
        if (st == null || (st.orbiting.isEmpty() && st.held == null)) return;

        List<Integer> orbitTints = new ArrayList<>();
        boolean hasBound = false;
        for (OrbitingSoul soul : st.orbiting) {
            orbitTints.add(soul.tintRgb());
            if (soul.origin() != null && soul.origin().trapsPlayer()) hasBound = true;
        }
        boolean hasHeld = st.held != null;
        int heldTint = hasHeld ? st.held.tintRgb() : SoulColorPalette.DEFAULT_CORE_RGB;
        boolean heldBound = hasHeld && st.held.origin() != null && st.held.origin().trapsPlayer();
        String heldName = heldBound && st.held.origin().sourceName() != null ? st.held.origin().sourceName() : "";

        PacketDistributor.sendToPlayer(tracker,
            new RequiemNetworking.OrbitingSoulsSyncPayload(
                target.getId(), orbitTints, hasBound, hasHeld, heldTint, heldBound, heldName));
    }
}
