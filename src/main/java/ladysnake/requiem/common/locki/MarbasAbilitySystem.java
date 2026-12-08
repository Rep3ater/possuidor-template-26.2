package ladysnake.requiem.common.locki;

import ladysnake.requiem.common.limiter.AbilityLimiters;
import ladysnake.requiem.common.limiter.LimitedAbility;

import ladysnake.requiem.common.item.RequiemItems;
import ladysnake.requiem.common.entity.RequiemEntities;
import ladysnake.requiem.common.entity.HomunculusEntity;
import ladysnake.requiem.common.entity.ImmortalHomunculusEntity;
import ladysnake.requiem.common.network.RequiemNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.Locale;

/** Marbas' embryo, homunculus brain, cauldron rituals, and immortal transmutation. */
public final class MarbasAbilitySystem {
    public static final String TAG = "MARBAS";
    public static final String HOMUNCULUS = "requiem:homunculus";
    public static final String BRAIN = "requiem:homunculus_brain";
    private static final String TRANSFERRED_BRAIN = "requiem:homunculus_souled";
    private static final String ATTACK_COOLDOWN_UNTIL = "requiem:homunculus_attack_cooldown_until";
    private static final String SAY_COOLDOWN_UNTIL = "requiem:homunculus_say_cooldown_until";
    private static final String STORED_ENTITY_NBT = "requiem:homunculus_full_entity_nbt";
    private static final String STORED_ENTITY_TYPE = "requiem:homunculus_body_type";
    public static final String BORN_AT = "requiem:homunculus_born_at";
    public static final String HOME = "requiem:homunculus_home";
    public static final String OWNER = "requiem:homunculus_owner";
    public static final String BERSERK = "requiem:suffering_berserk";
    private static final String NODE = "requiem:homunculus_node";
    private static final String NODE_DEADLINE = "requiem:homunculus_node_deadline";
    private static final String TARGET_ID = "requiem:homunculus_target_id";
    private static final String STUN_UNTIL = "requiem:homunculus_stun_until";
    private static final String TRAITS = "requiem:homunculus_traits";
    private static final String EMBRYO_MARKER = "requiem:homunculus_embryo_marker";
    private static final String EMBRYO_STARTED_AT = "requiem:homunculus_embryo_started_at";
    private static final String EMBRYO_CLOCK_DAY_TIME = "requiem:homunculus_embryo_uses_day_time";
    public static final String WHIP_FRENZY_UNTIL = "requiem:whip_frenzy_until";
    private static final long EMBRYO_GESTATION_TICKS = 3L * 24_000L;

    private MarbasAbilitySystem() {}

    private static String stringOr(CompoundTag tag, String key, String fallback) {
        String value = tag.getString(key);
        return value.isEmpty() ? fallback : value;
    }

    private static boolean booleanOr(CompoundTag tag, String key, boolean fallback) {
        return tag.contains(key) ? tag.getBoolean(key) : fallback;
    }

    public static int getBrainDamage(Player player) {
        return player != null && player.getPersistentData().contains("requiem:marbas_brain_damage")
            ? Math.max(0, player.getPersistentData().getInt("requiem:marbas_brain_damage")) : 0;
    }

