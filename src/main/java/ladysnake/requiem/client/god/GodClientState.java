package ladysnake.requiem.client.god;

import ladysnake.requiem.common.god.GodAbilitySystem;
import ladysnake.requiem.common.god.GodBlessedGroundHelper;
import ladysnake.requiem.common.god.GodChatEntry;
import ladysnake.requiem.common.god.GodColorUtil;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientChatEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side state for God players' colorsets, blessed ground visuals/particles,
 * FOV player visibility tracking, and side-screen typed chat messages.
 */
public final class GodClientState {
    public record GodVisualState(int primaryColor, int secondaryColor, float reach) { }

    public static final class BlessedBlockEntry {
        public int primaryColor;
        public int secondaryColor;
        public float gradientT;
        public float prevAlpha;
        public float alpha;
        public boolean inReach;
        public double closestDistSq;

        BlessedBlockEntry(int primaryColor, int secondaryColor, float gradientT) {
            this.primaryColor = primaryColor;
            this.secondaryColor = secondaryColor;
            this.gradientT = gradientT;
            this.prevAlpha = 0.0F;
            this.alpha = 0.35F;
            this.inReach = true;
            this.closestDistSq = Double.MAX_VALUE;
        }
    }

    private static final int MAX_CHAT_ENTRIES = 4;

    private static final Map<Integer, GodVisualState> GOD_PLAYERS = new ConcurrentHashMap<>();
    private static final Map<BlockPos, BlessedBlockEntry> BLESSED_BLOCKS = new HashMap<>();
    private static final List<GodChatEntry> CHAT_ENTRIES = new ArrayList<>();
    private static final Set<Integer> RENDERED_PLAYERS_THIS_FRAME = new HashSet<>();
    private static volatile List<Integer> LAST_VISIBLE_FOV_PLAYERS = List.of();

    private GodClientState() { }

    public static void acceptState(RequiemNetworking.GodStatePayload payload) {
        if (payload.active()) {
            GOD_PLAYERS.put(payload.entityId(), new GodVisualState(
                payload.primaryColor(), payload.secondaryColor(), payload.reach()
            ));
        } else {
            GOD_PLAYERS.remove(payload.entityId());
        }
    }

    public static void acceptChatMessage(RequiemNetworking.GodChatMessagePayload payload) {
        if (payload.text() == null || payload.text().isBlank()) {
            return;
        }
        CHAT_ENTRIES.add(new GodChatEntry(payload.text(), payload.primaryColor(), payload.secondaryColor()));
        while (CHAT_ENTRIES.size() > MAX_CHAT_ENTRIES) {
            CHAT_ENTRIES.remove(0);
        }
    }

    public static boolean isGod(int entityId) {
        return GOD_PLAYERS.containsKey(entityId);
    }

