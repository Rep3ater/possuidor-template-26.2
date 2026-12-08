package ladysnake.requiem.compat;

import ladysnake.requiem.api.v1.remnant.RemnantComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Optional reflection-based bridge to Pixelgore's HalfSwordCombat ragdoll system,
 * Demonic Brain / Marbas surgery tracking, and Haures fire / sulfur checks.
 */
public final class PixelgoreCompat {
    private static final String MOD_ID = "pixelgore";
    public static final String BRAIN_STAMPED = "requiem:brain_source_stamped";
    public static final String BRAIN_SOURCE_UUID = "requiem:brain_source_uuid";
    public static final String BRAIN_SOURCE_NAME = "requiem:brain_source_name";
    public static final String BRAIN_FROM_LIVE = "requiem:brain_from_live_player";
    public static final String BRAIN_FROM_SURGERY = "requiem:brain_from_marbas_surgery";

    private static final int MISSING_ORGAN_SEVERITY = 101;
    private static final int REMAINS_FLAG_PLAYER = 2;

    private static Boolean modLoaded;
    private static boolean reflectionInitialized;
    private static boolean reflectionAvailable;

    private static Method hasCombatTagMethod;
    private static Method applyContagionMethod;
    private static Method stateOfMethod;
    private static Method isKnockedDownMethod;
    private static Method knockdownEntityMethod;
    private static Method woundStyleByNameMethod;
    private static Constructor<?> activeStrikeCtor;
    private static Method setStrikeContextMethod;
    private static Method clearStrikeContextMethod;

    private static boolean surgeryReflectionInitialized;
    private static Class<?> remainsEntityClass;
    private static Field remainsFlagsField;
    private static Field remainsSourceUuidField;
    private static Field remainsSourceNameField;
    private static Field remainsOrganHealthField;
    private static Method surgeryIsRecoveringMethod;
    private static Method organHealthSetMethod;

    private static final List<PendingBrainCapture> PENDING_CAPTURES = new ArrayList<>();

    public record BrainOrigin(UUID sourceUuid, String sourceName, boolean fromLivePlayer, boolean fromMarbasSurgery) {
        public boolean trapsPlayer() {
            return sourceUuid != null && (fromLivePlayer || fromMarbasSurgery);
        }
    }

    private record PendingBrainCapture(
        UUID surgeonUuid,
        ResourceLocation dimension,
        BlockPos center,
        UUID patientUuid,
        String patientName,
        boolean targetIsRemains,
        int targetEntityId,
        boolean fromLivePlayer,
        boolean fromMarbasSurgery,
        boolean requiemDemonic,
        long expiresAtTick
    ) {}

    private PixelgoreCompat() {}

    public static boolean isLoaded() {
        if (modLoaded == null) {
            try {
                ModList list = ModList.get();
                modLoaded = list != null && list.isLoaded(MOD_ID);
            } catch (Throwable ignored) {
                modLoaded = false;
            }
        }
        return modLoaded;
    }

    private static boolean ensureReflection() {
        if (!isLoaded()) return false;
        if (reflectionInitialized) return reflectionAvailable;
        reflectionInitialized = true;
        try {
            Class<?> combatClass = Class.forName("com.pixelg.gore.server.HalfSwordCombat");
            Class<?> stateClass = Class.forName("com.pixelg.gore.combat.HalfSwordPhysics$FighterState");
            hasCombatTagMethod = combatClass.getMethod("hasCombatTag", Entity.class);
            applyContagionMethod = combatClass.getMethod("applyContagion", LivingEntity.class);
            stateOfMethod = combatClass.getMethod("stateOf", LivingEntity.class);
            isKnockedDownMethod = combatClass.getMethod("isKnockedDown", LivingEntity.class);
            knockdownEntityMethod = combatClass.getMethod(
                "knockdownEntity", LivingEntity.class, stateClass, LivingEntity.class, Vec3.class);
            try {
                Class<?> woundStyleClass = Class.forName("com.pixelg.gore.damage.WoundStyle");
                Class<?> activeStrikeClass = Class.forName("com.pixelg.gore.server.HalfSwordCombat$ActiveStrike");
                woundStyleByNameMethod = woundStyleClass.getMethod("byName", String.class);
                activeStrikeCtor = activeStrikeClass.getConstructor(
                    woundStyleClass, double.class, float.class, float.class, float.class, boolean.class);
                setStrikeContextMethod = combatClass.getMethod("setStrikeContext", activeStrikeClass);
                clearStrikeContextMethod = combatClass.getMethod("clearStrikeContext");
            } catch (Throwable ignored) {
                woundStyleByNameMethod = null;
                activeStrikeCtor = null;
                setStrikeContextMethod = null;
                clearStrikeContextMethod = null;
            }
            reflectionAvailable = true;
        } catch (Throwable ignored) {
            reflectionAvailable = false;
        }
        return reflectionAvailable;
    }

