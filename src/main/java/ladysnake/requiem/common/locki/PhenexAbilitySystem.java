package ladysnake.requiem.common.locki;

import ladysnake.requiem.common.limiter.AbilityLimiters;
import ladysnake.requiem.common.limiter.LimitedAbility;

import ladysnake.requiem.api.v1.event.requiem.SoulCaptureEvents;
import ladysnake.requiem.api.v1.possession.PossessionComponent;
import ladysnake.requiem.api.v1.remnant.RemnantComponent;
import ladysnake.requiem.common.entity.PhenexSoulEntity;
import ladysnake.requiem.common.entity.PlayerShellEntity;
import ladysnake.requiem.common.entity.effect.AttritionStatusEffect;
import ladysnake.requiem.common.item.EmptySoulVesselItem;
import ladysnake.requiem.common.item.FilledSoulVesselItem;
import ladysnake.requiem.common.item.RequiemItems;
import ladysnake.requiem.common.network.RequiemNetworking;
import ladysnake.requiem.common.sound.RequiemSoundEvents;
import ladysnake.requiem.compat.PixelgoreCompat;
import ladysnake.requiem.core.entity.SoulHolderComponent;
import ladysnake.requiem.core.util.NbtCompat;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.particles.ParticleTypes;
import net.neoforged.neoforge.event.ServerChatEvent;
import org.joml.Vector3f;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/** Server-authoritative implementation of Phenex's powers and ritual tools. */
public final class PhenexAbilitySystem {
    public static final String TAG = "PHENEX";
    private static final String ACTIVE_ABILITY = "requiem:phenex_active_ability";
    private static final String PENDING_TARGET = "requiem:phenex_pending_target";
    private static final String CORRUPTION = "requiem:phenex_corruption";
    private static final String SCROLL_RECORDING = "requiem:phenex_scroll_recording";
    private static final String SCROLL_SCRIPT = "requiem:scroll_script";
    private static final String LOCATOR_ACTIVE = "requiem:soul_locator_active";
    private static final String LOCATOR_TARGET = "requiem:soul_locator_target";
    private static final String LOCATOR_PENDING = "requiem:soul_locator_pending";
    private static final String COUGH_UNTIL = "requiem:phenex_cough_until";
    private static final String SOUL_ATTACK_TICK = "requiem:phenex_soul_attack_tick";
    public static final String SELECTED_FLAME = "requiem:phenex_selected_flame";
    public static final String CURRENT_FLAME_DAMAGE = "requiem:phenex_current_flame_damage";
    public static final String PREV_FLAME_DAMAGE = "requiem:phenex_prev_flame_damage";
    private static final String DEATH_DIM = "requiem:phenex_death_dim";
    private static final String DEATH_X = "requiem:phenex_death_x";
    private static final String DEATH_Y = "requiem:phenex_death_y";
    private static final String DEATH_Z = "requiem:phenex_death_z";
    public static final double REBIRTH_DISTANCE_BLOCKS = 2000.0D;
    public static final double SOUL_MIX_FLEE_RADIUS_BLOCKS = 32.0D; // 2 chunks = 32 blocks
    private PhenexAbilitySystem() {}

    public static boolean isPhenex(Player player) {
        return (!(player instanceof ServerPlayer serverPlayer)
                || AbilityLimiters.allows(serverPlayer, LimitedAbility.PHENEX_POWERS)) && hasPhenexTag(player);
    }

    public static boolean hasPhenexTag(Player player) {
        if (player == null) return false;
        for (String tag : player.getTags()) {
            if ("PHENEX".equalsIgnoreCase(tag)) return true;
        }
        return false;
    }

    public static boolean isAbilityActive(Player player, String ability) {
        if (player == null || player.level().isClientSide() || !isPhenex(player)) return false;
        long coughUntil = player.getPersistentData().getLong(COUGH_UNTIL);
        if (player.level().getGameTime() < coughUntil) return false;
        return ability.equals(player.getPersistentData().getString(ACTIVE_ABILITY));
    }

    public static boolean isCoughing(Player player) {
        return player != null && player.level().getGameTime() < player.getPersistentData().getLong(COUGH_UNTIL);
    }

    /** Power words and scroll recording share one parser so scrolls can replay the same phrases. */
    public static void onChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        String message = event.getRawText().trim();
        CompoundTag data = player.getPersistentData();