    public static int addBrainDamage(ServerPlayer player, int amount) {
        int damage = Math.min(50, getBrainDamage(player) + amount);
        player.getPersistentData().putInt("requiem:marbas_brain_damage", damage);
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
            ladysnake.requiem.common.entity.effect.RequiemStatusEffects.BRAIN_DAMAGE,
            net.minecraft.world.effect.MobEffectInstance.INFINITE_DURATION,
            damage - 1, false, false, true));
        return damage;
    }
    private static final java.util.Map<ServerPlayer, Boolean> SYNCED_MARBAS = new java.util.WeakHashMap<>();
    private static volatile boolean clientMarbas;

    public static void setClientMarbas(boolean active) {
        clientMarbas = active;
    }

    public static boolean isMarbas(Player player) {
        if (player == null) return false;
        if (player.level().isClientSide()) return clientMarbas;
        if (!(player instanceof ServerPlayer serverPlayer)
                || !AbilityLimiters.allows(serverPlayer, LimitedAbility.MARBAS_HOMUNCULI)) return false;
        for (String tag : player.getTags()) {
            if ("MARBAS".equalsIgnoreCase(tag)) return true;
        }
        return false;
    }

    public static void onChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        if (!isMarbas(player)) return;
        String phrase = event.getRawText().trim().toLowerCase(Locale.ROOT);
        if (!phrase.equals("embryo") && !phrase.equals("fetus")) return;
        event.setCanceled(true);
        ItemStack head = findNamedPlayerHead(player);
        if (head.isEmpty()) {
            player.sendSystemMessage(Component.literal("Hold a player head named `Embryo` or `Fetus`, then say that word again."));
            return;
        }
        if (!player.getAbilities().instabuild) head.shrink(1);
        ItemStack embryo = new ItemStack(RequiemItems.EMBRYO);
        embryo.set(DataComponents.CUSTOM_NAME, Component.literal(phrase.equals("fetus") ? "Fetus" : "Embryo"));
        CustomData.update(DataComponents.CUSTOM_DATA, embryo, tag -> {
            tag.putString(BRAIN, "return home");
            tag.putString(OWNER, player.getUUID().toString());
            tag.putString("requiem:donor_head_name", "Embryo");
        });
        if (!player.getInventory().add(embryo)) player.drop(embryo, false);
        addBrainDamage(player, 1);
        player.sendSystemMessage(Component.literal("A named Embryo has been prepared. Place it in a water-filled cauldron to grow a homunculus."));
    }

    private static ItemStack findNamedPlayerHead(Player player) {
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.is(Items.PLAYER_HEAD)) continue;
            String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
            if (name.contains("embryo") || name.contains("fetus")) return stack;
        }
        return ItemStack.EMPTY;
    }

    /**
     * Re-place a harvested homunculus on the clicked block face. The item snapshot is consumed
     * only after the entity has been successfully restored and added to the world.
     */
    public static boolean tryPlaceStoredHomunculus(ServerPlayer player, ItemStack stack, BlockPos placementPos) {
        if (!isMarbas(player) || !(player.level() instanceof ServerLevel level)
                || !stack.is(RequiemItems.HOMUNCULUS)) {
            return false;
        }

        CompoundTag itemData = readItemData(stack);
        CompoundTag savedEntity = (itemData.contains(STORED_ENTITY_NBT) ? itemData.getCompound(STORED_ENTITY_NBT) : null);
        if (savedEntity == null) return false;

        Entity created = RequiemEntities.HOMUNCULUS.create(level);
        if (!(created instanceof Mob restored)) {
            player.sendSystemMessage(Component.literal("The stored homunculus body could not be reconstructed."));
            return true;
        }

        try {
            restored.load(savedEntity.copy());
        } catch (RuntimeException invalidSnapshot) {
            player.sendSystemMessage(Component.literal("The stored homunculus data could not be read. The item was not consumed."));
            return true;
        }

        restored.setPos(placementPos.getX() + 0.5D, placementPos.getY(), placementPos.getZ() + 0.5D);
        restored.setPersistenceRequired();
        if (!level.noCollision(restored)) {
            player.sendSystemMessage(Component.literal("There is not enough room to place the homunculus. The item was not consumed."));
            return true;
        }
        if (!level.addFreshEntity(restored)) {
            player.sendSystemMessage(Component.literal("The homunculus could not be placed. The item was not consumed."));
            return true;
        }

        if (!player.getAbilities().instabuild) stack.shrink(1);
        playSoulTransferEffect(level, restored, true);
        player.sendSystemMessage(Component.literal("The homunculus has been placed with its previous body data and brain progress intact."));
        return true;
    }

    /** Called from the right-click-block event before ordinary incorporeal restrictions. */
    public static boolean onUseBlock(ServerPlayer player, ItemStack stack, BlockPos pos, boolean shift) {
        if (!isMarbas(player) || !(player.level() instanceof ServerLevel level)) return false;
        BlockState clicked = level.getBlockState(pos);
        if (!clicked.is(Blocks.WATER_CAULDRON)) return false;

        if (stack.is(RequiemItems.EMBRYO)) {
            if (findEmbryoMarker(level, pos) != null) {
                player.sendSystemMessage(Component.literal("This cauldron already contains an embryo."));
                return true;
            }
            ItemStack embryoStack = stack.copy();
            embryoStack.setCount(1);
            ItemEntity marker = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.25, pos.getZ() + 0.5, embryoStack);
            marker.setNoGravity(true);
            marker.setDeltaMovement(Vec3.ZERO);
            marker.setPickUpDelay(32767);
            marker.setUnlimitedLifetime();
            marker.getPersistentData().putBoolean(EMBRYO_MARKER, true);
            // Day time advances when players sleep, unlike gameTime (which counts server ticks).
            marker.getPersistentData().putLong(EMBRYO_STARTED_AT, level.getDayTime());
            marker.getPersistentData().putBoolean(EMBRYO_CLOCK_DAY_TIME, true);
            marker.getPersistentData().putString(OWNER, (readItemData(stack).getString(OWNER).isEmpty() ? player.getUUID().toString() : readItemData(stack).getString(OWNER)));
            if (!level.addFreshEntity(marker)) {
                player.sendSystemMessage(Component.literal("The embryo could not be placed in the cauldron."));
                return true;
            }
            if (!player.getAbilities().instabuild) stack.shrink(1);
            player.sendSystemMessage(Component.literal("The embryo is incubating in the water cauldron. It needs three in-game days before sulfur can complete the homunculus."));
            return true;
        }

        // A harvested homunculus carries a full entity snapshot. Restore it before checking the
        // head-fusion recipes so simply placing it back preserves health, attributes, inventory,
        // custom name, brain program/progress, traits, owner, home, and other persistent NBT.
        if (stack.is(RequiemItems.HOMUNCULUS)) {
            CompoundTag itemData = readItemData(stack);
            CompoundTag savedEntity = (itemData.contains(STORED_ENTITY_NBT) ? itemData.getCompound(STORED_ENTITY_NBT) : null);
            if (savedEntity != null) {
                Entity created = RequiemEntities.HOMUNCULUS.create(level);
                if (!(created instanceof Mob restored)) {
                    player.sendSystemMessage(Component.literal("The stored homunculus body could not be reconstructed."));
                    return true;
                }
                try {
                    restored.load(savedEntity.copy());
                } catch (RuntimeException invalidSnapshot) {
                    player.sendSystemMessage(Component.literal("The stored homunculus data could not be read. The item was not consumed."));
                    return true;
                }
                restored.setPos(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
                restored.setPersistenceRequired();
                if (!level.addFreshEntity(restored)) {
                    player.sendSystemMessage(Component.literal("The homunculus could not be placed. The item was not consumed."));
                    return true;
                }
                if (!player.getAbilities().instabuild) stack.shrink(1);
                level.setBlock(pos, Blocks.CAULDRON.defaultBlockState(), 3);
                playSoulTransferEffect(level, restored, true);
                player.sendSystemMessage(Component.literal("The homunculus has been reconstituted with its previous body data and brain progress intact."));
                return true;
            }
        }

        if (stack.is(RequiemItems.HOMUNCULUS) && player.getOffhandItem().is(RequiemItems.SUFFERING_HEAD)) {
            Mob mob = growHomunculus(level, pos, player, "", "suffering");
            if (mob != null) mob.getPersistentData().putBoolean(BERSERK, true);
            addBrainDamage(player, 2);
            if (!player.getAbilities().instabuild) { stack.shrink(1); player.getOffhandItem().shrink(1); }
            level.setBlock(pos, Blocks.CAULDRON.defaultBlockState(), 3);
            player.sendSystemMessage(Component.literal("The Suffering Head fuses with the homunculus. It is immortal, unstable, and will ignore its programmed brain."));
            return true;
        }

        if (stack.is(RequiemItems.HOMUNCULUS) && isMobHead(player.getOffhandItem())) {
            String headName = player.getOffhandItem().getHoverName().getString();
            String traits = traitsForHead(player.getOffhandItem());
            String program = (readItemData(stack).getString(BRAIN).isEmpty() ? "return home" : readItemData(stack).getString(BRAIN));
            Mob mob = growHomunculus(level, pos, player, program, traits);
            if (mob != null) mob.getPersistentData().putString(TRAITS, traits);
            addBrainDamage(player, 1);
            if (!player.getAbilities().instabuild) { stack.shrink(1); player.getOffhandItem().shrink(1); }
            level.setBlock(pos, Blocks.CAULDRON.defaultBlockState(), 3);
            player.sendSystemMessage(Component.literal("The homunculus inherits traits from " + headName + "."));
            return true;
        }

        if (isSulfurIngredient(stack)) {
            ItemEntity embryoMarker = findEmbryoMarker(level, pos);
            if (embryoMarker != null) {
                CompoundTag incubationData = embryoMarker.getPersistentData();
                if (!booleanOr(incubationData, EMBRYO_CLOCK_DAY_TIME, false)) {
                    // Migrate embryos created by the prior build, which measured only server ticks
                    // and therefore ignored most of the day skipped when players slept.
                    long legacyStarted = (incubationData.contains(EMBRYO_STARTED_AT) ? incubationData.getLong(EMBRYO_STARTED_AT) : level.getGameTime());
                    long legacyElapsed = Math.max(0L, level.getGameTime() - legacyStarted);
                    incubationData.putLong(EMBRYO_STARTED_AT, level.getDayTime() - legacyElapsed);
                    incubationData.putBoolean(EMBRYO_CLOCK_DAY_TIME, true);
                }
                long started = (incubationData.contains(EMBRYO_STARTED_AT) ? incubationData.getLong(EMBRYO_STARTED_AT) : level.getDayTime());
                long elapsed = Math.max(0L, level.getDayTime() - started);
                if (elapsed < EMBRYO_GESTATION_TICKS) {
                    long remainingDays = (EMBRYO_GESTATION_TICKS - elapsed + 23_999L) / 24_000L;
                    player.sendSystemMessage(Component.literal("The embryo is still developing. Wait " + remainingDays + " more in-game day(s) before adding sulfur."));
                    return true;
                }
                ItemStack embryoStack = embryoMarker.getItem();
                CompoundTag embryoData = readItemData(embryoStack);
                Mob homunculus = growHomunculus(level, pos, player,
                    stringOr(embryoData, BRAIN, "return home"),
                    stringOr(embryoData, TRAITS, ""));
                if (homunculus == null) {
                    player.sendSystemMessage(Component.literal("The homunculus could not be formed; the embryo remains intact."));
                    return true;
                }
                String originalOwner = (embryoMarker.getPersistentData().getString(OWNER).isEmpty() ? player.getUUID().toString() : embryoMarker.getPersistentData().getString(OWNER));
                homunculus.getPersistentData().putString(OWNER, originalOwner);
                embryoMarker.discard();
                consumeSulfurIngredient(player, stack);
                level.setBlock(pos, Blocks.CAULDRON.defaultBlockState(), 3);
                player.sendSystemMessage(Component.literal("Sulfur completes the incubation. The homunculus awakens."));
                // Successful incubation opens the program editor immediately.
                RequiemNetworking.sendHomunculusBrainOpen(player, homunculus.getId(),
                    (homunculus.getPersistentData().getString(BRAIN).isEmpty() ? "return home" : homunculus.getPersistentData().getString(BRAIN)));
                return true;
            }

            Mob homunculus = level.getEntitiesOfClass(Mob.class, new AABB(pos).inflate(5.0),
                    mob -> hasProgrammableBrain(mob) && !(mob instanceof ImmortalHomunculusEntity))
                .stream().findFirst().orElse(null);
            if (homunculus == null) {
                player.sendSystemMessage(Component.literal("No programmable brain is nearby. Incubate an Embryo in water, or use sulfur on a homunculus / body carrying a transferred brain to edit its commands."));
                return true;
            }
            String program = (homunculus.getPersistentData().getString(BRAIN).isEmpty() ? "return home" : homunculus.getPersistentData().getString(BRAIN));
            consumeSulfurIngredient(player, stack);
            RequiemNetworking.sendHomunculusBrainOpen(player, homunculus.getId(), program);
            return true;
        }
        return false;
    }

    private static CompoundTag readItemData(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    /** Sulfur-named buckets are ingredients and must not fall through to vanilla placement. */
    public static boolean isSulfurBucket(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().toLowerCase(Locale.ROOT);
        return path.contains("sulfur") && path.endsWith("_bucket");
    }

    private static boolean isSulfurIngredient(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().toLowerCase(Locale.ROOT);
        return path.contains("sulfur") || isSulfurBucket(stack);
    }

    /**
     * Sulfur cube buckets behave like a container: on a successful ritual the sulfur is consumed
     * and an empty vanilla bucket is returned. On an incubation-time error nothing is consumed.
     */
    private static void consumeSulfurIngredient(ServerPlayer player, ItemStack stack) {
        if (player.getAbilities().instabuild) return;
        if (isSulfurBucket(stack)) {
            stack.shrink(1);
            ItemStack emptyBucket = new ItemStack(Items.BUCKET);
            if (!player.getInventory().add(emptyBucket)) player.drop(emptyBucket, false);
            return;
        }
        stack.shrink(1);
    }

    private static ItemEntity findEmbryoMarker(ServerLevel level, BlockPos cauldron) {
        AABB area = new AABB(cauldron).inflate(0.45, 0.8, 0.45);
        return level.getEntitiesOfClass(ItemEntity.class, area, item ->
            (item.getPersistentData().contains(EMBRYO_MARKER) ? item.getPersistentData().getBoolean(EMBRYO_MARKER) : false)
                && item.getItem().is(RequiemItems.EMBRYO))
            .stream().findFirst().orElse(null);
    }

    private static Mob growHomunculus(ServerLevel level, BlockPos cauldron, ServerPlayer owner, String brain, String traits) {
        // Both bodies are registered Requiem entities, not vanilla Husk/Wolf entities.
        boolean immortal = traits != null && traits.toLowerCase(Locale.ROOT).contains("suffering");
        Entity created = (immortal ? RequiemEntities.IMMORTAL_HOMUNCULUS : RequiemEntities.HOMUNCULUS)
            .create(level);
        if (!(created instanceof Mob mob)) return null;
        mob.setPos(cauldron.getX() + 0.5, cauldron.getY() + 1.0, cauldron.getZ() + 0.5);
        if (immortal) {
            // The mutated form deliberately has no custom name/name tag.
            mob.setCustomName(null);
            mob.setCustomNameVisible(false);
        } else {
            mob.setCustomName(Component.literal("Homunculus"));
            mob.setCustomNameVisible(true);
        }
        mob.setPersistenceRequired();
        CompoundTag data = mob.getPersistentData();
        data.putBoolean(HOMUNCULUS, true);
        data.putBoolean(BERSERK, immortal);
        data.putString(BRAIN, immortal ? "" : (brain == null || brain.isBlank() ? "return home" : brain));
        data.putString(TRAITS, traits == null ? "" : traits);
        data.putString(OWNER, owner.getUUID().toString());
        data.putLong(BORN_AT, level.getGameTime());
        data.putString(HOME, cauldron.getX() + " " + (cauldron.getY() + 1) + " " + cauldron.getZ());
        var health = mob.getAttribute(Attributes.MAX_HEALTH);
        if (health != null && traits != null && traits.contains("health")) health.setBaseValue(80.0);
        mob.setHealth(mob.getMaxHealth());
        if (mob instanceof ladysnake.requiem.common.entity.HomunculusColorHolder holder) {
            holder.initializeSkinTone(level.getBiome(cauldron));
        }
        if (!level.addFreshEntity(mob)) return null;
        playSoulTransferEffect(level, mob, true);
        return mob;
    }

    /** Gives soul/body transitions a readable particle cue and a restrained chime. */
    private static void playSoulTransferEffect(ServerLevel level, Entity entity, boolean restored) {
        double x = entity.getX();
        double y = entity.getY() + entity.getBbHeight() * 0.55D;
        double z = entity.getZ();
        level.sendParticles(ParticleTypes.SOUL, x, y, z, restored ? 24 : 12, 0.35, 0.45, 0.35, 0.04);
        level.sendParticles(restored ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.POOF,
            x, y, z, restored ? 18 : 10, 0.28, 0.38, 0.28, 0.06);
        level.playSound(null, x, y, z, SoundEvents.AMETHYST_BLOCK_CHIME,
            SoundSource.NEUTRAL, 0.75F, restored ? 0.82F : 0.62F);
    }

    /** Replace the normal entity with the immortal type, keeping its origin and program metadata. */
    private static Mob transmuteToImmortal(ServerLevel level, Mob original) {
        if (original instanceof ImmortalHomunculusEntity) return original;
        Entity created = RequiemEntities.IMMORTAL_HOMUNCULUS.create(level);
        if (!(created instanceof Mob immortal)) return null;
        immortal.setPos(original.getX(), original.getY(), original.getZ());
        immortal.setYRot(original.getYRot());
        immortal.setXRot(original.getXRot());
        immortal.setYBodyRot(original.yBodyRot);
        immortal.setCustomName(null);
        immortal.setCustomNameVisible(false);
        immortal.setPersistenceRequired();

        CompoundTag oldData = original.getPersistentData();
        CompoundTag data = immortal.getPersistentData();
        data.putBoolean(HOMUNCULUS, true);
        data.putBoolean(BERSERK, true);
        data.putString(BRAIN, "");
        data.putString(TRAITS, stringOr(oldData, TRAITS, ""));
        data.putString(OWNER, stringOr(oldData, OWNER, ""));
        data.putString(HOME, stringOr(oldData, HOME, 
            original.blockPosition().getX() + " " + original.blockPosition().getY() + " " + original.blockPosition().getZ()));
        data.putLong(BORN_AT, (oldData.contains(BORN_AT) ? oldData.getLong(BORN_AT) : level.getGameTime()));
        data.putLong(STUN_UNTIL, 0L);
        if (!level.addFreshEntity(immortal)) return null;
        original.discard();
        return immortal;
    }

    public static boolean onEntityInteract(Player player, Entity target, ItemStack held, boolean shift) {
        if (!(player instanceof ServerPlayer serverPlayer) || !(player.level() instanceof ServerLevel level)
                || !isMarbas(player)) return false;
        // The suffering form is intentionally silent and has no right-click interaction/messages.
        if (target instanceof ImmortalHomunculusEntity) return false;
        if (shift && target instanceof Mob homunculus && isHomunculus(homunculus)
                && held.is(RequiemItems.SUFFERING_HEAD)) {
            if (homunculus instanceof ImmortalHomunculusEntity) {
                serverPlayer.sendSystemMessage(Component.literal("This homunculus has already been transmuted."));
                return true;
            }
            Mob immortal = transmuteToImmortal(level, homunculus);
            if (immortal == null) {
                serverPlayer.sendSystemMessage(Component.literal("The transmutation failed; the head was not consumed."));
                return true;
            }
            if (!serverPlayer.getAbilities().instabuild) held.shrink(1);
            serverPlayer.sendSystemMessage(Component.literal("The Suffering Head transmutates the homunculus into a separate immortal creature."));
            return true;
        }
        if (target instanceof Mob homunculus && isHomunculus(homunculus) && held.is(Items.GOLD_INGOT)
                && (homunculus.getPersistentData().getString(TRAITS).isEmpty() ? "" : homunculus.getPersistentData().getString(TRAITS)).contains("trade_gold")) {
            if (!serverPlayer.getAbilities().instabuild) held.shrink(1);
            ItemStack trade = switch (serverPlayer.getRandom().nextInt(5)) {
                case 0 -> new ItemStack(Items.QUARTZ, 2 + serverPlayer.getRandom().nextInt(4));
                case 1 -> new ItemStack(Items.BLACKSTONE, 2 + serverPlayer.getRandom().nextInt(4));
                case 2 -> new ItemStack(Items.STRING, 2 + serverPlayer.getRandom().nextInt(4));
                case 3 -> new ItemStack(Items.SOUL_SAND, 1 + serverPlayer.getRandom().nextInt(3));
                default -> new ItemStack(Items.IRON_NUGGET, 3 + serverPlayer.getRandom().nextInt(6));
            };
            homunculus.spawnAtLocation(trade);
            serverPlayer.sendSystemMessage(Component.literal("The homunculus barters for gold."));
            return true;
        }
        if (held.is(RequiemItems.VESSEL_SHARD) && target instanceof Mob mob && isHomunculus(mob)) {
            long born = (mob.getPersistentData().contains(BORN_AT) ? mob.getPersistentData().getLong(BORN_AT) : level.getGameTime());
            int sleeps = (player.getPersistentData().contains("requiem:marbas_sleep_count") ? player.getPersistentData().getInt("requiem:marbas_sleep_count") : 0);
            if (level.getGameTime() - born > 48000L && sleeps < 2) {
                player.sendSystemMessage(Component.literal("The homunculus soul has settled. It can be extracted during its first two days, or after two nights of sleep."));
                return true;
            }
            ItemStack fetus = new ItemStack(RequiemItems.EMBRYO);
            fetus.set(DataComponents.CUSTOM_NAME, Component.literal("Fetus"));
            CompoundTag data = mob.getPersistentData().copy();
            CustomData.update(DataComponents.CUSTOM_DATA, fetus, tag -> {
                tag.putString(BRAIN, stringOr(data, BRAIN, "return home"));
                tag.putString(HOME, stringOr(data, HOME, 
                    mob.blockPosition().getX() + " " + mob.blockPosition().getY() + " " + mob.blockPosition().getZ()));
                tag.putInt(NODE, Math.max(0, (data.contains(NODE) ? data.getInt(NODE) : 0)));
                tag.putString(TRAITS, stringOr(data, TRAITS, ""));
                tag.putString(OWNER, stringOr(data, OWNER, serverPlayer.getUUID().toString()));
            });
            if (!serverPlayer.getInventory().add(fetus)) serverPlayer.drop(fetus, false);
            mob.discard();
            if (!serverPlayer.getAbilities().instabuild) held.shrink(1);
            serverPlayer.sendSystemMessage(Component.literal("The homunculus returns to a transferable fetus. Its soul/program is preserved."));
            return true;
        }
        if (held.is(RequiemItems.EMBRYO) && target instanceof Mob body) {
            if (body instanceof ImmortalHomunculusEntity) {
                serverPlayer.sendSystemMessage(Component.literal("The immortal homunculus cannot accept a transferable brain."));
                return true;
            }
            CompoundTag data = readItemData(held);
            CompoundTag bodyData = body.getPersistentData();
            bodyData.putString(BRAIN, stringOr(data, BRAIN, "return home"));
            bodyData.putInt(NODE, Math.max(0, (data.contains(NODE) ? data.getInt(NODE) : 0)));
            bodyData.remove(NODE_DEADLINE);
            bodyData.remove(TARGET_ID);
            if (isHomunculus(body)) {
                // A native homunculus keeps its own body and traits; only its program changes.
                bodyData.remove(TRANSFERRED_BRAIN);
            } else {
                bodyData.putBoolean(TRANSFERRED_BRAIN, true);
                bodyData.putString(OWNER, stringOr(data, OWNER, serverPlayer.getUUID().toString()));
                bodyData.putString(HOME, stringOr(data, HOME, 
                    body.blockPosition().getX() + " " + body.blockPosition().getY() + " " + body.blockPosition().getZ()));
                // A transplanted brain replaces behaviour, not the body's attributes or traits.
                bodyData.remove("requiem:injected_soul");
                bodyData.remove("requiem:soul_owner");
                activateTransferredBrain(body);
            }
            if (!serverPlayer.getAbilities().instabuild) held.shrink(1);
            playSoulTransferEffect(level, body, true);
            serverPlayer.sendSystemMessage(Component.literal("The homunculus brain program now controls " + body.getName().getString() + ". Its body attributes remain unchanged."));
            return true;
        }
        if (target instanceof Mob mob && isHomunculus(mob) && held.is(Items.BONE)) {
            // No vanilla wolf taming mechanic is applied.
            return true;
        }
        if (shift && target instanceof Mob mob && isHomunculus(mob)) {
            if (mob instanceof ImmortalHomunculusEntity) {
                serverPlayer.sendSystemMessage(Component.literal("The immortal homunculus cannot be harvested back into an embryo."));
                return true;
            }
            ItemStack body = new ItemStack(RequiemItems.HOMUNCULUS);
            body.set(DataComponents.CUSTOM_NAME, Component.literal("Homunculus"));
            CompoundTag data = mob.getPersistentData().copy();
            // saveWithoutId retains native entity data and PersistentData, but not the old runtime UUID.
            CompoundTag fullEntitySnapshot = new CompoundTag();
            mob.saveWithoutId(fullEntitySnapshot);
            CustomData.update(DataComponents.CUSTOM_DATA, body, tag -> {
                tag.putString(BRAIN, stringOr(data, BRAIN, "return home"));
                tag.putString(TRAITS, stringOr(data, TRAITS, ""));
                tag.putBoolean(BERSERK, booleanOr(data, BERSERK, false));
                tag.putString(STORED_ENTITY_TYPE, BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString());
                tag.put(STORED_ENTITY_NBT, fullEntitySnapshot.copy());
            });
            playSoulTransferEffect(level, mob, false);
            if (!serverPlayer.getInventory().add(body)) serverPlayer.drop(body, false);
            mob.discard();
            serverPlayer.sendSystemMessage(Component.literal("Homunculus collected. Place this body in a water cauldron to restore its saved brain, traits, attributes and other entity data."));
            return true;
        }
        return false;
    }

    public static void applyBrainProgram(ServerPlayer player, int entityId, String program) {
        if (!isMarbas(player)) return;
        Entity entity = player.level().getEntity(entityId);
        if (!(entity instanceof Mob mob) || !hasProgrammableBrain(mob)
                || mob instanceof ImmortalHomunculusEntity || mob.distanceTo(player) > 12.0) {
            player.sendSystemMessage(Component.literal("The homunculus or brain-carrying body is unavailable or cannot use a programmable brain."));
            return;
        }
        String source = program == null ? "" : program.trim();
        CompoundTag mobData = mob.getPersistentData();
        String previousProgram = stringOr(mobData, BRAIN, "return home");
        if (source.equals(previousProgram)) {
            player.sendSystemMessage(Component.literal("The brain program is unchanged; its current task progress is preserved."));
            return;
        }
        HomunculusProgram.Problem problem = HomunculusProgram.validate(source);
        if (problem != null) {
            player.sendSystemMessage(Component.translatable("gui.requiem.marbas.invalid",
                Component.translatable("gui.requiem.marbas.error." + problem.error().name().toLowerCase(Locale.ROOT))));
            return;
        }
        var nodes = HomunculusProgram.nodes(source);
        String normalized = String.join("; ", nodes);
        if (normalized.isEmpty()) normalized = HomunculusProgram.DEFAULT;
        if (normalized.equals(String.join("; ", HomunculusProgram.nodes(previousProgram)))) {
            player.sendSystemMessage(Component.literal("The brain program is unchanged; its current task progress is preserved."));
            return;
        }
        if (normalized.length() > HomunculusProgram.MAX_LENGTH) normalized = String.join(";", nodes);
        mobData.putString(BRAIN, normalized);
        mobData.putInt(NODE, 0);
        mobData.remove(NODE_DEADLINE);
        mobData.remove(TARGET_ID);
        mob.getNavigation().stop();
        mob.setTarget(null);
        addBrainDamage(player, 1);
        player.sendSystemMessage(Component.literal("The homunculus brain/soul has been rewritten. You feel the process strain your own mind."));
    }

    /** Counts completed nights of actual sleep, rather than merely clicking a bed. */
    public static void onPlayerTick(ServerPlayer player) {
        boolean marbasNow = isMarbas(player);
        Boolean previous = SYNCED_MARBAS.get(player);
        if (previous == null || previous != marbasNow) {
            SYNCED_MARBAS.put(player, marbasNow);
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(
                player, new RequiemNetworking.MarbasStatePayload(marbasNow));
        }
        if (marbasNow) {
            int damage = getBrainDamage(player);
            if (damage > 0) {
                var current = player.getEffect(ladysnake.requiem.common.entity.effect.RequiemStatusEffects.BRAIN_DAMAGE);
                if (current == null || current.getAmplifier() != damage - 1 || current.getDuration() <= 200) {
                    player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                        ladysnake.requiem.common.entity.effect.RequiemStatusEffects.BRAIN_DAMAGE,
                        net.minecraft.world.effect.MobEffectInstance.INFINITE_DURATION,
                        damage - 1, false, false, true));
                }
            }
        }
        CompoundTag data = player.getPersistentData();
        // Older builds could store more than two nights; normalize that data on login/tick.
        int storedSleepCount = (data.contains("requiem:marbas_sleep_count") ? data.getInt("requiem:marbas_sleep_count") : 0);
        int normalizedSleepCount = Math.max(0, Math.min(2, storedSleepCount));
        if (normalizedSleepCount != storedSleepCount) {
            data.putInt("requiem:marbas_sleep_count", normalizedSleepCount);
        }
        long now = player.level().getGameTime();
        boolean wasSleeping = booleanOr(data, "requiem:marbas_was_sleeping", false);
        if (player.isSleeping()) {
            if (!wasSleeping) {
                data.putBoolean("requiem:marbas_was_sleeping", true);
                data.putLong("requiem:marbas_sleep_started", now);
            }
        } else if (wasSleeping) {
            long started = (data.contains("requiem:marbas_sleep_started") ? data.getLong("requiem:marbas_sleep_started") : now);
            data.remove("requiem:marbas_was_sleeping");
            data.remove("requiem:marbas_sleep_started");
            if (now - started >= 100L) {
                int previousCount = (data.contains("requiem:marbas_sleep_count") ? data.getInt("requiem:marbas_sleep_count") : 0);
                int count = Math.min(2, previousCount + 1);
                if (count > previousCount) {
                    data.putInt("requiem:marbas_sleep_count", count);
                    if (isMarbas(player)) {
                        player.sendSystemMessage(Component.literal("A completed night's sleep has settled your homunculus research (" + count + "/2 nights)."));
                    }
                }
            }
        }
    }

    public static void tick(ServerLevel level, BlockPos center) {
        long now = level.getGameTime();
        AABB activeArea = new AABB(center.getX() - 128.0, level.getMinBuildHeight(), center.getZ() - 128.0,
            center.getX() + 128.0, level.getMaxBuildHeight(), center.getZ() + 128.0);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, activeArea, MarbasAbilitySystem::hasProgrammableBrain)) {
            try {
                if ((mob.getPersistentData().contains("requiem:homunculus_last_tick") ? mob.getPersistentData().getLong("requiem:homunculus_last_tick") : Long.MIN_VALUE) == now) continue;
                mob.getPersistentData().putLong("requiem:homunculus_last_tick", now);
                if (isHomunculus(mob)) {
                    int mentalLevel = (mob.getPersistentData().contains(BERSERK) ? mob.getPersistentData().getBoolean(BERSERK) : false) ? 10 : 1;
                    mob.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                        ladysnake.requiem.common.entity.effect.RequiemStatusEffects.HOMUNCULUS_MENTAL_HEALTH,
                        40, mentalLevel - 1, false, false, false));
                    applyInheritedTraits(level, mob, now);
                    // An explicitly injected soul owns this body's AI. Do not overwrite it with
                    // the homunculus brain or berserk controller on the player tick.
                    if (mob instanceof net.minecraft.world.entity.PathfinderMob pathfinder
                            && ladysnake.requiem.common.construct.ai.SoulAiManager.hasInjectedSoul(pathfinder)) {
                        continue;
                    }
                    if ((mob.getPersistentData().contains(BERSERK) ? mob.getPersistentData().getBoolean(BERSERK) : false)) {
                        tickBerserk(level, mob, now);
                    } else {
                        runBrain(level, mob, now);
                        if (now < mob.getPersistentData().getLong(WHIP_FRENZY_UNTIL)) {
                            runBrain(level, mob, now);
                            runBrain(level, mob, now);
                            if (now % 6L == 0L) {
                                level.sendParticles(ParticleTypes.FLAME, mob.getX(), mob.getY() + 0.3D, mob.getZ(),
                                    2, 0.18D, 0.1D, 0.18D, 0.01D);
                            }
                        }
                    }
                } else {
                    // A transplanted brain runs the command program only; no homunculus traits or stats are copied.
                    runBrain(level, mob, now);
                    if (now < mob.getPersistentData().getLong(WHIP_FRENZY_UNTIL)) {
                        runBrain(level, mob, now);
                        runBrain(level, mob, now);
                    }
                }
            } catch (RuntimeException ignored) {
                // Bad user-authored node text must never crash the server tick.
            }
        }
    }

    private static boolean isHomunculus(Mob mob) {
        return (mob.getPersistentData().contains(HOMUNCULUS) ? mob.getPersistentData().getBoolean(HOMUNCULUS) : false);
    }

    public static boolean hasTransferredBrain(Mob mob) {
        return (mob.getPersistentData().contains(TRANSFERRED_BRAIN) ? mob.getPersistentData().getBoolean(TRANSFERRED_BRAIN) : false);
    }

    private static boolean hasProgrammableBrain(Mob mob) {
        return isHomunculus(mob) || hasTransferredBrain(mob);
    }

    public static boolean isWhippableHomunculus(Entity entity) {
        if (entity == null || !entity.isAlive()) return false;
        if (entity instanceof ladysnake.requiem.common.entity.HomunculusEntity
                || entity instanceof ImmortalHomunculusEntity) {
            return true;
        }
        return entity instanceof Mob mob && hasProgrammableBrain(mob);
    }

    /** Spurs a Homunculus into rapid execution and movement after a Whip snap. */
    public static void applyWhipFrenzy(LivingEntity entity, ServerLevel level, long now) {
        if (!(entity instanceof Mob mob) || !mob.isAlive()) return;
        long prevUntil = mob.getPersistentData().getLong(WHIP_FRENZY_UNTIL);
        long nextUntil = Math.min(now + 20L * 40L, Math.max(now, prevUntil) + 20L * 20L);
        mob.getPersistentData().putLong(WHIP_FRENZY_UNTIL, nextUntil);

        int remaining = (int) Math.max(200L, nextUntil - now);
        mob.addEffect(new net.minecraft.world.effect.MobEffectInstance(
            net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED, remaining, 2, false, true, true));
        mob.addEffect(new net.minecraft.world.effect.MobEffectInstance(
            net.minecraft.world.effect.MobEffects.DIG_SPEED, remaining, 2, false, true, true));

        if (mob instanceof ladysnake.requiem.common.entity.HomunculusEntity hMob && hMob.isBaby()) {
            hMob.ageUp(90, true);
        }

        level.sendParticles(ParticleTypes.CRIT, mob.getX(), mob.getY() + mob.getBbHeight() * 0.65D, mob.getZ(),
            10, 0.25D, 0.25D, 0.25D, 0.08D);
        level.sendParticles(ParticleTypes.FLAME, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5D, mob.getZ(),
            8, 0.2D, 0.2D, 0.2D, 0.03D);
    }

    /** Disable the target body's ordinary and previously injected goals without changing attributes. */
    public static void activateTransferredBrain(Mob mob) {
        if (!hasTransferredBrain(mob)) return;
        mob.getPersistentData().remove("requiem:injected_soul");
        mob.getPersistentData().remove("requiem:soul_owner");
        mob.goalSelector.removeAllGoals(goal -> true);
        mob.targetSelector.removeAllGoals(goal -> true);
        mob.setTarget(null);
        mob.getNavigation().stop();
    }

    private static float bodyAttackDamage(Mob mob) {
        var attack = mob.getAttribute(Attributes.ATTACK_DAMAGE);
        // Most passive bodies expose no attack-damage attribute; allow the AI to act using a
        // minimal fallback while never overwriting the body's attribute values.
        return attack == null ? 1.0F : (float) Math.max(0.0D, attack.getValue());
    }

    private static void applyInheritedTraits(ServerLevel level, Mob mob, long now) {
        String traits = (mob.getPersistentData().getString(TRAITS).isEmpty() ? "" : mob.getPersistentData().getString(TRAITS)).toLowerCase(Locale.ROOT);
        if (traits.contains("fire_resistance")) mob.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 40, 0, false, false, false));
        LivingEntity target = mob.getTarget();
        if (target == null || !target.isAlive() || target == mob) return;
        if (traits.contains("fire")) target.igniteForSeconds(3.0F);
        if (traits.contains("wither")) target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WITHER, 60, 0, false, false, true));
        if (traits.contains("explode") && mob.distanceToSqr(target) < 5.0 && now % 20 == 0
                && (mob.getPersistentData().contains("requiem:homunculus_trait_explosion_cooldown") ? mob.getPersistentData().getLong("requiem:homunculus_trait_explosion_cooldown") : 0L) <= now) {
            for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(3.5), e -> e != mob && e.isAlive())) {
                victim.hurt(level.damageSources().explosion(mob, mob), 12.0F);
            }
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION, mob.getX(), mob.getY() + 0.8, mob.getZ(), 1, 0, 0, 0, 0);
            mob.getPersistentData().putLong("requiem:homunculus_trait_explosion_cooldown", now + 200L);
        }
    }

    private static void runBrain(ServerLevel level, Mob mob, long now) {
        String program = (mob.getPersistentData().getString(BRAIN).isEmpty() ? "return home" : mob.getPersistentData().getString(BRAIN));
        String[] nodes = program.split(";");
        if (nodes.length == 0) return;
        int node = Math.max(0, Math.min(nodes.length - 1, (mob.getPersistentData().contains(NODE) ? mob.getPersistentData().getInt(NODE) : 0)));
        String rawCommand = nodes[node].trim();
        String command = rawCommand.toLowerCase(Locale.ROOT);
        if (command.isBlank()) { nextNode(mob, nodes.length); return; }
        HomunculusProgram.Step step = HomunculusProgram.parse(rawCommand);
        if (HomunculusProgram.canRun(step) && runExpandedStep(level, mob, now, node, nodes.length, step)) return;
        if (command.startsWith("say:") || command.startsWith("say ")) {
            String message = rawCommand.substring("say".length() + 1).trim();
            if (message.isBlank()) {
                nextNode(mob, nodes.length);
                return;
            }
            CompoundTag data = mob.getPersistentData();
            if (now >= (data.contains(SAY_COOLDOWN_UNTIL) ? data.getLong(SAY_COOLDOWN_UNTIL) : 0L)) {
                Component speech = Component.literal("<" + mob.getName().getString() + "> " + message);
                for (ServerPlayer listener : level.players()) {
                    if (listener.distanceToSqr(mob) <= 48.0D * 48.0D) {
                        listener.sendSystemMessage(speech);
                    }
                }
                level.sendParticles(ParticleTypes.NOTE, mob.getX(), mob.getY() + mob.getBbHeight() + 0.12D,
                    mob.getZ(), 1, 0.18, 0.04, 0.18, 1.0D);
                level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                    SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.NEUTRAL, 0.35F, 1.3F);
                data.putLong(SAY_COOLDOWN_UNTIL, now + 100L);
            }
            nextNode(mob, nodes.length);
            return;
        }
        if (command.startsWith("goto ")) {
            int[] xyz = parseXYZ(command.substring(5));
            if (xyz == null) { nextNode(mob, nodes.length); return; }
            mob.getNavigation().moveTo(xyz[0] + 0.5, xyz[1], xyz[2] + 0.5, 1.0);
            if (mob.distanceToSqr(xyz[0] + 0.5, xyz[1], xyz[2] + 0.5) < 4.0) nextNode(mob, nodes.length);
            return;
        }
        if (command.equals("return home") || command.equals("home") || command.equals("go home")) {
            int[] xyz = parseXYZ((mob.getPersistentData().getString(HOME).isEmpty() ? "0 64 0" : mob.getPersistentData().getString(HOME)));
            if (xyz == null) { nextNode(mob, nodes.length); return; }
            mob.getNavigation().moveTo(xyz[0] + 0.5, xyz[1], xyz[2] + 0.5, 1.0);
            if (mob.distanceToSqr(xyz[0] + 0.5, xyz[1], xyz[2] + 0.5) < 4.0) nextNode(mob, nodes.length);
            return;
        }
        if (command.startsWith("find item")) {
            String filter = step == null ? "" : step.argument();
            ItemEntity item = level.getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(18.0), e -> !e.getItem().isEmpty()
                && (filter.isBlank() || matchesItemFilter(e.getItem(), filter))).stream()
                .min((a, b) -> Double.compare(a.distanceToSqr(mob), b.distanceToSqr(mob))).orElse(null);
            if (item == null) { mob.getNavigation().stop(); return; }
            mob.getPersistentData().putInt(TARGET_ID, item.getId());
            mob.getNavigation().moveTo(item, 1.0);
            nextNode(mob, nodes.length);
            return;
        }
        if (command.equals("take item") || command.equals("take")
                || command.equals("pickup") || command.equals("pickup item")
                || command.startsWith("pickup:") || command.startsWith("pickup ")) {
            Entity targetItem = level.getEntity((mob.getPersistentData().contains(TARGET_ID) ? mob.getPersistentData().getInt(TARGET_ID) : -1));
            String filter = "";
            if (command.startsWith("pickup:")) filter = command.substring("pickup:".length()).trim();
            else if (command.startsWith("pickup ") && !command.equals("pickup item")) filter = command.substring("pickup ".length()).trim();
            final String itemFilter = filter;
            ItemEntity item = targetItem instanceof ItemEntity found ? found : null;
            if (item == null || item.getItem().isEmpty()
                    || (!itemFilter.isBlank() && !matchesItemFilter(item.getItem(), itemFilter))) {
                item = level.getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(18.0), e ->
                    !e.getItem().isEmpty() && (itemFilter.isBlank() || matchesItemFilter(e.getItem(), itemFilter)))
                    .stream().min((a, b) -> Double.compare(a.distanceToSqr(mob), b.distanceToSqr(mob))).orElse(null);
                if (item == null) { mob.getNavigation().stop(); nextNode(mob, nodes.length); return; }
                mob.getPersistentData().putInt(TARGET_ID, item.getId());
            }
            if (mob.distanceToSqr(item) >= 2.25) { mob.getNavigation().moveTo(item, 1.0); return; }
            ItemStack held = mob.getItemBySlot(EquipmentSlot.MAINHAND);
            if (!held.isEmpty()) mob.spawnAtLocation(held.copy());
            mob.setItemSlot(EquipmentSlot.MAINHAND, item.getItem().copy());
            item.discard();
            mob.getNavigation().stop();
            nextNode(mob, nodes.length);
            return;
        }
        if (command.equals("drop item") || command.equals("drop")) {
            ItemStack held = mob.getItemBySlot(EquipmentSlot.MAINHAND);
            if (!held.isEmpty()) {
                mob.spawnAtLocation(held.copy());
                mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            }
            nextNode(mob, nodes.length);
            return;
        }
        if (command.equals("store chest") || command.startsWith("store chest")) {
            ItemStack held = mob.getItemBySlot(EquipmentSlot.MAINHAND);
            if (!held.isEmpty()) {
                BlockPos origin = mob.blockPosition();
                ItemStack remaining = held.copy();
                for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-3, -2, -3), origin.offset(3, 2, 3))) {
                    BlockEntity be = level.getBlockEntity(pos);
                    if (be instanceof Container container && !remaining.isEmpty()) remaining = insertIntoContainer(container, remaining);
                    if (remaining.isEmpty()) break;
                }
                mob.setItemSlot(EquipmentSlot.MAINHAND, remaining);
                if (!remaining.isEmpty()) mob.getNavigation().stop();
            }
            nextNode(mob, nodes.length);
            return;
        }
        if (command.startsWith("find entity")) {
            String targetName = step == null ? "" : step.argument();
            LivingEntity target = level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(24.0), e -> e != mob && !e.isDeadOrDying()
                && (targetName.isBlank() || matchesEntityFilter(e, targetName))).stream()
                .min((a, b) -> Double.compare(a.distanceToSqr(mob), b.distanceToSqr(mob))).orElse(null);
            if (target == null) { mob.getNavigation().stop(); return; }
            mob.getPersistentData().putInt(TARGET_ID, target.getId());
            mob.getNavigation().moveTo(target, 1.0);
            nextNode(mob, nodes.length);
            return;
        }
        if (command.equals("kill entity") || command.equals("kill") || command.startsWith("kill:") || command.startsWith("kill ")) {
            Entity target = level.getEntity((mob.getPersistentData().contains(TARGET_ID) ? mob.getPersistentData().getInt(TARGET_ID) : -1));
            String filter = command.startsWith("kill:") ? command.substring("kill:".length()).trim()
                : (command.startsWith("kill ") && !command.equals("kill entity") ? command.substring("kill ".length()).trim() : "");
            LivingEntity living = target instanceof LivingEntity found ? found : null;
            if (living == null || !living.isAlive() || living == mob
                    || (!filter.isBlank() && !matchesEntityFilter(living, filter))) {
                living = level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(24.0), e ->
                    e != mob && e.isAlive() && !(e instanceof Player p && (p.isCreative() || p.isSpectator()))
                        && (filter.isBlank() || matchesEntityFilter(e, filter)))
                    .stream().min((a, b) -> Double.compare(a.distanceToSqr(mob), b.distanceToSqr(mob))).orElse(null);
                if (living == null) { mob.getNavigation().stop(); nextNode(mob, nodes.length); return; }
                mob.getPersistentData().putInt(TARGET_ID, living.getId());
            }
            mob.setTarget(living);
            mob.getNavigation().moveTo(living, 1.0);
            if (mob.distanceToSqr(living) < 3.0
                    && now >= (mob.getPersistentData().contains(ATTACK_COOLDOWN_UNTIL) ? mob.getPersistentData().getLong(ATTACK_COOLDOWN_UNTIL) : 0L)) {
                float damage = bodyAttackDamage(mob);
                if (damage > 0.0F) living.hurt(level.damageSources().mobAttack(mob), damage);
                mob.getPersistentData().putLong(ATTACK_COOLDOWN_UNTIL, now + 20L);
            }
            return;
        }
        if (command.equals("wait") || command.equals("guard")) { mob.getNavigation().stop(); return; }
        nextNode(mob, nodes.length);
    }

    private static boolean runExpandedStep(ServerLevel level, Mob mob, long now, int node, int count,
                                           HomunculusProgram.Step step) {
        CompoundTag data = mob.getPersistentData();
        String argument = step.argument();
        switch (step.command()) {
            case SET_HOME -> {
                BlockPos pos = mob.blockPosition();
                data.putString(HOME, pos.getX() + " " + pos.getY() + " " + pos.getZ());
            }
            case FOLLOW_OWNER -> {
                ServerPlayer owner = brainOwner(level, data);
                if (!approachBrainTarget(mob, owner, now, 9.0)) return true;
            }
            case APPROACH -> {
                if (!approachBrainTarget(mob, brainTarget(level, mob), now, 4.0)) return true;
            }
            case BACK_AWAY -> {
                Entity target = brainTarget(level, mob);
                if (target instanceof LivingEntity && mob instanceof PathfinderMob pathfinder) {
                    if (!data.contains(NODE_DEADLINE)) {
                        Vec3 retreat = DefaultRandomPos.getPosAway(pathfinder, 8, 4, target.position());
                        if (retreat == null || !mob.getNavigation().moveTo(retreat.x, retreat.y, retreat.z, 1.1)) break;
                        data.putLong(NODE_DEADLINE, now + 100);
                    }
                    if (!mob.getNavigation().isDone() && now < data.getLong(NODE_DEADLINE)) return true;
                    mob.getNavigation().stop();
                }
            }
            case WAIT_FOR, WATCH -> {
                mob.getNavigation().stop();
                Entity target = step.command() == HomunculusProgram.Command.WATCH ? brainTarget(level, mob) : null;
                if (step.command() == HomunculusProgram.Command.WATCH && target == null) break;
                if (target != null) mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
                if (!data.contains(NODE_DEADLINE)) data.putLong(NODE_DEADLINE, now + 20L * Integer.parseInt(argument));
                if (now < data.getLong(NODE_DEADLINE)) return true;
            }
            case SWAP_HANDS -> {
                ItemStack main = mob.getMainHandItem();
                ItemStack offhand = mob.getOffhandItem();
                mob.setItemSlot(EquipmentSlot.MAINHAND, offhand.copy());
                mob.setItemSlot(EquipmentSlot.OFFHAND, main.copy());
            }
            case STORE_AT -> {
                if (!storeAt(level, mob, now, argument)) return true;
            }
            case FIND_HOSTILE -> {
                LivingEntity hostile = level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(18.0),
                    candidate -> candidate instanceof Enemy && candidate != mob && candidate.isAlive()
                        && !mob.isAlliedTo(candidate) && mob.distanceToSqr(candidate) <= 18.0 * 18.0)
                    .stream().min(java.util.Comparator.comparingDouble(mob::distanceToSqr)).orElse(null);
                if (hostile == null) data.remove(TARGET_ID);
                else data.putInt(TARGET_ID, hostile.getId());
            }
            case CLEAR_TARGET -> {
                data.remove(TARGET_ID);
                mob.setTarget(null);
                mob.getNavigation().stop();
            }
            case STRIKE -> {
                if (brainTarget(level, mob) instanceof LivingEntity target && mob.canAttack(target)
                        && !mob.isAlliedTo(target)
                        && !(target instanceof Player player && (player.isCreative() || player.isSpectator()
                            || player.getStringUUID().equals(data.getString(OWNER))))) {
                    if (!approachBrainTarget(mob, target, now, 3.0)) return true;
                    if (mob.distanceToSqr(target) <= 3.0 && mob.hasLineOfSight(target)) {
                        if (now < data.getLong(ATTACK_COOLDOWN_UNTIL)) return true;
                        float damage = bodyAttackDamage(mob);
                        if (damage > 0) target.hurt(level.damageSources().mobAttack(mob), damage);
                        data.putLong(ATTACK_COOLDOWN_UNTIL, now + 20);
                    }
                }
            }
            case ALERT, REPORT, PING -> sendBrainSignal(level, mob, now, step);
            case RESTART -> {
                setBrainNode(mob, 0);
                return true;
            }
            case IF_HOLDING, IF_EMPTY, IF_TARGET, IF_NO_TARGET, IF_HEALTH, IF_OWNER_NEAR, IF_DAY, IF_NIGHT, IF_RAIN,
                    IF_HURT -> {
                boolean passed = brainCondition(level, mob, step);
                setBrainNode(mob, HomunculusProgram.nextIndex(node, count, !passed && node + 1 < count));
                return true;
            }
            default -> { return false; }
        }
        setBrainNode(mob, HomunculusProgram.nextIndex(node, count, false));
        return true;
    }

    private static boolean approachBrainTarget(Mob mob, Entity target, long now, double distanceSquared) {
        CompoundTag data = mob.getPersistentData();
        if (target == null || mob.distanceToSqr(target) <= distanceSquared || mob.distanceToSqr(target) > 32.0 * 32.0
                || (data.contains(NODE_DEADLINE) && now >= data.getLong(NODE_DEADLINE))) {
            mob.getNavigation().stop();
            return true;
        }
        if (!data.contains(NODE_DEADLINE)) {
            data.putLong(NODE_DEADLINE, now + 200);
            mob.getNavigation().moveTo(target, 1.0);
        } else if (now % 10 == 0) {
            mob.getNavigation().moveTo(target, 1.0);
        }
        return false;
    }

    private static boolean storeAt(ServerLevel level, Mob mob, long now, String coordinates) {
        if (mob.getMainHandItem().isEmpty()) return true;
        int[] xyz = parseXYZ(coordinates);
        BlockPos pos = new BlockPos(xyz[0], xyz[1], xyz[2]);
        double distance = mob.distanceToSqr(Vec3.atCenterOf(pos));
        if (distance > 32.0 * 32.0 || !level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                || !(level.getBlockEntity(pos) instanceof Container container)) return true;
        if (distance <= 9.0) {
            mob.getNavigation().stop();
            mob.setItemSlot(EquipmentSlot.MAINHAND, insertIntoContainer(container, mob.getMainHandItem()));
            return true;
        }
        CompoundTag data = mob.getPersistentData();
        if (data.contains(NODE_DEADLINE) && now >= data.getLong(NODE_DEADLINE)) {
            mob.getNavigation().stop();
            return true;
        }
        if (!data.contains(NODE_DEADLINE)) {
            if (!mob.getNavigation().moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 1.0)) return true;
            data.putLong(NODE_DEADLINE, now + 200);
        }
        return false;
    }

    private static Entity brainTarget(ServerLevel level, Mob mob) {
        CompoundTag data = mob.getPersistentData();
        Entity target = data.contains(TARGET_ID) ? level.getEntity(data.getInt(TARGET_ID)) : null;
        return target != null && target != mob && target.isAlive() && mob.distanceToSqr(target) <= 32.0 * 32.0
            ? target : null;
    }

    private static ServerPlayer brainOwner(ServerLevel level, CompoundTag data) {
        String owner = data.getString(OWNER);
        return owner.isEmpty() ? null : level.players().stream()
            .filter(player -> player.getStringUUID().equals(owner)).findFirst().orElse(null);
    }

    private static boolean brainCondition(ServerLevel level, Mob mob, HomunculusProgram.Step step) {
        return switch (step.command()) {
            case IF_HOLDING -> !mob.getMainHandItem().isEmpty()
                && (step.argument().isEmpty() || matchesItemFilter(mob.getMainHandItem(), step.argument()));
            case IF_EMPTY -> mob.getMainHandItem().isEmpty();
            case IF_TARGET -> brainTarget(level, mob) != null;
            case IF_NO_TARGET -> brainTarget(level, mob) == null;
            case IF_HEALTH -> mob.getHealth() * 100.0F < mob.getMaxHealth() * Integer.parseInt(step.argument());
            case IF_OWNER_NEAR -> {
                ServerPlayer owner = brainOwner(level, mob.getPersistentData());
                yield owner != null && mob.distanceToSqr(owner) <= 12.0 * 12.0;
            }
            case IF_DAY -> level.isDay();
            case IF_NIGHT -> level.isNight();
            case IF_RAIN -> level.isRainingAt(mob.blockPosition());
            case IF_HURT -> mob.getHealth() < mob.getMaxHealth();
            default -> false;
        };
    }

    private static void sendBrainSignal(ServerLevel level, Mob mob, long now, HomunculusProgram.Step step) {
        CompoundTag data = mob.getPersistentData();
        if (now < data.getLong(SAY_COOLDOWN_UNTIL)) return;
        if (step.command() == HomunculusProgram.Command.PING) {
            level.sendParticles(ParticleTypes.NOTE, mob.getX(), mob.getEyeY() + 0.3, mob.getZ(), 4,
                0.2, 0.08, 0.2, 0);
            level.playSound(null, mob.blockPosition(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.NEUTRAL, 0.6F, 1.5F);
        } else {
            ServerPlayer owner = brainOwner(level, data);
            if (owner == null) return;
            BlockPos pos = mob.blockPosition();
            Component message = step.command() == HomunculusProgram.Command.REPORT
                ? Component.translatable("gui.requiem.marbas.report", mob.getDisplayName(),
                    Math.round(mob.getHealth()), Math.round(mob.getMaxHealth()), pos.getX(), pos.getY(), pos.getZ())
                : Component.translatable("gui.requiem.marbas.alert", mob.getDisplayName(), step.argument());
            owner.sendSystemMessage(message);
        }
        data.putLong(SAY_COOLDOWN_UNTIL, now + 100);
    }

    private static boolean matchesItemFilter(ItemStack stack, String filter) {
        String normalized = filter.toLowerCase(Locale.ROOT);
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().toLowerCase(Locale.ROOT);
        return id.equals(normalized) || id.endsWith(":" + normalized)
            || stack.getHoverName().getString().equalsIgnoreCase(filter);
    }

    private static boolean matchesEntityFilter(LivingEntity entity, String filter) {
        String normalized = filter.toLowerCase(Locale.ROOT);
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().toLowerCase(Locale.ROOT);
        return id.equals(normalized) || id.endsWith(":" + normalized)
            || entity.getName().getString().equalsIgnoreCase(filter);
    }

    private static int[] parseXYZ(String text) {
        return HomunculusProgram.coordinates(text);
    }

    /** Inserts a stack into the first empty container slots using the 26.2 Container API.
     * Any overflow remains in the homunculus hand instead of being silently discarded.
     */
    private static ItemStack insertIntoContainer(Container container, ItemStack stack) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack remaining = stack.copy();
        boolean changed = false;
        for (int slot = 0; slot < container.getContainerSize() && !remaining.isEmpty(); slot++) {
            if (!container.canPlaceItem(slot, remaining)) continue;
            ItemStack existing = container.getItem(slot);
            if (existing.isEmpty()) {
                int movedCount = Math.min(remaining.getCount(), container.getMaxStackSize(remaining));
                ItemStack moved = remaining.copy();
                moved.setCount(movedCount);
                container.setItem(slot, moved);
                remaining.shrink(movedCount);
                changed = true;
            } else if (ItemStack.isSameItemSameComponents(existing, remaining)) {
                int maximum = Math.min(container.getMaxStackSize(remaining), existing.getMaxStackSize());
                int capacity = maximum - existing.getCount();
                if (capacity > 0) {
                    int movedCount = Math.min(capacity, remaining.getCount());
                    existing.grow(movedCount);
                    remaining.shrink(movedCount);
                    changed = true;
                }
            }
        }
        if (changed) container.setChanged();
        return remaining;
    }

    private static void nextNode(Mob mob, int nodeCount) {
        int current = (mob.getPersistentData().contains(NODE) ? mob.getPersistentData().getInt(NODE) : 0);
        setBrainNode(mob, HomunculusProgram.nextIndex(Math.max(0, current), Math.max(1, nodeCount), false));
    }

    private static void setBrainNode(Mob mob, int node) {
        mob.getPersistentData().putInt(NODE, node);
        mob.getPersistentData().remove(NODE_DEADLINE);
    }

    private static void tickBerserk(ServerLevel level, Mob mob, long now) {
        // Survival damage is blocked, but native Entity.kill()/the /kill command still removes it.
        mob.setInvulnerable(true);
        if (now < (mob.getPersistentData().contains(STUN_UNTIL) ? mob.getPersistentData().getLong(STUN_UNTIL) : 0L)) {
            mob.getNavigation().stop();
            mob.setTarget(null);
        }
        // Targeting, pursuit, and attacks are native goals on ImmortalHomunculusEntity.
        // Do not pause the hunt for a minute after the first successful hit.
    }

    public static boolean onBerserkDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ImmortalHomunculusEntity mob)) return false;

        if (event.getSource().is(DamageTypes.LAVA)) {
            long now = mob.level().getGameTime();
            long until = (mob.getPersistentData().contains(STUN_UNTIL) ? mob.getPersistentData().getLong(STUN_UNTIL) : 0L);
            if (now >= until) {
                mob.getPersistentData().putFloat("requiem:immortal_stun_base_yaw", mob.getYRot());
                mob.playSound(net.minecraft.sounds.SoundEvents.ALLAY_HURT, 1.0F, 0.52F);
            }
            mob.getPersistentData().putLong(STUN_UNTIL, Math.max(until, now + 3_600L));
            mob.getNavigation().stop();
            mob.setTarget(null);
        }

        // Cancel damage from survival combat and environmental sources. /kill invokes the
        // entity-removal API directly, so it still works rather than depending on damage.
        event.setCanceled(true);
        return true;
    }

    /** Player attacks alone cannot stun it; lava is the only stun source. */
    public static boolean onAttackEntity(Player attacker, Entity target) {
        return false;
    }

    private static boolean isMobHead(ItemStack stack) {
        return stack.is(RequiemItems.SUFFERING_HEAD) || stack.is(Items.ZOMBIE_HEAD) || stack.is(Items.SKELETON_SKULL) || stack.is(Items.WITHER_SKELETON_SKULL)
            || stack.is(Items.CREEPER_HEAD) || stack.is(Items.PIGLIN_HEAD) || stack.is(Items.DRAGON_HEAD) || stack.is(Items.PLAYER_HEAD);
    }

    private static String traitsForHead(ItemStack stack) {
        if (stack.is(RequiemItems.SUFFERING_HEAD)) return "suffering; health";
        if (stack.is(Items.CREEPER_HEAD)) return "explode; health";
        if (stack.is(Items.PIGLIN_HEAD)) return "trade_gold; health";
        if (stack.is(Items.WITHER_SKELETON_SKULL)) return "wither; health";
        if (stack.is(Items.SKELETON_SKULL)) return "ranged; health";
        if (stack.is(Items.ZOMBIE_HEAD)) return "health; fire_resistance";
        if (stack.is(Items.DRAGON_HEAD)) return "fire; health";
        return "humanlike; health";
    }
}
