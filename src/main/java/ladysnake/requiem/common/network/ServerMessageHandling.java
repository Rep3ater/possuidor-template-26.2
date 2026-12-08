/*
 * Requiem
 * Copyright (C) 2017-2023 Ladysnake
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses>.
 *
 * Linking this mod statically or dynamically with other
 * modules is making a combined work based on this mod.
 * Thus, the terms and conditions of the GNU General Public License cover the whole combination.
 *
 * In addition, as a special exception, the copyright holders of
 * this mod give you permission to combine this mod
 * with free software programs or libraries that are released under the GNU LGPL
 * and with code included in the standard release of Minecraft under All Rights Reserved (or
 * modified versions of such code, with unchanged license).
 * You may copy and distribute such a system following the terms of the GNU GPL for this mod
 * and the licenses of the other code concerned.
 *
 * Note that people who make modified versions of this mod are not obligated to grant
 * this special exception for their modified versions; it is their choice whether to do so.
 * The GNU General Public License gives permission to release a modified version without this exception;
 * this exception also makes it possible to release a modified version which carries forward this exception.
 */
package ladysnake.requiem.common.network;

import ladysnake.requiem.api.v1.entity.MovementAlterer;
import ladysnake.requiem.api.v1.entity.ability.MobAbilityController;
import ladysnake.requiem.api.v1.event.requiem.InitiateFractureCallback;
import ladysnake.requiem.api.v1.possession.PossessionComponent;
import ladysnake.requiem.common.screen.RiftScreenHandler;
import ladysnake.requiem.common.tag.RequiemEntityTypeTags;
import ladysnake.requiem.core.RequiemCoreNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ServerMessageHandling {

    public static void registerPayloadHandlers(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1.0.0");

        ladysnake.requiem.common.sharedbody.SharedBodyNetworking.register(registrar);

        // Core payloads
        registrar.playToServer(
            RequiemCoreNetworking.UseDirectAbilityPayload.TYPE,
            RequiemCoreNetworking.UseDirectAbilityPayload.STREAM_CODEC,
            ServerMessageHandling::handleUseDirectAbility
        );
        registrar.playToServer(
            RequiemCoreNetworking.HugWallPayload.TYPE,
            RequiemCoreNetworking.HugWallPayload.STREAM_CODEC,
            ServerMessageHandling::handleHugWall
        );
        registrar.playToClient(
            RequiemCoreNetworking.ConsumeResurrectionItemPayload.TYPE,
            RequiemCoreNetworking.ConsumeResurrectionItemPayload.STREAM_CODEC,
            ServerMessageHandling::handleConsumeResurrectionItem
        );

        // Requiem payloads
        registrar.playToServer(
            RequiemNetworking.SpeechLanguagePayload.TYPE,
            RequiemNetworking.SpeechLanguagePayload.STREAM_CODEC,
            ServerMessageHandling::handleSpeechLanguage
        );
        registrar.playToServer(
            RequiemNetworking.UseIndirectAbilityPayload.TYPE,
            RequiemNetworking.UseIndirectAbilityPayload.STREAM_CODEC,
            ServerMessageHandling::handleUseIndirectAbility
        );
        registrar.playToServer(
            RequiemNetworking.EtherealFracturePayload.TYPE,
            RequiemNetworking.EtherealFracturePayload.STREAM_CODEC,
            ServerMessageHandling::handleEtherealFracture
        );
        registrar.playToServer(
            RequiemNetworking.ParmenidesPreviewRequestPayload.TYPE,
            RequiemNetworking.ParmenidesPreviewRequestPayload.STREAM_CODEC,
            ServerMessageHandling::handleParmenidesPreviewRequest
        );
        registrar.playToServer(
            RequiemNetworking.ParmenidesSwitchPayload.TYPE,
            RequiemNetworking.ParmenidesSwitchPayload.STREAM_CODEC,
            ServerMessageHandling::handleParmenidesSwitch
        );
        registrar.playToServer(
            RequiemNetworking.OpenCraftingPayload.TYPE,
            RequiemNetworking.OpenCraftingPayload.STREAM_CODEC,
            ServerMessageHandling::handleOpenCrafting
        );
        registrar.playToServer(
            RequiemNetworking.UseRiftPayload.TYPE,
            RequiemNetworking.UseRiftPayload.STREAM_CODEC,
            ServerMessageHandling::handleUseRift
        );
        registrar.playToServer(
            RequiemNetworking.DialogueActionPayload.TYPE,
            RequiemNetworking.DialogueActionPayload.STREAM_CODEC,
            ServerMessageHandling::handleDialogueAction
        );
        registrar.playToServer(
            RequiemNetworking.ConstructActionPayload.TYPE,
            RequiemNetworking.ConstructActionPayload.STREAM_CODEC,
            ServerMessageHandling::handleConstructAction
        );
        registrar.playToServer(
            RequiemNetworking.LockiPlantChoicePayload.TYPE,
            RequiemNetworking.LockiPlantChoicePayload.STREAM_CODEC,
            ServerMessageHandling::handleLockiPlantChoice
        );
        registrar.playToServer(
            RequiemNetworking.HomunculusBrainSavePayload.TYPE,
            RequiemNetworking.HomunculusBrainSavePayload.STREAM_CODEC,
            ServerMessageHandling::handleHomunculusBrainSave
        );
        registrar.playToServer(
            RequiemNetworking.GodFovTargetsPayload.TYPE,
            RequiemNetworking.GodFovTargetsPayload.STREAM_CODEC,
            ServerMessageHandling::handleGodFovTargets
        );
        registrar.playToServer(
            RequiemNetworking.GodLungeRequestPayload.TYPE,
            RequiemNetworking.GodLungeRequestPayload.STREAM_CODEC,
            ServerMessageHandling::handleGodLungeRequest
        );
        registrar.playToServer(
            RequiemNetworking.GodCutsceneInputPayload.TYPE,
            RequiemNetworking.GodCutsceneInputPayload.STREAM_CODEC,
            ServerMessageHandling::handleGodCutsceneInput
        );
        registrar.playToServer(
            RequiemNetworking.GodPickupSeveredHeadPayload.TYPE,
            RequiemNetworking.GodPickupSeveredHeadPayload.STREAM_CODEC,
            ServerMessageHandling::handleGodPickupSeveredHead
        );
        registrar.playToServer(
            RequiemNetworking.HauresDimensionComportSavePayload.TYPE,
            RequiemNetworking.HauresDimensionComportSavePayload.STREAM_CODEC,
            ServerMessageHandling::handleHauresDimensionComportSave
        );
        registrar.playToServer(
            RequiemNetworking.AmonSimulationInputPayload.TYPE,
            RequiemNetworking.AmonSimulationInputPayload.STREAM_CODEC,
            (payload, context) -> {
                if (context.player() instanceof ServerPlayer player) {
                    context.enqueueWork(() -> ladysnake.requiem.common.god.AmonFutureSimulation.handleInput(player, payload.pressed()));
                }
            }
        );

        registrar.playToServer(RequiemNetworking.AmonPastInputPayload.TYPE, RequiemNetworking.AmonPastInputPayload.STREAM_CODEC,
            (payload, context) -> {
                if (context.player() instanceof ServerPlayer player) {
                    context.enqueueWork(() -> ladysnake.requiem.common.god.AmonPastRewind.handleInput(player, payload));
                }
            });
        registrar.playToServer(RequiemNetworking.BrainMazeCompletePayload.TYPE, RequiemNetworking.BrainMazeCompletePayload.STREAM_CODEC,
            (payload, context) -> {
                if (context.player() instanceof ServerPlayer player) {
                    context.enqueueWork(() -> ladysnake.requiem.common.locki.PhenexBrainMinigameManager.handleCompletion(
                        player, payload.sessionId(), payload.claimedSouls(), payload.elapsedTicks()));
                }
            });
        registrar.playToServer(RequiemNetworking.BrainItemPunchPayload.TYPE, RequiemNetworking.BrainItemPunchPayload.STREAM_CODEC,
            (payload, context) -> {
                if (context.player() instanceof ServerPlayer player && player.level() instanceof ServerLevel level) {
                    context.enqueueWork(() -> {
                        if (level.getEntity(payload.itemEntityId()) instanceof net.minecraft.world.entity.item.ItemEntity itemEntity) {
                            ladysnake.requiem.common.locki.PhenexBrainMinigameManager.startFromItemEntity(player, level, itemEntity);
                        }
                    });
                }
            });
        registrar.playToServer(RequiemNetworking.CatchOrbitingSoulPayload.TYPE, RequiemNetworking.CatchOrbitingSoulPayload.STREAM_CODEC,
            (payload, context) -> {
                if (context.player() instanceof ServerPlayer player && player.level() instanceof ServerLevel level) {
                    context.enqueueWork(() -> {
                        if (level.getEntity(payload.ownerEntityId()) instanceof ServerPlayer owner) {
                            ladysnake.requiem.common.locki.PlayerOrbitingSoulManager.catchOrbitingSoul(player, owner, payload.orbIndex());
                        }
                    });
                }
            });
        registrar.playToServer(RequiemNetworking.PhenexSoulActionPayload.TYPE, RequiemNetworking.PhenexSoulActionPayload.STREAM_CODEC,
            (payload, context) -> {
                if (context.player() instanceof ServerPlayer player) {
                    context.enqueueWork(() ->
                        ladysnake.requiem.common.locki.PhenexAbilitySystem.onBareHandRightClick(player, payload.sneaking()));
                }
            });
        registrar.playToServer(RequiemNetworking.PhenexDeathChatPayload.TYPE, RequiemNetworking.PhenexDeathChatPayload.STREAM_CODEC,
            (payload, context) -> {
                if (context.player() instanceof ServerPlayer player) {
                    context.enqueueWork(() ->
                        ladysnake.requiem.common.locki.PhenexAbilitySystem.handleDeathChat(player, payload.message()));
                }
            });

        // Clientbound codecs are declared here, but actual client handlers are registered
        // in RegisterClientPayloadHandlersEvent to keep client-only classes off the server.
        if (FMLEnvironment.dist.isDedicatedServer()) registerClientboundPayloads(registrar);
    }

    private static void handleGodFovTargets(RequiemNetworking.GodFovTargetsPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        context.enqueueWork(() -> ladysnake.requiem.common.god.GodAbilitySystem.acceptClientFovTargets(player, payload.targetEntityIds()));
    }

    private static void handleGodLungeRequest(RequiemNetworking.GodLungeRequestPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        context.enqueueWork(() -> ladysnake.requiem.common.god.GodCutsceneManager.handleLungeRequest(player, payload.targetEntityId()));
    }

    private static void handleGodCutsceneInput(RequiemNetworking.GodCutsceneInputPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        context.enqueueWork(() -> ladysnake.requiem.common.god.GodCutsceneManager.handleCutsceneInput(player, payload.actionType()));
    }

    private static void handleGodPickupSeveredHead(RequiemNetworking.GodPickupSeveredHeadPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        context.enqueueWork(() -> ladysnake.requiem.common.god.GodSeveredHeadHelper.handlePickupRequest(player, payload.victimName(), payload.isMobHead()));
    }

    private static void handleConsumeResurrectionItem(RequiemCoreNetworking.ConsumeResurrectionItemPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {});
    }

    private static void handleSpeechLanguage(RequiemNetworking.SpeechLanguagePayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        context.enqueueWork(() -> ladysnake.requiem.common.SayItCompatibilityManager.setPlayerLanguage(player, payload.language()));
    }

    private static void handleAnchorDamage(RequiemNetworking.AnchorDamagePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {});
    }

    private static void handleDataSync(RequiemNetworking.DataSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {});
    }

    private static void handleOpusUse(RequiemNetworking.OpusUsePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {});
    }

    private static void handleEtherealAnimation(RequiemNetworking.EtherealAnimationPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {});
    }

    private static void handleBodyCure(RequiemNetworking.BodyCurePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {});
    }

    private static void handleObeliskPowerUpdate(RequiemNetworking.ObeliskPowerUpdatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {});
    }

    private static void handleRiftWitnessed(RequiemNetworking.RiftWitnessedPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {});
    }

    public static void init() {
        // Event bus handles registration
    }

    private static void registerClientboundPayloads(PayloadRegistrar registrar) {
        // Keep the payload IDs/codecs available to the physical server. The client installs
        // the real handlers via RegisterClientPayloadHandlersEvent.
        registrar.playToClient(RequiemNetworking.SpeechBubblePayload.TYPE, RequiemNetworking.SpeechBubblePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.AnchorDamagePayload.TYPE, RequiemNetworking.AnchorDamagePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.DataSyncPayload.TYPE, RequiemNetworking.DataSyncPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.OpusUsePayload.TYPE, RequiemNetworking.OpusUsePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.EtherealAnimationPayload.TYPE, RequiemNetworking.EtherealAnimationPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.BodyCurePayload.TYPE, RequiemNetworking.BodyCurePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.ObeliskPowerUpdatePayload.TYPE, RequiemNetworking.ObeliskPowerUpdatePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.RiftWitnessedPayload.TYPE, RequiemNetworking.RiftWitnessedPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.OpenDialoguePayload.TYPE, RequiemNetworking.OpenDialoguePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.ShellProfileSyncPayload.TYPE, RequiemNetworking.ShellProfileSyncPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.LockiStatePayload.TYPE, RequiemNetworking.LockiStatePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.HomunculusBrainOpenPayload.TYPE, RequiemNetworking.HomunculusBrainOpenPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.MarbasStatePayload.TYPE, RequiemNetworking.MarbasStatePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.ParmenidesStatePayload.TYPE, RequiemNetworking.ParmenidesStatePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.OutOfBodyBodyPayload.TYPE, RequiemNetworking.OutOfBodyBodyPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.ParmenidesPreviewDataPayload.TYPE, RequiemNetworking.ParmenidesPreviewDataPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.GodStatePayload.TYPE, RequiemNetworking.GodStatePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.GodChatMessagePayload.TYPE, RequiemNetworking.GodChatMessagePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.GodCutsceneStatePayload.TYPE, RequiemNetworking.GodCutsceneStatePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.AmonProjectionPayload.TYPE, RequiemNetworking.AmonProjectionPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.AmonSimulationStatePayload.TYPE, RequiemNetworking.AmonSimulationStatePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.AmonPastTimelinePayload.TYPE, RequiemNetworking.AmonPastTimelinePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.AmonPastVisualPayload.TYPE, RequiemNetworking.AmonPastVisualPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.AmonPastTracesPayload.TYPE, RequiemNetworking.AmonPastTracesPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.AmonPastPlaybackPayload.TYPE, RequiemNetworking.AmonPastPlaybackPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.AmonPastAccessPayload.TYPE, RequiemNetworking.AmonPastAccessPayload.STREAM_CODEC,
            (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.AmonPastRevivePayload.TYPE, RequiemNetworking.AmonPastRevivePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.GodDustTransitionPayload.TYPE, RequiemNetworking.GodDustTransitionPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.HauresDimensionGuiOpenPayload.TYPE, RequiemNetworking.HauresDimensionGuiOpenPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.BrainMazeOpenPayload.TYPE, RequiemNetworking.BrainMazeOpenPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.OrbitingSoulsSyncPayload.TYPE, RequiemNetworking.OrbitingSoulsSyncPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.SoulReactorTrapPayload.TYPE, RequiemNetworking.SoulReactorTrapPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.PhenexImpactFramePayload.TYPE, RequiemNetworking.PhenexImpactFramePayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.CatSkinSyncPayload.TYPE, RequiemNetworking.CatSkinSyncPayload.STREAM_CODEC, (payload, context) -> {});
        registrar.playToClient(RequiemNetworking.PhenexDeathAccessPayload.TYPE, RequiemNetworking.PhenexDeathAccessPayload.STREAM_CODEC, (payload, context) -> {});
    }

    private static void handleHauresDimensionComportSave(RequiemNetworking.HauresDimensionComportSavePayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        context.enqueueWork(() -> ladysnake.requiem.common.locki.HauresAbilitySystem.applyDimensionComportment(
            player, ladysnake.requiem.common.locki.HauresDimensionConfig.fromNbt(payload.configTag()), payload.teleportToDimension()));
    }



    private static void handleUseDirectAbility(RequiemCoreNetworking.UseDirectAbilityPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            MobAbilityController abilityController = MobAbilityController.get(player);
            Entity targetedEntity = player.level().getEntity(payload.entityId());

            if (targetedEntity != null && (abilityController.getRange(payload.abilityType()) + 3) > targetedEntity.distanceTo(player)) {
                abilityController.useDirect(payload.abilityType(), targetedEntity);
            }

            MobAbilityController.KEY.sync(player);
        }
    }

    private static void handleUseIndirectAbility(RequiemNetworking.UseIndirectAbilityPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            MobAbilityController.get(player).useIndirect(payload.abilityType());
        }
    }

    private static void handleEtherealFracture(RequiemNetworking.EtherealFracturePayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            if (ladysnake.requiem.common.ghost.ParmenidesRole.isParmenides(player)) {
                ladysnake.requiem.common.ghost.ParmenidesManager.switchDimension(player);
            } else {
                InitiateFractureCallback.EVENT.invoker().performFracture(player);
            }
        }
    }

    private static void handleParmenidesPreviewRequest(RequiemNetworking.ParmenidesPreviewRequestPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        context.enqueueWork(() -> {
            if (!payload.active() || !ladysnake.requiem.common.ghost.ParmenidesRole.isParmenides(player)) return;
            ServerLevel current = (ServerLevel) player.level();
            ServerLevel counterpart = current.dimension() == Level.NETHER
                ? current.getServer().getLevel(Level.OVERWORLD)
                : current.dimension() == Level.OVERWORLD
                    ? current.getServer().getLevel(Level.NETHER) : null;
            if (counterpart == null) return;
            int chunkX = player.chunkPosition().x;
            int chunkZ = player.chunkPosition().z;
            if (payload.chunkX() != chunkX || payload.chunkZ() != chunkZ) return;
            // Send the nine chunks surrounding the player. Each chunk is a separate
            // payload so the 3x3 domain does not become one oversized network packet.
            int minY = counterpart.getMinBuildHeight();
            int height = counterpart.getMaxBuildHeight() - minY;
            boolean playerInNether = current.dimension() == Level.NETHER;
            for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                for (int offsetX = -1; offsetX <= 1; offsetX++) {
                    int previewChunkX = chunkX + offsetX;
                    int previewChunkZ = chunkZ + offsetZ;
                    LevelChunk chunk = counterpart.getChunk(previewChunkX, previewChunkZ);
                    List<Integer> states = new ArrayList<>();
                    net.minecraft.core.BlockPos.MutableBlockPos blockPos = new net.minecraft.core.BlockPos.MutableBlockPos();
                    net.minecraft.core.BlockPos.MutableBlockPos neighbor = new net.minecraft.core.BlockPos.MutableBlockPos();
                    for (int y = 0; y < height; y++) {
                        int worldY = minY + y;
                        for (int z = 0; z < 16; z++) {
                            for (int x = 0; x < 16; x++) {
                                blockPos.set((previewChunkX << 4) + x, worldY, (previewChunkZ << 4) + z);
                                net.minecraft.world.level.block.state.BlockState state = chunk.getBlockState(blockPos);
                                if (!state.isAir() && state.getRenderShape() != RenderShape.INVISIBLE) {
                                    neighbor.set(blockPos);
                                    boolean exposed = false;
                                    for (net.minecraft.core.Direction direction : net.minecraft.core.Direction.values()) {
                                        neighbor.move(direction);
                                        net.minecraft.world.level.block.state.BlockState adjacent = counterpart.getBlockState(neighbor);
                                        // Only actual air or a fluid boundary exposes a block.
                                        // Non-full blocks (snow layers, plants, etc.) must not
                                        // expose the solid block directly behind/under them.
                                        boolean visibleBoundary = adjacent.isAir()
                                            || !adjacent.getFluidState().isEmpty();
                                        neighbor.move(direction.getOpposite());
                                        if (visibleBoundary) {
                                            exposed = true;
                                            break;
                                        }
                                    }
                                    if (exposed) {
                                        states.add((y * 256) + (z * 16) + x);
                                        states.add(Block.BLOCK_STATE_REGISTRY.getId(state));
                                    }
                                }
                            }
                        }
                    }
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                        new RequiemNetworking.ParmenidesPreviewDataPayload(previewChunkX, previewChunkZ,
                            playerInNether, minY, height, states));
                }
            }
        });
    }

    private static void handleParmenidesSwitch(RequiemNetworking.ParmenidesSwitchPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            ladysnake.requiem.common.ghost.ParmenidesManager.switchDimension(player);
        }
    }

    private static void handleHugWall(RequiemCoreNetworking.HugWallPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            MovementAlterer.get(player).hugWall(payload.hugging());
        }
    }

    private static void handleOpenCrafting(RequiemNetworking.OpenCraftingPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            Mob possessed = PossessionComponent.get(player).getHost();
            if (possessed != null && possessed.getType().builtInRegistryHolder().is(RequiemEntityTypeTags.SUPERCRAFTERS)) {
                player.openMenu(Blocks.CRAFTING_TABLE.defaultBlockState().getMenuProvider(player.level(), player.blockPosition()));
            }
        }
    }

    private static void handleUseRift(RequiemNetworking.UseRiftPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            if (player.containerMenu instanceof RiftScreenHandler riftScreenHandler) {
                riftScreenHandler.useRift(player, payload.target());
            }
        }
    }

    private static void handleDialogueAction(RequiemNetworking.DialogueActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                ladysnake.requiem.api.v1.remnant.RemnantComponent remnant = ladysnake.requiem.api.v1.remnant.RemnantComponent.get(player);
                ladysnake.requiem.api.v1.remnant.RemnantType type = (payload.choice() == 0)
                    ? ladysnake.requiem.common.remnant.RemnantTypes.REMNANT
                    : ladysnake.requiem.common.remnant.RemnantTypes.MORTAL;
                remnant.become(type, true);
                ladysnake.requiem.api.v1.remnant.DeathSuspender suspender = ladysnake.requiem.api.v1.remnant.DeathSuspender.get(player);
                if (suspender.isLifeTransient()) {
                    suspender.resumeDeath();
                }
            }
        });
    }

    private static void handleLockiPlantChoice(RequiemNetworking.LockiPlantChoicePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                ladysnake.requiem.common.locki.LockiSpiritSystem.handlePlantChoice(player, payload.choice());
            }
        });
    }

    private static void handleHomunculusBrainSave(RequiemNetworking.HomunculusBrainSavePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                ladysnake.requiem.common.locki.MarbasAbilitySystem.applyBrainProgram(player, payload.entityId(), payload.program());
            }
        });
    }

    private static void handleConstructAction(RequiemNetworking.ConstructActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                Mob host = ladysnake.requiem.api.v1.possession.PossessionComponent.get(player).getHost();
                if (host instanceof ladysnake.requiem.common.construct.entity.RoboticConstructEntity construct) {
                    construct.performConstructAction(payload.actionId());
                }
            }
        });
    }
}
