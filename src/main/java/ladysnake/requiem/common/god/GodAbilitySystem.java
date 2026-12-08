package ladysnake.requiem.common.god;

import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

/**
 * Server-authoritative gameplay and state sync for players carrying the "God" scoreboard tag.
 */
public final class GodAbilitySystem {
    public static final String TAG = "God";
    public static final int REQUIRED_BLESSED_BREAKS = 5;

    private static final String NBT_PRIMARY_COLOR = "requiem:god_primary_color";
    private static final String NBT_SECONDARY_COLOR = "requiem:god_secondary_color";
    public static final String TAG_NON_ENTITY_PROJECTILE = "requiem:non_entity_launched";
    private static final String TAG_PREV_PROJ_SPEED = "requiem:prev_proj_speed";
    private static final long FOV_CACHE_MAX_AGE_MS = 5000L;

    private record SyncedState(boolean active, int primaryColor, int secondaryColor, float reach) { }
    private record FovReport(List<Integer> targetEntityIds, long timestampMs) { }
    private record BlessedBreakKey(ResourceKey<Level> dimension, BlockPos pos) { }
    private record BlessedBreakProgress(int count, BlockState expectedState) { }

    private static final Map<UUID, SyncedState> SYNCED_STATES = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> LAST_SPECTATOR_STATES = new ConcurrentHashMap<>();
    private static final Map<UUID, FovReport> CLIENT_FOV_TARGETS = new ConcurrentHashMap<>();
    private static final Map<BlessedBreakKey, BlessedBreakProgress> BLESSED_BREAK_COUNTS = new ConcurrentHashMap<>();

    private static volatile IntPredicate clientIsGod = id -> false;
    private static volatile IntUnaryOperator clientPrimaryColor = id -> GodColorUtil.DEFAULT_PRIMARY_COLOR;
    private static volatile IntUnaryOperator clientSecondaryColor = id -> GodColorUtil.DEFAULT_SECONDARY_COLOR;

    private GodAbilitySystem() { }

    public static void registerClientHooks(IntPredicate isGodFn, IntUnaryOperator primaryFn, IntUnaryOperator secondaryFn) {
        clientIsGod = isGodFn;
        clientPrimaryColor = primaryFn;
        clientSecondaryColor = secondaryFn;
    }

    public static boolean isGod(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        if (player instanceof ServerPlayer sp
                && !ladysnake.requiem.common.limiter.AbilityLimiters.allows(sp, ladysnake.requiem.common.limiter.LimitedAbility.GOD_POWERS)) {
            return false;
        }
        if (player.getTags().contains(TAG)) {
            return true;
        }
        if (player.level().isClientSide()) {
            return clientIsGod.test(player.getId());
        }
        return false;
    }

    public static int getPrimaryColor(Player player) {
        if (player.level().isClientSide()) {
            return clientPrimaryColor.applyAsInt(player.getId());
        }
        CompoundTag data = player.getPersistentData();
        return data.contains(NBT_PRIMARY_COLOR, Tag.TAG_INT)
            ? (data.getInt(NBT_PRIMARY_COLOR) | 0xFF000000)
            : GodColorUtil.DEFAULT_PRIMARY_COLOR;
    }

    public static int getSecondaryColor(Player player) {
        if (player.level().isClientSide()) {
            return clientSecondaryColor.applyAsInt(player.getId());
        }
        CompoundTag data = player.getPersistentData();
        return data.contains(NBT_SECONDARY_COLOR, Tag.TAG_INT)
            ? (data.getInt(NBT_SECONDARY_COLOR) | 0xFF000000)
            : GodColorUtil.DEFAULT_SECONDARY_COLOR;
    }

    public static void setColorset(ServerPlayer player, int primaryColor, int secondaryColor) {
        player.getPersistentData().putInt(NBT_PRIMARY_COLOR, primaryColor | 0xFF000000);
        player.getPersistentData().putInt(NBT_SECONDARY_COLOR, secondaryColor | 0xFF000000);
        syncStateToTrackingAndSelf(player, true);
    }