    public static boolean isLocalPlayerGod() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && (isGod(mc.player.getId()) || mc.player.getTags().contains(GodAbilitySystem.TAG));
    }

    public static int primaryColor(int entityId) {
        GodVisualState state = GOD_PLAYERS.get(entityId);
        return state != null ? state.primaryColor() : GodColorUtil.DEFAULT_PRIMARY_COLOR;
    }

    public static int secondaryColor(int entityId) {
        GodVisualState state = GOD_PLAYERS.get(entityId);
        return state != null ? state.secondaryColor() : GodColorUtil.DEFAULT_SECONDARY_COLOR;
    }

    public static Map<BlockPos, BlessedBlockEntry> blessedBlocks() {
        return BLESSED_BLOCKS;
    }

    public static List<GodChatEntry> chatEntries() {
        return CHAT_ENTRIES;
    }

    public static void clear() {
        GOD_PLAYERS.clear();
        BLESSED_BLOCKS.clear();
        CHAT_ENTRIES.clear();
        RENDERED_PLAYERS_THIS_FRAME.clear();
        LAST_VISIBLE_FOV_PLAYERS = List.of();
    }

    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !isLocalPlayerGod()) {
            return;
        }
        if (event.getEntity() instanceof AbstractClientPlayer target && target != mc.player) {
            RENDERED_PLAYERS_THIS_FRAME.add(target.getId());
        }
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            RENDERED_PLAYERS_THIS_FRAME.clear();
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !isLocalPlayerGod()) {
            RENDERED_PLAYERS_THIS_FRAME.clear();
            LAST_VISIBLE_FOV_PLAYERS = List.of();
            return;
        }
        if (RENDERED_PLAYERS_THIS_FRAME.isEmpty()) {
            LAST_VISIBLE_FOV_PLAYERS = List.of();
            return;
        }
        Vec3 camPos = event.getCamera().getPosition();
        List<Integer> visible = new ArrayList<>();
        for (int id : RENDERED_PLAYERS_THIS_FRAME) {
            Entity entity = mc.level.getEntity(id);
            if (!(entity instanceof Player target) || target == mc.player
                    || target.isRemoved() || target.isSpectator() || target.isInvisibleTo(mc.player)) {
                continue;
            }
            if (!event.getFrustum().isVisible(target.getBoundingBoxForCulling())) {
                continue;
            }
            if (GodAbilitySystem.hasVisualLineOfSight(mc.level, camPos, mc.player, target)) {
                visible.add(id);
            }
        }
        LAST_VISIBLE_FOV_PLAYERS = List.copyOf(visible);
        RENDERED_PLAYERS_THIS_FRAME.clear();
    }

    public static void onClientChat(ClientChatEvent event) {
        if (!isLocalPlayerGod()) {
            return;
        }
        PacketDistributor.sendToServer(new RequiemNetworking.GodFovTargetsPayload(LAST_VISIBLE_FOV_PLAYERS));
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            clear();
            return;
        }

        // Advance side-screen chat messages
        Iterator<GodChatEntry> chatIt = CHAT_ENTRIES.iterator();
        while (chatIt.hasNext()) {
            GodChatEntry entry = chatIt.next();
            entry.elapsedTicks++;
            if (entry.elapsedTicks >= entry.totalDurationTicks()) {
                chatIt.remove();
            }
        }

        // Reset reach flags before scanning active God players
        for (BlessedBlockEntry entry : BLESSED_BLOCKS.values()) {
            entry.inReach = false;
            entry.closestDistSq = Double.MAX_VALUE;
        }

        int inReachCount = 0;
        List<BlockPos> newlyBlessed = null;

        for (Player player : mc.level.players()) {
            GodVisualState state = GOD_PLAYERS.get(player.getId());
            boolean active = state != null || player.getTags().contains(GodAbilitySystem.TAG);
            // Shifting suppresses the blessed ground aura so blocks are not blessed while sneaking
            if (!active || player.isSpectator() || player.isShiftKeyDown()) {
                continue;
            }
            int primary = state != null ? state.primaryColor() : GodColorUtil.DEFAULT_PRIMARY_COLOR;
            int secondary = state != null ? state.secondaryColor() : GodColorUtil.DEFAULT_SECONDARY_COLOR;
            double reach = state != null
                ? GodBlessedGroundHelper.clampRadius(state.reach())
                : GodBlessedGroundHelper.getReachRadius(player);

            int cx = player.getBlockX();
            int cz = player.getBlockZ();
            int rCeil = Mth.ceil(reach);
            int minY = GodBlessedGroundHelper.minY(player.getY(), reach, mc.level.getMinBuildHeight());
            int maxY = GodBlessedGroundHelper.maxY(player.getY(), mc.level.getMaxBuildHeight());

            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (int dx = -rCeil; dx <= rCeil; dx++) {
                int bx = cx + dx;
                for (int dz = -rCeil; dz <= rCeil; dz++) {
                    int bz = cz + dz;
                    if (!GodBlessedGroundHelper.isInsideCircle(cx, cz, bx, bz, reach)) {
                        continue;
                    }
                    float gradT = GodBlessedGroundHelper.radialGradientT(cx, cz, bx, bz, reach);
                    for (int by = maxY; by >= minY; by--) {
                        cursor.set(bx, by, bz);
                        BlockState blockState = mc.level.getBlockState(cursor);
                        if (!GodBlessedGroundHelper.isBlessableBlock(mc.level, cursor, blockState)) {
                            continue;
                        }
                        if (!GodBlessedGroundHelper.isExposed(mc.level, cursor)) {
                            continue;
                        }

                        double distSq = player.distanceToSqr(bx + 0.5D, by + 0.5D, bz + 0.5D);
                        BlessedBlockEntry existing = BLESSED_BLOCKS.get(cursor);
                        if (existing == null) {
                            BlockPos immutable = cursor.immutable();
                            BlessedBlockEntry created = new BlessedBlockEntry(primary, secondary, gradT);
                            created.closestDistSq = distSq;
                            BLESSED_BLOCKS.put(immutable, created);
                            inReachCount++;
                            if (newlyBlessed == null) {
                                newlyBlessed = new ArrayList<>();
                            }
                            newlyBlessed.add(immutable);
                        } else {
                            if (!existing.inReach) {
                                inReachCount++;
                            }
                            if (existing.alpha < 0.25F && !existing.inReach) {
                                if (newlyBlessed == null) {
                                    newlyBlessed = new ArrayList<>();
                                }
                                newlyBlessed.add(cursor.immutable());
                            }
                            if (distSq < existing.closestDistSq) {
                                existing.closestDistSq = distSq;
                                existing.primaryColor = primary;
                                existing.secondaryColor = secondary;
                                existing.gradientT = gradT;
                            }
                            existing.inReach = true;
                        }
                    }
                }
            }
        }

        RandomSource rand = mc.level.random;

        // Big burst particles once a block enters God's reach
        if (newlyBlessed != null) {
            for (BlockPos pos : newlyBlessed) {
                BlessedBlockEntry entry = BLESSED_BLOCKS.get(pos);
                if (entry != null) {
                    spawnArrivalBurst(mc.level, pos, entry, rand);
                }
            }
        }

        int particleInterval = Math.max(16, inReachCount / 10);

        // Update fade-in / fade-out and emit slow tiny floating particles on all blessed ground blocks
        Iterator<Map.Entry<BlockPos, BlessedBlockEntry>> it = BLESSED_BLOCKS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, BlessedBlockEntry> mapEntry = it.next();
            BlockPos pos = mapEntry.getKey();
            BlessedBlockEntry entry = mapEntry.getValue();
            BlockState currentState = mc.level.getBlockState(pos);
            if (!GodBlessedGroundHelper.isBlessableBlock(mc.level, pos, currentState)) {
                it.remove();
                continue;
            }

            entry.prevAlpha = entry.alpha;
            if (entry.inReach) {
                entry.alpha = Math.min(1.0F, entry.alpha + 0.35F);
                if (rand.nextInt(particleInterval) == 0) {
                    spawnAmbientFloatingMote(mc.level, pos, currentState, entry, rand);
                }
            } else {
                entry.alpha = Math.max(0.0F, entry.alpha - 0.04F);
                if (entry.alpha <= 0.0F) {
                    it.remove();
                }
            }
        }
    }

    private static void spawnArrivalBurst(Level level, BlockPos pos, BlessedBlockEntry entry, RandomSource rand) {
        BlockState state = level.getBlockState(pos);
        Vec3 spawnBase = findExposedSpawnAnchor(level, pos, state);
        if (spawnBase == null) {
            return;
        }
        int blockRgb = GodColorUtil.lerpRgb(entry.primaryColor, entry.secondaryColor, entry.gradientT);
        int count = 4 + rand.nextInt(3);
        for (int i = 0; i < count; i++) {
            int color = switch (i % 3) {
                case 0 -> blockRgb;
                case 1 -> GodColorUtil.lerpRgb(blockRgb, entry.primaryColor, 0.5F);
                default -> GodColorUtil.lerpRgb(blockRgb, entry.secondaryColor, 0.5F);
            };
            float scale = 1.85F + rand.nextFloat() * 0.65F;
            double ox = (rand.nextDouble() - 0.5D) * 0.72D;
            double oy = rand.nextDouble() * 0.25D;
            double oz = (rand.nextDouble() - 0.5D) * 0.72D;
            double vx = (rand.nextDouble() - 0.5D) * 0.028D;
            double vy = 0.025D + rand.nextDouble() * 0.028D;
            double vz = (rand.nextDouble() - 0.5D) * 0.028D;
            level.addParticle(
                new DustParticleOptions(GodColorUtil.toRgbVector(color), scale),
                spawnBase.x + ox, spawnBase.y + oy, spawnBase.z + oz,
                vx, vy, vz
            );
        }
    }

    private static void spawnAmbientFloatingMote(Level level, BlockPos pos, BlockState state, BlessedBlockEntry entry, RandomSource rand) {
        Vec3 spawnBase = findExposedSpawnAnchor(level, pos, state);
        if (spawnBase == null) {
            return;
        }
        int blockRgb = GodColorUtil.lerpRgb(entry.primaryColor, entry.secondaryColor, entry.gradientT);
        float scale = 0.72F + rand.nextFloat() * 0.28F;
        double ox = (rand.nextDouble() - 0.5D) * 0.80D;
        double oy = rand.nextDouble() * 0.14D;
        double oz = (rand.nextDouble() - 0.5D) * 0.80D;
        double vx = (rand.nextDouble() - 0.5D) * 0.004D;
        double vy = 0.007D + rand.nextDouble() * 0.006D;
        double vz = (rand.nextDouble() - 0.5D) * 0.004D;
        level.addParticle(
            new DustParticleOptions(GodColorUtil.toRgbVector(blockRgb), scale),
            spawnBase.x + ox, spawnBase.y + oy, spawnBase.z + oz,
            vx, vy, vz
        );
    }

    private static Vec3 findExposedSpawnAnchor(Level level, BlockPos pos, BlockState state) {
        BlockPos above = pos.above();
        if (!level.getBlockState(above).isSolidRender(level, above)) {
            double topY = pos.getY() + Math.max(0.1D, state.getShape(level, pos).max(Direction.Axis.Y));
            return new Vec3(pos.getX() + 0.5D, topY + 0.06D, pos.getZ() + 0.5D);
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos adj = pos.relative(dir);
            if (!level.getBlockState(adj).isSolidRender(level, adj)) {
                return new Vec3(
                    pos.getX() + 0.5D + dir.getStepX() * 0.56D,
                    pos.getY() + 0.5D,
                    pos.getZ() + 0.5D + dir.getStepZ() * 0.56D
                );
            }
        }
        return null;
    }
}
