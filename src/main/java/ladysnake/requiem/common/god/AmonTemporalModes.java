package ladysnake.requiem.common.god;

import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.phys.AABB;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Selection state for Amon's temporal abilities. Future Simulation lifecycle is managed by
 * {@link AmonFutureSimulation}; Present and Past remain independent selections. */
public final class AmonTemporalModes {
    public static final String TAG = "Amon";
    private static final String MODE_KEY = "requiem:amon_temporal_mode";
    private static final String PROJECTION_KEY = "requiem:amon_projection_active";

    public enum Mode { NONE, FUTURE, PRESENT, PAST }

    private AmonTemporalModes() { }

    public static Mode getMode(ServerPlayer player) {
        String value = player.getPersistentData().getString(MODE_KEY);
        try { return Mode.valueOf(value); }
        catch (IllegalArgumentException ignored) { return Mode.NONE; }
    }

    public static void onChat(ServerChatEvent event) {
        if (event.isCanceled()) return;
        ServerPlayer player = event.getPlayer();
        if (!player.getTags().contains(TAG)) return;
        String message = event.getRawText();
        if (message == null) return;
        String command = message.trim().toLowerCase(java.util.Locale.ROOT);
        Mode current = getMode(player);
        Mode mode = switch (command) {
            case "future" -> Mode.FUTURE;
            case "present", "presente" -> Mode.PRESENT;
            case "past", "passado" -> Mode.PAST;
            default -> null;
        };
        if (mode == null) return;
        event.setCanceled(true);
        ladysnake.requiem.common.limiter.LimitedAbility reqAbility = switch (mode) {
            case PAST -> ladysnake.requiem.common.limiter.LimitedAbility.AMON_PAST;
            case PRESENT -> ladysnake.requiem.common.limiter.LimitedAbility.AMON_PRESENT;
            default -> ladysnake.requiem.common.limiter.LimitedAbility.AMON_FUTURE;
        };
        if (!ladysnake.requiem.common.limiter.AbilityLimiters.allows(player, reqAbility)) {
            player.sendSystemMessage(Component.translatable("requiem.limiter.ability_locked"));
            return;
        }
        if (AmonPastRewind.isScrubbing(player.serverLevel().getServer())) return;
        if (mode != Mode.FUTURE && AmonFutureSimulation.isActive(player)) {
            AmonFutureSimulation.exit(player);
        }
        boolean projection = command.equals("future") && current == Mode.FUTURE
            ? !player.getPersistentData().getBoolean(PROJECTION_KEY)
            : command.equals("future");
        player.getPersistentData().putString(MODE_KEY, mode.name());
        player.getPersistentData().putBoolean(PROJECTION_KEY, projection);
        if ((current == Mode.PAST) != (mode == Mode.PAST)) AmonPastRewind.syncFusion(player, mode == Mode.PAST);
        if (mode == Mode.FUTURE || mode == Mode.PRESENT) {
            AmonFutureSimulation.prewarmSector(player);
        }
        PacketDistributor.sendToPlayer(player, new RequiemNetworking.AmonProjectionPayload(projection, List.of()));
        Component status = switch (mode) {
            case FUTURE -> Component.literal(projection ? "Future Projection enabled." : "Future Projection disabled.");
            case PRESENT -> Component.literal("Present selected.");
            case PAST -> Component.translatable("requiem.amon_past.selected", Component.keybind("key.requiem.amon_future"));
            case NONE -> Component.literal("Temporal mode cleared.");
        };
        player.displayClientMessage(status, true);
    }

