package ladysnake.requiem.client;

import ladysnake.requiem.Requiem;
import com.mojang.blaze3d.platform.InputConstants;
import ladysnake.requiem.api.v1.entity.ability.AbilityType;
import ladysnake.requiem.api.v1.entity.ability.MobAbilityController;
import ladysnake.requiem.api.v1.entity.MovementConfig;
import ladysnake.requiem.api.v1.entity.MovementRegistry;
import ladysnake.requiem.api.v1.possession.PossessionComponent;
import ladysnake.requiem.api.v1.remnant.RemnantComponent;
import ladysnake.requiem.client.particle.GenericRequiemParticle;
import ladysnake.requiem.client.particle.GhostParticle;
import ladysnake.requiem.client.render.entity.MorticianEntityRenderer;
import ladysnake.requiem.client.render.entity.SmokeWraithRenderer;
import ladysnake.requiem.client.render.entity.PlayerShellEntityRenderer;
import ladysnake.requiem.client.render.entity.HomunculusEntityRenderer;
import ladysnake.requiem.client.render.entity.ImmortalHomunculusEntityRenderer;
import ladysnake.requiem.client.model.HomunculusModel;
import ladysnake.requiem.client.model.ImmortalHomunculusModel;
import ladysnake.requiem.core.possession.PossessionComponentImpl;
import ladysnake.requiem.common.entity.RequiemEntities;
import ladysnake.requiem.common.entity.effect.RequiemStatusEffects;
import ladysnake.requiem.common.network.RequiemNetworking;
import ladysnake.requiem.client.network.ClientMessageHandling;
import ladysnake.requiem.common.particle.RequiemParticleTypes;
import ladysnake.requiem.common.particle.WispTrailParticleEffect;
import ladysnake.requiem.common.sharedbody.SharedBodyClientState;
import ladysnake.requiem.common.sharedbody.SharedBodyNetworking;
import ladysnake.requiem.core.ability.PlayerAbilityController;
import ladysnake.requiem.core.entity.SoulHolderComponent;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.entity.PiglinRenderer;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import com.mojang.blaze3d.systems.RenderSystem;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

public final class RequiemClient {

    public static final ResourceLocation SPECTRE_POST_EFFECT = ResourceLocation.fromNamespaceAndPath("requiem", "spectre");
    public static final ResourceLocation SPECTRE_VIGNETTE = ResourceLocation.fromNamespaceAndPath("requiem", "textures/gui/spectre_vignette.png");
    public static final ResourceLocation LOCKI_SPIRIT_POST_EFFECT = ResourceLocation.fromNamespaceAndPath("requiem", "locki_spirit");
    public static final ResourceLocation LOCKI_APPLE_POST_EFFECT = ResourceLocation.fromNamespaceAndPath("requiem", "locki_apple_vision");
    public static final ResourceLocation LOCKI_WHITE_VISION_POST_EFFECT = ResourceLocation.fromNamespaceAndPath("requiem", "locki_white_vision");
    public static final ResourceLocation NUCLEUS_POST_EFFECT = ResourceLocation.fromNamespaceAndPath("requiem", "nucleus_transition");

    /** Opacity of a mob driven through Shared Body, so it never fully blocks the player's view. */
    private static final float SHARED_BODY_MIN_ALPHA = 0.18F;
    /** Angular distance (radians) over which a driven mob fades back to full opacity. */
    private static final double SHARED_BODY_FADE_RADIANS = Math.toRadians(24.0);

    private static ResourceLocation activePostEffect;
    private static boolean parmenidesPreviewKeyDown;
    private static int parmenidesPreviewRequestCooldown;
    private static int parmenidesPreviewRequestedChunkX = Integer.MIN_VALUE;
    private static int parmenidesPreviewRequestedChunkZ = Integer.MIN_VALUE;
    private static int parmenidesPreviewDimension = -1;
    private static boolean amonFutureAltDown;

    public static ResourceLocation activePostEffect() {
        return activePostEffect;
    }

    public static void applyPostEffect(ResourceLocation effect) {
        Minecraft mc = Minecraft.getInstance();
        if (effect == null) {
            if (activePostEffect != null) {
                mc.gameRenderer.shutdownEffect();
                activePostEffect = null;
            }
        } else if (!effect.equals(activePostEffect)) {
            try {
                mc.gameRenderer.loadEffect(effect);
                activePostEffect = effect;
            } catch (Exception e) {
                ladysnake.requiem.Requiem.LOGGER.warn("Failed to load post effect shader {}: {}", effect, e.getMessage());
                activePostEffect = effect;
            }
        }
    }