    public static boolean isKnockedDown(LivingEntity entity) {
        if (entity == null || !ensureReflection()) return false;
        try {
            return Boolean.TRUE.equals(isKnockedDownMethod.invoke(null, entity));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Triggers a Pixelgore live ragdoll knockdown ONLY if the entity already has Pixelgore's combat mode active.
     * Never forces combat-mode contagion onto entities outside Half-Sword combat.
     */
    public static boolean triggerCombatRagdollIfActive(LivingEntity entity, Vec3 pushDir) {
        if (entity == null || !entity.isAlive() || entity.level().isClientSide() || !ensureReflection()) {
            return false;
        }
        try {
            if (!Boolean.TRUE.equals(hasCombatTagMethod.invoke(null, entity))) {
                return false;
            }
            if (Boolean.TRUE.equals(isKnockedDownMethod.invoke(null, entity))) {
                return false;
            }
            Object state = stateOfMethod.invoke(null, entity);
            if (state == null) {
                return false;
            }
            knockdownEntityMethod.invoke(null, entity, state, null, pushDir);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Triggers a Pixelgore live ragdoll knockdown on the given entity if it is not already knocked down.
     */
    public static boolean triggerTripRagdoll(LivingEntity entity, Vec3 pushDir) {
        if (entity == null || !entity.isAlive() || entity.level().isClientSide() || !ensureReflection()) {
            return false;
        }
        try {
            if (Boolean.TRUE.equals(isKnockedDownMethod.invoke(null, entity))) {
                return false;
            }
            if (!Boolean.TRUE.equals(hasCombatTagMethod.invoke(null, entity))) {
                applyContagionMethod.invoke(null, entity);
            }
            Object state = stateOfMethod.invoke(null, entity);
            if (state == null) {
                return false;
            }
            knockdownEntityMethod.invoke(null, entity, state, null, pushDir);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Deals damage while overriding Pixelgore's ActiveStrike wound profile (SLASH, PIERCE, BLAST, CRUSH, etc.)
     * so non-weapon soul & whip attacks carve authentic directional voxel wounds and dismemberments.
     */
    public static boolean hurtWithVoxelStyle(
        LivingEntity target,
        DamageSource source,
        float damage,
        String woundStyleName,
        double swingAngleRad,
        float severMultiplier,
        float aimOffsetX,
        float aimOffsetY,
        boolean triggerRagdoll,
        Vec3 pushDir
    ) {
        if (target == null || source == null || damage <= 0.0F) {
            return false;
        }
        boolean strikeActive = false;
        if (ensureReflection() && woundStyleByNameMethod != null && activeStrikeCtor != null
            && setStrikeContextMethod != null && clearStrikeContextMethod != null) {
            try {
                Object woundStyle = woundStyleByNameMethod.invoke(null, woundStyleName);
                if (woundStyle != null) {
                    Object activeStrike = activeStrikeCtor.newInstance(
                        woundStyle, swingAngleRad, severMultiplier, aimOffsetX, aimOffsetY, Boolean.TRUE);
                    setStrikeContextMethod.invoke(null, activeStrike);
                    strikeActive = true;
                }
            } catch (Throwable ignored) {
                strikeActive = false;
            }
        }
        boolean hurt;
        try {
            hurt = target.hurt(source, damage);
        } finally {
            if (strikeActive) {
                try {
                    clearStrikeContextMethod.invoke(null);
                } catch (Throwable ignored) {}
            }
        }
        if (hurt && triggerRagdoll && target.isAlive() && pushDir != null) {
            triggerCombatRagdollIfActive(target, pushDir);
        }
        return hurt;
    }

    /**
     * Overload defaulting aim offsets to center-mass/randomized strike angle from direction vector.
     */
    public static boolean hurtWithVoxelStyle(
        LivingEntity target,
        DamageSource source,
        float damage,
        String woundStyleName,
        double swingAngleRad,
        float severMultiplier,
        boolean triggerRagdoll,
        Vec3 pushDir
    ) {
        return hurtWithVoxelStyle(
            target, source, damage, woundStyleName, swingAngleRad, severMultiplier, 0.0F, 0.1F, triggerRagdoll, pushDir
        );
    }

    public static boolean isDemonicBrainItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return ("pixelgore".equals(id.getNamespace()) && "demon_brain".equals(id.getPath()))
            || ("requiem".equals(id.getNamespace()) && "demonic_brain".equals(id.getPath()));
    }

    public static boolean isDemonicBrainBlock(BlockState state) {
        if (state == null) return false;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return ("pixelgore".equals(id.getNamespace()) && "demon_brain".equals(id.getPath()))
            || ("requiem".equals(id.getNamespace()) && "demonic_brain".equals(id.getPath()));
    }

    public static boolean isSurgeryForceps(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return "pixelgore".equals(id.getNamespace()) && "surgery_forceps".equals(id.getPath());
    }

    public static boolean isHauresFireBlock(BlockState state) {
        if (state == null) return false;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return "pixelgore".equals(id.getNamespace()) && "haures_fire".equals(id.getPath());
    }

    public static boolean isTintedGlassBlock(BlockState state) {
        if (state == null) return false;
        if (state.is(net.minecraft.world.level.block.Blocks.TINTED_GLASS)) return true;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id != null && id.getPath().contains("tinted") && id.getPath().contains("glass");
    }

    public static boolean isSulfurItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String path = id.getPath().toLowerCase(Locale.ROOT);
        return ("pixelgore".equals(id.getNamespace()) && "sulfur".equals(path))
            || ("requiem".equals(id.getNamespace()) && "sulfur_cube".equals(path))
            || path.contains("sulfur");
    }

    public static ItemStack createDemonicBrainFallbackStack() {
        Optional<Item> pgBrain = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("pixelgore", "demon_brain"));
        if (pgBrain.isPresent()) {
            return new ItemStack(pgBrain.get());
        }
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("requiem", "demonic_brain")));
    }

    public static void stampBrainMetadata(ItemStack stack, UUID sourceUuid, String sourceName, boolean fromLivePlayer, boolean fromMarbasSurgery) {
        if (stack == null || stack.isEmpty()) return;
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putBoolean(BRAIN_STAMPED, true);
            if (sourceUuid != null) {
                tag.putUUID(BRAIN_SOURCE_UUID, sourceUuid);
            }
            if (sourceName != null && !sourceName.isBlank()) {
                tag.putString(BRAIN_SOURCE_NAME, sourceName);
            }
            tag.putBoolean(BRAIN_FROM_LIVE, fromLivePlayer);
            tag.putBoolean(BRAIN_FROM_SURGERY, fromMarbasSurgery);
        });
    }

    public static BrainOrigin readBrainOrigin(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return new BrainOrigin(null, "", false, false);
        }
        CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        if (custom == null) {
            return new BrainOrigin(null, "", false, false);
        }
        CompoundTag tag = custom.copyTag();
        UUID uuid = null;
        if (tag.hasUUID(BRAIN_SOURCE_UUID)) {
            uuid = tag.getUUID(BRAIN_SOURCE_UUID);
        } else if (tag.contains(BRAIN_SOURCE_UUID)) {
            try {
                uuid = UUID.fromString(tag.getString(BRAIN_SOURCE_UUID));
            } catch (IllegalArgumentException ignored) {}
        }
        String name = tag.getString(BRAIN_SOURCE_NAME);
        boolean live = tag.getBoolean(BRAIN_FROM_LIVE);
        boolean surgery = tag.getBoolean(BRAIN_FROM_SURGERY);
        return new BrainOrigin(uuid, name, live, surgery);
    }

    private static void ensureSurgeryReflection() {
        if (surgeryReflectionInitialized) return;
        surgeryReflectionInitialized = true;
        if (!isLoaded()) return;
        try {
            remainsEntityClass = Class.forName("com.pixelg.gore.entity.RemainsEntity");
            remainsFlagsField = remainsEntityClass.getField("flags");
            remainsSourceUuidField = remainsEntityClass.getField("sourceUuid");
            remainsSourceNameField = remainsEntityClass.getField("sourceName");
            remainsOrganHealthField = remainsEntityClass.getField("organHealth");
        } catch (Throwable ignored) {}
        try {
            Class<?> surgeryClass = Class.forName("com.pixelg.gore.server.Surgery");
            surgeryIsRecoveringMethod = surgeryClass.getMethod("isRecovering", LivingEntity.class);
        } catch (Throwable ignored) {}
        try {
            Class<?> organHealthClass = Class.forName("com.pixelg.gore.server.OrganHealth");
            organHealthSetMethod = organHealthClass.getMethod("set", CompoundTag.class, String.class, int.class);
        } catch (Throwable ignored) {}
    }

    public static boolean isInMarbasSurgery(LivingEntity entity) {
        if (entity == null) return false;
        if (entity.getPersistentData().contains("PixelGoreSurgery")) {
            CompoundTag surg = entity.getPersistentData().getCompound("PixelGoreSurgery");
            if (surg.contains("Table") || surg.getBoolean("Open")) {
                return true;
            }
        }
        ensureSurgeryReflection();
        if (surgeryIsRecoveringMethod != null) {
            try {
                if (Boolean.TRUE.equals(surgeryIsRecoveringMethod.invoke(null, entity))) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private static boolean hasRequiemDemonStatus(Player player) {
        if (player == null) return false;
        try {
            if (RemnantComponent.get(player).getRemnantType().isDemon()) return true;
        } catch (Throwable ignored) {}
        for (String tag : player.getTags()) {
            if (tag.equalsIgnoreCase("Phenex") || tag.equalsIgnoreCase("Marbas")
                    || tag.equalsIgnoreCase("Haures") || tag.equalsIgnoreCase("Amon")
                    || tag.equalsIgnoreCase("Locki") || tag.equalsIgnoreCase("Parmenides")
                    || tag.equalsIgnoreCase("God")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBrainMissing(Entity entity) {
        if (entity == null) return false;
        if (entity instanceof LivingEntity living) {
            CompoundTag organs = living.getPersistentData().getCompound("PixelGoreOrgans");
            return organs.getInt("brain") >= MISSING_ORGAN_SEVERITY;
        }
        ensureSurgeryReflection();
        if (remainsEntityClass != null && remainsEntityClass.isInstance(entity) && remainsOrganHealthField != null) {
            try {
                Object tagObj = remainsOrganHealthField.get(entity);
                if (tagObj instanceof CompoundTag organs) {
                    return organs.getInt("brain") >= MISSING_ORGAN_SEVERITY;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    /**
     * Records a pending PixelGore surgery brain extraction snapshot whenever Marbas uses forceps
     * near a live player or player remains on an operating table.
     */
    public static void onSurgeryForcepsUse(ServerPlayer surgeon, Entity directTarget, BlockPos pos) {
        if (surgeon == null || !(surgeon.level() instanceof ServerLevel level)) return;
        if (!isLoaded() || !isSurgeryForceps(surgeon.getMainHandItem()) && !isSurgeryForceps(surgeon.getOffhandItem())) {
            return;
        }
        ensureSurgeryReflection();
        long now = level.getServer().getTickCount();
        BlockPos anchor = directTarget != null ? directTarget.blockPosition() : pos;
        AABB search = new AABB(anchor).inflate(5.0D);

        if (directTarget instanceof ServerPlayer targetPlayer && !isBrainMissing(targetPlayer)) {
            PENDING_CAPTURES.add(new PendingBrainCapture(
                surgeon.getUUID(), level.dimension().location(), anchor,
                targetPlayer.getUUID(), targetPlayer.getGameProfile().getName(),
                false, targetPlayer.getId(),
                true, isInMarbasSurgery(targetPlayer) || surgeon.getTags().stream().anyMatch("MARBAS"::equalsIgnoreCase),
                hasRequiemDemonStatus(targetPlayer), now + 6L
            ));
        }
        for (ServerPlayer nearbyPlayer : level.getEntitiesOfClass(ServerPlayer.class, search)) {
            if (nearbyPlayer == directTarget || isBrainMissing(nearbyPlayer)) continue;
            if (isInMarbasSurgery(nearbyPlayer)) {
                PENDING_CAPTURES.add(new PendingBrainCapture(
                    surgeon.getUUID(), level.dimension().location(), anchor,
                    nearbyPlayer.getUUID(), nearbyPlayer.getGameProfile().getName(),
                    false, nearbyPlayer.getId(),
                    true, true, hasRequiemDemonStatus(nearbyPlayer), now + 6L
                ));
            }
        }
        if (remainsEntityClass != null) {
            for (Entity entity : level.getEntities(surgeon, search)) {
                if (!remainsEntityClass.isInstance(entity) || isBrainMissing(entity)) continue;
                try {
                    int flags = remainsFlagsField != null ? remainsFlagsField.getInt(entity) : 0;
                    if ((flags & REMAINS_FLAG_PLAYER) == 0) continue;
                    UUID sourceUuid = remainsSourceUuidField != null ? (UUID) remainsSourceUuidField.get(entity) : null;
                    String sourceName = remainsSourceNameField != null ? (String) remainsSourceNameField.get(entity) : "";
                    if (sourceUuid == null || (sourceUuid.getMostSignificantBits() == 0L && sourceUuid.getLeastSignificantBits() == 0L)) continue;
                    boolean inSurgery = entity.getPersistentData().contains("PixelGoreSurgery")
                        && (entity.getPersistentData().getCompound("PixelGoreSurgery").contains("Table")
                            || entity.getPersistentData().getCompound("PixelGoreSurgery").getBoolean("Open"));
                    ServerPlayer onlineSource = level.getServer().getPlayerList().getPlayer(sourceUuid);
                    boolean liveInRescue = onlineSource != null && isInMarbasSurgery(onlineSource);
                    if (inSurgery || liveInRescue) {
                        PENDING_CAPTURES.add(new PendingBrainCapture(
                            surgeon.getUUID(), level.dimension().location(), anchor,
                            sourceUuid, sourceName == null ? "Player" : sourceName,
                            true, entity.getId(),
                            liveInRescue, true, onlineSource != null && hasRequiemDemonStatus(onlineSource), now + 6L
                        ));
                    }
                } catch (Throwable ignored) {}
            }
        }
    }

    public static void tickPendingSurgeryCaptures(MinecraftServer server) {
        if (server == null || PENDING_CAPTURES.isEmpty()) return;
        long now = server.getTickCount();
        Iterator<PendingBrainCapture> it = PENDING_CAPTURES.iterator();
        while (it.hasNext()) {
            PendingBrainCapture cap = it.next();
            if (now > cap.expiresAtTick()) {
                it.remove();
                continue;
            }
            ServerPlayer surgeon = server.getPlayerList().getPlayer(cap.surgeonUuid());
            if (surgeon == null || !(surgeon.level() instanceof ServerLevel level)) {
                it.remove();
                continue;
            }
            Entity target = level.getEntity(cap.targetEntityId());
            boolean brainNowMissing = isBrainMissing(target);
            if (!brainNowMissing && cap.patientUuid() != null) {
                ServerPlayer rescued = server.getPlayerList().getPlayer(cap.patientUuid());
                if (rescued != null && isBrainMissing(rescued)) {
                    brainNowMissing = true;
                }
            }
            if (!brainNowMissing) continue;

            boolean stampedAny = stampUnstampedBrainsInReach(surgeon, level, cap);
            if (stampedAny) {
                it.remove();
            }
        }
    }

    private static boolean stampUnstampedBrainsInReach(ServerPlayer surgeon, ServerLevel level, PendingBrainCapture cap) {
        boolean stamped = false;
        for (int i = 0; i < surgeon.getInventory().items.size(); i++) {
            ItemStack stack = surgeon.getInventory().items.get(i);
            if (isUnstampedDemonBrain(stack)) {
                stampBrainMetadata(stack, cap.patientUuid(), cap.patientName(), cap.fromLivePlayer(), cap.fromMarbasSurgery());
                stamped = true;
            } else if (cap.requiemDemonic() && isUnstampedPixelgoreBrainGraft(stack)) {
                ItemStack upgraded = createDemonicBrainFallbackStack();
                upgraded.setCount(stack.getCount());
                stampBrainMetadata(upgraded, cap.patientUuid(), cap.patientName(), cap.fromLivePlayer(), cap.fromMarbasSurgery());
                surgeon.getInventory().items.set(i, upgraded);
                stamped = true;
            }
        }
        AABB dropBox = new AABB(cap.center()).inflate(4.0D);
        for (ItemEntity itemEntity : level.getEntitiesOfClass(ItemEntity.class, dropBox)) {
            ItemStack stack = itemEntity.getItem();
            if (isUnstampedDemonBrain(stack)) {
                stampBrainMetadata(stack, cap.patientUuid(), cap.patientName(), cap.fromLivePlayer(), cap.fromMarbasSurgery());
                itemEntity.setItem(stack);
                stamped = true;
            } else if (cap.requiemDemonic() && isUnstampedPixelgoreBrainGraft(stack)) {
                ItemStack upgraded = createDemonicBrainFallbackStack();
                upgraded.setCount(stack.getCount());
                stampBrainMetadata(upgraded, cap.patientUuid(), cap.patientName(), cap.fromLivePlayer(), cap.fromMarbasSurgery());
                itemEntity.setItem(upgraded);
                stamped = true;
            }
        }
        return stamped;
    }

    private static boolean isUnstampedDemonBrain(ItemStack stack) {
        if (!isDemonicBrainItem(stack)) return false;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null || !data.copyTag().getBoolean(BRAIN_STAMPED);
    }

    private static boolean isUnstampedPixelgoreBrainGraft(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return false;
        CompoundTag tag = data.copyTag();
        return !tag.getBoolean(BRAIN_STAMPED) && "brain".equals(tag.getString("pixelgore_graft"));
    }

    /** Restores a trapped player's PixelGore brain/surgery state when they escape the Soul Reactor back to human form. */
    public static void restoreBrainAfterRelease(ServerPlayer player) {
        if (player == null) return;
        ensureSurgeryReflection();
        CompoundTag persistent = player.getPersistentData();
        if (persistent.contains("PixelGoreOrgans")) {
            CompoundTag organs = persistent.getCompound("PixelGoreOrgans");
            if (organs.getInt("brain") >= MISSING_ORGAN_SEVERITY) {
                if (organHealthSetMethod != null) {
                    try {
                        organHealthSetMethod.invoke(null, organs, "brain", 0);
                    } catch (Throwable t) {
                        organs.remove("brain");
                    }
                } else {
                    organs.remove("brain");
                }
                persistent.put("PixelGoreOrgans", organs);
            }
        }
        if (persistent.contains("PixelGoreSurgery")) {
            persistent.remove("PixelGoreSurgery");
        }
        if (isLoaded()) {
            BuiltInRegistries.MOB_EFFECT.getHolder(ResourceLocation.fromNamespaceAndPath("pixelgore", "surgery_recovery"))
                .ifPresent(player::removeEffect);
        }
    }

    // =========================================================================
    // Goetic Ranks (Duke / Prince) & Haures 10-Flame Compatibility Bridges
    // =========================================================================

    private static boolean hauresFlameReflectionInitialized;
    private static Class<?> reducingAgentClass;
    private static Method reducingAgentByIdMethod;
    private static Method flameTagEntityMethod;
    private static Method flameRecordPlacedFireMethod;
    private static Method flameSpawnParticlesMethod;
    private static Method flameGetActiveAgentMethod;
    private static Method goeticGetRankMethod;
    private static Method goeticRankIdMethod;

    private static void ensureHauresAndGoeticReflection() {
        if (hauresFlameReflectionInitialized) return;
        hauresFlameReflectionInitialized = true;
        if (!isLoaded()) return;
        try {
            reducingAgentClass = Class.forName("com.pixelg.gore.haures.ReducingAgent");
            reducingAgentByIdMethod = reducingAgentClass.getMethod("byId", String.class);
            Class<?> flameMgr = Class.forName("com.pixelg.gore.haures.HauresFlameManager");
            flameTagEntityMethod = flameMgr.getMethod(
                "tagEntity", LivingEntity.class, reducingAgentClass, UUID.class, int.class);
            flameRecordPlacedFireMethod = flameMgr.getMethod(
                "recordPlacedFire", net.minecraft.world.level.Level.class, BlockPos.class, UUID.class, reducingAgentClass);
            flameSpawnParticlesMethod = flameMgr.getMethod(
                "spawnFlameParticles", ServerLevel.class, Vec3.class, reducingAgentClass, int.class, double.class);
            flameGetActiveAgentMethod = flameMgr.getMethod("getActiveAgent", Player.class);
        } catch (Throwable ignored) {}
        try {
            Class<?> originsClass = Class.forName("com.pixelg.gore.goetic.GoeticOriginsSystem");
            Class<?> rankClass = Class.forName("com.pixelg.gore.goetic.GoeticRank");
            goeticGetRankMethod = originsClass.getMethod("getRank", Player.class);
            goeticRankIdMethod = rankClass.getMethod("id");
        } catch (Throwable ignored) {}
    }

    /**
     * Reads the player's Goetic Rank ID from PixelGore ("duke", "prince", "king", etc.)
     * or from persistent NBT / scoreboard tags. Returns "none" when unset.
     */
    public static String getGoeticRankId(Player player) {
        if (player == null) return "none";
        ensureHauresAndGoeticReflection();
        if (goeticGetRankMethod != null && goeticRankIdMethod != null) {
            try {
                Object rankObj = goeticGetRankMethod.invoke(null, player);
                if (rankObj != null) {
                    String id = (String) goeticRankIdMethod.invoke(rankObj);
                    if (id != null && !id.isBlank() && !"none".equalsIgnoreCase(id)) {
                        return id.toLowerCase(Locale.ROOT);
                    }
                }
            } catch (Throwable ignored) {}
        }
        String nbtRank = player.getPersistentData().getString("pixelgore.goetic_rank");
        if (nbtRank != null && !nbtRank.isBlank()) {
            String clean = nbtRank.trim().toLowerCase(Locale.ROOT);
            if ("duque".equals(clean)) return "duke";
            if ("principe".equals(clean) || "príncipe".equals(clean)) return "prince";
            if (!"none".equals(clean)) return clean;
        }
        for (String tag : player.getTags()) {
            String t = tag.trim().toLowerCase(Locale.ROOT);
            if ("duke".equals(t) || "duque".equals(t) || "haures_duke".equals(t)) return "duke";
            if ("prince".equals(t) || "principe".equals(t) || "príncipe".equals(t) || "haures_prince".equals(t)) return "prince";
            if ("king".equals(t) || "rei".equals(t)) return "king";
            if ("marquis".equals(t) || "marques".equals(t) || "marquês".equals(t)) return "marquis";
            if ("count".equals(t) || "conde".equals(t)) return "count";
            if ("president".equals(t) || "presidente".equals(t)) return "president";
            if ("knight".equals(t) || "cavaleiro".equals(t)) return "knight";
        }
        return "none";
    }

    /**
     * Checks whether a Haures player holds the requested Goetic Rank ("duke" or "prince").
     * When PixelGore is installed (or an explicit rank is set on the player), strictly enforces
     * that rank. When running standalone Requiem with no Goetic rank assigned, allows Haures to
     * use their abilities directly while still respecting explicit rank tags if set.
     */
    public static boolean hasHauresRankAuthority(Player player, String requiredRankId) {
        if (player == null) return false;
        if (player instanceof ServerPlayer sp
                && !ladysnake.requiem.common.limiter.AbilityLimiters.settings(sp).isRequireGoeticRankForHaures()) {
            return true;
        }
        String current = getGoeticRankId(player);
        if (requiredRankId.equalsIgnoreCase(current)) {
            return true;
        }
        if (!"none".equals(current)) {
            return false;
        }
        return !isLoaded();
    }

    public static ladysnake.requiem.common.locki.HauresFlameType getActiveHauresFlame(Player player) {
        if (player == null) return null;
        ensureHauresAndGoeticReflection();
        if (flameGetActiveAgentMethod != null) {
            try {
                Object agentObj = flameGetActiveAgentMethod.invoke(null, player);
                if (agentObj instanceof Enum<?> e) {
                    return ladysnake.requiem.common.locki.HauresFlameType.byInput(e.name());
                }
            } catch (Throwable ignored) {}
        }
        String saved = player.getPersistentData().getString("haures_flame_agent");
        return ladysnake.requiem.common.locki.HauresFlameType.byInput(saved);
    }

    /**
     * Applies PixelGore's authentic chemical Haures flame affliction to a living entity,
     * falling back to colored flame & chemical status effects when PixelGore is absent.
     */
    public static void applyHauresFlame(
        LivingEntity target,
        ladysnake.requiem.common.locki.HauresFlameType flame,
        UUID casterUuid,
        int durationTicks
    ) {
        if (target == null || !target.isAlive() || target.level().isClientSide()) return;
        ladysnake.requiem.common.locki.HauresFlameType eff =
            flame != null ? flame : ladysnake.requiem.common.locki.HauresFlameType.CARMINE;
        ensureHauresAndGoeticReflection();
        boolean appliedPixelgore = false;
        if (reducingAgentByIdMethod != null && flameTagEntityMethod != null) {
            try {
                Object agent = reducingAgentByIdMethod.invoke(null, eff.id());
                if (agent != null) {
                    flameTagEntityMethod.invoke(null, target, agent, casterUuid, durationTicks);
                    appliedPixelgore = true;
                }
            } catch (Throwable ignored) {}
        }
        target.igniteForSeconds(Math.max(2.0F, durationTicks / 20.0F));
        if (!appliedPixelgore) {
            // Standalone fallback replicating each Haures reducing agent's signature chemical effect
            switch (eff) {
                case YELLOW -> target.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.BLINDNESS, Math.min(durationTicks, 80), 0));
                case ORANGE -> target.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, Math.min(durationTicks, 100), 1));
                case GREEN -> target.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.POISON, Math.min(durationTicks, 100), 0));
                case PURPLE -> target.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.LEVITATION, 30, 0));
                case VIOLET -> target.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.GLOWING, durationTicks, 0));
                case BLACK -> target.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.WITHER, Math.min(durationTicks, 100), 1));
                default -> {}
            }
        }
        if (target.level() instanceof ServerLevel serverLevel) {
            spawnHauresFlameParticles(serverLevel, target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D), eff, 16, 0.35D);
        }
    }

    /**
     * Spawns PixelGore's customized Haures flame particles when loaded, plus colored ember dust.
     */
    public static void spawnHauresFlameParticles(
        ServerLevel level,
        Vec3 pos,
        ladysnake.requiem.common.locki.HauresFlameType flame,
        int count,
        double spread
    ) {
        if (level == null || pos == null) return;
        ladysnake.requiem.common.locki.HauresFlameType eff =
            flame != null ? flame : ladysnake.requiem.common.locki.HauresFlameType.CARMINE;
        ensureHauresAndGoeticReflection();
        if (reducingAgentByIdMethod != null && flameSpawnParticlesMethod != null) {
            try {
                Object agent = reducingAgentByIdMethod.invoke(null, eff.id());
                if (agent != null) {
                    flameSpawnParticlesMethod.invoke(null, level, pos, agent, count, spread);
                    return;
                }
            } catch (Throwable ignored) {}
        }
        level.sendParticles(
            new net.minecraft.core.particles.DustParticleOptions(
                new org.joml.Vector3f(eff.redF(), eff.greenF(), eff.blueF()), 1.25F),
            pos.x, pos.y, pos.z, count, spread, spread, spread, 0.03D
        );
        level.sendParticles(
            eff == ladysnake.requiem.common.locki.HauresFlameType.BLUE
                || eff == ladysnake.requiem.common.locki.HauresFlameType.VIOLET
                ? net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME
                : net.minecraft.core.particles.ParticleTypes.FLAME,
            pos.x, pos.y, pos.z, Math.max(2, count / 2), spread * 0.7D, spread * 0.7D, spread * 0.7D, 0.02D
        );
    }

    /**
     * Places a {@code pixelgore:haures_fire} block with the exact {@code ReducingAgent} blockstate
     * property when PixelGore is loaded, or vanilla fire otherwise.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static boolean placeHauresFire(
        ServerLevel level,
        BlockPos pos,
        ladysnake.requiem.common.locki.HauresFlameType flame,
        UUID casterUuid
    ) {
        if (level == null || pos == null) return false;
        if (!level.getBlockState(pos).isAir() && !level.getBlockState(pos).canBeReplaced()) return false;
        if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)) return false;

        ladysnake.requiem.common.locki.HauresFlameType eff =
            flame != null ? flame : ladysnake.requiem.common.locki.HauresFlameType.CARMINE;
        ensureHauresAndGoeticReflection();
        Optional<net.minecraft.world.level.block.Block> pgFireOpt =
            BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(MOD_ID, "haures_fire"));
        if (pgFireOpt.isPresent() && reducingAgentByIdMethod != null) {
            try {
                Object agent = reducingAgentByIdMethod.invoke(null, eff.id());
                BlockState state = pgFireOpt.get().defaultBlockState();
                if (agent instanceof Comparable comp) {
                    for (net.minecraft.world.level.block.state.properties.Property prop : state.getProperties()) {
                        if ("agent".equals(prop.getName()) && prop.getValueClass().isInstance(agent)) {
                            state = state.setValue(prop, comp);
                            break;
                        }
                    }
                }
                level.setBlock(pos, state, 11);
                if (flameRecordPlacedFireMethod != null && agent != null) {
                    flameRecordPlacedFireMethod.invoke(null, level, pos, casterUuid, agent);
                }
                return true;
            } catch (Throwable ignored) {}
        }
        level.setBlock(pos, net.minecraft.world.level.block.Blocks.FIRE.defaultBlockState(), 3);
        return true;
    }

    /**
     * Reads the active {@link ladysnake.requiem.common.locki.HauresFlameType} from a placed
     * {@code pixelgore:haures_fire} blockstate (via its {@code agent} enum property).
     */
    public static Optional<ladysnake.requiem.common.locki.HauresFlameType> readHauresFireType(BlockState state) {
        if (!isHauresFireBlock(state)) return Optional.empty();
        for (net.minecraft.world.level.block.state.properties.Property<?> prop : state.getProperties()) {
            if ("agent".equals(prop.getName())) {
                Object val = state.getValue(prop);
                String name = (val instanceof net.minecraft.util.StringRepresentable sr)
                    ? sr.getSerializedName()
                    : String.valueOf(val);
                ladysnake.requiem.common.locki.HauresFlameType parsed =
                    ladysnake.requiem.common.locki.HauresFlameType.byInput(name);
                return Optional.of(parsed != null ? parsed : ladysnake.requiem.common.locki.HauresFlameType.YELLOW);
            }
        }
        return Optional.of(ladysnake.requiem.common.locki.HauresFlameType.YELLOW);
    }
}