    public static void tickPlayer(ServerPlayer player) {
        if (!player.getTags().contains(TAG)) {
            if (AmonFutureSimulation.isActive(player)) AmonFutureSimulation.exit(player);
            if (getMode(player) == Mode.PAST) AmonPastRewind.syncFusion(player, false);
            if (getMode(player) != Mode.NONE || player.getPersistentData().getBoolean(PROJECTION_KEY)) {
                player.getPersistentData().putBoolean(PROJECTION_KEY, false);
                player.getPersistentData().putString(MODE_KEY, Mode.NONE.name());
                PacketDistributor.sendToPlayer(player, new RequiemNetworking.AmonProjectionPayload(false, List.of()));
            }
            return;
        }
        Mode currentMode = getMode(player);
        if (player.tickCount % 400 == 0 && (currentMode == Mode.FUTURE || currentMode == Mode.PRESENT)) {
            AmonFutureSimulation.prewarmSector(player);
        }
        if (player.tickCount % 5 != 0 || !isProjectionActive(player) || currentMode != Mode.FUTURE) return;
        List<List<BlockPos>> paths = new ArrayList<>();
        AABB area = player.getBoundingBox().inflate(32.0D);
        int inspected = 0;
        for (Mob mob : player.serverLevel().getEntitiesOfClass(Mob.class, area, Mob::isAlive)) {
            if (inspected++ >= 64) break;
            Path path = mob.getNavigation().getPath();
            if (paths.size() >= 24) break;
            // Idle navigation does not retain a path. Ask the same navigation/pathfinder for
            // its route to the mob's actual AI target without issuing a move command.
            if ((path == null || path.isDone()) && mob.getTarget() != null && mob.getTarget().isAlive()
                    && mob.distanceToSqr(mob.getTarget()) <= 32.0D * 32.0D) {
                path = mob.getNavigation().createPath(mob.getTarget(), 0);
            }
            if (path == null || path.isDone()) continue;
            int count = Math.min(path.getNodeCount(), 18);
            if (count <= 0) continue;
            List<BlockPos> points = new ArrayList<>(count + 1);
            points.add(mob.blockPosition());
            int stride = Math.max(1, (int) Math.ceil((double) path.getNodeCount() / 18.0D));
            for (int i = 0; i < path.getNodeCount() && points.size() < 19; i += stride) {
                Node node = path.getNode(i);
                BlockPos pos = new BlockPos(node.x, node.y, node.z);
                if (!points.get(points.size() - 1).equals(pos)) points.add(pos);
            }
            if (points.size() > 1) paths.add(List.copyOf(points));
        }
        PacketDistributor.sendToPlayer(player, new RequiemNetworking.AmonProjectionPayload(true, List.copyOf(paths)));
    }

    public static boolean isProjectionActive(ServerPlayer player) {
        return player.getPersistentData().getBoolean(PROJECTION_KEY);
    }

    public static void onPlayerLoggedIn(ServerPlayer player) {
        if (!player.getTags().contains(TAG)) {
            player.getPersistentData().putBoolean(PROJECTION_KEY, false);
            player.getPersistentData().putString(MODE_KEY, Mode.NONE.name());
            PacketDistributor.sendToPlayer(player, new RequiemNetworking.AmonProjectionPayload(false, List.of()));
            return;
        }
        Mode mode = getMode(player);
        if (mode == Mode.PAST) AmonPastRewind.syncFusion(player, true);
        if (mode == Mode.FUTURE || mode == Mode.PRESENT) {
            AmonFutureSimulation.prewarmSector(player);
        }
        if (isProjectionActive(player) && mode == Mode.FUTURE) {
            PacketDistributor.sendToPlayer(player, new RequiemNetworking.AmonProjectionPayload(true, List.of()));
        }
    }

    static void selectPastFromDeath(ServerPlayer player) {
        player.getPersistentData().putString(MODE_KEY, Mode.PAST.name());
        player.getPersistentData().putBoolean(PROJECTION_KEY, false);
        PacketDistributor.sendToPlayer(player, new RequiemNetworking.AmonProjectionPayload(false, List.of()));
        AmonPastRewind.syncFusion(player, true);
    }

    static void preserveSelection(ServerPlayer player, CompoundTag snapshot) {
        CompoundTag persistent = snapshot.getCompound("NeoForgeData");
        persistent.putString(MODE_KEY, getMode(player).name());
        persistent.putBoolean(PROJECTION_KEY, isProjectionActive(player));
        snapshot.put("NeoForgeData", persistent);
        ListTag tags = snapshot.getList("Tags", 8);
        tags.removeIf(tag -> TAG.equals(tag.getAsString()));
        if (player.getTags().contains(TAG)) tags.add(StringTag.valueOf(TAG));
        snapshot.put("Tags", tags);
    }

    public static void onPlayerClone(ServerPlayer original, ServerPlayer clone) {
        if (original.getTags().contains(TAG)) {
            clone.getPersistentData().putString(MODE_KEY, original.getPersistentData().getString(MODE_KEY));
            clone.getPersistentData().putBoolean(PROJECTION_KEY, original.getPersistentData().getBoolean(PROJECTION_KEY));
        } else {
            clone.getPersistentData().putString(MODE_KEY, Mode.NONE.name());
            clone.getPersistentData().putBoolean(PROJECTION_KEY, false);
        }
    }
}
