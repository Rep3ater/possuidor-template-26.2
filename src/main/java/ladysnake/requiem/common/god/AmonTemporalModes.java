package ladysnake.requiem.common.god;

import net.minecraft.network.chat.Component;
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
            case "passado" -> Mode.PAST;
            default -> null;
        };
        if (mode == null) return;
        event.setCanceled(true);
        if (mode != Mode.FUTURE && AmonFutureSimulation.isActive(player)) {
            AmonFutureSimulation.exit(player);
        }
        boolean projection = command.equals("future") && current == Mode.FUTURE
            ? !player.getPersistentData().getBoolean(PROJECTION_KEY)
            : command.equals("future");
        player.getPersistentData().putString(MODE_KEY, mode.name());
        player.getPersistentData().putBoolean(PROJECTION_KEY, projection);
        PacketDistributor.sendToPlayer(player, new RequiemNetworking.AmonProjectionPayload(projection, List.of()));
        player.displayClientMessage(Component.literal(switch (mode) {
            case FUTURE -> projection ? "Future Projection enabled." : "Future Projection disabled.";
            case PRESENT -> "Present selected.";
            case PAST -> "Past selected; rewind is reserved for a later implementation.";
            case NONE -> "Temporal mode cleared.";
        }), true);
    }

    public static void tickPlayer(ServerPlayer player) {
        if (!player.getTags().contains(TAG)) {
            if (AmonFutureSimulation.isActive(player)) AmonFutureSimulation.exit(player);
            if (player.getPersistentData().getBoolean(PROJECTION_KEY)) {
                player.getPersistentData().putBoolean(PROJECTION_KEY, false);
                player.getPersistentData().putString(MODE_KEY, Mode.NONE.name());
                PacketDistributor.sendToPlayer(player, new RequiemNetworking.AmonProjectionPayload(false, List.of()));
            }
            return;
        }
        if (player.tickCount % 5 != 0 || !isProjectionActive(player) || getMode(player) != Mode.FUTURE) return;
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
        if (isProjectionActive(player) && getMode(player) == Mode.FUTURE) {
            PacketDistributor.sendToPlayer(player, new RequiemNetworking.AmonProjectionPayload(true, List.of()));
        }
    }

    public static void onPlayerClone(ServerPlayer original, ServerPlayer clone) {
        if (clone.getTags().contains(TAG) && original.getTags().contains(TAG)) {
            clone.getPersistentData().putString(MODE_KEY, original.getPersistentData().getString(MODE_KEY));
            clone.getPersistentData().putBoolean(PROJECTION_KEY, original.getPersistentData().getBoolean(PROJECTION_KEY));
        } else {
            clone.getPersistentData().putString(MODE_KEY, Mode.NONE.name());
            clone.getPersistentData().putBoolean(PROJECTION_KEY, false);
        }
    }
}
