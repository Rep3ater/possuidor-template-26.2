package ladysnake.requiem.common.block;

import ladysnake.requiem.common.locki.PlayerOrbitingSoulManager;
import ladysnake.requiem.common.locki.SoulColorPalette;
import ladysnake.requiem.common.locki.SoulReactorMath;
import ladysnake.requiem.common.locki.SoulReactorSystem;
import ladysnake.requiem.common.locki.SoulReactorTrapManager;
import ladysnake.requiem.compat.PixelgoreCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Block entity powering the 2-block Tinted Glass + End Rods Soul Reactor.
 * <p>
 * Agitated souls bounce back and forth along the horizontal reactor axis between the two
 * extreme End Rods, generating Forge Energy (FE) on each bounce and pushing it into any
 * connected energy transfer cables/connectors.
 */
public class SoulReactorBlockEntity extends BlockEntity {
    public static final int MAX_SOULS = 4;
    public static final int ENERGY_CAPACITY = 250_000;
    public static final int MAX_EXTRACT = 20_000;

    private static final DustParticleOptions TEAL_CORE_DUST =
        new DustParticleOptions(new Vector3f(0.16F, 0.78F, 0.62F), 1.0F);
    private static final DustParticleOptions SMOKY_PLUM_DUST =
        new DustParticleOptions(new Vector3f(0.32F, 0.18F, 0.24F), 1.0F);

    public static final class ReactorSoul {
        public float offset; // -0.95 .. +0.95 along the reactor axis
        public int direction; // -1 or +1
        public @Nullable UUID boundUuid;
        public String boundName = "";
        public boolean trapsPlayer;
        public long bounces;
        public int tintRgb;

        // Client-only smooth interpolation fields
        public transient float renderOffset;
        public transient float prevRenderOffset;
        public transient int renderDirection;
        public transient boolean renderInitialized;

        public ReactorSoul(float offset, int direction, @Nullable UUID boundUuid, String boundName, boolean trapsPlayer, int tintRgb) {
            this.offset = offset;
            this.direction = direction >= 0 ? 1 : -1;
            this.boundUuid = boundUuid;
            this.boundName = boundName == null ? "" : boundName;
            this.trapsPlayer = trapsPlayer;
            this.tintRgb = tintRgb == 0 ? SoulColorPalette.DEFAULT_CORE_RGB : (tintRgb & 0xFFFFFF);
            this.renderOffset = offset;
            this.prevRenderOffset = offset;
            this.renderDirection = this.direction;
        }

        public CompoundTag toNbt() {
            CompoundTag tag = new CompoundTag();
            tag.putFloat("offset", offset);
            tag.putInt("dir", direction);
            if (boundUuid != null) tag.putUUID("bound_uuid", boundUuid);
            if (!boundName.isBlank()) tag.putString("bound_name", boundName);
            tag.putBoolean("traps_player", trapsPlayer);
            tag.putLong("bounces", bounces);
            tag.putInt("tint", tintRgb);
            return tag;
        }

        public static ReactorSoul fromNbt(CompoundTag tag) {
            UUID uuid = tag.hasUUID("bound_uuid") ? tag.getUUID("bound_uuid") : null;
            int tint = tag.contains("tint") ? (tag.getInt("tint") & 0xFFFFFF) : SoulColorPalette.DEFAULT_CORE_RGB;
            ReactorSoul soul = new ReactorSoul(
                tag.getFloat("offset"),
                tag.getInt("dir") == 0 ? 1 : tag.getInt("dir"),
                uuid,
                tag.getString("bound_name"),
                tag.getBoolean("traps_player"),
                tint
            );
            soul.bounces = tag.getLong("bounces");
            return soul;
        }
    }

    private final class ReactorEnergyStorage extends EnergyStorage {
        ReactorEnergyStorage() {
            super(ENERGY_CAPACITY, 0, MAX_EXTRACT);
        }

        void addGenerated(int amount) {
            if (amount <= 0) return;
            this.energy = Math.min(this.capacity, this.energy + amount);
        }

