package ladysnake.requiem.common.locki;

import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Haures (Flauros) spirit system.
 * When a player with the tag "Haures" says "World!", a TerraMath-style GUI opens specifically
 * for the dedicated separate dimension "requiem:world", allowing real-time mathematical
 * sculpting and comportment of that world.
 */
public final class HauresAbilitySystem {
    public static final String TAG = "Haures";
    public static final String HAURES_DIM_ID = "requiem:world";
    public static final ResourceKey<Level> HAURES_DIMENSION = ResourceKey.create(Registries.DIMENSION, Requiem.id("world"));

    private static final Map<ChunkPos, Integer> SCULPTED_CHUNKS = new ConcurrentHashMap<>();

    private HauresAbilitySystem() {}

    /**
     * Checks if the given player holds the "Haures" tag (case-insensitive).
     */
    public static boolean isHaures(Player player) {
        if (player == null) return false;
        for (String tag : player.getTags()) {
            if (TAG.equalsIgnoreCase(tag)) return true;
        }
        return false;
    }

    /**
     * Intercepts chat to detect "World!" from a Haures-tagged player.
     */
    public static void onChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        if (!isHaures(player)) return;

        String phrase = event.getRawText().trim();
        if (phrase.equalsIgnoreCase("World!") || phrase.equalsIgnoreCase("world!") || phrase.equalsIgnoreCase("World")) {
            event.setCanceled(true);
            openDimensionCustomizer(player);
        }
    }

    public static void openDimensionCustomizer(ServerPlayer player) {
        ServerLevel serverLevel = player.serverLevel();
        HauresDimensionSavedData savedData = HauresDimensionSavedData.get(serverLevel);
        HauresDimensionConfig config = savedData.getConfig(HAURES_DIM_ID);

        // GUI is explicitly locked to the separate Haures dimension
        RequiemNetworking.openHauresDimensionGui(player, HAURES_DIM_ID, List.of(HAURES_DIM_ID), config.toNbt());

        serverLevel.playSound(
            null,
            player.getX(), player.getY(), player.getZ(),
            SoundEvents.ENCHANTMENT_TABLE_USE,
            SoundSource.PLAYERS,
            1.0f, 1.2f
        );

        player.sendSystemMessage(Component.literal("§6[Haures] §dThe fabric of dimensions bends to your will..."));
    }

    /**
     * Applies dimension comportment to the separate "requiem:world" dimension.
     * Sculpts the mathematical terrain across loaded chunks and optionally teleports the player.
     */
    public static void applyDimensionComportment(ServerPlayer player, HauresDimensionConfig config, boolean teleport) {
        if (!isHaures(player)) {
            player.sendSystemMessage(Component.literal("§cOnly one bearing the mark of Haures may comport dimensions."));
            return;
        }

        // Lock configuration to the separate dimension
        config.setDimensionId(HAURES_DIM_ID);

        ServerLevel currentLevel = player.serverLevel();
        HauresDimensionSavedData savedData = HauresDimensionSavedData.get(currentLevel);
        savedData.setConfig(config);

        // Invalidate chunk cache so chunks rebuild to the new formula
        SCULPTED_CHUNKS.clear();

        ServerLevel hauresWorld = currentLevel.getServer().getLevel(HAURES_DIMENSION);
        if (hauresWorld == null) {
            player.sendSystemMessage(Component.literal("§cWarning: The separate dimension '" + HAURES_DIM_ID + "' is not currently available."));
            return;
        }

        // Apply weather comportment
        if ("clear".equalsIgnoreCase(config.weatherMode())) {
            hauresWorld.setWeatherParameters(6000, 0, false, false);
        } else if ("rain".equalsIgnoreCase(config.weatherMode())) {
            hauresWorld.setWeatherParameters(0, 6000, true, false);
        } else if ("thunder".equalsIgnoreCase(config.weatherMode())) {
            hauresWorld.setWeatherParameters(0, 6000, true, true);
        }

        // Determine center for sculpting: player's position if already in Haures world, otherwise spawn (0, 0)
        BlockPos center = player.level().dimension().equals(HAURES_DIMENSION)
                ? player.blockPosition()
                : new BlockPos(0, (int) config.baseHeight(), 0);

        // Sculpt terrain around center (radius 3 chunks = 7x7 chunks = 112x112 blocks)
        sculptDimension(hauresWorld, config, center, 3);

        // Visual and auditory feedback
        hauresWorld.playSound(
            null,
            center.getX(), center.getY(), center.getZ(),
            SoundEvents.BEACON_ACTIVATE,
            SoundSource.PLAYERS,
            1.5f, 1.0f
        );

        for (int i = 0; i < 36; i++) {
            double angle = (i * Math.PI * 2) / 36;
            double px = player.getX() + Math.cos(angle) * 2.5;
            double pz = player.getZ() + Math.sin(angle) * 2.5;
            currentLevel.sendParticles(ParticleTypes.ENCHANT, px, player.getY() + 1.0, pz, 3, 0, 0.2, 0, 0.1);
            currentLevel.sendParticles(ParticleTypes.PORTAL, px, player.getY() + 0.5, pz, 2, 0, 0.1, 0, 0.05);
        }

        String broadcastMsg = "§6[Haures] §eThe separate dimension §b" + HAURES_DIM_ID
                + " §ehas been comported by §c" + player.getName().getString() + "§e!";
        player.server.getPlayerList().broadcastSystemMessage(Component.literal(broadcastMsg), false);

        if (teleport) {
            teleportToHauresWorld(player, hauresWorld, config);
        }
    }

    /**
     * Teleports player safely into Haures' world at the surface calculated by the formula.
     */
    public static void teleportToHauresWorld(ServerPlayer player, ServerLevel hauresWorld, HauresDimensionConfig config) {
        double scale = config.coordinateScale() <= 0 ? 1.0 : config.coordinateScale();
        double spawnY;

        if (config.formula().contains("=")) {
            spawnY = config.baseHeight() + 10.0;
        } else {
            double fVal = config.evaluateFormula(0, config.baseHeight() / scale, 0);
            double nVal = config.sampleNoise(0, config.baseHeight() / scale, 0);
            spawnY = config.baseHeight() + (fVal * config.heightVariation() * 0.1) + nVal + 2.0;
        }

        player.teleportTo(hauresWorld, 0.5, spawnY, 0.5, Set.of(), player.getYRot(), player.getXRot());
        hauresWorld.playSound(null, 0.5, spawnY, 0.5, SoundEvents.PORTAL_TRAVEL, SoundSource.PLAYERS, 0.8F, 1.0F);
        player.sendSystemMessage(Component.literal("§6[Haures] §eYou have stepped into your comported world."));
    }

    /**
     * Sculpt a grid of chunks in Haures' world according to the math formula.
     */
    public static void sculptDimension(ServerLevel level, HauresDimensionConfig config, BlockPos center, int chunkRadius) {
        int centerChunkX = center.getX() >> 4;
        int centerChunkZ = center.getZ() >> 4;
        int currentVersion = getFormulaVersion(config);

        for (int cx = centerChunkX - chunkRadius; cx <= centerChunkX + chunkRadius; cx++) {
            for (int cz = centerChunkZ - chunkRadius; cz <= centerChunkZ + chunkRadius; cz++) {
                LevelChunk chunk = level.getChunk(cx, cz);
                sculptChunk(level, chunk, config);
                SCULPTED_CHUNKS.put(chunk.getPos(), currentVersion);
            }
        }
    }

    /**
     * Sculpts a single chunk's blocks using TerraMath density / height formula evaluation.
     */
    public static void sculptChunk(ServerLevel level, LevelChunk chunk, HauresDimensionConfig config) {
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        int minY = Math.max(level.getMinBuildHeight(), -64);
        int maxY = Math.min(level.getMaxBuildHeight(), 320);

        double scale = config.coordinateScale() <= 0 ? 1.0 : config.coordinateScale();
        boolean isEquation = config.formula().contains("=");
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        if (!isEquation) {
            // Height Mode (Surface terrain)
            for (int lx = 0; lx < 16; lx++) {
                int wx = minX + lx;
                double nx = wx / scale;
                for (int lz = 0; lz < 16; lz++) {
                    int wz = minZ + lz;
                    double nz = wz / scale;

                    double fVal = config.evaluateFormula(nx, config.baseHeight() / scale, nz);
                    double nVal = config.sampleNoise(nx, config.baseHeight() / scale, nz);

                    double var = config.heightVariation();
                    int targetY = (int) Math.round(config.baseHeight() + (fVal * var * 0.1) + nVal);
                    targetY = Mth.clamp(targetY, minY + 1, maxY - 2);

                    int highestExisting = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz);
                    int clearTo = Math.max(highestExisting, targetY);

                    // Solid underground
                    for (int y = minY; y <= targetY; y++) {
                        pos.set(wx, y, wz);
                        if (y < targetY - 4) {
                            chunk.setBlockState(pos, Blocks.STONE.defaultBlockState(), false);
                        } else if (y < targetY) {
                            chunk.setBlockState(pos, Blocks.DIRT.defaultBlockState(), false);
                        } else {
                            chunk.setBlockState(pos, Blocks.GRASS_BLOCK.defaultBlockState(), false);
                        }
                    }
                    // Air above surface
                    for (int y = targetY + 1; y <= clearTo; y++) {
                        pos.set(wx, y, wz);
                        if (!chunk.getBlockState(pos).isAir()) {
                            chunk.setBlockState(pos, Blocks.AIR.defaultBlockState(), false);
                        }
                    }
                }
            }
        } else {
            // 3D Equation Mode (Caves, Spheres, Arches, Torus)
            for (int lx = 0; lx < 16; lx++) {
                int wx = minX + lx;
                double nx = wx / scale;
                for (int lz = 0; lz < 16; lz++) {
                    int wz = minZ + lz;
                    double nz = wz / scale;

                    for (int y = minY; y <= maxY; y += 1) {
                        pos.set(wx, y, wz);
                        double ny = (y - config.baseHeight()) / scale;
                        double d = config.evaluateFormula(nx, ny, nz);
                        // For equation: LHS = RHS -> LHS - RHS <= 0 is solid interior
                        if (d <= 0.0) {
                            chunk.setBlockState(pos, Blocks.STONE.defaultBlockState(), false);
                        } else {
                            if (!chunk.getBlockState(pos).isAir()) {
                                chunk.setBlockState(pos, Blocks.AIR.defaultBlockState(), false);
                            }
                        }
                    }
                }
            }
        }

        chunk.setUnsaved(true);

        // Instantly sync chunk changes to all watching clients
        ClientboundLevelChunkWithLightPacket packet = new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null);
        for (ServerPlayer player : level.getChunkSource().chunkMap.getPlayers(chunk.getPos(), false)) {
            player.connection.send(packet);
        }
    }

    /**
     * Chunk loading hook for the separate dimension.
     */
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!level.dimension().equals(HAURES_DIMENSION)) return;
        if (!(event.getChunk() instanceof LevelChunk chunk)) return;

        HauresDimensionSavedData savedData = HauresDimensionSavedData.get(level);
        HauresDimensionConfig config = savedData.getConfig(HAURES_DIM_ID);
        int currentVersion = getFormulaVersion(config);

        Integer existing = SCULPTED_CHUNKS.get(chunk.getPos());
        if (existing == null || existing != currentVersion) {
            sculptChunk(level, chunk, config);
            SCULPTED_CHUNKS.put(chunk.getPos(), currentVersion);
        }
    }

    private static int getFormulaVersion(HauresDimensionConfig config) {
        return config.formula().hashCode()
                ^ Double.hashCode(config.coordinateScale())
                ^ Double.hashCode(config.baseHeight())
                ^ Double.hashCode(config.heightVariation())
                ^ config.noiseType().hashCode();
    }

    /**
     * Ticks player to apply active dimension comportment (gravity, physics, time).
     */
    public static void tickPlayer(ServerPlayer player) {
        if (player.tickCount % 10 != 0) return;

        ServerLevel level = player.serverLevel();
        if (!level.dimension().equals(HAURES_DIMENSION)) return;

        HauresDimensionSavedData savedData = HauresDimensionSavedData.get(level);
        HauresDimensionConfig config = savedData.getConfig(HAURES_DIM_ID);

        // Gravity rules
        if ("low".equalsIgnoreCase(config.gravityMode())) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 30, 0, false, false, false));
            player.fallDistance = 0.0f;
        } else if ("high".equalsIgnoreCase(config.gravityMode())) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 0, false, false, false));
        } else if ("inverted".equalsIgnoreCase(config.gravityMode())) {
            if (player.isShiftKeyDown()) {
                player.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 25, 0, false, false, false));
                player.fallDistance = 0.0f;
            }
        }

        // Time rules (only tick once per server level)
        if (player.equals(level.players().getFirst())) {
            if ("fast".equalsIgnoreCase(config.timeSpeed())) {
                level.setDayTime(level.getDayTime() + 15);
            }
        }
    }
}
