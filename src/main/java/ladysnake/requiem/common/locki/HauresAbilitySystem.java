package ladysnake.requiem.common.locki;

import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.entity.effect.CatSkinStatusEffect;
import ladysnake.requiem.common.entity.effect.RequiemStatusEffects;
import ladysnake.requiem.common.item.RequiemItems;
import ladysnake.requiem.common.limiter.AbilityLimiters;
import ladysnake.requiem.common.limiter.LimitedAbility;
import ladysnake.requiem.common.network.RequiemNetworking;
import ladysnake.requiem.compat.PixelgoreCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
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
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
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
    private static final Map<UUID, Integer> LAST_SYNCED_CAT_VARIANT = new ConcurrentHashMap<>();

    public static final int DEFAULT_CAT_DURATION_TICKS = 20 * 60; // 60s temporary potion effect

    public record DiceEffectSpec(Holder<MobEffect> effect, int durationTicks, int amplifier, boolean beneficial) {}

    public record DiceRollOutcome(int dieFace, boolean beneficial, List<DiceEffectSpec> effects) {}

    private static volatile List<DiceEffectSpec> cachedBuffPool;
    private static volatile List<DiceEffectSpec> cachedDebuffPool;

    public static List<DiceEffectSpec> princeBuffPool() {
        List<DiceEffectSpec> local = cachedBuffPool;
        if (local != null) return local;
        local = List.of(
            new DiceEffectSpec(MobEffects.LUCK, 20 * 45, 0, true),
            new DiceEffectSpec(MobEffects.MOVEMENT_SPEED, 20 * 35, 1, true),
            new DiceEffectSpec(MobEffects.DAMAGE_BOOST, 20 * 30, 0, true),
            new DiceEffectSpec(MobEffects.REGENERATION, 20 * 20, 1, true),
            new DiceEffectSpec(MobEffects.DAMAGE_RESISTANCE, 20 * 30, 0, true),
            new DiceEffectSpec(MobEffects.DIG_SPEED, 20 * 40, 1, true),
            new DiceEffectSpec(MobEffects.FIRE_RESISTANCE, 20 * 60, 0, true),
            new DiceEffectSpec(MobEffects.JUMP, 20 * 35, 1, true),
            new DiceEffectSpec(MobEffects.ABSORPTION, 20 * 45, 1, true),
            new DiceEffectSpec(MobEffects.HEALTH_BOOST, 20 * 45, 0, true),
            new DiceEffectSpec(MobEffects.NIGHT_VISION, 20 * 60, 0, true),
            new DiceEffectSpec(MobEffects.INVISIBILITY, 20 * 35, 0, true),
            new DiceEffectSpec(MobEffects.WATER_BREATHING, 20 * 60, 0, true),
            new DiceEffectSpec(MobEffects.CONDUIT_POWER, 20 * 45, 0, true),
            new DiceEffectSpec(MobEffects.DOLPHINS_GRACE, 20 * 35, 0, true),
            new DiceEffectSpec(MobEffects.SLOW_FALLING, 20 * 30, 0, true),
            new DiceEffectSpec(MobEffects.SATURATION, 10, 0, true),
            new DiceEffectSpec(MobEffects.HERO_OF_THE_VILLAGE, 20 * 60, 0, true)
        );
        cachedBuffPool = local;
        return local;
    }

    public static List<DiceEffectSpec> princeDebuffPool() {
        List<DiceEffectSpec> local = cachedDebuffPool;
        if (local != null) return local;
        local = List.of(
            new DiceEffectSpec(MobEffects.UNLUCK, 20 * 45, 0, false),
            new DiceEffectSpec(MobEffects.MOVEMENT_SLOWDOWN, 20 * 25, 1, false),
            new DiceEffectSpec(MobEffects.WEAKNESS, 20 * 30, 0, false),
            new DiceEffectSpec(MobEffects.DIG_SLOWDOWN, 20 * 25, 0, false),
            new DiceEffectSpec(MobEffects.BLINDNESS, 20 * 12, 0, false),
            new DiceEffectSpec(MobEffects.DARKNESS, 20 * 16, 0, false),
            new DiceEffectSpec(MobEffects.HUNGER, 20 * 30, 1, false),
            new DiceEffectSpec(MobEffects.CONFUSION, 20 * 14, 0, false),
            new DiceEffectSpec(MobEffects.POISON, 20 * 12, 0, false),
            new DiceEffectSpec(MobEffects.WITHER, 20 * 8, 0, false),
            new DiceEffectSpec(MobEffects.LEVITATION, 20 * 6, 0, false),
            new DiceEffectSpec(MobEffects.WEAVING, 20 * 35, 0, false),
            new DiceEffectSpec(MobEffects.OOZING, 20 * 35, 0, false),
            new DiceEffectSpec(MobEffects.WIND_CHARGED, 20 * 35, 0, false),
            new DiceEffectSpec(MobEffects.INFESTED, 20 * 35, 0, false)
        );
        cachedDebuffPool = local;
        return local;
    }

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

    public static boolean hasDukeAuthority(Player player) {
        return isHaures(player) && PixelgoreCompat.hasHauresRankAuthority(player, "duke");
    }

    public static boolean hasPrinceAuthority(Player player) {
        return isHaures(player) && PixelgoreCompat.hasHauresRankAuthority(player, "prince");
    }

    /**
     * Intercepts chat to detect Haures power phrases:
     * - "World!" (dimension comportment)
     * - "gato! [player] [variante]" / "cat! [player] [variant]" (Duke cat skin potion)
     * - "dado!" / "roll!" / "girar dado" (Prince varied potion dice)
     */
    public static void onChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        if (!isHaures(player)) return;

        String phrase = event.getRawText().trim();
        String lower = phrase.toLowerCase(Locale.ROOT);
        if (phrase.equalsIgnoreCase("World!") || phrase.equalsIgnoreCase("world!") || phrase.equalsIgnoreCase("World")) {
            event.setCanceled(true);
            openDimensionCustomizer(player);
            return;
        }
        if (lower.equals("dado!") || lower.equals("dado") || lower.equals("girar dado")
                || lower.equals("rolar dado") || lower.equals("roll!") || lower.equals("roll")
                || lower.equals("dice!") || lower.equals("dice")) {
            event.setCanceled(true);
            rollPrinceDice(player);
            return;
        }
        if (lower.equals("give me a dice") || lower.equals("me de um dado") || lower.equals("me dê um dado")) {
            event.setCanceled(true);
            if (!hasPrinceAuthority(player)) {
                player.sendSystemMessage(Component.translatable("requiem.haures.require_prince"));
                return;
            }
            ItemStack dice = new ItemStack(RequiemItems.HAURES_DICE);
            if (!player.getInventory().add(dice)) {
                player.drop(dice, false);
            }
            player.sendSystemMessage(Component.translatable("requiem.haures.dice_granted"));
            return;
        }
        if (lower.equals("gato!") || lower.equals("gato") || lower.startsWith("gato! ") || lower.startsWith("gato ")
                || lower.equals("cat!") || lower.equals("cat") || lower.startsWith("cat! ") || lower.startsWith("cat ")) {
            event.setCanceled(true);
            String args = "";
            int spaceIdx = phrase.indexOf(' ');
            if (spaceIdx >= 0) {
                args = phrase.substring(spaceIdx + 1).trim();
            }
            handleCatCommand(player, args);
            return;
        }
        if (lower.equals("destransformar") || lower.startsWith("destransformar ")
                || lower.equals("ungato") || lower.startsWith("ungato ")
                || lower.equals("uncat") || lower.startsWith("uncat ")) {
            event.setCanceled(true);
            String args = "";
            int spaceIdx = phrase.indexOf(' ');
            if (spaceIdx >= 0) {
                args = phrase.substring(spaceIdx + 1).trim();
            }
            handleUncatCommand(player, args);
        }
    }

    public static Integer parseCatVariant(String token) {
        return HauresPhenexMath.parseCatVariant(token);
    }

    public static String catVariantKey(int variant) {
        return switch (CatSkinStatusEffect.clampVariant(variant)) {
            case 0 -> "requiem.haures.cat.variant.gray";
            case 1 -> "requiem.haures.cat.variant.orange";
            case 2 -> "requiem.haures.cat.variant.black";
            case 3 -> "requiem.haures.cat.variant.siamese";
            default -> "requiem.haures.cat.variant.tiger";
        };
    }

    private static void handleCatCommand(ServerPlayer caster, String args) {
        if (!AbilityLimiters.allows(caster, LimitedAbility.HAURES_CAT_DISGUISE)) {
            caster.sendSystemMessage(Component.translatable("requiem.limiter.ability_locked"));
            return;
        }
        if (!hasDukeAuthority(caster)) {
            caster.sendSystemMessage(Component.translatable("requiem.haures.require_duke"));
            return;
        }
        ServerPlayer target = null;
        Integer variant = null;
        if (!args.isBlank()) {
            String[] parts = args.split("\\s+");
            if (parts.length == 1) {
                Integer parsedVar = parseCatVariant(parts[0]);
                if (parsedVar != null) {
                    variant = parsedVar;
                } else {
                    target = findOnlinePlayer(caster, parts[0]);
                    if (target == null) {
                        caster.sendSystemMessage(Component.translatable("requiem.haures.target_not_found", parts[0]));
                        return;
                    }
                }
            } else {
                target = findOnlinePlayer(caster, parts[0]);
                variant = parseCatVariant(parts[1]);
                if (target == null) {
                    caster.sendSystemMessage(Component.translatable("requiem.haures.target_not_found", parts[0]));
                    return;
                }
            }
        }
        if (target == null) {
            target = findLookTargetPlayer(caster, 32.0D);
            if (target == null) {
                target = caster;
            }
        }
        int chosenVariant = variant != null
            ? CatSkinStatusEffect.clampVariant(variant)
            : nextOrRandomCatVariant(target, caster.getRandom());
        int durationTicks = AbilityLimiters.settings(caster).getCatDisguiseDurationTicks();
        applyCatTransformation(caster, target, chosenVariant, durationTicks);
    }

    private static void handleUncatCommand(ServerPlayer caster, String args) {
        if (!hasDukeAuthority(caster)) {
            caster.sendSystemMessage(Component.translatable("requiem.haures.require_duke"));
            return;
        }
        ServerPlayer target = args.isBlank() ? findLookTargetPlayer(caster, 32.0D) : findOnlinePlayer(caster, args);
        if (target == null) target = caster;
        target.removeEffect(RequiemStatusEffects.CAT_DISGUISE);
        syncCatDisguise(target);
        caster.sendSystemMessage(Component.translatable("requiem.haures.cat_removed", target.getName()));
    }

    private static int nextOrRandomCatVariant(ServerPlayer target, RandomSource random) {
        MobEffectInstance current = target.getEffect(RequiemStatusEffects.CAT_DISGUISE);
        if (current != null) {
            return (CatSkinStatusEffect.clampVariant(current.getAmplifier()) + 1) % CatSkinStatusEffect.VARIANT_COUNT;
        }
        return random.nextInt(CatSkinStatusEffect.VARIANT_COUNT);
    }

    public static void applyCatTransformation(ServerPlayer caster, ServerPlayer target, int variant, int durationTicks) {
        int clamped = CatSkinStatusEffect.clampVariant(variant);
        target.addEffect(new MobEffectInstance(
            RequiemStatusEffects.CAT_DISGUISE,
            Math.max(20, durationTicks),
            clamped,
            false,
            true,
            true
        ));
        syncCatDisguise(target);

        ServerLevel level = target.serverLevel();
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
            clamped == CatSkinStatusEffect.TIGER_VARIANT ? SoundEvents.OCELOT_AMBIENT : SoundEvents.CAT_PURREOW,
            SoundSource.PLAYERS, 1.0F, 1.0F);
        level.sendParticles(ParticleTypes.WITCH,
            target.getX(), target.getY() + 1.0D, target.getZ(),
            18, 0.35D, 0.5D, 0.35D, 0.03D);

        Component varName = Component.translatable(catVariantKey(clamped));
        caster.sendSystemMessage(Component.translatable("requiem.haures.cat_applied", target.getName(), varName));
        if (target != caster) {
            target.sendSystemMessage(Component.translatable("requiem.haures.cat_received", caster.getName(), varName));
        }
    }

    /**
     * Deterministically computes a Prince dice roll outcome for a given 1..6 die face and RNG.
     * Faces 1..3 grant varied harmful vanilla potion effects (with extra Bad Luck on critical 1).
     * Faces 4..6 grant varied beneficial vanilla potion effects (with extra Luck on critical 6).
     */
    public static DiceRollOutcome selectDiceOutcome(int dieFace, RandomSource random) {
        int face = Mth.clamp(dieFace, 1, 6);
        boolean beneficial = face >= 4;
        List<DiceEffectSpec> pool = beneficial ? princeBuffPool() : princeDebuffPool();
        DiceEffectSpec primary = pool.get(random.nextInt(pool.size()));
        float durationMult = switch (face) {
            case 1 -> 1.25F;
            case 2 -> 1.0F;
            case 3 -> 0.8F;
            case 4 -> 0.85F;
            case 5 -> 1.0F;
            default -> 1.35F;
        };
        int scaledDuration = primary.durationTicks() <= 20
            ? primary.durationTicks()
            : Math.max(40, Math.round(primary.durationTicks() * durationMult));
        DiceEffectSpec rolledPrimary = new DiceEffectSpec(
            primary.effect(), scaledDuration, primary.amplifier(), beneficial);

        if (face == 1 && !primary.effect().equals(MobEffects.UNLUCK)) {
            return new DiceRollOutcome(face, false, List.of(
                rolledPrimary,
                new DiceEffectSpec(MobEffects.UNLUCK, 20 * 45, 1, false)
            ));
        }
        if (face == 6 && !primary.effect().equals(MobEffects.LUCK)) {
            return new DiceRollOutcome(face, true, List.of(
                rolledPrimary,
                new DiceEffectSpec(MobEffects.LUCK, 20 * 45, 1, true)
            ));
        }
        return new DiceRollOutcome(face, beneficial, List.of(rolledPrimary));
    }

    public static boolean rollPrinceDice(ServerPlayer player) {
        if (player == null) return false;
        if (!AbilityLimiters.allows(player, LimitedAbility.HAURES_PRINCE_DICE)) {
            player.sendSystemMessage(Component.translatable("requiem.limiter.ability_locked"));
            return false;
        }
        if (!isHaures(player)) {
            player.sendSystemMessage(Component.translatable("requiem.haures.not_haures"));
            return false;
        }
        if (!hasPrinceAuthority(player)) {
            player.sendSystemMessage(Component.translatable("requiem.haures.require_prince"));
            return false;
        }
        long now = player.level().getGameTime();
        long nextAllowed = player.getPersistentData().getLong("requiem:haures_dice_cd");
        if (now < nextAllowed) {
            return false;
        }
        int cdTicks = AbilityLimiters.settings(player).getPrinceDiceCooldownTicks();
        if (cdTicks > 0) {
            player.getPersistentData().putLong("requiem:haures_dice_cd", now + cdTicks);
        }
        RandomSource random = player.getRandom();
        int face = 1 + random.nextInt(6);
        DiceRollOutcome outcome = selectDiceOutcome(face, random);

        StringBuilder effectNames = new StringBuilder();
        for (int i = 0; i < outcome.effects().size(); i++) {
            DiceEffectSpec spec = outcome.effects().get(i);
            player.addEffect(new MobEffectInstance(
                spec.effect(), spec.durationTicks(), spec.amplifier(), false, true, true));
            if (i > 0) effectNames.append(" + ");
            effectNames.append(Component.translatable(spec.effect().value().getDescriptionId()).getString());
        }

        ServerLevel level = player.serverLevel();
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
            outcome.beneficial() ? SoundEvents.PLAYER_LEVELUP : SoundEvents.ELDER_GUARDIAN_CURSE,
            SoundSource.PLAYERS, 0.7F, outcome.beneficial() ? 1.35F : 0.85F);
        level.sendParticles(
            outcome.beneficial() ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.SMOKE,
            player.getX(), player.getY() + 1.1D, player.getZ(),
            20, 0.4D, 0.4D, 0.4D, 0.04D);

        player.sendSystemMessage(Component.translatable(
            outcome.beneficial() ? "requiem.haures.dice_buff" : "requiem.haures.dice_debuff",
            outcome.dieFace(),
            effectNames.toString()
        ));
        return true;
    }

    private static ServerPlayer findOnlinePlayer(ServerPlayer caster, String name) {
        if (caster.getServer() == null || name == null || name.isBlank()) return null;
        for (ServerPlayer p : caster.getServer().getPlayerList().getPlayers()) {
            if (p.getGameProfile().getName().equalsIgnoreCase(name)) {
                return p;
            }
        }
        return null;
    }

    public static ServerPlayer findLookTargetPlayer(ServerPlayer viewer, double maxDistance) {
        Vec3 eye = viewer.getEyePosition(1.0F);
        Vec3 look = viewer.getViewVector(1.0F);
        Vec3 end = eye.add(look.scale(maxDistance));
        BlockHitResult blockHit = viewer.level().clip(new ClipContext(
            eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, viewer));
        double maxDist = blockHit.getType() != HitResult.Type.MISS
            ? eye.distanceTo(blockHit.getLocation()) : maxDistance;

        AABB box = viewer.getBoundingBox().expandTowards(look.scale(maxDistance)).inflate(2.0D);
        ServerPlayer best = null;
        double bestDistSq = maxDist * maxDist;
        for (Entity entity : viewer.level().getEntities(viewer, box,
                e -> e instanceof ServerPlayer && e != viewer && e.isAlive() && !e.isSpectator())) {
            Optional<Vec3> clip = entity.getBoundingBox().inflate(0.5D).clip(eye, end);
            if (clip.isPresent()) {
                double d = eye.distanceToSqr(clip.get());
                if (d < bestDistSq) {
                    bestDistSq = d;
                    best = (ServerPlayer) entity;
                }
            }
        }
        return best;
    }

    public static void syncCatDisguise(ServerPlayer player) {
        if (player == null) return;
        MobEffectInstance inst = player.getEffect(RequiemStatusEffects.CAT_DISGUISE);
        int variant = inst != null ? CatSkinStatusEffect.clampVariant(inst.getAmplifier()) : -1;
        LAST_SYNCED_CAT_VARIANT.put(player.getUUID(), variant);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(
            player, new RequiemNetworking.CatSkinSyncPayload(player.getId(), variant));
    }

    public static void syncCatDisguiseToTracker(ServerPlayer tracker, Player target) {
        if (tracker == null || target == null) return;
        MobEffectInstance inst = target.getEffect(RequiemStatusEffects.CAT_DISGUISE);
        if (inst != null) {
            PacketDistributor.sendToPlayer(tracker,
                new RequiemNetworking.CatSkinSyncPayload(
                    target.getId(), CatSkinStatusEffect.clampVariant(inst.getAmplifier())));
        }
    }

    public static void tickCatDisguiseSync(ServerPlayer player) {
        if (player == null || player.tickCount % 5 != 0) return;
        MobEffectInstance inst = player.getEffect(RequiemStatusEffects.CAT_DISGUISE);
        int current = inst != null ? CatSkinStatusEffect.clampVariant(inst.getAmplifier()) : -1;
        Integer prev = LAST_SYNCED_CAT_VARIANT.get(player.getUUID());
        if (prev == null) {
            if (current >= 0) {
                syncCatDisguise(player);
            } else {
                LAST_SYNCED_CAT_VARIANT.put(player.getUUID(), -1);
            }
        } else if (prev != current) {
            syncCatDisguise(player);
        }
    }

    public static void onPlayerLogout(ServerPlayer player) {
        if (player != null) {
            LAST_SYNCED_CAT_VARIANT.remove(player.getUUID());
        }
    }

    public static void openDimensionCustomizer(ServerPlayer player) {
        if (!canCustomize(player)) return;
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
        if (!canCustomize(player)) return;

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

    private static boolean canCustomize(ServerPlayer player) {
        if (!isHaures(player)) {
            player.sendSystemMessage(Component.literal("§cOnly one bearing the mark of Haures may comport dimensions."));
            return false;
        }
        if (!AbilityLimiters.allows(player, LimitedAbility.HAURES_WORLD)) {
            player.sendSystemMessage(Component.literal("§cHaures World customization is locked by the server."));
            return false;
        }
        return true;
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