        if (isPhenex(player) && data.getBoolean(LOCATOR_PENDING)) {
            event.setCanceled(true);
            if (message.equalsIgnoreCase("cancel")) {
                data.remove(LOCATOR_PENDING);
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Soul Locator target selection cancelled."));
                return;
            }
            Entity target = findEntity(player, message);
            if (target == null) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("No loaded entity/player matched that name or UUID. Try again, or type `cancel`."));
                return;
            }
            data.putString(LOCATOR_TARGET, target.getUUID().toString());
            data.remove(LOCATOR_PENDING);
            data.putBoolean(LOCATOR_ACTIVE, true);
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Soul Locator locked onto " + target.getName().getString() + ". It will guide you to their soul when it is present."));
            return;
        }
        if (isPhenex(player) && data.getBoolean(SCROLL_RECORDING)) {
            event.setCanceled(true);
            if (message.equalsIgnoreCase("end scroll") || message.equalsIgnoreCase("finish scroll")) {
                data.remove(SCROLL_RECORDING);
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Scroll recording finished."));
            } else if (message.equalsIgnoreCase("cancel scroll")) {
                data.remove(SCROLL_RECORDING);
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Scroll recording cancelled."));
            } else {
                ItemStack scroll = findScroll(player);
                if (scroll.isEmpty()) {
                    data.remove(SCROLL_RECORDING);
                    player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Recording stopped: hold your Phenex Scroll."));
                } else {
                    appendScrollLine(scroll, message);
                    player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Recorded line " + scrollLineCount(scroll) + "."));
                }
            }
            return;
        }
        if (hasPhenexTag(player)) {
            String lowerQuick = message.toLowerCase(Locale.ROOT);
            if (lowerQuick.startsWith("fogo ") || lowerQuick.startsWith("flame ")) {
                event.setCanceled(true);
                player.sendSystemMessage(Component.translatable("requiem.phenex.forge_in_haures_fire_hint"));
                return;
            }
            String quickPhrase = normalizePhrase(message);
            if ("renascer".equals(quickPhrase)) {
                event.setCanceled(true);
                rebirthPhenex(player, false);
                return;
            }
            if ("misturar almas".equals(quickPhrase)) {
                event.setCanceled(true);
                if (!tryMixHeldSouls(player, null)) {
                    player.sendSystemMessage(Component.translatable("requiem.phenex.mix_souls.instructions"));
                }
                return;
            }
        }
        if (!isPhenex(player)) return;

        // Accept target-bearing commands in one chat line as well as the two-step prompt.
        String lowerMessage = message.toLowerCase(Locale.ROOT);
        String directAction = null;
        String directTarget = null;
        if (lowerMessage.startsWith("fire! ")) {
            directAction = "fire";
            directTarget = message.substring("fire! ".length()).trim();
        } else if (lowerMessage.startsWith("seize ")) {
            directAction = "seize";
            directTarget = message.substring("seize ".length()).trim();
        }
        if (directAction != null) {
            event.setCanceled(true);
            if (directTarget.matches("-?\\d+\\s+-?\\d+\\s+-?\\d+")) {
                directTarget = "location " + directTarget;
            }
            if (directTarget.isBlank()) {
                beginTargetSelection(player, directAction);
            } else {
                resolvePendingTarget(player, directAction, directTarget);
            }
            return;
        }

        String pending = data.getString(PENDING_TARGET);
        if (!pending.isBlank()) {
            event.setCanceled(true);
            if (message.equalsIgnoreCase("cancel")) {
                data.remove(PENDING_TARGET);
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Target selection cancelled."));
            } else {
                resolvePendingTarget(player, pending, message);
            }
            return;
        }

        String phrase = normalizePhrase(message);
        if (isCoughing(player) && isPowerPhrase(phrase) && !phrase.equals("renascer")) {
            event.setCanceled(true);
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§7* coughs — Phenex's abilities are temporarily unavailable *"));
            return;
        }
        if (isPowerPhrase(phrase) && !phrase.equals("renascer") && maybeAbilityCough(player)) {
            event.setCanceled(true);
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§7* Phenex coughs violently; the ability sputters out *"));
            return;
        }
        if (phrase.equals("renascer") || phrase.equals("misturar almas")) {
            event.setCanceled(true);
        }
        runPhrase(player, phrase, true);
    }

    private static String normalizePhrase(String message) {
        String phrase = message.trim().toLowerCase(Locale.ROOT);
        if (phrase.equals("fire")) return "fire!";
        if (phrase.equals("roubar")) return "roubar!";
        if (phrase.equals("renascer!") || phrase.equals("rebirth") || phrase.equals("rebirth!")) return "renascer";
        if (phrase.equals("misturar almas!") || phrase.equals("mix souls") || phrase.equals("mix souls!")) return "misturar almas";
        return phrase;
    }

    private static boolean isPowerPhrase(String phrase) {
        return phrase.equals("roubar!") || phrase.equals("corromper") || phrase.equals("fire!") || phrase.equals("seize")
            || phrase.equals("give me a scroll") || phrase.equals("give me a soul locator")
            || phrase.equals("renascer") || phrase.equals("misturar almas");
    }

    private static void runPhrase(ServerPlayer player, String phrase, boolean allowPending) {
        CompoundTag data = player.getPersistentData();
        switch (phrase) {
            case "renascer" -> rebirthPhenex(player, false);
            case "misturar almas" -> {
                if (!tryMixHeldSouls(player, null)) {
                    player.sendSystemMessage(Component.translatable("requiem.phenex.mix_souls.instructions"));
                }
            }
            case "roubar!" -> {
                String active = data.getString(ACTIVE_ABILITY);
                if ("roubar".equals(active)) {
                    data.remove(ACTIVE_ABILITY);
                    player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Soul stealing disabled."));
                } else {
                    data.putString(ACTIVE_ABILITY, "roubar");
                    player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Soul stealing enabled. Hold right-click on a living target to steal its soul."));
                }
            }
            case "corromper" -> {
                String active = data.getString(ACTIVE_ABILITY);
                if ("corromper".equals(active)) {
                    data.remove(ACTIVE_ABILITY);
                    player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Corruption disabled."));
                } else if (active.isBlank() || "none".equals(active)) {
                    data.putString(ACTIVE_ABILITY, "corromper");
                    player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Corruption enabled. Melee hits add one level of Attrition."));
                } else {
                    player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Disable your current ability before enabling corruption."));
                }
            }
            case "fire!" -> {
                if (allowPending) beginTargetSelection(player, "fire");
                else player.getPersistentData().putString(PENDING_TARGET, "fire");
            }
            case "seize" -> {
                if (allowPending) beginTargetSelection(player, "seize");
                else player.getPersistentData().putString(PENDING_TARGET, "seize");
            }
            case "give me a scroll" -> {
                if (!findItem(player, RequiemItems.PHENEX_SCROLL)) {
                    ItemStack scroll = new ItemStack(RequiemItems.PHENEX_SCROLL);
                    if (!player.getInventory().add(scroll)) player.drop(scroll, false);
                }
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Phenex Scroll granted. Shift-right-click it, enter one phrase per chat message, then type `end scroll`."));
            }
            case "give me a soul locator" -> {
                ItemStack locator = new ItemStack(RequiemItems.SOUL_LOCATOR);
                if (!player.getInventory().add(locator)) player.drop(locator, false);
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Soul Locator granted."));
            }
            default -> { }
        }
    }

    private static void beginTargetSelection(ServerPlayer player, String action) {
        player.getPersistentData().putString(PENDING_TARGET, action);
        player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
            ("fire".equals(action) ? "Fire" : "Extinguish") + " target: send `entity <name-or-UUID>` or `location <x> <y> <z>`. Send `cancel` to abort."));
    }

    /** Returns true when an item right-click was consumed. */
    public static boolean onUseItem(ServerPlayer player, ItemStack stack, boolean shiftDown) {
        if (hasPhenexTag(player)
                && player.getMainHandItem().getItem() instanceof FilledSoulVesselItem
                && player.getOffhandItem().getItem() instanceof FilledSoulVesselItem) {
            return tryMixHeldSouls(player, null);
        }
        if (isPhenex(player) && isCoughing(player)
                && (stack.is(RequiemItems.PHENEX_SCROLL) || stack.is(RequiemItems.SOUL_LOCATOR))) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§7* coughs — Phenex's abilities are temporarily unavailable *"));
            return true;
        }
        if (stack.is(RequiemItems.PHENEX_SCROLL) && isPhenex(player)) {
            if (shiftDown) {
                CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove(SCROLL_SCRIPT));
                player.getPersistentData().putBoolean(SCROLL_RECORDING, true);
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Recording scroll. Type one Phenex phrase per chat message; type `end scroll` when done."));
            } else {
                executeScroll(player, stack);
            }
            return true;
        }
        if (stack.is(RequiemItems.SOUL_LOCATOR) && isPhenex(player)) {
            CompoundTag data = player.getPersistentData();
            if (shiftDown || data.getString(LOCATOR_TARGET).isBlank()) {
                data.putBoolean(LOCATOR_PENDING, true);
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Soul Locator target: type an entity/player name or UUID in chat. Type `cancel` to abort."));
                return true;
            }
            boolean active = data.getBoolean(LOCATOR_ACTIVE);
            data.putBoolean(LOCATOR_ACTIVE, !active);
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(!active
                ? "Soul Locator activated. It is tracking your selected soul target; use it again to stop."
                : "Soul Locator deactivated."));
            return true;
        }
        return false;
    }

    public static boolean onUseBlock(ServerPlayer player, ItemStack stack, BlockPos pos, boolean shiftDown) {
        if (stack.is(RequiemItems.PHENEX_SCROLL) && isPhenex(player) && shiftDown) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove(SCROLL_SCRIPT));
            player.getPersistentData().putBoolean(SCROLL_RECORDING, true);
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Recording scroll. Type one Phenex phrase per chat message; type `end scroll` when done."));
            return true;
        }
        // The Corrupt Attrition Vessel paired with a repeater is the locator ritual.
        if (isPhenex(player) && shiftDown && stack.is(RequiemItems.ICHOR_VESSEL_ATTRITION)
                && player.level().getBlockState(pos).is(Blocks.REPEATER)) {
            if (!player.getAbilities().instabuild) stack.shrink(1);
            ItemStack locator = new ItemStack(RequiemItems.SOUL_LOCATOR);
            if (!player.getInventory().add(locator)) player.drop(locator, false);
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("The repeater resonates. You receive a Soul Locator."));
            return true;
        }
        return false;
    }

    private static void executeScroll(ServerPlayer player, ItemStack scroll) {
        String script = scroll.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getString(SCROLL_SCRIPT);
        if (script.isBlank()) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("This scroll has no recorded phrases. Shift-right-click to record it."));
            return;
        }
        String[] lines = script.split("\\R");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) continue;
            String normalized = normalizePhrase(line);
            if (isCoughing(player)) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§7* coughs — the remaining scroll commands cannot execute *"));
                break;
            }
            if (isPowerPhrase(normalized) && maybeAbilityCough(player)) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§7* Phenex coughs ash; the remaining scroll commands cannot execute *"));
                break;
            }
            if (normalized.equals("fire!") || normalized.equals("seize")) {
                if (i + 1 < lines.length && (lines[i + 1].trim().toLowerCase(Locale.ROOT).startsWith("entity ")
                        || lines[i + 1].trim().toLowerCase(Locale.ROOT).startsWith("location "))) {
                    resolvePendingTarget(player, normalized.equals("seize") ? "seize" : "fire", lines[++i].trim());
                } else {
                    runPhrase(player, normalized, false);
                }
            } else {
                runPhrase(player, normalized, false);
            }
        }
        player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Scroll executed: " + lines.length + " lines."));
    }

    private static void appendScrollLine(ItemStack scroll, String line) {
        CustomData.update(DataComponents.CUSTOM_DATA, scroll, tag -> {
            String old = tag.getString(SCROLL_SCRIPT);
            tag.putString(SCROLL_SCRIPT, old.isBlank() ? line : old + "\n" + line);
        });
    }

    private static int scrollLineCount(ItemStack scroll) {
        String script = scroll.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getString(SCROLL_SCRIPT);
        return script.isBlank() ? 0 : script.split("\\R").length;
    }

    private static ItemStack findScroll(Player player) {
        if (player.getMainHandItem().is(RequiemItems.PHENEX_SCROLL)) return player.getMainHandItem();
        if (player.getOffhandItem().is(RequiemItems.PHENEX_SCROLL)) return player.getOffhandItem();
        for (ItemStack stack : player.getInventory().items) if (stack.is(RequiemItems.PHENEX_SCROLL)) return stack;
        return ItemStack.EMPTY;
    }

    private static boolean findItem(Player player, net.minecraft.world.item.Item item) {
        for (ItemStack stack : player.getInventory().items) if (stack.is(item)) return true;
        return false;
    }

    /** Returns true when the right-click was consumed by dual-hand Soul Mixing or Roubar. */
    public static boolean onEntityInteract(Player user, Entity target) {
        if (!(user instanceof ServerPlayer phenex) || user.level().isClientSide() || !hasPhenexTag(user)) return false;

        // Dual-hand Soul Mixing: one FilledSoulVesselItem in MAIN_HAND and another in OFF_HAND
        if (target instanceof Mob mobTarget
                && phenex.getMainHandItem().getItem() instanceof FilledSoulVesselItem
                && phenex.getOffhandItem().getItem() instanceof FilledSoulVesselItem) {
            return tryMixHeldSouls(phenex, mobTarget);
        }

        if (!isPhenex(user) || !isAbilityActive(user, "roubar")) return false;
        if (target == user) {
            phenex.sendSystemMessage(net.minecraft.network.chat.Component.literal("You cannot steal your own soul."));
            return true;
        }
        if (target instanceof PlayerShellEntity) {
            phenex.sendSystemMessage(net.minecraft.network.chat.Component.literal("That shell has no independently stealable living soul."));
            return true;
        }
        if (target instanceof ServerPlayer victim) {
            PossessionComponent possession = PossessionComponent.get(victim);
            boolean extracted = false;
            if (possession.isPossessionOngoing()) {
                possession.stopPossessing();
                extracted = RemnantComponent.get(victim).setVagrant(true);
            } else if (!RemnantComponent.isVagrant(victim)) {
                extracted = RemnantComponent.get(victim).splitPlayer(true).isPresent();
            }
            phenex.sendSystemMessage(net.minecraft.network.chat.Component.literal(extracted
                ? "You forcibly tore the soul from " + victim.getGameProfile().getName() + "."
                : "That player's soul is already outside its body, or cannot be extracted."));
            return true;
        }
        if (target instanceof LivingEntity livingTarget) {
            if (isCoughing(phenex) || maybeAbilityCough(phenex)) {
                phenex.sendSystemMessage(net.minecraft.network.chat.Component.literal("§7* Phenex coughs ash; soul stealing sputters out *"));
                return true;
            }
            Optional<SoulCaptureEvents.CaptureType> captureType = EmptySoulVesselItem.checkCapturePreconditions(phenex, livingTarget);
            if (captureType.isEmpty() || !(livingTarget instanceof Mob)) {
                phenex.sendSystemMessage(net.minecraft.network.chat.Component.literal("That target's soul cannot be stolen."));
                return true;
            }
            ItemStack vessel = FilledSoulVesselItem.forEntityType(livingTarget.getType());
            UUID recordUuid = captureType.get() == SoulCaptureEvents.CaptureType.NORMAL
                ? EmptySoulVesselItem.setupRecord(livingTarget).getUuid() : UUID.randomUUID();
            CustomData.update(DataComponents.CUSTOM_DATA, vessel, tag -> {
                CompoundTag fragment = (tag.contains(FilledSoulVesselItem.SOUL_FRAGMENT_NBT, net.minecraft.nbt.Tag.TAG_COMPOUND) ? tag.getCompound(FilledSoulVesselItem.SOUL_FRAGMENT_NBT) : new CompoundTag());
                NbtCompat.putUuid(fragment, "uuid", recordUuid);
                fragment.putString("type", BuiltInRegistries.ENTITY_TYPE.getKey(livingTarget.getType()).toString());
                fragment.putDouble("max_health", livingTarget.getMaxHealth());
                tag.put(FilledSoulVesselItem.SOUL_FRAGMENT_NBT, fragment);
            });
            if (captureType.get() == SoulCaptureEvents.CaptureType.NORMAL) SoulHolderComponent.get(livingTarget).removeSoul();
            else livingTarget.hurt(livingTarget.damageSources().magic(), EmptySoulVesselItem.SOUL_AGGREGATE_STEALING_DAMAGE);
            if (!phenex.getInventory().add(vessel)) phenex.drop(vessel, false);
            phenex.sendSystemMessage(net.minecraft.network.chat.Component.literal("Soul stolen: " + livingTarget.getName().getString() + "."));
            return true;
        }
        phenex.sendSystemMessage(net.minecraft.network.chat.Component.literal("Roubar needs a living target."));
        return true;
    }

    /** Corromper's melee hit effect. */
    public static void onAttack(Player attacker, Entity target) {
        if (!(attacker instanceof ServerPlayer) || attacker.level().isClientSide()
                || !isPhenex(attacker) || !isAbilityActive(attacker, "corromper")) return;
        if (maybeAbilityCough((ServerPlayer) attacker)) {
            attacker.sendSystemMessage(net.minecraft.network.chat.Component.literal("§7* Phenex coughs ash; corruption sputters out *"));
            return;
        }
        if (target instanceof LivingEntity livingTarget && target != attacker) AttritionStatusEffect.apply(livingTarget, 1);
    }

    /**
     * Bare-handed Soul Rend punch when Phenex is holding a soul in hand:
     * slams the soul into the target for heavy magic damage, radial shockwave, heal, and Ash Lung cleanse.
     */
    public static boolean onBareHandSoulAttack(Player attacker, Entity target) {
        if (!(attacker instanceof ServerPlayer phenex) || phenex.level().isClientSide()) return false;
        if (!hasPhenexTag(phenex) || !AbilityLimiters.allows(phenex, LimitedAbility.PHENEX_SOUL_ATTACKS) || !phenex.getMainHandItem().isEmpty()) return false;
        if (!(target instanceof LivingEntity livingTarget) || !PhenexSoulEntity.isValidTarget(phenex, livingTarget)) {
            return false;
        }
        PlayerOrbitingSoulManager.OrbitingSoul held = PlayerOrbitingSoulManager.getHeldSoul(phenex);
        if (held == null) return false;

        if (isCoughing(phenex) || maybeAbilityCough(phenex)) {
            phenex.displayClientMessage(Component.literal("§7* Phenex coughs ash; Soul Rend sputters out *"), true);
            return true;
        }

        PlayerOrbitingSoulManager.consumeHeldSoul(phenex);
        boolean bound = held.origin() != null && held.origin().trapsPlayer();
        ServerLevel level = phenex.serverLevel();

        float damage = bound ? 13.5F : 10.5F;
        Vec3 hitPos = livingTarget.position().add(0.0D, livingTarget.getBbHeight() * 0.55D, 0.0D);
        Vec3 knockDir = hitPos.subtract(phenex.position());
        if (knockDir.lengthSqr() < 1e-4) {
            knockDir = phenex.getLookAngle();
        }
        knockDir = knockDir.normalize();
        double rendAngle = Math.atan2(knockDir.z, knockDir.x);

        PixelgoreCompat.hurtWithVoxelStyle(
            livingTarget,
            level.damageSources().indirectMagic(phenex, phenex),
            damage,
            "BLAST",
            rendAngle,
            bound ? 2.5F : 2.0F,
            0.0F,
            0.25F,
            true,
            knockDir.scale(1.1D)
        );
        livingTarget.igniteForSeconds(5.0F);
        livingTarget.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 140, 1, false, true, true));
        livingTarget.addEffect(new MobEffectInstance(MobEffects.GLOWING, 160, 0, false, true, true));
        int attritionLevels = isAbilityActive(phenex, "corromper") ? 2 : 1;
        AttritionStatusEffect.apply(livingTarget, attritionLevels);

        livingTarget.push(knockDir.x * 1.1D, 0.44D, knockDir.z * 1.1D);
        livingTarget.hurtMarked = true;

        // Radial soul shockwave around the struck victim
        for (LivingEntity splash : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(hitPos, hitPos).inflate(4.0D),
                e -> e != livingTarget && PhenexSoulEntity.isValidTarget(phenex, e)
                    && e.position().distanceToSqr(hitPos) <= 4.0D * 4.0D)) {
            Vec3 away = splash.position().subtract(hitPos);
            Vec3 dir = away.lengthSqr() < 1e-4 ? new Vec3(0.0D, 1.0D, 0.0D) : away.normalize();
            PixelgoreCompat.hurtWithVoxelStyle(
                splash,
                level.damageSources().indirectMagic(phenex, phenex),
                bound ? 6.5F : 5.0F,
                "CRUSH",
                Math.atan2(dir.z, dir.x),
                1.45F,
                true,
                dir.scale(0.85D)
            );
            splash.push(dir.x * 0.85D, 0.35D, dir.z * 0.85D);
            splash.hurtMarked = true;
        }

        phenex.heal(5.0F);
        phenex.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 50, 1, false, false, true));
        int ashBefore = getCorruption(phenex);
        if (ashBefore > 0) {
            addCorruption(phenex, -1);
        }

        SoulColorPalette.SoulColors colors = SoulColorPalette.derive(held.tintRgb());
        level.sendParticles(new DustParticleOptions(new Vector3f(
            SoulColorPalette.redF(colors.coreRgb()),
            SoulColorPalette.greenF(colors.coreRgb()),
            SoulColorPalette.blueF(colors.coreRgb())
        ), 1.4F), hitPos.x, hitPos.y, hitPos.z, 34, 0.55D, 0.55D, 0.55D, 0.06D);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, hitPos.x, hitPos.y, hitPos.z, 2, 0.25D, 0.2D, 0.25D, 0.0D);
        level.sendParticles(ParticleTypes.FLASH, hitPos.x, hitPos.y, hitPos.z, 2, 0.1D, 0.1D, 0.1D, 0.0D);
        level.sendParticles(ParticleTypes.END_ROD, hitPos.x, hitPos.y, hitPos.z, 14, 0.45D, 0.45D, 0.45D, 0.08D);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, hitPos.x, hitPos.y, hitPos.z, 22, 0.5D, 0.5D, 0.5D, 0.05D);
        PhenexSoulEntity.drawShockwaveRing(level, hitPos, knockDir, 2.2D, 24, held.tintRgb());
        level.playSound(null, hitPos.x, hitPos.y, hitPos.z,
            RequiemSoundEvents.PHENEX_SOUL_REND_IMPACT, SoundSource.PLAYERS, 1.15F, 1.0F);
        level.playSound(null, hitPos.x, hitPos.y, hitPos.z,
            RequiemSoundEvents.PHENEX_SOUL_RICOCHET, SoundSource.PLAYERS, 0.9F, 1.15F);
        RequiemNetworking.sendPhenexImpactFrame(level, hitPos, 26.0D, held.tintRgb(), 3, 1, 1.12F);
        phenex.swing(InteractionHand.MAIN_HAND, true);

        phenex.displayClientMessage(Component.literal(ashBefore > 0
            ? "§bSoul Rend! +5 HP | Ash Lung cleansed (-1)"
            : "§bSoul Rend! +5 HP"), true);
        return true;
    }

    /**
     * Bare-handed right-click soul attacks for Phenex:
     * <ul>
     *   <li>Holding a soul (standing): launches a ricocheting Soul Comet.</li>
     *   <li>Holding a soul (sneaking): anchors a pulling, shocking Soul Vortex.</li>
     *   <li>No held soul (sneaking, with orbiting souls): unleashes Soul Constellation Barrage.</li>
     * </ul>
     */
    public static boolean onBareHandRightClick(ServerPlayer phenex, boolean sneaking) {
        if (phenex == null || phenex.level().isClientSide()) return false;
        if (!hasPhenexTag(phenex) || !AbilityLimiters.allows(phenex, LimitedAbility.PHENEX_SOUL_ATTACKS) || !phenex.getMainHandItem().isEmpty()) return false;

        ServerLevel level = phenex.serverLevel();
        long now = level.getGameTime();
        if (now - phenex.getPersistentData().getLong(SOUL_ATTACK_TICK) < 6L) {
            return false;
        }

        PlayerOrbitingSoulManager.OrbitingSoul held = PlayerOrbitingSoulManager.getHeldSoul(phenex);
        if (held != null) {
            if (isCoughing(phenex) || maybeAbilityCough(phenex)) {
                phenex.displayClientMessage(Component.literal("§7* Phenex coughs ash; the soul sputters out *"), true);
                return true;
            }
            PlayerOrbitingSoulManager.consumeHeldSoul(phenex);
            phenex.getPersistentData().putLong(SOUL_ATTACK_TICK, now);
            boolean bound = held.origin() != null && held.origin().trapsPlayer();
            if (sneaking) {
                PhenexSoulEntity vortex = PhenexSoulEntity.createVortex(level, phenex, held.tintRgb(), bound);
                level.addFreshEntity(vortex);
                level.playSound(null, phenex.getX(), phenex.getY(), phenex.getZ(),
                    RequiemSoundEvents.PHENEX_SOUL_COMET_LAUNCH, SoundSource.PLAYERS, 0.9F, 0.8F);
                phenex.displayClientMessage(Component.literal("§bSoul Vortex unleashed!"), true);
            } else {
                PhenexSoulEntity comet = PhenexSoulEntity.createComet(level, phenex, held.tintRgb(), bound);
                level.addFreshEntity(comet);
                PhenexSoulEntity.drawShockwaveRing(level,
                    phenex.getEyePosition().add(phenex.getLookAngle().scale(0.9D)),
                    phenex.getLookAngle(), 0.75D, 14, held.tintRgb());
                level.playSound(null, phenex.getX(), phenex.getY(), phenex.getZ(),
                    RequiemSoundEvents.PHENEX_SOUL_COMET_LAUNCH, SoundSource.PLAYERS, 1.05F, 1.05F);
                phenex.displayClientMessage(Component.literal("§bSoul Comet launched!"), true);
            }
            phenex.swing(InteractionHand.MAIN_HAND, true);
            return true;
        }

        if (sneaking) {
            List<PlayerOrbitingSoulManager.OrbitingSoul> orbiting = PlayerOrbitingSoulManager.getOrbitingSouls(phenex);
            if (orbiting.isEmpty()) return false;
            if (isCoughing(phenex) || maybeAbilityCough(phenex)) {
                phenex.displayClientMessage(Component.literal("§7* Phenex coughs ash; the barrage sputters out *"), true);
                return true;
            }
            List<PlayerOrbitingSoulManager.OrbitingSoul> volley = PlayerOrbitingSoulManager.consumeSoulsForAttack(phenex, 6, false);
            if (volley.isEmpty()) return false;
            phenex.getPersistentData().putLong(SOUL_ATTACK_TICK, now);

            if (!phenex.onGround()) {
                phenex.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 22, 0, false, false, false));
            }
            List<LivingEntity> targets = selectBarrageTargets(level, phenex);
            int count = volley.size();
            Vec3 prevHalo = null;
            for (int i = 0; i < count; i++) {
                PlayerOrbitingSoulManager.OrbitingSoul soul = volley.get(i);
                boolean bound = soul.origin() != null && soul.origin().trapsPlayer();
                LivingEntity target = targets.isEmpty() ? null : targets.get(i % targets.size());
                float hoverAngle = (count == 1) ? 0.0F : Mth.lerp((float) i / (count - 1), -1.25F, 1.25F);
                PhenexSoulEntity seeker = PhenexSoulEntity.createSeeker(
                    level, phenex, soul.tintRgb(), bound, target, i * 3, hoverAngle);
                level.addFreshEntity(seeker);
                Vec3 haloPos = PhenexSoulEntity.computeHaloPos(phenex, hoverAngle);
                if (prevHalo != null) {
                    PhenexSoulEntity.drawSoulLightningArc(level, prevHalo, haloPos, soul.tintRgb(), 0.04D);
                }
                prevHalo = haloPos;
            }
            level.playSound(null, phenex.getX(), phenex.getY(), phenex.getZ(),
                RequiemSoundEvents.PHENEX_SOUL_BARRAGE_CHARGE, SoundSource.PLAYERS, 1.05F, 1.15F);
            phenex.swing(InteractionHand.MAIN_HAND, true);
            phenex.displayClientMessage(Component.literal("§bSoul Constellation Barrage (" + count + ")!"), true);
            return true;
        }
        return false;
    }

    private static List<LivingEntity> selectBarrageTargets(ServerLevel level, ServerPlayer phenex) {
        Vec3 eye = phenex.getEyePosition();
        Vec3 look = phenex.getLookAngle().normalize();
        AABB box = phenex.getBoundingBox().inflate(22.0D);
        return level.getEntitiesOfClass(LivingEntity.class, box, e -> PhenexSoulEntity.isValidTarget(phenex, e))
            .stream()
            .sorted(Comparator.comparingDouble(e -> {
                Vec3 to = e.position().add(0.0D, e.getBbHeight() * 0.5D, 0.0D).subtract(eye);
                double dist = Math.max(0.5D, to.length());
                double align = to.scale(1.0D / dist).dot(look);
                double hostilesBias = (e instanceof Enemy) ? -12.0D : 0.0D;
                return dist - align * 14.0D + hostilesBias;
            }))
            .limit(6)
            .toList();
    }

    private static void resolvePendingTarget(ServerPlayer player, String action, String input) {
        CompoundTag data = player.getPersistentData();
        boolean extinguish = "seize".equals(action);
        String lower = input.toLowerCase(Locale.ROOT);
        if (lower.startsWith("location ")) {
            String[] parts = input.trim().split("\\s+");
            if (parts.length != 4) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Use: location <x> <y> <z>."));
                return;
            }
            try {
                BlockPos pos = new BlockPos(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
                applyAtLocation(player, pos, extinguish);
                data.remove(PENDING_TARGET);
            } catch (NumberFormatException invalid) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Coordinates must be whole numbers."));
            }
            return;
        }
        if (lower.startsWith("entity ")) {
            String selector = input.substring("entity ".length()).trim();
            Entity entity = findEntity(player, selector);
            if (entity == null) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("No loaded entity or online player matched that name/UUID."));
                return;
            }
            if (extinguish) entity.clearFire(); else entity.igniteForSeconds(10.0F);
            data.remove(PENDING_TARGET);
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal((extinguish ? "Extinguished " : "Set on fire: ") + entity.getName().getString() + "."));
            return;
        }
        player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Use `entity <name-or-UUID>` or `location <x> <y> <z>`."));
    }

    private static Entity findEntity(ServerPlayer player, String selector) {
        MinecraftServer server = player.level().getServer();
        if (server == null || selector.isBlank()) return null;
        try {
            UUID uuid = UUID.fromString(selector);
            for (ServerLevel level : server.getAllLevels()) {
                Entity byUuid = level.getEntity(uuid);
                if (byUuid != null) return byUuid;
            }
        } catch (IllegalArgumentException ignored) { }
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            if (online.getGameProfile().getName().equalsIgnoreCase(selector)) return online;
        }
        AABB search = player.getBoundingBox().inflate(256.0);
        for (Entity entity : player.level().getEntitiesOfClass(Entity.class, search,
                candidate -> candidate.getName().getString().equalsIgnoreCase(selector))) return entity;
        return null;
    }

    private static void applyAtLocation(ServerPlayer player, BlockPos requested, boolean extinguish) {
        ServerLevel level = (ServerLevel) player.level();
        if (!level.getWorldBorder().isWithinBounds(requested.getX() + 0.5, requested.getZ() + 0.5)
                || requested.getY() < level.getMinBuildHeight() || requested.getY() >= level.getMaxBuildHeight()) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("That location is outside the world limits."));
            return;
        }
        BlockPos pos = requested;
        if (!extinguish) {
            if (!level.getBlockState(pos).isAir()) pos = pos.above();
            if (pos.getY() >= level.getMaxBuildHeight() || !level.getBlockState(pos).isAir()
                    || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
                SoulReactorSystem.agitateNearbyReactors(level, requested, 1.4F, 20 * 30);
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("There is no safe surface for fire at that location."));
                return;
            }
            level.setBlock(pos, Blocks.FIRE.defaultBlockState(), 3);
            SoulReactorSystem.agitateNearbyReactors(level, requested, 1.4F, 20 * 30);
        } else {
            if (level.getBlockState(pos).is(Blocks.FIRE) || level.getBlockState(pos).is(Blocks.SOUL_FIRE)) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        player.sendSystemMessage(net.minecraft.network.chat.Component.literal((extinguish ? "Fire cleared at " : "Fire ignited at ") + pos.getX() + " " + pos.getY() + " " + pos.getZ() + "."));
    }

    /** Toggle the tracker / run cough timers each server tick. */
    public static void tick(ServerPlayer player) {
        if (!isPhenex(player)) return;
        long time = player.level().getGameTime();
        int corruption = getCorruption(player);
        if (corruption > 0) {
            // Refresh the marker effect so White Vision can read the precise ash-lung level.
            player.addEffect(new MobEffectInstance(
                ladysnake.requiem.common.entity.effect.RequiemStatusEffects.ASH_LUNG,
                MobEffectInstance.INFINITE_DURATION, corruption - 1, false, false, true));
            if (!isCoughing(player)) {
                // Natural coughing is deliberately far less common than an ability-triggered cough.
                int naturalDenominator = Math.max(600, 6000 / corruption);
                if (player.getRandom().nextInt(naturalDenominator) == 0) cough(player);
            }
        } else {
            player.removeEffect(ladysnake.requiem.common.entity.effect.RequiemStatusEffects.ASH_LUNG);
        }
        if (player.getPersistentData().getBoolean(LOCATOR_ACTIVE) && time % 10 == 0) {
            guideToSoul(player);
        }
    }

    public static boolean maybeAbilityCough(ServerPlayer player) {
        int corruption = getCorruption(player);
        if (corruption <= 0) return false;
        int denominator = Math.max(2, (int) Math.round(25.0 - (corruption - 1) * (23.0 / 9.0)));
        if (player.getRandom().nextInt(denominator) == 0) {
            cough(player);
            return true;
        }
        return false;
    }

    private static void cough(ServerPlayer player) {
        int corruption = getCorruption(player);
        long until = player.level().getGameTime() + 30L;
        player.getPersistentData().putLong(COUGH_UNTIL, until);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.PANDA_SNEEZE, net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 0.7F);
        player.hurt(player.damageSources().magic(), 1.0F + corruption * 0.15F);
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, corruption >= 7 ? 1 : 0, false, true, true));
        player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 70, 0, false, true, false));
        if (player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ASH, player.getX() - player.getLookAngle().x * 0.25, player.getY() + 1.48,
                player.getZ() - player.getLookAngle().z * 0.25, 7, 0.035, 0.035, 0.035, 0.01);
        }
        player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§7* Phenex coughs ash; her powers falter *"));
    }

    private static void guideToSoul(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (server == null) return;
        String targetId = player.getPersistentData().getString(LOCATOR_TARGET);
        Entity target = null;
        try {
            UUID targetUuid = UUID.fromString(targetId);
            for (ServerLevel candidateLevel : server.getAllLevels()) {
                target = candidateLevel.getEntity(targetUuid);
                if (target != null) break;
            }
        } catch (IllegalArgumentException ignored) { }
        if (target == null) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Soul Locator: selected soul is not currently loaded. Shift-right-click to choose another target."), true);
            return;
        }
        if (target.level() != player.level()) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Soul Locator: " + target.getName().getString() + " is in another dimension (" + target.level().dimension().location() + ")."), true);
            return;
        }
        if (target instanceof ServerPlayer targetPlayer && !RemnantComponent.isIncorporeal(targetPlayer)
                && !LockiSpiritSystem.isAstralVisionActive(targetPlayer)) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Soul Locator: " + target.getName().getString() + " is currently embodied; their soul is not outside the body."), true);
            return;
        }
        Vec3 delta = target.position().subtract(player.position());
        double distance = Math.sqrt(delta.lengthSqr());
        double yaw = Math.toDegrees(Math.atan2(delta.z, delta.x)) - player.getYRot();
        yaw = ((yaw + 540.0) % 360.0) - 180.0;
        String direction = Math.abs(yaw) < 25 ? "ahead" : Math.abs(yaw) > 155 ? "behind" : yaw < 0 ? "to your left" : "to your right";
        player.displayClientMessage(net.minecraft.network.chat.Component.literal("Soul Locator: " + direction + " — " + target.getName().getString() + " (" + Math.round(distance) + " blocks)"), true);
    }

    /** Current Phenex corruption stacks from 0–10. */
    public static int getCorruption(Player player) {
        return Math.max(0, Math.min(10, player.getPersistentData().getInt(CORRUPTION)));
    }
    public static int addCorruption(Player player, int amount) {
        int next = Math.max(0, Math.min(10, getCorruption(player) + amount));
        player.getPersistentData().putInt(CORRUPTION, next);
        return next;
    }

    // =========================================================================
    // 1. Death Snapshot, Category-Randomized Inventory & 2,000-Block Rebirth
    // =========================================================================

    public static void onPhenexDeath(ServerPlayer phenex) {
        if (phenex == null) return;
        PossessionComponent possession = PossessionComponent.get(phenex);
        if (possession.isPossessionOngoing()) {
            possession.stopPossessing();
        }
        CompoundTag data = phenex.getPersistentData();
        data.putString(DEATH_DIM, phenex.level().dimension().location().toString());
        data.putDouble(DEATH_X, phenex.getX());
        data.putDouble(DEATH_Y, phenex.getY());
        data.putDouble(DEATH_Z, phenex.getZ());
        if (AbilityLimiters.allows(phenex, LimitedAbility.PHENEX_DEATH_INVENTORY)) {
            PhenexInventoryRandomizer.captureAndRandomizeOnDeath(phenex);
        }
    }

    public static void onPlayerClone(ServerPlayer original, ServerPlayer clone, boolean wasDeath) {
        if (original == null || clone == null) return;
        CompoundTag origData = original.getPersistentData();
        CompoundTag cloneData = clone.getPersistentData();

        if (origData.contains(CORRUPTION)) cloneData.putInt(CORRUPTION, origData.getInt(CORRUPTION));
        if (origData.contains(SELECTED_FLAME)) cloneData.putString(SELECTED_FLAME, origData.getString(SELECTED_FLAME));
        if (origData.contains(CURRENT_FLAME_DAMAGE)) cloneData.putFloat(CURRENT_FLAME_DAMAGE, origData.getFloat(CURRENT_FLAME_DAMAGE));
        if (origData.contains(PREV_FLAME_DAMAGE)) cloneData.putFloat(PREV_FLAME_DAMAGE, origData.getFloat(PREV_FLAME_DAMAGE));
        if (origData.contains(DEATH_DIM)) cloneData.putString(DEATH_DIM, origData.getString(DEATH_DIM));
        if (origData.contains(DEATH_X)) cloneData.putDouble(DEATH_X, origData.getDouble(DEATH_X));
        if (origData.contains(DEATH_Y)) cloneData.putDouble(DEATH_Y, origData.getDouble(DEATH_Y));
        if (origData.contains(DEATH_Z)) cloneData.putDouble(DEATH_Z, origData.getDouble(DEATH_Z));

        if (wasDeath && (hasPhenexTag(original) || PhenexInventoryRandomizer.hasPendingRestore(original.getUUID()))) {
            PhenexInventoryRandomizer.restoreOnClone(original, clone);
        }
    }

    /**
     * Generates a uniformly distributed 3D vector on a sphere of radius 2,000 blocks
     * (any direction: up, down, north, south, east, west, and 3D diagonals).
     */
    public static Vec3 computeRebirthOffset(net.minecraft.util.RandomSource random) {
        return computeRebirthOffset(random, REBIRTH_DISTANCE_BLOCKS);
    }

    public static Vec3 computeRebirthOffset(net.minecraft.util.RandomSource random, double distanceBlocks) {
        double[] off = HauresPhenexMath.computeRebirthOffset3D(random.nextDouble(), random.nextDouble());
        double scale = distanceBlocks / HauresPhenexMath.REBIRTH_DISTANCE_BLOCKS;
        return new Vec3(off[0] * scale, off[1] * scale, off[2] * scale);
    }

    /**
     * Handles messages typed into the "Abrir o Chat" bar on Phenex's DeathScreen.
     */
    public static void handleDeathChat(ServerPlayer player, String rawMessage) {
        if (player == null || rawMessage == null) return;
        String clean = normalizePhrase(rawMessage);
        if ("renascer".equals(clean)) {
            if (!hasPhenexTag(player)) return;
            rebirthPhenex(player, true);
            return;
        }
        if (player.getServer() != null && !rawMessage.isBlank()) {
            player.getServer().getPlayerList().broadcastSystemMessage(
                Component.literal("<" + player.getGameProfile().getName() + "> " + rawMessage.trim()),
                false
            );
        }
    }

    /**
     * Executes Phenex's "renascer" ability (from DeathScreen or while alive), teleporting
     * 2,000 blocks in any random 3D direction without requiring free space or a safe surface.
     */
    public static void rebirthPhenex(ServerPlayer player, boolean fromDeathScreen) {
        if (player == null || !hasPhenexTag(player)) return;
        if (!AbilityLimiters.allows(player, LimitedAbility.PHENEX_REBIRTH)) {
            player.sendSystemMessage(Component.translatable("requiem.limiter.ability_locked"));
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) return;

        ServerLevel targetLevel = player.serverLevel();
        double originX = player.getX();
        double originY = player.getY();
        double originZ = player.getZ();

        CompoundTag data = player.getPersistentData();
        if (fromDeathScreen && data.contains(DEATH_DIM)) {
            net.minecraft.resources.ResourceLocation dimId =
                net.minecraft.resources.ResourceLocation.tryParse(data.getString(DEATH_DIM));
            if (dimId != null) {
                ServerLevel savedDim = server.getLevel(
                    net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dimId));
                if (savedDim != null) {
                    targetLevel = savedDim;
                }
            }
            originX = data.getDouble(DEATH_X);
            originY = data.getDouble(DEATH_Y);
            originZ = data.getDouble(DEATH_Z);
        }

        double distance = AbilityLimiters.settings(player).getRebirthDistanceBlocks();
        Vec3 offset = computeRebirthOffset(player.getRandom(), distance);
        var border = targetLevel.getWorldBorder();
        double destX = Mth.clamp(originX + offset.x, border.getMinX() + 1.0D, border.getMaxX() - 1.0D);
        double destY = Mth.clamp(originY + offset.y, -20000000.0D, 20000000.0D);
        double destZ = Mth.clamp(originZ + offset.z, border.getMinZ() + 1.0D, border.getMaxZ() - 1.0D);

        ServerPlayer activePlayer = player;
        if (player.isDeadOrDying() || player.isRemoved()) {
            activePlayer = server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(
                activePlayer, new RequiemNetworking.PhenexDeathAccessPayload(false));
        } else {
            activePlayer.setHealth(activePlayer.getMaxHealth());
            activePlayer.clearFire();
        }

        // Direct 2,000-block 3D teleport with no free-space or safe-spot adjustments
        activePlayer.teleportTo(
            targetLevel,
            destX,
            destY,
            destZ,
            java.util.Set.of(),
            activePlayer.getYRot(),
            activePlayer.getXRot()
        );
        activePlayer.getPersistentData().remove(DEATH_DIM);

        targetLevel.sendParticles(ParticleTypes.FLAME, destX, destY + 1.0D, destZ, 45, 0.7D, 0.9D, 0.7D, 0.08D);
        targetLevel.sendParticles(ParticleTypes.LAVA, destX, destY + 1.0D, destZ, 12, 0.4D, 0.4D, 0.4D, 0.03D);
        targetLevel.playSound(null, destX, destY, destZ,
            SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 1.1F, 1.15F);

        activePlayer.sendSystemMessage(Component.translatable(
            "requiem.phenex.reborn",
            Math.round(destX), Math.round(destY), Math.round(destZ)
        ));
    }

    // =========================================================================
    // 2. Haures 10-Flame Selection & Divided-By-Previous Damage Calculation
    // =========================================================================

    /**
     * Pure deterministic formula: every time a different Haures fire type is selected,
     * its randomized damage is divided by the directly previous damage.
     */
    public static float computeNextDividedFlameDamage(float randomBaseDamage, float previousDamage) {
        return HauresPhenexMath.computeNextDividedFlameDamage(randomBaseDamage, previousDamage);
    }

    public static float selectHauresFlame(ServerPlayer player, HauresFlameType nextFlame, ItemStack stoneStack) {
        if (player == null || nextFlame == null) return 6.0F;
        CompoundTag data = player.getPersistentData();
        HauresFlameType previousFlame = HauresFlameType.byInput(data.getString(SELECTED_FLAME));
        float previousDamage = data.contains(CURRENT_FLAME_DAMAGE) ? data.getFloat(CURRENT_FLAME_DAMAGE) : 1.0F;

        float activeDamage;
        if (previousFlame != nextFlame || !data.contains(CURRENT_FLAME_DAMAGE)) {
            float rolled = Mth.nextFloat(player.getRandom(), 4.0F, 24.0F);
            activeDamage = computeNextDividedFlameDamage(rolled, previousDamage);
            data.putString(SELECTED_FLAME, nextFlame.id());
            data.putFloat(PREV_FLAME_DAMAGE, previousDamage);
            data.putFloat(CURRENT_FLAME_DAMAGE, activeDamage);

            player.displayClientMessage(Component.translatable(
                "requiem.phenex.flame_switched",
                Component.translatable(nextFlame.translationKey()),
                String.format(Locale.ROOT, "%.2f", rolled),
                String.format(Locale.ROOT, "%.2f", previousDamage),
                String.format(Locale.ROOT, "%.2f", activeDamage)
            ), true);
        } else {
            activeDamage = previousDamage;
        }

        if (stoneStack != null && !stoneStack.isEmpty()) {
            ladysnake.requiem.common.item.HauresFlamingStoneItem.setFlameType(stoneStack, nextFlame);
            ladysnake.requiem.common.item.HauresFlamingStoneItem.setRecordedDamage(stoneStack, activeDamage);
        }
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
            SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.55F, 1.35F);
        return activeDamage;
    }

    /**
     * Automatically detects when Phenex switches to holding a forged {@code HauresFlamingStoneItem}
     * of a different Haures flame color in hand, rolling the new divided-by-previous flame damage!
     */
    public static void tickHeldStoneSelection(ServerPlayer player) {
        if (player == null || player.tickCount % 5 != 0 || !hasPhenexTag(player)) return;
        if (!AbilityLimiters.allows(player, LimitedAbility.PHENEX_FLAMING_STONES)) return;
        ItemStack held = player.getMainHandItem();
        if (!held.is(RequiemItems.HAURES_FLAMING_STONE)) {
            held = player.getOffhandItem();
            if (!held.is(RequiemItems.HAURES_FLAMING_STONE)) return;
        }
        HauresFlameType stoneFlame = ladysnake.requiem.common.item.HauresFlamingStoneItem.getFlameType(held);
        HauresFlameType currentSelected = HauresFlameType.byInput(player.getPersistentData().getString(SELECTED_FLAME));
        if (currentSelected != stoneFlame || !player.getPersistentData().contains(CURRENT_FLAME_DAMAGE)) {
            selectHauresFlame(player, stoneFlame, held);
        } else {
            float currentDmg = player.getPersistentData().getFloat(CURRENT_FLAME_DAMAGE);
            if (Math.abs(ladysnake.requiem.common.item.HauresFlamingStoneItem.getRecordedDamage(held) - currentDmg) > 0.01F) {
                ladysnake.requiem.common.item.HauresFlamingStoneItem.setRecordedDamage(held, currentDmg);
            }
        }
    }

    /**
     * In-world forging: throwing 1 {@link FilledSoulVesselItem} into any {@code pixelgore:haures_fire}
     * block consumes 1 Filled Soul Vessel and crafts 1 {@code HauresFlamingStoneItem} of that exact
     * Haures fire's {@link HauresFlameType} before the fire can destroy the item entity.
     */
    public static boolean tryForgeFilledVesselInHauresFire(net.minecraft.world.entity.item.ItemEntity itemEntity) {
        if (itemEntity == null || itemEntity.level().isClientSide() || itemEntity.isRemoved()) return false;
        ItemStack stack = itemEntity.getItem();
        if (stack.isEmpty() || !(stack.getItem() instanceof FilledSoulVesselItem)) return false;
        if (!(itemEntity.level() instanceof ServerLevel level)) return false;
        if (!AbilityLimiters.allows(level.getServer(), LimitedAbility.PHENEX_FLAMING_STONES)) return false;

        AABB box = itemEntity.getBoundingBox().inflate(0.08D);
        int minX = Mth.floor(box.minX);
        int maxX = Mth.floor(box.maxX);
        int minY = Mth.floor(box.minY);
        int maxY = Mth.floor(box.maxY);
        int minZ = Mth.floor(box.minZ);
        int maxZ = Mth.floor(box.maxZ);

        BlockPos foundFirePos = null;
        HauresFlameType foundFlame = null;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        outer:
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    var state = level.getBlockState(cursor);
                    Optional<HauresFlameType> flameOpt = PixelgoreCompat.readHauresFireType(state);
                    if (flameOpt.isPresent()) {
                        foundFirePos = cursor.immutable();
                        foundFlame = flameOpt.get();
                        break outer;
                    }
                }
            }
        }
        if (foundFirePos == null || foundFlame == null) return false;

        ItemStack forgedStone = ladysnake.requiem.common.item.HauresFlamingStoneItem.createForFlame(foundFlame, 1);
        if (stack.getCount() <= 1) {
            itemEntity.setItem(forgedStone);
            itemEntity.clearFire();
            itemEntity.setInvulnerable(true);
            itemEntity.setPickUpDelay(10);
            itemEntity.setPos(foundFirePos.getX() + 0.5D, foundFirePos.getY() + 0.45D, foundFirePos.getZ() + 0.5D);
            itemEntity.setDeltaMovement(0.0D, 0.28D, 0.0D);
            itemEntity.hurtMarked = true;
        } else {
            ItemStack remainder = stack.copy();
            remainder.shrink(1);
            itemEntity.setItem(remainder);
            itemEntity.clearFire();
            net.minecraft.world.entity.item.ItemEntity spawned = new net.minecraft.world.entity.item.ItemEntity(
                level,
                foundFirePos.getX() + 0.5D,
                foundFirePos.getY() + 0.45D,
                foundFirePos.getZ() + 0.5D,
                forgedStone
            );
            spawned.setInvulnerable(true);
            spawned.setPickUpDelay(10);
            spawned.setDeltaMovement(0.0D, 0.28D, 0.0D);
            level.addFreshEntity(spawned);
        }

        Vec3 center = Vec3.atCenterOf(foundFirePos);
        PixelgoreCompat.spawnHauresFlameParticles(level, center, foundFlame, 22, 0.32D);
        level.sendParticles(ParticleTypes.SOUL, center.x, center.y + 0.2D, center.z, 14, 0.22D, 0.25D, 0.22D, 0.04D);
        level.playSound(null, foundFirePos, SoundEvents.SOUL_ESCAPE.value(), SoundSource.BLOCKS, 1.15F, 1.2F);
        level.playSound(null, foundFirePos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.9F, 1.1F);
        return true;
    }

    public static HauresFlameType resolveStoneFlame(ServerPlayer player, ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (tag.contains(ladysnake.requiem.common.item.HauresFlamingStoneItem.NBT_FLAME_TYPE)) {
            HauresFlameType fromStack = HauresFlameType.byInput(
                tag.getString(ladysnake.requiem.common.item.HauresFlamingStoneItem.NBT_FLAME_TYPE));
            if (fromStack != null) return fromStack;
        }
        HauresFlameType fromPlayer = HauresFlameType.byInput(player.getPersistentData().getString(SELECTED_FLAME));
        if (fromPlayer != null) return fromPlayer;
        HauresFlameType fromPixelgore = PixelgoreCompat.getActiveHauresFlame(player);
        return fromPixelgore != null ? fromPixelgore : HauresFlameType.CARMINE;
    }

    public static float resolveStoneDamage(ServerPlayer player, HauresFlameType flame, ItemStack stack) {
        CompoundTag data = player.getPersistentData();
        HauresFlameType currentSelected = HauresFlameType.byInput(data.getString(SELECTED_FLAME));
        if (currentSelected != flame || !data.contains(CURRENT_FLAME_DAMAGE)) {
            return selectHauresFlame(player, flame, stack);
        }
        float dmg = data.getFloat(CURRENT_FLAME_DAMAGE);
        return dmg > 0.0F ? dmg : 6.0F;
    }

    // =========================================================================
    // 3. Dual-Hand Soul Mixing ("Misturar Almas") with 2-Chunk Random Body Flee
    // =========================================================================

    public static boolean tryMixHeldSouls(ServerPlayer phenex, @org.jetbrains.annotations.Nullable Mob clickedTarget) {
        if (phenex == null || !hasPhenexTag(phenex) || !(phenex.level() instanceof ServerLevel level)) return false;
        if (!AbilityLimiters.allows(phenex, LimitedAbility.PHENEX_SOUL_MIXING)) {
            phenex.sendSystemMessage(Component.translatable("requiem.limiter.ability_locked"));
            return true;
        }

        ItemStack mainStack = phenex.getMainHandItem();
        ItemStack offStack = phenex.getOffhandItem();
        if (!(mainStack.getItem() instanceof FilledSoulVesselItem)
                || !(offStack.getItem() instanceof FilledSoulVesselItem)) {
            return false;
        }

        Optional<net.minecraft.world.entity.EntityType<?>> typeAOpt = FilledSoulVesselItem.getContainedEntityType(mainStack);
        Optional<net.minecraft.world.entity.EntityType<?>> typeBOpt = FilledSoulVesselItem.getContainedEntityType(offStack);
        if (typeAOpt.isEmpty() || typeBOpt.isEmpty()) {
            phenex.sendSystemMessage(Component.translatable("requiem.phenex.mix_souls.invalid_vessels"));
            return true;
        }
        net.minecraft.world.entity.EntityType<?> typeA = typeAOpt.get();
        net.minecraft.world.entity.EntityType<?> typeB = typeBOpt.get();
        if (typeA == typeB) {
            phenex.sendSystemMessage(Component.translatable("requiem.phenex.mix_souls.same_type"));
            return true;
        }

        double fleeRadius = AbilityLimiters.settings(phenex).getSoulFleeRadiusBlocks();
        Vec3 searchOrigin = clickedTarget != null ? clickedTarget.position() : phenex.position();
        AABB twoChunkBox = new AABB(searchOrigin, searchOrigin).inflate(fleeRadius);
        List<Mob> candidates = level.getEntitiesOfClass(Mob.class, twoChunkBox, mob ->
            mob.isAlive()
                && !mob.isRemoved()
                && mob != clickedTarget
                && mob.position().distanceToSqr(searchOrigin) <= fleeRadius * fleeRadius
        );

        if (candidates.isEmpty()) {
            phenex.sendSystemMessage(Component.translatable("requiem.phenex.mix_souls.no_flee_body"));
            return true;
        }

        Mob recipient = candidates.get(phenex.getRandom().nextInt(candidates.size()));
        double hpA = FilledSoulVesselItem.getContainedSoulMaxHealth(mainStack);
        double hpB = FilledSoulVesselItem.getContainedSoulMaxHealth(offStack);
        double summedMaxHp = Mth.clamp(hpA + hpB, 1.0D, 1024.0D);

        var maxHpAttr = recipient.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
        if (maxHpAttr != null) {
            maxHpAttr.removeModifiers();
            maxHpAttr.setBaseValue(summedMaxHp);
        }
        recipient.setHealth((float) summedMaxHp);
        recipient.addEffect(new MobEffectInstance(MobEffects.GLOWING, 120, 0, false, true, true));

        String idA = BuiltInRegistries.ENTITY_TYPE.getKey(typeA).toString();
        String idB = BuiltInRegistries.ENTITY_TYPE.getKey(typeB).toString();
        recipient.getPersistentData().putString("requiem:mixed_soul_a", idA);
        recipient.getPersistentData().putString("requiem:mixed_soul_b", idB);
        recipient.getPersistentData().putDouble("requiem:mixed_soul_hp", summedMaxHp);

        if (recipient instanceof net.minecraft.world.entity.PathfinderMob pathfinder) {
            ladysnake.requiem.common.construct.ai.SoulAiManager.injectSoul(pathfinder, idA, phenex);
        }

        // Visual beams emerging from the soul in main hand and the soul in offhand
        Vec3 eye = phenex.getEyePosition();
        Vec3 look = phenex.getLookAngle().normalize();
        Vec3 right = look.cross(new Vec3(0.0D, 1.0D, 0.0D));
        if (right.lengthSqr() < 1e-4) right = new Vec3(1.0D, 0.0D, 0.0D);
        else right = right.normalize();

        Vec3 rightHandPos = eye.add(right.scale(0.36D)).add(0.0D, -0.22D, 0.0D).add(look.scale(0.45D));
        Vec3 leftHandPos = eye.subtract(right.scale(0.36D)).add(0.0D, -0.22D, 0.0D).add(look.scale(0.45D));
        Vec3 nexusPos = clickedTarget != null
            ? clickedTarget.position().add(0.0D, clickedTarget.getBbHeight() * 0.55D, 0.0D)
            : eye.add(look.scale(1.6D));
        Vec3 destPos = recipient.position().add(0.0D, recipient.getBbHeight() * 0.55D, 0.0D);

        drawSoulStream(level, rightHandPos, nexusPos, ParticleTypes.SOUL_FIRE_FLAME, 12);
        drawSoulStream(level, leftHandPos, nexusPos, ParticleTypes.SOUL, 12);
        drawSoulStream(level, nexusPos, destPos, ParticleTypes.SCULK_SOUL, 28);

        level.sendParticles(ParticleTypes.SOUL, destPos.x, destPos.y, destPos.z, 26, 0.4D, 0.5D, 0.4D, 0.06D);
        level.playSound(null, nexusPos.x, nexusPos.y, nexusPos.z,
            SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.25F, 0.85F);
        level.playSound(null, destPos.x, destPos.y, destPos.z,
            RequiemSoundEvents.ITEM_FILLED_VESSEL_USE, SoundSource.NEUTRAL, 1.3F, 1.15F);

        if (!phenex.getAbilities().instabuild) {
            phenex.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RequiemItems.EMPTY_SOUL_VESSEL));
            phenex.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(RequiemItems.EMPTY_SOUL_VESSEL));
        }
        phenex.swing(InteractionHand.MAIN_HAND, true);

        phenex.sendSystemMessage(Component.translatable(
            "requiem.phenex.mix_souls.fled_success",
            typeA.getDescription(),
            typeB.getDescription(),
            recipient.getName(),
            String.format(Locale.ROOT, "%.1f", summedMaxHp)
        ));
        return true;
    }

    private static void drawSoulStream(
        ServerLevel level,
        Vec3 from,
        Vec3 to,
        net.minecraft.core.particles.SimpleParticleType particle,
        int steps
    ) {
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / Math.max(1, steps);
            double arc = Math.sin(t * Math.PI) * 0.45D;
            double px = Mth.lerp(t, from.x, to.x);
            double py = Mth.lerp(t, from.y, to.y) + arc;
            double pz = Mth.lerp(t, from.z, to.z);
            level.sendParticles(particle, px, py, pz, 1, 0.03D, 0.03D, 0.03D, 0.005D);
        }
    }
}