        void setStored(int amount) {
            this.energy = Mth.clamp(amount, 0, this.capacity);
        }
    }

    private final ReactorEnergyStorage energyStorage = new ReactorEnergyStorage();
    private final List<ReactorSoul> souls = new ArrayList<>();
    private float ambientAgitation = 0.0F;
    private float bonusAgitation = 0.0F;
    private int bonusAgitationTicks = 0;
    private int lastFePerTick = 0;
    private int syncTicker = 0;
    private boolean structureComplete = true;

    public SoulReactorBlockEntity(BlockPos pos, BlockState state) {
        super(RequiemBlockEntities.SOUL_REACTOR, pos, state);
    }

    public boolean isPrimary() {
        BlockState state = this.getBlockState();
        return state.hasProperty(SoulReactorBlock.PRIMARY) && state.getValue(SoulReactorBlock.PRIMARY);
    }

    public Direction.Axis getAxis() {
        BlockState state = this.getBlockState();
        return state.hasProperty(SoulReactorBlock.AXIS) ? state.getValue(SoulReactorBlock.AXIS) : Direction.Axis.X;
    }

    public @Nullable SoulReactorBlockEntity getPrimary() {
        if (this.level == null) return null;
        if (this.isPrimary()) return this;
        BlockPos partner = this.worldPosition.relative(SoulReactorBlock.negativeDirection(this.getAxis()));
        if (this.level.getBlockEntity(partner) instanceof SoulReactorBlockEntity primary && primary.isPrimary()) {
            return primary;
        }
        return null;
    }

    public IEnergyStorage getEnergyStorage() {
        SoulReactorBlockEntity primary = getPrimary();
        return primary != null ? primary.energyStorage : this.energyStorage;
    }

    public Vec3 getChamberCenter() {
        Direction posDir = SoulReactorBlock.positiveDirection(this.getAxis());
        return Vec3.atCenterOf(this.worldPosition).add(
            posDir.getStepX() * 0.5D,
            0.0D,
            posDir.getStepZ() * 0.5D
        );
    }

    public Vec3 getSoulWorldPos(ReactorSoul soul) {
        Vec3 center = getChamberCenter();
        Direction posDir = SoulReactorBlock.positiveDirection(this.getAxis());
        double dist = soul.offset * 0.95D;
        return center.add(posDir.getStepX() * dist, 0.0D, posDir.getStepZ() * dist);
    }

    public boolean addSoul(@Nullable PixelgoreCompat.BrainOrigin origin, int preferredTintRgb) {
        SoulReactorBlockEntity primary = getPrimary();
        if (primary == null || primary != this) {
            return primary != null && primary.addSoul(origin, preferredTintRgb);
        }
        if (souls.size() >= MAX_SOULS) {
            return false;
        }
        UUID boundUuid = origin != null ? origin.sourceUuid() : null;
        String boundName = origin != null && origin.sourceName() != null ? origin.sourceName() : "";
        boolean traps = origin != null && origin.trapsPlayer() && boundUuid != null && !hasTrappedPlayer();
        int tint = preferredTintRgb == 0 ? SoulColorPalette.DEFAULT_CORE_RGB : (preferredTintRgb & 0xFFFFFF);
        for (ReactorSoul existing : souls) {
            if (existing.tintRgb == tint) {
                tint = SoulColorPalette.shiftCoreRgb(tint, souls.size() + 1);
                break;
            }
        }
        int startDir = (souls.size() % 2 == 0) ? 1 : -1;
        float startOffset = (souls.size() % 2 == 0) ? -0.45F : 0.45F;
        ReactorSoul added = new ReactorSoul(startOffset, startDir, boundUuid, boundName, traps, tint);
        souls.add(added);
        this.bonusAgitation = Math.max(this.bonusAgitation, 0.35F);
        this.bonusAgitationTicks = Math.max(this.bonusAgitationTicks, 100);
        if (traps && this.level instanceof ServerLevel serverLevel) {
            SoulReactorTrapManager.trapPlayer(serverLevel, this.worldPosition, boundUuid, boundName);
        }
        markDirtyAndSync();
        return true;
    }

