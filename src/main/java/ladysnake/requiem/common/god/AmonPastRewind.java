package ladysnake.requiem.common.god;

import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.god.AmonPastHistory.AggressionState;
import ladysnake.requiem.common.god.AmonPastHistory.BlockSnapshot;
import ladysnake.requiem.common.god.AmonPastHistory.ChunkRef;
import ladysnake.requiem.common.god.AmonPastHistory.ChunkTicks;
import ladysnake.requiem.common.god.AmonPastHistory.EntityKey;
import ladysnake.requiem.common.god.AmonPastHistory.EntityState;
import ladysnake.requiem.common.god.AmonPastHistory.Frame;
import ladysnake.requiem.common.god.AmonPastHistory.Location;
import ladysnake.requiem.common.god.AmonPastHistory.PlayerState;
import ladysnake.requiem.common.god.AmonPastHistory.SkyState;
import ladysnake.requiem.common.locki.PhenexBrainMinigameManager;
import ladysnake.requiem.common.locki.PlayerOrbitingSoulManager;
import ladysnake.requiem.common.locki.PlayerOrbitingSoulManager.PlayerSoulSnapshot;
import ladysnake.requiem.common.locki.SoulReactorTrapManager;
import ladysnake.requiem.common.network.RequiemNetworking.AmonPastAction;
import ladysnake.requiem.common.network.RequiemNetworking.AmonPastInputPayload;
import ladysnake.requiem.common.network.RequiemNetworking.AmonPastPlaybackPayload;
import ladysnake.requiem.common.network.RequiemNetworking.AmonPastPlayerTrace;
import ladysnake.requiem.common.network.RequiemNetworking.AmonPastRevivePayload;
import ladysnake.requiem.common.network.RequiemNetworking.AmonPastTimelinePayload;
import ladysnake.requiem.common.network.RequiemNetworking.AmonPastTracesPayload;
import ladysnake.requiem.common.network.RequiemNetworking.AmonPastVisualPayload;
import ladysnake.requiem.compat.PixelgoreCompat;
import ladysnake.requiem.mixin.common.AmonPastLivingAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Clearable;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** Owns the single scrub session for a server and keeps simulation paused while it is open. */
public final class AmonPastRewind {
    private static final int IDLE_TICKS = 20 * 45;
    private static final int PLAYBACK_FRAMES_PER_TICK = 8;
    private static final int BLOCK_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final DustParticleOptions RED_DUST = new DustParticleOptions(new Vector3f(1.0F, 0.055F, 0.10F), 0.85F);

    private static final Map<MinecraftServer, Timeline> SERVERS = new WeakHashMap<>();
    private static volatile MinecraftServer scrubbingServer;

    private AmonPastRewind() { }

    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        Timeline timeline = SERVERS.get(server);
        if (timeline != null && timeline.session != null) {
            advance(server, timeline);
            return;
        }
        if (!hasAmonPlayer(server)) {
            if (timeline != null) timeline.history.clear(server);
            SERVERS.remove(server);
            return;
        }