    public static void onPlayerClone(ServerPlayer original, ServerPlayer clone) {
        CompoundTag src = original.getPersistentData();
        CompoundTag dst = clone.getPersistentData();
        if (src.contains(NBT_PRIMARY_COLOR, Tag.TAG_INT)) {
            dst.putInt(NBT_PRIMARY_COLOR, src.getInt(NBT_PRIMARY_COLOR));
        }
        if (src.contains(NBT_SECONDARY_COLOR, Tag.TAG_INT)) {
            dst.putInt(NBT_SECONDARY_COLOR, src.getInt(NBT_SECONDARY_COLOR));
        }
    }

    /**
     * Handles shift-right-click with two dyes (mainhand = primary, offhand = gradient target).
     * Returns true when consumed so vanilla dye actions do not trigger.
     */
    public static boolean onRightClick(Player player, InteractionHand hand) {
        if (!isGod(player) || !player.isShiftKeyDown()) {
            return false;
        }
        DyeColor primaryDye = GodColorUtil.extractDyeColor(player.getMainHandItem());
        DyeColor secondaryDye = GodColorUtil.extractDyeColor(player.getOffhandItem());
        if (primaryDye == null || secondaryDye == null) {
            return false;
        }
        if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer serverPlayer) {
            int primary = GodColorUtil.dyeColorToRgb(primaryDye);
            int secondary = GodColorUtil.dyeColorToRgb(secondaryDye);
            setColorset(serverPlayer, primary, secondary);
            serverPlayer.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7F, 1.2F);
            Component feedback = Component.literal("Colorset: ")
                .withColor(0xFFEAEAEA)
                .append(Component.literal(formatDyeName(primaryDye)).withColor(primary & 0xFFFFFF))
                .append(Component.literal(" -> ").withColor(0xFFAAAAAA))
                .append(Component.literal(formatDyeName(secondaryDye)).withColor(secondary & 0xFFFFFF));
            serverPlayer.displayClientMessage(feedback, true);
        }
        return true;
    }

    private static String formatDyeName(DyeColor dye) {
        String raw = dye.getName().replace('_', ' ');
        String[] parts = raw.split(" ");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) out.append(' ');
            if (!parts[i].isEmpty()) {
                out.append(Character.toUpperCase(parts[i].charAt(0))).append(parts[i].substring(1));
            }
        }
        return out.toString();
    }

    public static void acceptClientFovTargets(ServerPlayer player, List<Integer> targetIds) {
        if (!isGod(player)) {
            return;
        }
        CLIENT_FOV_TARGETS.put(player.getUUID(), new FovReport(List.copyOf(targetIds), System.currentTimeMillis()));
    }

    public static void onChat(ServerChatEvent event) {
        if (event.isCanceled()) {
            return;
        }
        ServerPlayer god = event.getPlayer();
        if (!isGod(god)) {
            return;
        }
        event.setCanceled(true);

        String message = event.getRawText();
        if (message == null || message.isBlank()) {
            return;
        }
        String trimmed = message.trim();
        if (trimmed.length() > 512) {
            trimmed = trimmed.substring(0, 512);
        }

        int primary = getPrimaryColor(god);
        int secondary = getSecondaryColor(god);
        RequiemNetworking.GodChatMessagePayload payload =
            new RequiemNetworking.GodChatMessagePayload(trimmed, primary, secondary);

        // God always sees their own typed side-screen message.
        PacketDistributor.sendToPlayer(god, payload);

        List<ServerPlayer> targets = resolveVisibleFovPlayers(god);
        for (ServerPlayer target : targets) {
            if (target != god) {
                PacketDistributor.sendToPlayer(target, payload);
            }
        }
    }

    private static List<ServerPlayer> resolveVisibleFovPlayers(ServerPlayer god) {
        ServerLevel level = god.serverLevel();
        FovReport report = CLIENT_FOV_TARGETS.get(god.getUUID());
        if (report != null && (System.currentTimeMillis() - report.timestampMs()) <= FOV_CACHE_MAX_AGE_MS) {
            List<ServerPlayer> resolved = new ArrayList<>();
            for (int entityId : report.targetEntityIds()) {
                Entity entity = level.getEntity(entityId);
                if (entity instanceof ServerPlayer target && target != god && target.isAlive() && !target.isSpectator()) {
                    resolved.add(target);
                }
            }
            return resolved;
        }

        // Server-side fallback if no fresh client FOV report exists yet.
        List<ServerPlayer> fallback = new ArrayList<>();
        Vec3 eye = god.getEyePosition();
        Vec3 look = god.getViewVector(1.0F).normalize();
        double minCos = Math.cos(Math.toRadians(60.0D));
        for (ServerPlayer candidate : level.players()) {
            if (candidate == god || !candidate.isAlive() || candidate.isSpectator() || candidate.isInvisibleTo(god)) {
                continue;
            }
            if (candidate.distanceToSqr(god) > 128.0D * 128.0D) {
                continue;
            }
            Vec3 toTarget = candidate.getBoundingBox().getCenter().subtract(eye);
            double len = toTarget.length();
            if (len < 1.0E-4D) {
                continue;
            }
            if (look.dot(toTarget.scale(1.0D / len)) < minCos) {
                continue;
            }
            if (hasVisualLineOfSight(level, eye, god, candidate)) {
                fallback.add(candidate);
            }
        }
        return fallback;
    }

    public static boolean hasVisualLineOfSight(Level level, Vec3 origin, Entity viewer, Entity target) {
        AABB box = target.getBoundingBox();
        Vec3 center = box.getCenter();
        Vec3[] points = new Vec3[] {
            target.getEyePosition(),
            center,
            new Vec3(center.x, box.minY + 0.15D, center.z),
            new Vec3(box.minX + 0.1D, center.y, center.z),
            new Vec3(box.maxX - 0.1D, center.y, center.z)
        };
        for (Vec3 point : points) {
            HitResult hit = level.clip(new ClipContext(origin, point, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, viewer));
            if (hit.getType() == HitResult.Type.MISS) {
                return true;
            }
        }
        return false;
    }

    public static void onBreakBlock(BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        BlockPos pos = event.getPos();
        BlockState state = event.getState();
        ServerPlayer blessingGod = findBlessingGod(level, pos, state);
        if (blessingGod == null) {
            BLESSED_BREAK_COUNTS.remove(new BlessedBreakKey(level.dimension(), pos));
            return;
        }

        BlessedBreakKey key = new BlessedBreakKey(level.dimension(), pos.immutable());

        int primary = getPrimaryColor(blessingGod);
        int secondary = getSecondaryColor(blessingGod);
        float t = GodBlessedGroundHelper.radialGradientT(
            blessingGod.getBlockX(), blessingGod.getBlockZ(),
            pos.getX(), pos.getZ(),
            GodBlessedGroundHelper.getReachRadius(blessingGod)
        );
        int blockRgb = GodColorUtil.lerpRgb(primary, secondary, t);

        // God players break blessed blocks in a single hit
        if (isGod(event.getPlayer())) {
            BLESSED_BREAK_COUNTS.remove(key);
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 0.9F, 1.1F);
            spawnServerBurstParticles(level, pos, primary, secondary, blockRgb, 10);
            return;
        }

        BlessedBreakProgress prev = BLESSED_BREAK_COUNTS.get(key);
        int nextCount = (prev != null && prev.expectedState().equals(state)) ? prev.count() + 1 : 1;

        if (nextCount < REQUIRED_BLESSED_BREAKS) {
            event.setCanceled(true);
            BLESSED_BREAK_COUNTS.put(key, new BlessedBreakProgress(nextCount, state));

            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.85F, 0.85F + nextCount * 0.15F);
            spawnServerBurstParticles(level, pos, primary, secondary, blockRgb, 6);

            if (event.getPlayer() instanceof ServerPlayer breaker) {
                breaker.displayClientMessage(
                    Component.literal("Blessed (" + nextCount + "/" + REQUIRED_BLESSED_BREAKS + ")")
                        .withColor(blockRgb & 0xFFFFFF),
                    true
                );
                BlockEntity be = level.getBlockEntity(pos);
                if (be != null && level.getServer() != null) {
                    Packet<ClientGamePacketListener> updatePacket = be.getUpdatePacket();
                    if (updatePacket != null) {
                        level.getServer().execute(() -> {
                            if (level.getBlockState(pos).equals(state)) {
                                breaker.connection.send(updatePacket);
                            }
                        });
                    }
                }
            }
        } else {
            BLESSED_BREAK_COUNTS.remove(key);
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 0.9F, 1.1F);
            spawnServerBurstParticles(level, pos, primary, secondary, blockRgb, 10);
        }
    }

    private static void spawnServerBurstParticles(ServerLevel level, BlockPos pos, int primary, int secondary, int blockRgb, int count) {
        for (int i = 0; i < count; i++) {
            int color = (i % 3 == 0) ? primary : (i % 3 == 1 ? secondary : blockRgb);
            DustParticleOptions options = new DustParticleOptions(GodColorUtil.toRgbVector(color), 1.85F);
            double x = pos.getX() + 0.15D + level.random.nextDouble() * 0.70D;
            double y = pos.getY() + 0.90D + level.random.nextDouble() * 0.25D;
            double z = pos.getZ() + 0.15D + level.random.nextDouble() * 0.70D;
            level.sendParticles(options, x, y, z, 1, 0.08D, 0.06D, 0.08D, 0.02D);
        }
    }

    @Nullable
    private static ServerPlayer findBlessingGod(ServerLevel level, BlockPos pos, BlockState state) {
        if (!GodBlessedGroundHelper.isBlessableBlock(level, pos, state)) {
            return null;
        }
        ServerPlayer closest = null;
        double closestDistSq = Double.MAX_VALUE;
        for (ServerPlayer player : level.players()) {
            if (!isGod(player) || player.isSpectator()) {
                continue;
            }
            double reach = GodBlessedGroundHelper.getReachRadius(player);
            if (GodBlessedGroundHelper.isBlockBlessedByPlayer(player, reach, level, pos, state)) {
                double d = player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
                if (d < closestDistSq) {
                    closestDistSq = d;
                    closest = player;
                }
            }
        }
        return closest;
    }

    public static void tickPlayer(ServerPlayer player) {
        if (player.isCreative() && player.isAlive() && !player.getAbilities().invulnerable) {
            player.getAbilities().invulnerable = true;
        }
        syncStateToTrackingAndSelf(player, player.tickCount % 20 == 0);
        checkSpectatorDustTransition(player);
        if (isCreativeGod(player)) {
            tickEjectorProjectilesAndArrows(player);
        }
        GodCutsceneManager.tickPlayer(player);
        if (player.tickCount % 10 == 0 && !BLESSED_BREAK_COUNTS.isEmpty()) {
            pruneBreakCounts(player.serverLevel());
        }
    }

    /**
     * Determines whether a DamageSource is allowed to damage and kill a God player.
     * Gods are immune to ordinary direct LivingEntity attacks, but take full lethal damage from
     * non-entity sources: TNT / block explosions, falling stalactites / dripstone / anvils,
     * dispenser or Create Weighted Ejector shot arrows, environmental hazards, and the God Killer's Cleaver.
     */
    public static boolean isNonEntityOrGodKillerDamage(Player god, DamageSource source) {
        if (source == null) {
            return false;
        }
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return true;
        }

        Entity direct = source.getDirectEntity();
        Entity causing = source.getEntity();

        // 1. TNT, TNT Minecarts, and non-mob explosions (even if a player ignited the TNT)
        if (direct instanceof PrimedTnt || direct instanceof MinecartTNT
                || causing instanceof PrimedTnt || causing instanceof MinecartTNT) {
            return true;
        }
        if (source.is(DamageTypeTags.IS_EXPLOSION) && !(direct instanceof LivingEntity)) {
            return true;
        }

        // 2. Falling stalactites, stalagmites, pointed dripstone, anvils, and falling blocks
        if (source.is(DamageTypes.FALLING_STALACTITE)
                || source.is(DamageTypes.STALAGMITE)
                || source.is(DamageTypes.FALLING_BLOCK)
                || source.is(DamageTypes.FALLING_ANVIL)
                || direct instanceof FallingBlockEntity
                || causing instanceof FallingBlockEntity) {
            return true;
        }

        // 3. Dispenser-shot, Create Weighted Ejector-launched, or contraption-fired arrows & projectiles
        if (direct instanceof Projectile proj) {
            if (isEjectorOrNonEntityProjectile(proj)) {
                return true;
            }
        }
        if (source.is(DamageTypeTags.IS_PROJECTILE) && !(causing instanceof LivingEntity)) {
            return true;
        }

        // 4. God Killer's Cleaver or active Climax Execution stage
        if (causing instanceof LivingEntity attacker && GodTintedAxeHelper.isGodKillerAxe(attacker.getMainHandItem())) {
            return true;
        }

        // 5. All other non-entity environmental damage (lava, fire, fall, drowning, lightning, cactus, mechanical traps)
        return !(causing instanceof LivingEntity) && !(direct instanceof LivingEntity);
    }

    public static boolean isEjectorOrNonEntityProjectile(Projectile proj) {
        if (proj == null) {
            return false;
        }
        if (!(proj.getOwner() instanceof LivingEntity)) {
            return true;
        }
        CompoundTag data = proj.getPersistentData();
        if (data.getBoolean(TAG_NON_ENTITY_PROJECTILE)
                || data.contains("Ejector")
                || data.contains("Contraption")
                || data.contains("CreateData")) {
            return true;
        }
        if (proj instanceof AbstractArrow arrow && arrow.shakeTime > 0) {
            return true;
        }
        return false;
    }

    /** Creative-mode God players are the only ones affected by the non-entity damage rules. */
    public static boolean isCreativeGod(@Nullable Player player) {
        return player != null && player.isCreative() && !player.isSpectator() && isGod(player);
    }

    public static void onEntityInvulnerabilityCheck(EntityInvulnerabilityCheckEvent event) {
        if (!(event.getEntity() instanceof Player player) || !isCreativeGod(player)) {
            return;
        }
        if (isNonEntityOrGodKillerDamage(player, event.getSource())) {
            // Allow non-entity damage (TNT, stalactites, ejector arrows) to hit creative Gods
            event.setInvulnerable(false);
        } else {
            event.setInvulnerable(true);
        }
    }

    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !isCreativeGod(player)) {
            return;
        }
        if (isNonEntityOrGodKillerDamage(player, event.getSource())) {
            player.invulnerableTime = 0;
            if (player.getAbilities().invulnerable) {
                // Temporarily lower abilities.invulnerable so Player#hurt processes the non-entity damage
                player.getAbilities().invulnerable = false;
            }
        } else {
            event.setCanceled(true);
        }
    }

    /**
     * Tracks nearby arrows that rest on or get propelled by Create Weighted Ejectors, slime blocks,
     * pistons, or dispensers (clearing their living owner so they count as ejector/trap projectiles),
     * and converts high-velocity ejector-launched Arrow ItemEntities into real arrow impacts on Gods.
     */
    private static void tickEjectorProjectilesAndArrows(ServerPlayer god) {
        ServerLevel level = god.serverLevel();
        AABB scanBox = god.getBoundingBox().inflate(36.0D);

        for (Projectile proj : level.getEntitiesOfClass(Projectile.class, scanBox)) {
            CompoundTag data = proj.getPersistentData();
            double speed = proj.getDeltaMovement().length();
            double prevSpeed = data.contains(TAG_PREV_PROJ_SPEED) ? data.getDouble(TAG_PREV_PROJ_SPEED) : speed;
            data.putDouble(TAG_PREV_PROJ_SPEED, speed);

            boolean groundedArrow = (proj instanceof AbstractArrow arrow) && (arrow.onGround() || arrow.shakeTime > 0 || speed < 0.05D);
            boolean acceleratedInFlight = proj.tickCount > 2 && (speed > prevSpeed + 0.065D);
            boolean hasCreateEjectorTag = data.contains("Ejector") || data.contains("Contraption") || data.contains("CreateData");

            if (groundedArrow || acceleratedInFlight || hasCreateEjectorTag) {
                data.putBoolean(TAG_NON_ENTITY_PROJECTILE, true);
                if (proj.getOwner() instanceof LivingEntity) {
                    proj.setOwner(null);
                }
            }
        }

        // Also handle Arrow ItemEntities flung at high velocity by a Create Weighted Ejector
        AABB hitBox = god.getBoundingBox().inflate(0.55D);
        for (ItemEntity itemEntity : level.getEntitiesOfClass(ItemEntity.class, hitBox)) {
            if (!itemEntity.isAlive() || itemEntity.onGround()) {
                continue;
            }
            ItemStack stack = itemEntity.getItem();
            if (stack.isEmpty() || (!stack.is(ItemTags.ARROWS) && !(stack.getItem() instanceof ArrowItem))) {
                continue;
            }
            double speed = itemEntity.getDeltaMovement().length();
            if (speed < 0.32D) {
                continue;
            }

            Arrow shotArrow = new Arrow(level, itemEntity.getX(), itemEntity.getY(), itemEntity.getZ(), stack.copyWithCount(1), null);
            shotArrow.setOwner(null);
            shotArrow.getPersistentData().putBoolean(TAG_NON_ENTITY_PROJECTILE, true);
            float damage = Math.max(6.0F, (float) (speed * 12.0D));

            god.invulnerableTime = 0;
            god.hurt(level.damageSources().arrow(shotArrow, null), damage);
            level.playSound(null, god.getX(), god.getY(), god.getZ(), SoundEvents.ARROW_HIT, SoundSource.PLAYERS, 1.0F, 1.0F);

            stack.shrink(1);
            if (stack.isEmpty()) {
                itemEntity.discard();
            } else {
                itemEntity.setItem(stack);
            }
            break;
        }
    }

    private static void checkSpectatorDustTransition(ServerPlayer player) {
        if (!isGod(player)) {
            LAST_SPECTATOR_STATES.remove(player.getUUID());
            return;
        }
        boolean nowSpectator = player.isSpectator();
        Boolean prevSpectator = LAST_SPECTATOR_STATES.put(player.getUUID(), nowSpectator);
        if (prevSpectator != null && prevSpectator != nowSpectator) {
            int primary = getPrimaryColor(player);
            int secondary = getSecondaryColor(player);
            RequiemNetworking.GodDustTransitionPayload payload = new RequiemNetworking.GodDustTransitionPayload(
                player.getId(),
                !nowSpectator,
                player.getX(),
                player.getY(),
                player.getZ(),
                player.getYRot(),
                primary,
                secondary
            );
            PacketDistributor.sendToPlayersInDimension(player.serverLevel(), payload);
        }
    }

    private static void pruneBreakCounts(ServerLevel level) {
        ResourceKey<Level> dim = level.dimension();
        Iterator<Map.Entry<BlessedBreakKey, BlessedBreakProgress>> it = BLESSED_BREAK_COUNTS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlessedBreakKey, BlessedBreakProgress> entry = it.next();
            BlessedBreakKey key = entry.getKey();
            if (!key.dimension().equals(dim)) {
                continue;
            }
            BlockPos pos = key.pos();
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState current = level.getBlockState(pos);
            if (!current.equals(entry.getValue().expectedState()) || findBlessingGod(level, pos, current) == null) {
                it.remove();
            }
        }
    }

    public static void onPlayerLoggedIn(ServerPlayer player) {
        syncStateToTrackingAndSelf(player, true);
        if (player.getServer() != null) {
            for (ServerPlayer other : player.getServer().getPlayerList().getPlayers()) {
                if (other != player && isGod(other)) {
                    PacketDistributor.sendToPlayer(player, buildPayload(other));
                }
            }
        }
    }

    public static void onPlayerLoggedOut(ServerPlayer player) {
        SYNCED_STATES.remove(player.getUUID());
        LAST_SPECTATOR_STATES.remove(player.getUUID());
        CLIENT_FOV_TARGETS.remove(player.getUUID());
        GodCutsceneManager.onPlayerLoggedOut(player);
    }

    public static void onStartTracking(ServerPlayer tracker, Entity target) {
        if (target instanceof ServerPlayer targetPlayer) {
            PacketDistributor.sendToPlayer(tracker, buildPayload(targetPlayer));
        }
    }

    private static void syncStateToTrackingAndSelf(ServerPlayer player, boolean force) {
        boolean active = isGod(player);
        int primary = getPrimaryColor(player);
        int secondary = getSecondaryColor(player);
        float reach = (float) GodBlessedGroundHelper.getReachRadius(player);
        SyncedState next = new SyncedState(active, primary, secondary, reach);
        SyncedState prev = SYNCED_STATES.get(player.getUUID());
        if (!force && next.equals(prev)) {
            return;
        }
        SYNCED_STATES.put(player.getUUID(), next);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(
            player,
            new RequiemNetworking.GodStatePayload(player.getId(), active, primary, secondary, reach)
        );
    }

    private static RequiemNetworking.GodStatePayload buildPayload(ServerPlayer player) {
        return new RequiemNetworking.GodStatePayload(
            player.getId(),
            isGod(player),
            getPrimaryColor(player),
            getSecondaryColor(player),
            (float) GodBlessedGroundHelper.getReachRadius(player)
        );
    }
}