    public static KeyMapping DISSOCIATION_KEY;
    public static KeyMapping CONSTRUCT_ACTION_KEY;
    public static KeyMapping CONSTRUCT_SECONDARY_KEY;
    public static KeyMapping AMON_FUTURE_KEY;

    public static void init(IEventBus modEventBus) {
        modEventBus.addListener(ClientMessageHandling::registerPayloadHandlers);
        modEventBus.addListener(ladysnake.requiem.client.gui.LimiterScreen::register);
        modEventBus.addListener(RequiemClient::onRegisterRenderers);
        modEventBus.addListener(RequiemClient::onRegisterLayerDefinitions);
        modEventBus.addListener(RequiemClient::onRegisterKeyMappings);
        modEventBus.addListener(ladysnake.requiem.client.god.AmonPastClient::addLayers);
        modEventBus.addListener(RequiemClient::onRegisterParticleProviders);
        modEventBus.addListener(RequiemClient::onRegisterItemColors);
        modEventBus.addListener(ladysnake.requiem.client.marbas.CannabisVisionEffect::registerReloadListener);
        NeoForge.EVENT_BUS.addListener(RequiemClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,
            ladysnake.requiem.client.marbas.BuzzMusic::selectMusic);
        NeoForge.EVENT_BUS.addListener(RequiemClient::onRenderPlayerPre);
        ladysnake.requiem.common.god.GodAbilitySystem.registerClientHooks(
            ladysnake.requiem.client.god.GodClientState::isGod,
            ladysnake.requiem.client.god.GodClientState::primaryColor,
            ladysnake.requiem.client.god.GodClientState::secondaryColor
        );
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.GodClientState::onRenderPlayerPost);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.GodClientState::onRenderLevelStage);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.AmonProjectionRenderer::render);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.AmonFutureSimulationClient::renderWorld);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.AmonPastClient::renderFusion);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.AmonPastClient::widenFov);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.AmonPastClient::addDeathButton);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.GodClientState::onClientChat);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.GodBlessedGroundRenderer::render);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.GodCutsceneClientState::onMouseButtonPre);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.GodCutsceneClientState::onKeyInput);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.GodCutsceneClientState::onComputeCameraAngles);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.GodCutsceneClientState::onComputeFov);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.GodCutsceneClientState::onComputeFogColor);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.GodCutsceneClientState::onRenderFog);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.GodCutsceneRenderer::onRenderLivingPre);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.GodCutsceneRenderer::onRenderLivingPost);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.GodCutsceneRenderer::onRenderHand);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.GodDomainEnvironmentRenderer::onRenderLevelStage);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.god.GodDustTransitionRenderer::onRenderLevelStage);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.render.ParmenidesChunkPreviewRenderer::render);
        NeoForge.EVENT_BUS.addListener(RequiemClient::onRenderLivingPre);
        NeoForge.EVENT_BUS.addListener(RequiemClient::onRenderHand);
        NeoForge.EVENT_BUS.addListener(RequiemClient::onRenderGuiPre);
        NeoForge.EVENT_BUS.addListener(RequiemClient::onRenderGuiPost);
        NeoForge.EVENT_BUS.addListener(RequiemClient::onInteractionKeyMapping);
        NeoForge.EVENT_BUS.addListener(RequiemClient::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.render.SpeechBubbleRenderer::renderWorldBubbles);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.render.ExtractedSoulRenderer::renderWorldOrbs);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.render.ExtractedSoulRenderer::onRenderHand);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.render.PhenexImpactFrameClient::renderWorld);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.render.PhenexImpactFrameClient::onComputeFov);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.render.PhenexImpactFrameClient::onComputeCameraAngles);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.locki.SoulReactorTrapClientState::onRenderHand);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.locki.SoulReactorTrapClientState::onRenderPlayerPre);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.locki.SoulReactorTrapClientState::onMovementInput);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.locki.SoulReactorTrapClientState::onKeyInput);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.locki.SoulReactorTrapClientState::onMouseButtonPre);
        NeoForge.EVENT_BUS.addListener(RequiemClient::onItemTooltip);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.locki.PhenexDeathClient::onDeathScreenInit);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.locki.PhenexDeathClient::onDeathScreenRender);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.locki.PhenexDeathClient::onDeathScreenKeyPressed);
        NeoForge.EVENT_BUS.addListener(ladysnake.requiem.client.locki.PhenexDeathClient::onDeathScreenCharTyped);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(RequiemEntities.CURED_VILLAGER, VillagerRenderer::new);
        event.registerEntityRenderer(RequiemEntities.CURED_PIGLIN, context -> new ladysnake.requiem.client.render.entity.CuredPiglinRenderer(context, ModelLayers.PIGLIN, ModelLayers.PIGLIN_INNER_ARMOR, ModelLayers.PIGLIN_OUTER_ARMOR, false, false));
        event.registerEntityRenderer(RequiemEntities.CURED_PIGLIN_BRUTE, context -> new ladysnake.requiem.client.render.entity.CuredPiglinRenderer(context, ModelLayers.PIGLIN_BRUTE, ModelLayers.PIGLIN_BRUTE_INNER_ARMOR, ModelLayers.PIGLIN_BRUTE_OUTER_ARMOR, false, true));
        event.registerEntityRenderer(RequiemEntities.MORTICIAN, MorticianEntityRenderer::new);
        event.registerEntityRenderer(RequiemEntities.SMOKE_WRAITH, SmokeWraithRenderer::new);
        event.registerEntityRenderer(RequiemEntities.RELEASED_SOUL, NoopRenderer::new);
        event.registerEntityRenderer(RequiemEntities.OBELISK_SOUL, NoopRenderer::new);

        EntityType<? extends AbstractClientPlayer> shellType = (EntityType) RequiemEntities.PLAYER_SHELL;
        event.registerEntityRenderer(shellType, PlayerShellEntityRenderer::new);
        event.registerEntityRenderer(RequiemEntities.ROBOTIC_CONSTRUCT, ladysnake.requiem.client.render.entity.RoboticConstructRenderer::new);
        event.registerEntityRenderer(RequiemEntities.HOMUNCULUS, HomunculusEntityRenderer::new);
        event.registerEntityRenderer(RequiemEntities.IMMORTAL_HOMUNCULUS, ImmortalHomunculusEntityRenderer::new);
        event.registerEntityRenderer(RequiemEntities.WHIP_LASH, ladysnake.requiem.client.render.entity.WhipLashRenderer::new);
        event.registerEntityRenderer(RequiemEntities.PHENEX_SOUL, ladysnake.requiem.client.render.entity.PhenexSoulRenderer::new);
        event.registerEntityRenderer(RequiemEntities.HAURES_FLAMING_STONE, ladysnake.requiem.client.render.entity.HauresFlamingStoneRenderer::new);
        event.registerBlockEntityRenderer(
            ladysnake.requiem.common.block.RequiemBlockEntities.SOUL_REACTOR,
            ladysnake.requiem.client.render.SoulReactorBlockEntityRenderer::new
        );
    }

    public static void onRegisterLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(ladysnake.requiem.client.model.SmokeWraithModel.CREST_LAYER, ladysnake.requiem.client.model.SmokeWraithModel::createCrestLayer);
        event.registerLayerDefinition(HomunculusModel.LAYER_LOCATION, HomunculusModel::createBodyLayer);
        event.registerLayerDefinition(ImmortalHomunculusModel.LAYER_LOCATION, ImmortalHomunculusModel::createBodyLayer);
    }

    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        DISSOCIATION_KEY = new KeyMapping(
            "key.requiem.dissociation",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_COMMA,
            "key.categories.gameplay"
        );
        event.register(DISSOCIATION_KEY);

        CONSTRUCT_ACTION_KEY = new KeyMapping(
            "key.requiem.construct_action",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_R,
            "key.categories.gameplay"
        );
        event.register(CONSTRUCT_ACTION_KEY);

        CONSTRUCT_SECONDARY_KEY = new KeyMapping(
            "key.requiem.construct_secondary",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            "key.categories.gameplay"
        );
        event.register(CONSTRUCT_SECONDARY_KEY);

        AMON_FUTURE_KEY = new KeyMapping(
            "key.requiem.amon_future",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_LEFT_ALT,
            "key.categories.gameplay"
        );
        event.register(AMON_FUTURE_KEY);
    }

    public static void onRegisterParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(RequiemParticleTypes.GHOST, GhostParticle.Provider::new);
        event.registerSpriteSet(RequiemParticleTypes.ATTRITION, GenericRequiemParticle.SimpleProvider::new);
        event.registerSpriteSet(RequiemParticleTypes.ATTUNED, GenericRequiemParticle.SimpleProvider::new);
        event.registerSpriteSet(RequiemParticleTypes.CURE, GenericRequiemParticle.SimpleProvider::new);
        event.registerSpriteSet(RequiemParticleTypes.PENANCE, GenericRequiemParticle.SimpleProvider::new);
        event.registerSpriteSet(RequiemParticleTypes.OBELISK_SOUL, GenericRequiemParticle.SimpleProvider::new);
        event.registerSpriteSet(RequiemParticleTypes.SOUL_TRAIL, GenericRequiemParticle.WispTrailProvider::new);
        event.registerSpriteSet(RequiemParticleTypes.ENTITY_DUST, GenericRequiemParticle.EntityDustProvider::new);
        event.registerSpriteSet(RequiemParticleTypes.GOD_BLESSED, ladysnake.requiem.client.particle.GodBlessedParticle.Provider::new);
    }

    public static void onRegisterItemColors(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Item event) {
        event.register(
            (stack, tintIndex) -> tintIndex == 0 ? ladysnake.requiem.common.god.GodTintedAxeHelper.getAnimatedTintColor(stack) : 0xFFFFFFFF,
            Items.IRON_AXE
        );
        event.register(
            (stack, tintIndex) -> {
                if (tintIndex != 1) return 0xFFFFFFFF;
                ladysnake.requiem.common.locki.HauresFlameType flame =
                    ladysnake.requiem.common.item.HauresFlamingStoneItem.getFlameType(stack);
                int rgb = flame == ladysnake.requiem.common.locki.HauresFlameType.BLACK ? 0x3C1F52 : flame.rgb();
                return 0xFF000000 | rgb;
            },
            ladysnake.requiem.common.item.RequiemItems.HAURES_FLAMING_STONE
        );
    }

    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        if (ladysnake.requiem.client.god.GodDustTransitionRenderer.shouldHidePlayerDuringMaterialize(player.getId())
                || ladysnake.requiem.client.locki.LockiClientState.isInvisibleMode(player.getId())
                || PossessionComponent.get(player).isPossessionOngoing()) {
            event.setCanceled(true);
        }
    }

    public static void onRenderHand(RenderHandEvent event) {
        // The local Locki avatar is not the fruit's carrier, so its first-person arms would be misleading.
        if (ladysnake.requiem.client.locki.LockiClientState.isLockiModeActive()
                && "apple".equals(ladysnake.requiem.client.locki.LockiClientState.mode())
                && ladysnake.requiem.client.locki.LockiClientState.cameraMode() == 2) {
            event.setCanceled(true);
        }
    }

    public static void onItemTooltip(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event) {
        if (!ladysnake.requiem.compat.PixelgoreCompat.isDemonicBrainItem(event.getItemStack())) return;
        var origin = ladysnake.requiem.compat.PixelgoreCompat.readBrainOrigin(event.getItemStack());
        if (origin.trapsPlayer()) {
            String name = origin.sourceName().isBlank() ? "Player" : origin.sourceName();
            event.getToolTip().add(net.minecraft.network.chat.Component.literal(
                "§bSource: " + name + " (Live / Marbas Surgery)"));
        }
        event.getToolTip().add(net.minecraft.network.chat.Component.literal(
            "§7Phenex: Place down or drop, then break with bare hand to extract souls."));
    }

    public static void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.getCameraType().isFirstPerson() || mc.player == null) {
            return;
        }

        // In ordinary possession the camera is attached to the host mob. Hide that host's
        // model in first person as well as the Shared Body controlled entity.
        PossessionComponent possession = PossessionComponent.get(mc.player);
        Mob possessedHost = possession.isPossessionOngoing() ? possession.getHost() : null;
        if (SharedBodyClientState.isControlled(event.getEntity().getId())
                || event.getEntity() == possessedHost) {
            event.setCanceled(true);
        }
    }

    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        if (ladysnake.requiem.client.god.AmonPastClient.isTimelineOpen()) {
            event.setCanceled(true);
            return;
        }
        ladysnake.requiem.client.marbas.CannabisVisionEffect.render(event);
        if (ladysnake.requiem.client.marbas.MarbasRealityDegradationState.getImpactFrameTicks() > 0) {
            ladysnake.requiem.client.marbas.MarbasRealityDegradationState.renderImpactFrame(event.getGuiGraphics());
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && (RemnantComponent.isIncorporeal(mc.player)
                || ParmenidesClientState.isOutOfBodyBody(mc.player.getId()))) {
            renderCyanVignette(event.getGuiGraphics());
        }
    }

    public static void renderCyanVignette(GuiGraphics graphics) {
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        graphics.blit(SPECTRE_VIGNETTE, 0, 0, width, height, 0.0F, 0.0F, 256, 256, 256, 256);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        ladysnake.requiem.client.render.SpeechBubbleRenderer.renderHudBubble(event.getGuiGraphics());
        ladysnake.requiem.client.god.GodChatHudRenderer.render(
            event.getGuiGraphics(), event.getPartialTick().getGameTimeDeltaPartialTick(false));
        ladysnake.requiem.client.god.GodCutsceneRenderer.renderHud(
            event.getGuiGraphics(), event.getPartialTick());
        ladysnake.requiem.client.locki.SoulReactorTrapClientState.renderHudOverlay(event.getGuiGraphics());
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !RemnantComponent.isIncorporeal(mc.player)
                || (ladysnake.requiem.client.locki.LockiClientState.isLockiModeActive()
                && !ladysnake.requiem.client.locki.LockiClientState.isSpiritVision())) {
            return;
        }

        GuiGraphics graphics = event.getGuiGraphics();
        Entity target = mc.crosshairPickEntity;
        if (!(target instanceof Mob mob)) {
            return;
        }

        boolean soulless = SoulHolderComponent.isSoulless(mob);
        boolean inRange = mc.player.distanceToSqr(mob) <= 25.0D;
        int centerX = graphics.guiWidth() / 2;
        int centerY = graphics.guiHeight() / 2;
        if (soulless) {
            ResourceLocation icon = mob.getType() == EntityType.ENDERMAN
                ? ResourceLocation.fromNamespaceAndPath("requiem", "textures/gui/enderjacking_icon.png")
                : ResourceLocation.fromNamespaceAndPath("requiem", "textures/gui/possession_icon.png");
            float vOffset = inRange ? 8.0F : 0.0F;
            graphics.blit(icon, centerX - 8, centerY - 4, 0.0F, vOffset, 16, 8, 16, 16);
        } else {
            ResourceLocation lockIcon = ResourceLocation.fromNamespaceAndPath("requiem", "textures/gui/locked_slot.png");
            graphics.blit(lockIcon, centerX - 8, centerY - 8, 0.0F, 0.0F, 16, 16, 16, 16);
        }
    }

    public static void onInteractionKeyMapping(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (event.isAttack() && mc.level != null && mc.player.getMainHandItem().isEmpty()) {
            boolean directMobPunch = mc.crosshairPickEntity instanceof LivingEntity living && living.isAlive()
                && ladysnake.requiem.client.render.ExtractedSoulRenderer.isHoldingSoulClient(mc.player);
            Vec3 eye = mc.player.getEyePosition();
            Vec3 look = mc.player.getViewVector(1.0F);
            var orbHit = directMobPunch ? null
                : ladysnake.requiem.client.render.ExtractedSoulRenderer.findAttackedOrbitingOrb(mc, eye, look);
            if (orbHit != null && !(mc.crosshairPickEntity instanceof LivingEntity && orbHit.ownerEntityId() == mc.player.getId())) {
                PacketDistributor.sendToServer(new RequiemNetworking.CatchOrbitingSoulPayload(orbHit.ownerEntityId(), orbHit.orbIndex()));
                mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                event.setCanceled(true);
                return;
            }
            Vec3 end = eye.add(look.scale(4.5D));
            net.minecraft.world.phys.AABB box = mc.player.getBoundingBox().expandTowards(look.scale(4.5D)).inflate(0.75D);
            net.minecraft.world.entity.item.ItemEntity bestItem = null;
            double bestDist = 25.0D;
            for (net.minecraft.world.entity.item.ItemEntity itemEntity : mc.level.getEntitiesOfClass(
                    net.minecraft.world.entity.item.ItemEntity.class, box)) {
                if (!ladysnake.requiem.compat.PixelgoreCompat.isDemonicBrainItem(itemEntity.getItem())) continue;
                var hit = itemEntity.getBoundingBox().inflate(0.28D).clip(eye, end);
                if (hit.isPresent()) {
                    double d = eye.distanceToSqr(hit.get());
                    if (d < bestDist) {
                        bestDist = d;
                        bestItem = itemEntity;
                    }
                }
            }
            if (bestItem != null) {
                PacketDistributor.sendToServer(new RequiemNetworking.BrainItemPunchPayload(bestItem.getId()));
                event.setCanceled(true);
                return;
            }
        }
        if (event.isUseItem() && event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND
                && mc.level != null && mc.player.getMainHandItem().isEmpty()
                && (mc.hitResult == null || mc.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.MISS)) {
            var soulEntry = ladysnake.requiem.client.render.ExtractedSoulRenderer.getEntry(mc.player);
            if (soulEntry != null && (soulEntry.hasHeld() || (mc.player.isShiftKeyDown() && !soulEntry.tints().isEmpty()))) {
                PacketDistributor.sendToServer(new RequiemNetworking.PhenexSoulActionPayload(mc.player.isShiftKeyDown()));
                mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                event.setCanceled(true);
                return;
            }
        }
        PossessionComponent possession = PossessionComponent.get(mc.player);
        if (!possession.isPossessionOngoing()) return;

        if (event.isAttack()) {
            PlayerAbilityController controller = PlayerAbilityController.get(mc.player);
            InteractionResult directResult = controller.useDirectAbility(AbilityType.ATTACK);
            if (directResult.consumesAction()) {
                event.setCanceled(true);
                return;
            }
            MobAbilityController mobController = MobAbilityController.get(mc.player);
            if (mobController.useIndirect(AbilityType.ATTACK)) {
                RequiemNetworking.sendIndirectAbilityUseMessage(AbilityType.ATTACK);
                event.setCanceled(true);
            }
        } else if (event.isUseItem()) {
            ItemStack mainHand = mc.player.getMainHandItem();
            if (!mainHand.isEmpty() && (mainHand.is(Items.BOW) || mainHand.is(Items.CROSSBOW) || mainHand.is(Items.TRIDENT))) {
                return;
            }
            PlayerAbilityController controller = PlayerAbilityController.get(mc.player);
            InteractionResult directResult = controller.useDirectAbility(AbilityType.INTERACT);
            if (directResult.consumesAction()) {
                event.setCanceled(true);
                return;
            }
            MobAbilityController mobController = MobAbilityController.get(mc.player);
            if (mobController.useIndirect(AbilityType.INTERACT)) {
                RequiemNetworking.sendIndirectAbilityUseMessage(AbilityType.INTERACT);
                event.setCanceled(true);
            }
        }
    }

    /**
     * Computes how opaque a driven mob should be. The closer the mob is to the center of the screen, the more
     * transparent it gets, fading in a gradient back to full opacity towards the edges of the view.
     */
    private static float sharedBodyAlpha(Player viewer, LivingEntity mob) {
        Vec3 toMob = mob.getBoundingBox().getCenter().subtract(viewer.getEyePosition());
        double distance = toMob.length();
        if (distance < 1.0E-3) {
            return SHARED_BODY_MIN_ALPHA;
        }
        double cos = viewer.getViewVector(1.0F).dot(toMob) / distance;
        if (cos <= 0.0) {
            return 1.0F;
        }
        double angle = Math.acos(Math.min(1.0, cos));
        // A big or close mob covers more of the screen, so it keeps its transparency further from the center
        double angularRadius = Math.atan2(Math.max(mob.getBbWidth(), mob.getBbHeight()) * 0.5, distance);
        double t = Mth.clamp((angle - angularRadius * 0.6) / SHARED_BODY_FADE_RADIANS, 0.0, 1.0);
        t = t * t * (3.0 - 2.0 * t);
        return (float) (SHARED_BODY_MIN_ALPHA + (1.0F - SHARED_BODY_MIN_ALPHA) * t);
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ladysnake.requiem.client.marbas.CannabisVisionEffect.reset();
        ladysnake.requiem.client.marbas.BuzzMusic.stop(Minecraft.getInstance());
        ladysnake.requiem.client.marbas.MarbasRealityDegradationState.clearAll();
        ladysnake.requiem.common.locki.MarbasAbilitySystem.setClientMarbas(false);
        ladysnake.requiem.client.SpeechLanguageSync.reset();
        ladysnake.requiem.client.SpeechBubbleClientState.clear();
        SharedBodyClientState.reset();
        parmenidesPreviewKeyDown = false;
        parmenidesPreviewRequestCooldown = 0;
        parmenidesPreviewRequestedChunkX = Integer.MIN_VALUE;
        parmenidesPreviewRequestedChunkZ = Integer.MIN_VALUE;
        parmenidesPreviewDimension = -1;
        amonFutureAltDown = false;
        ladysnake.requiem.client.god.AmonPastClient.clear();
        ladysnake.requiem.client.god.AmonFutureSimulationClient.clear();
        ParmenidesClientState.clearPreview();
        activePostEffect = null;
        ladysnake.requiem.client.locki.LockiClientState.reset();
        ladysnake.requiem.client.god.GodClientState.clear();
        ladysnake.requiem.client.god.AmonProjectionRenderer.clear();
        ladysnake.requiem.client.god.GodCutsceneClientState.clear();
        ladysnake.requiem.client.god.GodDustTransitionRenderer.clear();
        ladysnake.requiem.client.render.ExtractedSoulRenderer.clear();
        ladysnake.requiem.client.render.PhenexImpactFrameClient.clear();
        ladysnake.requiem.client.locki.CatSkinClientState.clear();
        ladysnake.requiem.client.locki.PhenexDeathClient.clear();
        ladysnake.requiem.client.locki.SoulReactorTrapClientState.clear();
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        ladysnake.requiem.client.locki.SoulReactorTrapClientState.tick();
        ladysnake.requiem.client.render.ExtractedSoulRenderer.tickParticles();
        ladysnake.requiem.client.marbas.MarbasRealityDegradationState.tick();
        ladysnake.requiem.client.SpeechBubbleClientState.tick();
        ladysnake.requiem.client.god.GodClientState.tick();
        ladysnake.requiem.client.god.GodCutsceneClientState.tick();
        ladysnake.requiem.client.god.GodDustTransitionRenderer.tick();
        Minecraft mc = Minecraft.getInstance();
        ladysnake.requiem.client.render.PhenexImpactFrameClient.tick(mc);
        ladysnake.requiem.client.god.AmonFutureSimulationClient.tick(mc);
        ladysnake.requiem.client.god.AmonPastClient.tick(mc);
        ladysnake.requiem.client.marbas.BuzzMusic.tick(mc);
        // Scoreboard tags are server-authoritative and are not guaranteed to exist on the client.
        // Send the edge for any local player; the server validates the Amon tag and selected mode.
        boolean amonAltDown = mc.player != null && AMON_FUTURE_KEY != null && AMON_FUTURE_KEY.isDown();
        if (mc.getConnection() != null && amonAltDown != amonFutureAltDown) {
            PacketDistributor.sendToServer(new RequiemNetworking.AmonSimulationInputPayload(amonAltDown));
        }
        amonFutureAltDown = amonAltDown;
        ladysnake.requiem.client.SpeechLanguageSync.tick(mc);
        ladysnake.requiem.client.locki.LockiClientState.tick();
        if (mc.level != null && mc.player != null) {
            boolean previewHeld = mc.options.keyShift.isDown() && ParmenidesClientState.isParmenides(mc.player)
                && (mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD
                    || mc.level.dimension() == net.minecraft.world.level.Level.NETHER);
            if (previewHeld) {
                int chunkX = mc.player.chunkPosition().x;
                int chunkZ = mc.player.chunkPosition().z;
                int dimension = mc.level.dimension() == net.minecraft.world.level.Level.NETHER ? 1 : 0;
                boolean changedChunk = chunkX != parmenidesPreviewRequestedChunkX
                    || chunkZ != parmenidesPreviewRequestedChunkZ
                    || dimension != parmenidesPreviewDimension;
                if (!parmenidesPreviewKeyDown) {
                    ParmenidesClientState.beginPreview(mc.level.getGameTime(), chunkX, chunkZ, dimension == 1);
                    PacketDistributor.sendToServer(new RequiemNetworking.ParmenidesPreviewRequestPayload(true, chunkX, chunkZ));
                    parmenidesPreviewRequestCooldown = 20;
                } else if (changedChunk) {
                    if (dimension != parmenidesPreviewDimension) {
                        ParmenidesClientState.beginPreview(mc.level.getGameTime(), chunkX, chunkZ, dimension == 1);
                    } else {
                        ParmenidesClientState.movePreviewCenter(chunkX, chunkZ, dimension == 1);
                    }
                    PacketDistributor.sendToServer(new RequiemNetworking.ParmenidesPreviewRequestPayload(true, chunkX, chunkZ));
                    parmenidesPreviewRequestCooldown = 20;
                }
                parmenidesPreviewRequestedChunkX = chunkX;
                parmenidesPreviewRequestedChunkZ = chunkZ;
                parmenidesPreviewDimension = dimension;
                parmenidesPreviewKeyDown = true;
            } else {
                if (parmenidesPreviewKeyDown) {
                    PacketDistributor.sendToServer(new RequiemNetworking.ParmenidesPreviewRequestPayload(false, 0, 0));
                }
                parmenidesPreviewKeyDown = false;
                parmenidesPreviewRequestCooldown = 0;
                parmenidesPreviewRequestedChunkX = Integer.MIN_VALUE;
                parmenidesPreviewRequestedChunkZ = Integer.MIN_VALUE;
                parmenidesPreviewDimension = -1;
                ParmenidesClientState.clearPreview();
            }
            ParmenidesClientState.refreshHiddenTerrainIfNeeded();
            // Let the server know which keys are held, so controlled mobs can mimic attacking and using
            boolean inGame = mc.mouseHandler.isMouseGrabbed();
            boolean attackHeld = inGame && mc.options.keyAttack.isDown();
            boolean useHeld = inGame && mc.options.keyUse.isDown();
            SharedBodyClientState.updateHeldKeys(attackHeld, useHeld,
                () -> PacketDistributor.sendToServer(new SharedBodyNetworking.InputPayload(attackHeld, useHeld)));
            // Keep creative flight enabled client-side only when incorporeal
            if (RemnantComponent.isIncorporeal(mc.player)) {
                if (!mc.player.isCreative() && !mc.player.isSpectator()) {
                    if (ladysnake.requiem.client.locki.LockiClientState.shouldSuppressFlight()) {
                        mc.player.getAbilities().flying = false;
                        mc.player.getAbilities().mayfly = false;
                    } else {
                        mc.player.getAbilities().mayfly = true;
                    }
                }
            } else {
                PossessionComponent pc = PossessionComponent.get(mc.player);
                if (pc.isPossessionOngoing()) {
                    Mob host = pc.getHost();
                    boolean hostFlies = PossessionComponentImpl.canHostFly(host);
                    if (!mc.player.isCreative() && !mc.player.isSpectator()) {
                        mc.player.getAbilities().mayfly = hostFlies;
                        if (!hostFlies) {
                            mc.player.getAbilities().flying = false;
                        }
                    }
                } else if (!RemnantComponent.isIncorporeal(mc.player) && !mc.player.isCreative() && !mc.player.isSpectator()) {
                    if (mc.player.getAbilities().mayfly) {
                        mc.player.getAbilities().mayfly = false;
                        mc.player.getAbilities().flying = false;
                    }
                }
            }

            // Locki's plant/fruit viewpoints take priority over the generic out-of-body shader.
            ResourceLocation current = activePostEffect;
            ResourceLocation lockiEffect = ladysnake.requiem.client.locki.LockiClientState.desiredPostEffect();
            if (mc.player.hasEffect(RequiemStatusEffects.NUCLEUS_TRANSITION)) {
                if (!NUCLEUS_POST_EFFECT.equals(current)) applyPostEffect(NUCLEUS_POST_EFFECT);
            } else if (ladysnake.requiem.client.locki.LockiClientState.isLockiModeActive()) {
                if (lockiEffect != null && !lockiEffect.equals(current)) {
                    applyPostEffect(lockiEffect);
                } else if (lockiEffect == null && current != null) {
                    applyPostEffect(null);
                }
            } else if (RemnantComponent.isIncorporeal(mc.player) && !ladysnake.requiem.common.RequiemConfig.graphics.reducedEffects) {
                if (!SPECTRE_POST_EFFECT.equals(current)) {
                    applyPostEffect(SPECTRE_POST_EFFECT);
                }
            } else if (SPECTRE_POST_EFFECT.equals(current) || LOCKI_SPIRIT_POST_EFFECT.equals(current)
                    || LOCKI_APPLE_POST_EFFECT.equals(current) || LOCKI_WHITE_VISION_POST_EFFECT.equals(current)
                    || NUCLEUS_POST_EFFECT.equals(current)) {
                applyPostEffect(null);
            }

            // Spawn faint soul particles around incorporeal players
            for (Player p : mc.level.players()) {
                if (RemnantComponent.isIncorporeal(p)
                        && !ladysnake.requiem.client.locki.LockiClientState.isInvisibleMode(p.getId())) {
                    RandomSource rand = p.getRandom();
                    Vec3 vel = p.getDeltaMovement();
                    boolean isMoving = (vel.x * vel.x + vel.z * vel.z) > 0.002 || Math.abs(vel.y) > 0.04;
                    // Faint, rare particles so ghosts can stealthily spy on players without giving away position
                    float spawnChance = isMoving ? 0.03F : 0.005F;
                    if (rand.nextFloat() < spawnChance * ladysnake.requiem.common.RequiemConfig.graphics.particleDensity) {
                        mc.level.addParticle(
                            RequiemParticleTypes.GHOST,
                            p.getRandomX(0.5),
                            p.getRandomY(),
                            p.getRandomZ(0.5),
                            (rand.nextDouble() - 0.5) * 0.02,
                            rand.nextDouble() * 0.02,
                            (rand.nextDouble() - 0.5) * 0.02
                        );
                    }
                }
            }

            // Check dissociation key press
            if (DISSOCIATION_KEY != null && DISSOCIATION_KEY.consumeClick()) {
                PacketDistributor.sendToServer(new RequiemNetworking.EtherealFracturePayload());
            }
            if (CONSTRUCT_ACTION_KEY != null && CONSTRUCT_ACTION_KEY.consumeClick()) {
                PacketDistributor.sendToServer(new RequiemNetworking.ConstructActionPayload(1));
            }
            if (CONSTRUCT_SECONDARY_KEY != null && CONSTRUCT_SECONDARY_KEY.consumeClick()) {
                PacketDistributor.sendToServer(new RequiemNetworking.ConstructActionPayload(2));
            }
        }
    }
}