        timeline = SERVERS.computeIfAbsent(server, ignored -> new Timeline());
        if (server.getTickCount() - timeline.history.lastTick() >= AmonPastHistory.SAMPLE_TICKS) {
            try {
                timeline.history.sample(server);
            } catch (RuntimeException exception) {
                timeline.history.clear(server);
                Requiem.LOGGER.error("Could not record Amon's Past history", exception);
            }
        }
    }

    public static void onServerStopping(ServerStoppingEvent event) {
        MinecraftServer server = event.getServer();
        cancel(server);
        Timeline timeline = SERVERS.remove(server);
        if (timeline != null) timeline.history.clear(server);
    }

    public static void onRosterChanged(PlayerEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            MinecraftServer server = player.serverLevel().getServer();
            cancel(server);
        }
    }

    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && event.getLevel() instanceof ServerLevel level) {
            Timeline timeline = SERVERS.get(level.getServer());
            if (timeline != null && timeline.session == null) timeline.history.loadedFromDisk(event.getEntity());
        }
    }

    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level
                && event.getEntity().getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK) {
            Timeline timeline = SERVERS.get(level.getServer());
            if (timeline != null && timeline.session == null) timeline.history.unloaded(event.getEntity());
        }
    }

    public static boolean canRewindDeath(ServerPlayer player) {
        if (!hasAmonTag(player) || AmonFutureSimulation.isProtected(player)) return false;
        Timeline timeline = SERVERS.get(player.serverLevel().getServer());
        return timeline != null && timeline.history.hasLivingSnapshot(player.getUUID());
    }

    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity().level() instanceof ServerLevel level && isScrubbing(level.getServer())) {
            event.setCanceled(true);
        }
    }

    public static void beforeBlockEdit(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState next) {
        if (!level.getServer().isSameThread()) return;
        Timeline timeline = SERVERS.get(level.getServer());
        if (timeline != null && timeline.session == null) timeline.history.beforeBlockEdit(level, chunk, pos, next);
    }

    public static boolean isScrubbing(MinecraftServer server) {
        return scrubbingServer == server;
    }

    public static boolean isRestoringBlocks(ServerLevel level) {
        Timeline timeline = SERVERS.get(level.getServer());
        return timeline != null && timeline.restoringBlocks;
    }

    public static void syncFusion(ServerPlayer player, boolean active) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new AmonPastVisualPayload(player.getId(), active));
    }

    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer observer && event.getTarget() instanceof ServerPlayer amon
                && hasAmonTag(amon) && AmonTemporalModes.getMode(amon) == AmonTemporalModes.Mode.PAST) {
            PacketDistributor.sendToPlayer(observer, new AmonPastVisualPayload(amon.getId(), true));
        }
    }

    static void open(ServerPlayer player) {
        MinecraftServer server = player.serverLevel().getServer();
        if (!canControl(player) || player.isRemoved() || player.isSleeping()) return;
        Timeline timeline = SERVERS.computeIfAbsent(server, ignored -> new Timeline());
        if (timeline.session != null) {
            tell(player, "A Past timeline is already open.");
            return;
        }
        if (server.tickRateManager().isSprinting() || server.tickRateManager().isSteppingForward()
                || server.getPlayerList().getPlayers().stream().anyMatch(AmonFutureSimulation::isProtected)) {
            tell(player, "Wait for the active time manipulation to finish.");
            return;
        }
        List<Frame> frames;
        try {
            for (ServerPlayer online : server.getPlayerList().getPlayers()) online.closeContainer();
            timeline.history.sample(server);
            frames = timeline.history.usableFrames(server);
        } catch (RuntimeException exception) {
            timeline.history.clear(server);
            Requiem.LOGGER.error("Could not open Amon's Past timeline", exception);
            tell(player, "Past could not read the current world state.");
            return;
        }
        if (frames.isEmpty() || frames.getLast().olderTick() == server.getTickCount()) {
            tell(player, "Past is still gathering history.");
            return;
        }

        Session session = new Session(++timeline.nextId, player.getUUID(), server, frames,
            timeline.history.presentPlayers(), timeline.history.presentTicks(),
            timeline.history.presentOrbitingSouls());
        timeline.session = session;
        scrubbingServer = server;
        for (ServerLevel level : server.getAllLevels()) level.noSave = true;
        server.tickRateManager().setFrozen(true);
        PacketDistributor.sendToAllPlayers(new AmonPastPlaybackPayload(true));
        if (player.isDeadOrDying()) {
            PlayerState historic = session.originalPlayers.get(session.owner);
            for (int i = 0; i < frames.size(); i++) {
                var change = frames.get(i).players().get(session.owner);
                if (change != null) historic = change.before();
                if (historic != null && historic.isAlive()) {
                    session.target = i + 1;
                    break;
                }
            }
        }
        sendTimeline(player, session, true);
    }

    public static void handleInput(ServerPlayer player, AmonPastInputPayload input) {
        MinecraftServer server = player.serverLevel().getServer();
        if (input.action() == AmonPastAction.OPEN_FROM_DEATH) {
            if (hasAmonTag(player) && player.isDeadOrDying() && !isScrubbing(server)
                    && !AmonFutureSimulation.isProtected(player)) {
                AmonTemporalModes.selectPastFromDeath(player);
                open(player);
            }
            return;
        }
        Timeline timeline = SERVERS.get(server);
        Session session = timeline == null ? null : timeline.session;
        if (session == null || session.id != input.sessionId() || !session.owner.equals(player.getUUID())
                || !canControl(player)) return;
        session.lastInput = server.getTickCount();
        if (input.action() == AmonPastAction.CANCEL || (input.action() == AmonPastAction.APPLY && session.frameAt(input.ticks()) == 0)) {
            session.target = 0;
            session.cancel = true;
            session.apply = false;
        } else if (!session.cancel && !session.apply) {
            session.target = session.frameAt(input.ticks());
            session.apply = input.action() == AmonPastAction.APPLY;
        }
    }

    private static void advance(MinecraftServer server, Timeline timeline) {
        Session session = timeline.session;
        ServerPlayer owner = server.getPlayerList().getPlayer(session.owner);
        if (owner == null || !canControl(owner) || owner.isRemoved()
                || server.getTickCount() - session.lastInput > IDLE_TICKS) {
            cancel(server);
            return;
        }
        int before = session.cursor;
        try {
            int distance = session.target - session.cursor;
            int speed = Math.min(PLAYBACK_FRAMES_PER_TICK, 1 + Math.abs(distance) / 24);
            int step = Math.max(-speed, Math.min(speed, distance));
            move(server, timeline, session.cursor + step, true);
            if (session.cursor == session.target && (session.apply || session.cancel)) {
                if (session.apply) {
                    session.restoringCommit = true;
                    restorePlayers(server, session.players);
                    restoreScheduledTicks(server, session.ticks, session.targetGameTime);
                    SoulReactorTrapManager.reconcileAfterWorldRestore(server);
                    Frame selected = session.frames.get(session.cursor - 1);
                    timeline.history.commit(server, session.cursor, selected.olderTick(), session.targetGameTime);
                    finish(server, timeline);
                } else {
                    cancel(server);
                }
            } else if (session.cursor != before && (server.getTickCount() % 2 == 0 || session.cursor == session.target)) {
                followOwnerPreview(owner, session.players.getOrDefault(session.owner, session.originalPlayers.get(session.owner)));
                sendTimeline(owner, session, false);
                sendPlayerTraces(owner, session);
            }
        } catch (RuntimeException exception) {
            Requiem.LOGGER.error("Amon's Past timeline could not advance", exception);
            tell(owner, "Rewind interrupted. Returning to the present.");
            cancel(server);
            timeline.history.clear(server);
        }
    }

    private static void cancel(MinecraftServer server) {
        Timeline timeline = SERVERS.get(server);
        if (timeline == null || timeline.session == null) return;
        Session session = timeline.session;
        session.apply = false;
        try {
            move(server, timeline, 0, false);
            if (session.restoringCommit) {
                restorePlayers(server, session.originalPlayers);
                restoreScheduledTicks(server, session.originalTicks, session.openedGameTime);
                SoulReactorTrapManager.reconcileAfterWorldRestore(server);
            } else {
                ServerPlayer owner = server.getPlayerList().getPlayer(session.owner);
                if (owner != null) followOwnerPreview(owner, session.originalPlayers.get(session.owner));
                restorePlayerMounts(server, session.originalMounts);
            }
            for (UUID playerId : session.souls.keySet()) {
                PlayerOrbitingSoulManager.applySnapshot(server, playerId, session.originalSouls.get(playerId));
            }
            timeline.history.resume(server.getTickCount() - session.opened);
        } catch (RuntimeException exception) {
            Requiem.LOGGER.error("Could not fully restore the present after Amon's rewind", exception);
            timeline.history.clear(server);
        } finally {
            finish(server, timeline);
        }
    }

    private static void finish(MinecraftServer server, Timeline timeline) {
        Session session = timeline.session;
        timeline.session = null;
        scrubbingServer = null;
        session.saveSettings.forEach((level, noSave) -> level.noSave = noSave);
        server.tickRateManager().setFrozen(session.wasFrozen);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.connection.isAcceptingMessages()) PacketDistributor.sendToPlayer(player, new AmonPastPlaybackPayload(false));
        }
        ServerPlayer owner = server.getPlayerList().getPlayer(session.owner);
        if (owner != null && owner.connection.isAcceptingMessages()) {
            PacketDistributor.sendToPlayer(owner, new AmonPastTimelinePayload(session.id, 0, 0, false));
            if (session.apply && session.cursor == session.target) tell(owner, "Past restored.");
        }
    }

    private static void move(MinecraftServer server, Timeline timeline, int target, boolean animate) {
        Session session = timeline.session;
        if (target == session.cursor) return;
        boolean backwards = target > session.cursor;
        Map<Location, BlockSnapshot> blocks = new HashMap<>();
        Map<EntityKey, EntityState> entities = new HashMap<>();
        Map<UUID, PlayerSoulSnapshot> souls = new HashMap<>();
        SkyState sky = null;
        while (session.cursor != target) {
            Frame frame = session.frames.get(backwards ? session.cursor++ : --session.cursor);
            frame.blocks().forEach((location, change) -> blocks.put(location, change.at(backwards)));
            frame.entities().forEach((id, change) -> entities.put(id, change.at(backwards)));
            frame.players().forEach((id, change) -> session.players.put(id, change.at(backwards)));
            frame.orbitingSouls().forEach((id, change) -> {
                PlayerSoulSnapshot snap = change.at(backwards);
                souls.put(id, snap);
                session.souls.put(id, snap);
            });
            frame.scheduledTicks().forEach((chunk, change) -> {
                session.ticks.put(chunk, change.at(backwards));
                session.originalTicks.putIfAbsent(chunk, null);
            });
            session.targetGameTime = backwards ? frame.olderGameTime() : frame.newerGameTime();
            sky = backwards ? frame.olderSky() : frame.newerSky();
        }
        restoreBlocks(server, timeline, blocks, animate);
        restoreEntities(server, entities);
        restoreOrbitingSouls(server, souls);
        if (sky != null) restoreSky(server, sky);
    }

    private static void restoreOrbitingSouls(MinecraftServer server, Map<UUID, PlayerSoulSnapshot> souls) {
        if (souls.isEmpty()) return;
        souls.forEach((uuid, snapshot) -> PlayerOrbitingSoulManager.applySnapshot(server, uuid, snapshot));
    }

    private static void restoreBlocks(MinecraftServer server, Timeline timeline, Map<Location, BlockSnapshot> blocks,
            boolean animate) {
        timeline.restoringBlocks = true;
        int particleBudget = 32;
        try {
            for (var edit : blocks.entrySet()) {
                Location location = edit.getKey();
                ServerLevel level = server.getLevel(location.chunk().dimension());
                LevelChunk chunk = requireChunk(server, location);
                BlockPos pos = location.pos();
                BlockSnapshot snapshot = edit.getValue();
                if (snapshot == null) continue;
                BlockState state = snapshot.state();
                BlockState current = chunk.getBlockState(pos);

                boolean sameState = current == state;
                if (!sameState) {
                    if (!current.is(state.getBlock()) && current.hasBlockEntity()) {
                        BlockEntity oldBe = level.getBlockEntity(pos);
                        Clearable.tryClear(oldBe);
                        if (oldBe instanceof Container container) container.clearContent();
                        level.removeBlockEntity(pos);
                    }
                    if (!level.setBlock(pos, state, BLOCK_FLAGS)) {
                        throw new IllegalStateException("Could not restore block " + pos);
                    }
                }

                if (state.hasBlockEntity() && snapshot.blockEntity() != null) {
                    BlockEntity be = level.getBlockEntity(pos);
                    if (be != null) {
                        Clearable.tryClear(be);
                        if (be instanceof Container container) container.clearContent();
                        CompoundTag positioned = snapshot.blockEntity().copy();
                        positioned.putInt("x", pos.getX());
                        positioned.putInt("y", pos.getY());
                        positioned.putInt("z", pos.getZ());
                        be.loadWithComponents(positioned, level.registryAccess());
                        be.setChanged();
                        level.sendBlockUpdated(pos, state, state, 3);
                    }
                }

                if (PixelgoreCompat.isDemonicBrainBlock(state)) {
                    if (snapshot.brainOrigin() != null && snapshot.brainOrigin().trapsPlayer()) {
                        PhenexBrainMinigameManager.saveBlockOrigin(level, pos, snapshot.brainOrigin());
                    } else {
                        PhenexBrainMinigameManager.takeBlockOrigin(level, pos);
                    }
                } else if (PixelgoreCompat.isDemonicBrainBlock(current)) {
                    PhenexBrainMinigameManager.takeBlockOrigin(level, pos);
                }

                if (!sameState) {
                    level.getChunkSource().blockChanged(pos);
                    if (animate && particleBudget-- > 0) {
                        level.sendParticles(RED_DUST, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                            5, 0.26, 0.26, 0.26, 0.015);
                    }
                }
            }
        } finally {
            timeline.restoringBlocks = false;
        }
    }

    private static LevelChunk requireChunk(MinecraftServer server, Location location) {
        LevelChunk chunk = location.chunk().get(server);
        if (chunk == null) throw new IllegalStateException("Rewind chunk unloaded at " + location.pos());
        return chunk;
    }

    private static CompoundTag reconstructEntityNbt(CompoundTag normalized, EntityState state) {
        CompoundTag full = normalized.copy();
        ListTag pos = new ListTag();
        pos.add(DoubleTag.valueOf(state.position().x));
        pos.add(DoubleTag.valueOf(state.position().y));
        pos.add(DoubleTag.valueOf(state.position().z));
        full.put("Pos", pos);

        ListTag motion = new ListTag();
        motion.add(DoubleTag.valueOf(state.velocity().x));
        motion.add(DoubleTag.valueOf(state.velocity().y));
        motion.add(DoubleTag.valueOf(state.velocity().z));
        full.put("Motion", motion);

        ListTag rot = new ListTag();
        rot.add(FloatTag.valueOf(state.yaw()));
        rot.add(FloatTag.valueOf(state.pitch()));
        full.put("Rotation", rot);
        return full;
    }

    static void restoreEntitiesForTest(MinecraftServer server, Map<EntityKey, EntityState> entities) {
        restoreEntities(server, entities);
    }

    private static void restoreEntities(MinecraftServer server, Map<EntityKey, EntityState> entities) {
        // Discard before spawning so moves between dimensions preserve a single UUID.
        entities.forEach((key, state) -> {
            ServerLevel level = server.getLevel(key.dimension());
            Entity entity = level.getEntity(key.id());
            if (entity == null) return;
            boolean changedLifeState = state != null && entity instanceof LivingEntity living
                && living.isDeadOrDying() != state.dead();
            if (state == null || changedLifeState || state.type() != entity.getType()) entity.discard();
        });
        entities.forEach((key, state) -> {
            if (state == null) return;
            ServerLevel level = server.getLevel(key.dimension());
            Entity entity = level.getEntity(key.id());
            if (entity == null) {
                entity = state.type().create(level);
                if (entity == null) throw new IllegalStateException("Could not recreate entity " + key.id());
                if (state.nbt() != null) {
                    entity.load(reconstructEntityNbt(state.nbt(), state));
                }
                entity.setUUID(key.id());
                entity.moveTo(state.position().x, state.position().y, state.position().z, state.yaw(), state.pitch());
                if (!level.addFreshEntity(entity)) throw new IllegalStateException("Could not recreate entity " + key.id());
            } else {
                if (state.nbt() != null) {
                    CompoundTag currentNbt = AmonPastHistory.captureNormalizedEntityNbt(entity);
                    if (!state.nbt().equals(currentNbt)) {
                        if (entity instanceof LivingEntity living) {
                            living.removeAllEffects();
                        }
                        entity.load(reconstructEntityNbt(state.nbt(), state));
                        entity.setUUID(key.id());
                    }
                }
                entity.setPos(state.position());
                entity.setYRot(state.yaw());
                entity.setXRot(state.pitch());
                entity.setYHeadRot(state.headYaw());
            }
            entity.setDeltaMovement(state.velocity());
            entity.hasImpulse = true;
            entity.invulnerableTime = state.invulnerableTime();
            entity.setRemainingFireTicks(state.fireTicks());
            entity.setAirSupply(state.airSupply());
            if (entity instanceof LivingEntity living) {
                living.setYBodyRot(state.bodyYaw());
                living.setYHeadRot(state.headYaw());
                living.setAbsorptionAmount(state.absorption());
                living.setHealth(state.dead() ? 0.0F : state.health());
                AmonPastLivingAccessor acc = (AmonPastLivingAccessor) living;
                acc.requiem$setPastDead(state.dead());
                acc.requiem$setHurtTime(state.hurtTime());
                acc.requiem$setHurtDuration(state.hurtDuration());
                acc.requiem$setDeathTime(state.deathTime());
            }
        });
        entities.forEach((key, state) -> {
            if (state != null) {
                ServerLevel level = server.getLevel(key.dimension());
                Entity entity = level.getEntity(key.id());
                restoreMount(entity, state.vehicle());
                if (entity instanceof LivingEntity living && state.aggression() != null) {
                    restoreAggression(server, level, living, state.aggression());
                }
            }
        });
    }

    private static void restoreAggression(MinecraftServer server, ServerLevel level, LivingEntity living,
            AggressionState agg) {
        if (living instanceof NeutralMob neutral) {
            if (agg.angerTarget() == null && agg.angerTime() <= 0) {
                neutral.stopBeingAngry();
            } else {
                neutral.setRemainingPersistentAngerTime(agg.angerTime());
                neutral.setPersistentAngerTarget(agg.angerTarget());
            }
        }

        if (living instanceof Mob mob) {
            LivingEntity target = resolveLiving(server, level, agg.targetUuid());
            if (target == null) {
                mob.setTarget(null);
                mob.setAggressive(false);
                for (var wrapped : mob.targetSelector.getAvailableGoals()) {
                    if (wrapped.isRunning()) wrapped.stop();
                }
            } else {
                mob.setTarget(target);
                mob.setAggressive(agg.aggressive());
            }
        }

        LivingEntity lastHurtByMob = resolveLiving(server, level, agg.lastHurtByMobUuid());
        living.setLastHurtByMob(lastHurtByMob);
        AmonPastLivingAccessor acc = (AmonPastLivingAccessor) living;
        acc.requiem$setLastHurtByMobTimestamp(
            lastHurtByMob == null || agg.hurtByMobAgeTicks() < 0 ? 0 : Math.max(0, living.tickCount - agg.hurtByMobAgeTicks())
        );

        Player lastHurtByPlayer = agg.lastHurtByPlayerUuid() == null
            ? null : server.getPlayerList().getPlayer(agg.lastHurtByPlayerUuid());
        acc.requiem$setLastHurtByPlayer(lastHurtByPlayer);
        acc.requiem$setLastHurtByPlayerTime(lastHurtByPlayer == null ? 0 : agg.lastHurtByPlayerTime());

        Brain<?> brain = living.getBrain();
        restoreBrainEntityMemory(brain, MemoryModuleType.ATTACK_TARGET,
            resolveLiving(server, level, agg.brainAttackTarget()), agg.brainAttackTargetExpiry());
        restoreBrainUuidMemory(brain, MemoryModuleType.ANGRY_AT, agg.brainAngryAt(), agg.brainAngryAtExpiry());
        LivingEntity hurtByEntity = resolveLiving(server, level, agg.brainHurtByEntity());
        restoreBrainEntityMemory(brain, MemoryModuleType.HURT_BY_ENTITY, hurtByEntity, agg.brainHurtByEntityExpiry());
        if (hurtByEntity == null && brain.checkMemory(MemoryModuleType.HURT_BY, MemoryStatus.REGISTERED)) {
            brain.eraseMemory(MemoryModuleType.HURT_BY);
        }
        restoreBrainEntityMemory(brain, MemoryModuleType.AVOID_TARGET,
            resolveLiving(server, level, agg.brainAvoidTarget()), agg.brainAvoidTargetExpiry());
        if (brain.checkMemory(MemoryModuleType.UNIVERSAL_ANGER, MemoryStatus.REGISTERED)) {
            if (agg.brainUniversalAnger()) {
                brain.setMemory(MemoryModuleType.UNIVERSAL_ANGER, true);
            } else {
                brain.eraseMemory(MemoryModuleType.UNIVERSAL_ANGER);
            }
        }
    }

    private static void restoreBrainEntityMemory(Brain<?> brain, MemoryModuleType<LivingEntity> type,
            @Nullable LivingEntity value, long expiry) {
        if (!brain.checkMemory(type, MemoryStatus.REGISTERED)) return;
        if (value == null) {
            brain.eraseMemory(type);
        } else if (expiry > 0L && expiry < Long.MAX_VALUE / 2L) {
            brain.setMemoryWithExpiry(type, value, expiry);
        } else {
            brain.setMemory(type, value);
        }
    }

    private static void restoreBrainUuidMemory(Brain<?> brain, MemoryModuleType<UUID> type,
            @Nullable UUID value, long expiry) {
        if (!brain.checkMemory(type, MemoryStatus.REGISTERED)) return;
        if (value == null) {
            brain.eraseMemory(type);
        } else if (expiry > 0L && expiry < Long.MAX_VALUE / 2L) {
            brain.setMemoryWithExpiry(type, value, expiry);
        } else {
            brain.setMemory(type, value);
        }
    }

    private static @Nullable LivingEntity resolveLiving(MinecraftServer server, ServerLevel primaryLevel, @Nullable UUID uuid) {
        if (uuid == null) return null;
        ServerPlayer player = server.getPlayerList().getPlayer(uuid);
        if (player != null) return player;
        Entity e = primaryLevel.getEntity(uuid);
        if (e instanceof LivingEntity living) return living;
        for (ServerLevel lvl : server.getAllLevels()) {
            if (lvl == primaryLevel) continue;
            Entity other = lvl.getEntity(uuid);
            if (other instanceof LivingEntity living) return living;
        }
        return null;
    }

    private static void restorePlayers(MinecraftServer server, Map<UUID, PlayerState> states) {
        for (var entry : states.entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            PlayerState state = entry.getValue();
            if (player == null || state == null) continue;
            ServerLevel destination = server.getLevel(state.dimension());
            boolean amon = hasAmonTag(player);
            boolean wasDead = player.isDeadOrDying();
            boolean dead = state.dead();

            player.closeContainer();
            player.containerMenu.setCarried(ItemStack.EMPTY);
            player.getInventory().clearContent();
            player.getInventory().load(state.inventoryTag().copy());
            player.getInventory().selected = Mth.clamp(state.selectedSlot(), 0, 8);
            player.getEnderChestInventory().fromTag(state.enderChestTag().copy(), server.registryAccess());
            player.getFoodData().readAdditionalSaveData(state.foodTag().copy());
            player.experienceLevel = state.xpLevel();
            player.experienceProgress = state.xpProgress();
            player.totalExperience = state.totalXp();

            player.removeAllEffects();
            for (int i = 0; i < state.effectsTag().size(); i++) {
                if (state.effectsTag().get(i) instanceof CompoundTag effectTag) {
                    MobEffectInstance inst = MobEffectInstance.load(effectTag);
                    if (inst != null) {
                        player.forceAddEffect(inst, null);
                    }
                }
            }

            AmonPastLivingAccessor acc = (AmonPastLivingAccessor) player;
            if (wasDead && !dead) {
                acc.requiem$setDeathTime(0);
                acc.requiem$setHurtTime(0);
            } else {
                acc.requiem$setDeathTime(state.deathTime());
                acc.requiem$setHurtTime(state.hurtTime());
            }
            acc.requiem$setHurtDuration(state.hurtDuration());
            player.invulnerableTime = state.invulnerableTime();
            player.setRemainingFireTicks(state.fireTicks());
            player.setAirSupply(state.airSupply());
            player.setAbsorptionAmount(state.absorption());
            player.setHealth(dead ? 0.0F : Math.max(0.01F, state.health()));
            acc.requiem$setPastDead(dead);

            player.teleportTo(destination, state.position().x, state.position().y, state.position().z,
                Set.of(), state.yaw(), state.pitch());
            player.setDeltaMovement(state.velocity());
            player.hurtMarked = true;

            player.getInventory().setChanged();
            player.inventoryMenu.broadcastFullState();
            player.connection.send(new ClientboundSetCarriedItemPacket(player.getInventory().selected));
            player.connection.send(new ClientboundSetExperiencePacket(
                player.experienceProgress, player.totalExperience, player.experienceLevel));
            player.connection.send(new ClientboundSetHealthPacket(
                player.getHealth(), player.getFoodData().getFoodLevel(), player.getFoodData().getSaturationLevel()));

            if (wasDead != dead) {
                if (dead) {
                    player.connection.send(new ClientboundPlayerCombatKillPacket(player.getId(), Component.translatable("deathScreen.title")));
                } else {
                    player.connection.send(new AmonPastRevivePayload());
                }
            }
            if (amon) syncFusion(player, AmonTemporalModes.getMode(player) == AmonTemporalModes.Mode.PAST);
        }
        states.forEach((id, state) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null && state != null) restoreMount(player, state.vehicle());
        });
    }

    private static void restorePlayerMounts(MinecraftServer server, Map<UUID, UUID> mounts) {
        mounts.forEach((playerId, mountId) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player != null) restoreMount(player, mountId);
        });
    }

    private static void restoreMount(Entity rider, UUID mountId) {
        if (rider == null) return;
        Entity mount = mountId == null ? null : ((ServerLevel) rider.level()).getEntity(mountId);
        if (rider.getVehicle() != mount) {
            rider.stopRiding();
            if (mount != null) rider.startRiding(mount, true);
        }
    }

    private static void restoreScheduledTicks(MinecraftServer server, Map<ChunkRef, ChunkTicks> queues, long historicalTime) {
        queues.forEach((ref, ticks) -> {
            LevelChunk chunk = ref.get(server);
            if (chunk == null) return;
            ServerLevel level = server.getLevel(ref.dimension());
            var chunkPos = chunk.getPos();
            BoundingBox area = new BoundingBox(chunkPos.getMinBlockX(), level.getMinBuildHeight(), chunkPos.getMinBlockZ(),
                chunkPos.getMaxBlockX(), level.getMaxBuildHeight() - 1, chunkPos.getMaxBlockZ());
            level.getBlockTicks().clearArea(area);
            level.getFluidTicks().clearArea(area);
            if (ticks != null) {
                long offset = level.getGameTime() - historicalTime;
                schedule(level.getBlockTicks(), ticks.blocks(), offset);
                schedule(level.getFluidTicks(), ticks.fluids(), offset);
            }
            chunk.setUnsaved(true);
        });
    }

    private static <T> void schedule(LevelTicks<T> target, List<ScheduledTick<T>> ticks, long offset) {
        for (var tick : ticks) {
            target.schedule(new ScheduledTick<>(tick.type(), tick.pos(), tick.triggerTick() + offset,
                tick.priority(), tick.subTickOrder()));
        }
    }

    private static void restoreSky(MinecraftServer server, SkyState sky) {
        ServerLevel overworld = server.overworld();
        var weather = server.getWorldData().overworldData();
        boolean wasRaining = weather.isRaining();
        weather.setRaining(sky.raining());
        weather.setThundering(sky.thundering());
        weather.setClearWeatherTime(sky.clearWeatherTime());
        weather.setRainTime(sky.rainTime());
        weather.setThunderTime(sky.thunderTime());
        if (wasRaining != sky.raining()) {
            server.getPlayerList().broadcastAll(new ClientboundGameEventPacket(
                sky.raining() ? ClientboundGameEventPacket.START_RAINING : ClientboundGameEventPacket.STOP_RAINING, 0));
        }
        overworld.setDayTime(sky.time());
        overworld.setRainLevel(sky.rain());
        overworld.setThunderLevel(sky.thunder());
        server.getPlayerList().broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, sky.rain()));
        server.getPlayerList().broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, sky.thunder()));
        for (ServerLevel level : server.getAllLevels()) {
            server.getPlayerList().broadcastAll(
                new ClientboundSetTimePacket(level.getGameTime(), level.getDayTime(),
                    level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)), level.dimension());
        }
    }

    private static boolean hasAmonPlayer(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (hasAmonTag(player)) return true;
        }
        return false;
    }

    private static boolean hasAmonTag(ServerPlayer player) {
        return player.getTags().contains(AmonTemporalModes.TAG);
    }

    private static boolean canControl(ServerPlayer player) {
        return hasAmonTag(player) && AmonTemporalModes.getMode(player) == AmonTemporalModes.Mode.PAST;
    }

    private static void tell(ServerPlayer player, String message) {
        player.displayClientMessage(Component.literal(message), true);
    }

    private static void followOwnerPreview(ServerPlayer owner, PlayerState state) {
        if (state == null || state.dimension() != owner.level().dimension() || state.position().equals(owner.position())) return;
        owner.stopRiding();
        owner.setPos(state.position());
        owner.serverLevel().getChunkSource().move(owner);
    }

    private static void sendPlayerTraces(ServerPlayer owner, Session session) {
        List<AmonPastPlayerTrace> traces = new ArrayList<>();
        PlayerState ownerState = session.players.getOrDefault(session.owner, session.originalPlayers.get(session.owner));
        if (ownerState != null && ownerState.dimension() == owner.level().dimension()) {
            traces.add(new AmonPastPlayerTrace(owner.getId(), ownerState.position(), ownerState.yaw(),
                ownerState.isAlive()));
        }
        if (session.cursor != 0) {
            for (ServerPlayer player : owner.serverLevel().players()) {
                if (player == owner) continue;
                PlayerState state = session.players.get(player.getUUID());
                if (state == null || state.dimension() != owner.level().dimension() || player.isInvisibleTo(owner)
                        || player.isSpectator() || state.position().distanceToSqr(owner.position()) > 48 * 48) continue;
                boolean alive = state.isAlive();
                if (alive == player.isAlive() && state.position().distanceToSqr(player.position()) < 0.04) continue;
                traces.add(new AmonPastPlayerTrace(player.getId(), state.position(), state.yaw(), alive));
                if (traces.size() == AmonPastTracesPayload.LIMIT) break;
            }
        }
        PacketDistributor.sendToPlayer(owner, new AmonPastTracesPayload(session.id, traces));
    }

    private static void sendTimeline(ServerPlayer player, Session session, boolean open) {
        PacketDistributor.sendToPlayer(player, new AmonPastTimelinePayload(session.id,
            session.depthAt(session.frames.size()), session.depthAt(open ? session.target : session.cursor), open));
    }

    private static final class Timeline {
        final AmonPastHistory history = new AmonPastHistory();
        int nextId;
        boolean restoringBlocks;
        Session session;
    }

    private static final class Session {
        final int id;
        final UUID owner;
        final int opened;
        final boolean wasFrozen;
        final List<Frame> frames;
        final Map<UUID, PlayerState> players = new HashMap<>();
        final Map<UUID, PlayerSoulSnapshot> souls = new HashMap<>();
        final Map<ChunkRef, ChunkTicks> ticks;
        final Map<UUID, PlayerState> originalPlayers;
        final Map<UUID, PlayerSoulSnapshot> originalSouls;
        final Map<ChunkRef, ChunkTicks> originalTicks;
        final long openedGameTime;
        long targetGameTime;
        final Map<UUID, UUID> originalMounts = new HashMap<>();
        final Map<ServerLevel, Boolean> saveSettings = new HashMap<>();
        int cursor;
        int target;
        int lastInput;
        boolean apply;
        boolean cancel;
        boolean restoringCommit;

        Session(int id, UUID owner, MinecraftServer server, List<Frame> frames,
                Map<UUID, PlayerState> originalPlayers, Map<ChunkRef, ChunkTicks> originalTicks,
                Map<UUID, PlayerSoulSnapshot> originalSouls) {
            this.id = id;
            this.owner = owner;
            this.opened = server.getTickCount();
            this.openedGameTime = server.overworld().getGameTime();
            this.originalPlayers = originalPlayers;
            this.originalSouls = new HashMap<>(originalSouls);
            this.originalTicks = new HashMap<>(originalTicks);
            this.ticks = new HashMap<>(originalTicks);
            this.lastInput = this.opened;
            this.wasFrozen = server.tickRateManager().isFrozen();
            this.frames = frames;
            for (ServerLevel level : server.getAllLevels()) saveSettings.put(level, level.noSave());
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                Entity mount = player.getVehicle();
                originalMounts.put(player.getUUID(), mount == null ? null : mount.getUUID());
            }
        }

        int depthAt(int index) {
            return index == 0 ? 0 : opened - frames.get(index - 1).olderTick();
        }

        int frameAt(int requested) {
            if (requested <= 0) return 0;
            int index = 1;
            while (index < frames.size() && depthAt(index + 1) <= requested) index++;
            if (index < frames.size() && depthAt(index + 1) - requested < requested - depthAt(index)) index++;
            return index;
        }
    }
}