    public void addPhenexAgitation(float amount, int durationTicks) {
        SoulReactorBlockEntity primary = getPrimary();
        if (primary == null || primary != this) {
            if (primary != null) primary.addPhenexAgitation(amount, durationTicks);
            return;
        }
        this.bonusAgitation = Mth.clamp(this.bonusAgitation + amount, 0.0F, 2.5F);
        this.bonusAgitationTicks = Math.max(this.bonusAgitationTicks, durationTicks);
        if (this.level instanceof ServerLevel serverLevel) {
            Vec3 c = getChamberCenter();
            serverLevel.sendParticles(ParticleTypes.FLAME, c.x, c.y, c.z, 12, 0.6D, 0.25D, 0.6D, 0.03D);
            serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, c.x, c.y, c.z, 10, 0.5D, 0.2D, 0.5D, 0.03D);
            serverLevel.playSound(null, c.x, c.y, c.z, SoundEvents.BLAZE_SHOOT, SoundSource.BLOCKS, 0.7F, 1.3F);
        }
        markDirtyAndSync();
    }

    public boolean hasTrappedPlayer() {
        for (ReactorSoul soul : souls) {
            if (soul.trapsPlayer && soul.boundUuid != null) return true;
        }
        return false;
    }

    public @Nullable ReactorSoul getTrappedSoul() {
        for (ReactorSoul soul : souls) {
            if (soul.trapsPlayer && soul.boundUuid != null) return soul;
        }
        return null;
    }

    public boolean releaseTrappedPlayer(UUID playerUuid) {
        SoulReactorBlockEntity primary = getPrimary();
        if (primary == null || primary != this) {
            return primary != null && primary.releaseTrappedPlayer(playerUuid);
        }
        boolean removed = false;
        Iterator<ReactorSoul> it = souls.iterator();
        while (it.hasNext()) {
            ReactorSoul soul = it.next();
            if (soul.trapsPlayer && playerUuid.equals(soul.boundUuid)) {
                it.remove();
                removed = true;
            }
        }
        if (removed) {
            markDirtyAndSync();
        }
        return removed;
    }

    public void dropAllSoulsAndRelease() {
        if (!(this.level instanceof ServerLevel serverLevel)) return;
        SoulReactorBlockEntity primary = getPrimary();
        if (primary == null) return;
        if (primary != this) {
            primary.dropAllSoulsAndRelease();
            return;
        }
        Vec3 center = getChamberCenter();
        ServerPlayer receiver = findNearestSoulReceiver(serverLevel, center);
        for (ReactorSoul soul : souls) {
            if (soul.trapsPlayer && soul.boundUuid != null) {
                ServerPlayer trapped = serverLevel.getServer().getPlayerList().getPlayer(soul.boundUuid);
                if (trapped != null) {
                    SoulReactorTrapManager.releasePlayer(trapped, false);
                } else {
                    SoulReactorTrapManager.clearPendingTrap(serverLevel.getServer(), soul.boundUuid);
                }
            }
            if (receiver != null) {
                PixelgoreCompat.BrainOrigin origin = soul.trapsPlayer && soul.boundUuid != null
                    ? new PixelgoreCompat.BrainOrigin(soul.boundUuid, soul.boundName, true, true)
                    : new PixelgoreCompat.BrainOrigin(null, "", false, false);
                PlayerOrbitingSoulManager.addOrbitingSoul(receiver, origin, soul.tintRgb);
            } else {
                serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, center.x, center.y, center.z, 12, 0.25D, 0.25D, 0.25D, 0.03D);
            }
        }
        souls.clear();
        markDirtyAndSync();
    }

    private static @Nullable ServerPlayer findNearestSoulReceiver(ServerLevel level, Vec3 center) {
        ServerPlayer best = null;
        double bestDist = 16.0D * 16.0D;
        for (ServerPlayer player : level.players()) {
            double d = player.position().distanceToSqr(center);
            if (d < bestDist) {
                bestDist = d;
                best = player;
            }
        }
        return best;
    }

    public List<ReactorSoul> getSouls() {
        SoulReactorBlockEntity primary = getPrimary();
        return primary == null ? Collections.emptyList() : Collections.unmodifiableList(primary.souls);
    }

    public float getTotalAgitation() {
        SoulReactorBlockEntity primary = getPrimary();
        if (primary == null) return 0.0F;
        return Mth.clamp(primary.ambientAgitation + primary.bonusAgitation, 0.0F, 5.0F);
    }

    public int getEnergyStored() {
        return getEnergyStorage().getEnergyStored();
    }

    public int getLastFePerTick() {
        SoulReactorBlockEntity primary = getPrimary();
        return primary != null ? primary.lastFePerTick : 0;
    }

    public boolean isStructureComplete() {
        SoulReactorBlockEntity primary = getPrimary();
        return primary != null && primary.structureComplete;
    }

    public static void tickClient(Level level, BlockPos pos, BlockState state, SoulReactorBlockEntity be) {
        if (!be.isPrimary() || !be.structureComplete || be.souls.isEmpty()) {
            return;
        }
        float speed = SoulReactorMath.computeSoulSpeed(be.getTotalAgitation());
        for (ReactorSoul soul : be.souls) {
            if (!soul.renderInitialized) {
                soul.renderOffset = soul.offset;
                soul.prevRenderOffset = soul.offset;
                soul.renderDirection = soul.direction;
                soul.renderInitialized = true;
                continue;
            }
            soul.prevRenderOffset = soul.renderOffset;
            soul.renderOffset += soul.renderDirection * speed;
            if (soul.renderOffset >= 0.95F) {
                soul.renderOffset = 1.90F - soul.renderOffset;
                soul.renderDirection = -1;
            } else if (soul.renderOffset <= -0.95F) {
                soul.renderOffset = -1.90F - soul.renderOffset;
                soul.renderDirection = 1;
            }
            soul.renderOffset = Mth.clamp(soul.renderOffset, -0.95F, 0.95F);
        }
    }

    public static void tickServer(Level level, BlockPos pos, BlockState state, SoulReactorBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel) || !be.isPrimary()) {
            return;
        }

        Direction.Axis axis = be.getAxis();
        Direction posDir = SoulReactorBlock.positiveDirection(axis);
        Direction negDir = SoulReactorBlock.negativeDirection(axis);
        BlockPos secondaryPos = pos.relative(posDir);
        BlockPos negRodPos = pos.relative(negDir);
        BlockPos posRodPos = secondaryPos.relative(posDir);

        boolean valid = level.getBlockState(secondaryPos).is(RequiemBlocks.SOUL_REACTOR)
            && level.getBlockState(negRodPos).is(Blocks.END_ROD)
            && level.getBlockState(posRodPos).is(Blocks.END_ROD);
        be.structureComplete = valid;

        if (be.bonusAgitationTicks > 0) {
            be.bonusAgitationTicks--;
            if (be.bonusAgitationTicks == 0) {
                be.bonusAgitation = 0.0F;
            }
        } else if (be.bonusAgitation > 0.0F) {
            be.bonusAgitation = Math.max(0.0F, be.bonusAgitation - 0.01F);
        }

        if ((serverLevel.getGameTime() + pos.asLong()) % 10L == 0L) {
            be.ambientAgitation = computeAmbientAgitation(serverLevel, be.getChamberCenter(), pos);
        }

        int generatedThisTick = 0;
        if (valid && !be.souls.isEmpty()) {
            float agitation = be.getTotalAgitation();
            float speed = ladysnake.requiem.common.locki.SoulReactorMath.computeSoulSpeed(agitation);

            for (ReactorSoul soul : be.souls) {
                soul.offset += soul.direction * speed;
                if (soul.offset >= 0.95F || soul.offset <= -0.95F) {
                    soul.offset = Mth.clamp(soul.offset, -0.95F, 0.95F);
                    soul.direction = -soul.direction;
                    soul.bounces++;
                    int bounceFe = ladysnake.requiem.common.locki.SoulReactorMath.computeBounceFe(agitation);
                    generatedThisTick += bounceFe;

                    Vec3 bouncePos = be.getSoulWorldPos(soul);
                    SoulColorPalette.SoulColors colors = SoulColorPalette.derive(soul.tintRgb);
                    serverLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK, bouncePos.x, bouncePos.y, bouncePos.z,
                        4, 0.12D, 0.12D, 0.12D, 0.02D);
                    serverLevel.sendParticles(new DustParticleOptions(new Vector3f(
                        SoulColorPalette.redF(colors.coreRgb()),
                        SoulColorPalette.greenF(colors.coreRgb()),
                        SoulColorPalette.blueF(colors.coreRgb())
                    ), 1.0F), bouncePos.x, bouncePos.y, bouncePos.z, 3, 0.1D, 0.1D, 0.1D, 0.01D);
                    if (soul.bounces % 4 == 0) {
                        serverLevel.playSound(null, bouncePos.x, bouncePos.y, bouncePos.z,
                            SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.35F, 1.1F + agitation * 0.25F);
                    }
                }
                int trickleFe = SoulReactorMath.computeTrickleFe(agitation);
                generatedThisTick += trickleFe;

                if (serverLevel.getGameTime() % 3L == 0L) {
                    Vec3 soulPos = be.getSoulWorldPos(soul);
                    SoulColorPalette.SoulColors colors = SoulColorPalette.derive(soul.tintRgb);
                    serverLevel.sendParticles(new DustParticleOptions(new Vector3f(
                        SoulColorPalette.redF(colors.wispRgb()),
                        SoulColorPalette.greenF(colors.wispRgb()),
                        SoulColorPalette.blueF(colors.wispRgb())
                    ), 0.9F), soulPos.x, soulPos.y + 0.08D, soulPos.z, 1, 0.08D, 0.12D, 0.08D, 0.01D);
                }
            }

            be.energyStorage.addGenerated(generatedThisTick);
        }
        be.lastFePerTick = generatedThisTick;

        // Push energy into any connected cables / connectors / blocks adjacent to any of the 4 reactor blocks.
        if (be.energyStorage.getEnergyStored() > 0) {
            pushEnergyToNeighbors(serverLevel, be.energyStorage, pos, secondaryPos, negRodPos, posRodPos);
        }

        // Sync trapped online player's first-person reactor camera state.
        ReactorSoul trapped = be.getTrappedSoul();
        if (trapped != null && trapped.boundUuid != null) {
            ServerPlayer trappedPlayer = serverLevel.getServer().getPlayerList().getPlayer(trapped.boundUuid);
            if (trappedPlayer != null) {
                SoulReactorTrapManager.syncTrappedInReactor(trappedPlayer, serverLevel, be, trapped);
            }
        }

        be.syncTicker++;
        if (be.syncTicker >= 5) {
            be.syncTicker = 0;
            be.markDirtyAndSync();
        }
    }

    private static float computeAmbientAgitation(ServerLevel level, Vec3 center, BlockPos primaryPos) {
        float fireScore = 0.0F;
        BlockPos min = primaryPos.offset(-3, -2, -3);
        BlockPos max = primaryPos.offset(4, 2, 4);
        for (BlockPos check : BlockPos.betweenClosed(min, max)) {
            BlockState bs = level.getBlockState(check);
            if (bs.is(Blocks.SOUL_FIRE) || bs.is(Blocks.SOUL_CAMPFIRE) || bs.is(Blocks.LAVA)
                    || PixelgoreCompat.isHauresFireBlock(bs)) {
                fireScore += 0.34F;
            } else if (bs.is(Blocks.FIRE) || bs.is(Blocks.CAMPFIRE) || bs.is(Blocks.MAGMA_BLOCK)) {
                fireScore += 0.24F;
            } else if (bs.is(Blocks.SOUL_TORCH) || bs.is(Blocks.SOUL_WALL_TORCH)
                    || bs.is(Blocks.TORCH) || bs.is(Blocks.WALL_TORCH)) {
                fireScore += 0.12F;
            }
            if (fireScore >= 2.2F) {
                fireScore = 2.2F;
                break;
            }
        }

        float mobScore = 0.0F;
        AABB mobBox = new AABB(center.x - 4.5D, center.y - 3.0D, center.z - 4.5D,
            center.x + 4.5D, center.y + 3.0D, center.z + 4.5D);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, mobBox)) {
            if (!mob.isAlive()) continue;
            float perMob = (mob instanceof Enemy || mob.isOnFire()) ? 0.38F : 0.25F;
            mobScore += perMob;
            if (mobScore >= 2.2F) {
                mobScore = 2.2F;
                break;
            }
        }
        return fireScore + mobScore;
    }

    private static void pushEnergyToNeighbors(ServerLevel level, ReactorEnergyStorage storage, BlockPos... reactorBlocks) {
        for (BlockPos nodePos : reactorBlocks) {
            for (Direction dir : Direction.values()) {
                if (storage.getEnergyStored() <= 0) return;
                BlockPos neighbor = nodePos.relative(dir);
                if (SoulReactorSystem.isPartOfReactor(neighbor, reactorBlocks)) continue;
                IEnergyStorage cap = level.getCapability(Capabilities.EnergyStorage.BLOCK, neighbor, dir.getOpposite());
                if (cap != null && cap.canReceive()) {
                    int toExtract = Math.min(MAX_EXTRACT, storage.getEnergyStored());
                    int accepted = cap.receiveEnergy(toExtract, false);
                    if (accepted > 0) {
                        storage.extractEnergy(accepted, false);
                    }
                }
            }
        }
    }

    public void markDirtyAndSync() {
        this.setChanged();
        if (this.level != null && !this.level.isClientSide()) {
            this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag output, HolderLookup.Provider registries) {
        super.saveAdditional(output, registries);
        output.putInt("energy", energyStorage.getEnergyStored());
        output.putFloat("ambient_agitation", ambientAgitation);
        output.putFloat("bonus_agitation", bonusAgitation);
        output.putInt("bonus_ticks", bonusAgitationTicks);
        output.putInt("fe_per_tick", lastFePerTick);
        output.putBoolean("structure_complete", structureComplete);
        ListTag list = new ListTag();
        for (ReactorSoul soul : souls) {
            list.add(soul.toNbt());
        }
        output.put("souls", list);
    }

    @Override
    protected void loadAdditional(CompoundTag input, HolderLookup.Provider registries) {
        super.loadAdditional(input, registries);
        energyStorage.setStored(input.getInt("energy"));
        ambientAgitation = input.getFloat("ambient_agitation");
        bonusAgitation = input.getFloat("bonus_agitation");
        bonusAgitationTicks = input.getInt("bonus_ticks");
        lastFePerTick = input.getInt("fe_per_tick");
        structureComplete = !input.contains("structure_complete") || input.getBoolean("structure_complete");
        ListTag list = input.getList("souls", Tag.TAG_COMPOUND);
        boolean sameCount = list.size() == souls.size();
        List<ReactorSoul> previous = sameCount ? new ArrayList<>(souls) : Collections.emptyList();
        souls.clear();
        for (int i = 0; i < list.size(); i++) {
            ReactorSoul loaded = ReactorSoul.fromNbt(list.getCompound(i));
            if (sameCount && i < previous.size()) {
                ReactorSoul prev = previous.get(i);
                if (prev.renderInitialized && Math.abs(prev.renderOffset - loaded.offset) < 0.65F) {
                    loaded.renderInitialized = true;
                    loaded.prevRenderOffset = prev.prevRenderOffset;
                    // Nudge gently toward server position without interrupting smooth client velocity.
                    loaded.renderOffset = Mth.lerp(0.18F, prev.renderOffset, loaded.offset);
                    loaded.renderDirection = prev.renderDirection;
                }
            }
            souls.add(loaded);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return this.saveWithoutMetadata(registries);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
