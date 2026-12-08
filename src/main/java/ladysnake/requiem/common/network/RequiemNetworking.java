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

import ladysnake.requiem.Requiem;
import ladysnake.requiem.api.v1.block.ObeliskDescriptor;
import ladysnake.requiem.api.v1.entity.ability.AbilityType;
import ladysnake.requiem.api.v1.remnant.RemnantType;
import ladysnake.requiem.api.v1.util.SubDataManager;
import ladysnake.requiem.api.v1.util.SubDataManagerHelper;
import ladysnake.requiem.common.block.obelisk.RunestoneBlockEntity;
import ladysnake.requiem.common.remnant.RemnantTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

import static io.netty.buffer.Unpooled.buffer;

public final class RequiemNetworking {
    // Server -> Client
    public static final ResourceLocation ANCHOR_DAMAGE = Requiem.id("anchor_damage");
    public static final ResourceLocation DATA_SYNC = Requiem.id("data_sync");
    public static final ResourceLocation OPUS_USE = Requiem.id("opus_use");
    public static final ResourceLocation ETHEREAL_ANIMATION = Requiem.id("ethereal_animation");
    public static final ResourceLocation BODY_CURE = Requiem.id("body_cure");
    public static final ResourceLocation OBELISK_POWER_UPDATE = Requiem.id("obelisk_power_update");
    public static final ResourceLocation RIFT_WITNESSED = Requiem.id("rift_witnessed");
    public static final ResourceLocation OPEN_DIALOGUE = Requiem.id("open_dialogue");
    public static final ResourceLocation SHELL_PROFILE_SYNC = Requiem.id("shell_profile_sync");
    public static final ResourceLocation LOCKI_STATE = Requiem.id("locki_state");
    public static final ResourceLocation HOMUNCULUS_BRAIN_OPEN = Requiem.id("homunculus_brain_open");
    public static final ResourceLocation MARBAS_STATE = Requiem.id("marbas_state");
    public static final ResourceLocation PARMENIDES_SWITCH = Requiem.id("parmenides_switch");
    public static final ResourceLocation PARMENIDES_STATE = Requiem.id("parmenides_state");
    public static final ResourceLocation OUT_OF_BODY_BODY = Requiem.id("out_of_body_body");
    public static final ResourceLocation PARMENIDES_PREVIEW_REQUEST = Requiem.id("parmenides_preview_request");
    public static final ResourceLocation PARMENIDES_PREVIEW_DATA = Requiem.id("parmenides_preview_data");
    public static final ResourceLocation SPEECH_BUBBLE = Requiem.id("speech_bubble");
    public static final ResourceLocation SPEECH_LANGUAGE = Requiem.id("speech_language");
    public static final ResourceLocation GOD_STATE = Requiem.id("god_state");
    public static final ResourceLocation GOD_CHAT_MESSAGE = Requiem.id("god_chat_message");
    public static final ResourceLocation GOD_CUTSCENE_STATE = Requiem.id("god_cutscene_state");
    public static final ResourceLocation AMON_PROJECTION = Requiem.id("amon_projection");
    public static final ResourceLocation AMON_SIMULATION_STATE = Requiem.id("amon_simulation_state");
    public static final ResourceLocation GOD_DUST_TRANSITION = Requiem.id("god_dust_transition");
    public static final ResourceLocation HAURES_DIMENSION_GUI_OPEN = Requiem.id("haures_dimension_gui_open");
    public static final ResourceLocation BRAIN_MAZE_OPEN = Requiem.id("brain_maze_open");
    public static final ResourceLocation BRAIN_MAZE_COMPLETE = Requiem.id("brain_maze_complete");
    public static final ResourceLocation BRAIN_ITEM_PUNCH = Requiem.id("brain_item_punch");
    public static final ResourceLocation ORBITING_SOULS_SYNC = Requiem.id("orbiting_souls_sync");
    public static final ResourceLocation CATCH_ORBITING_SOUL = Requiem.id("catch_orbiting_soul");
    public static final ResourceLocation PHENEX_SOUL_ACTION = Requiem.id("phenex_soul_action");
    public static final ResourceLocation SOUL_REACTOR_TRAP = Requiem.id("soul_reactor_trap");
    public static final ResourceLocation PHENEX_IMPACT_FRAME = Requiem.id("phenex_impact_frame");
    public static final ResourceLocation CAT_SKIN_SYNC = Requiem.id("cat_skin_sync");
    public static final ResourceLocation PHENEX_DEATH_ACCESS = Requiem.id("phenex_death_access");
    public static final ResourceLocation PHENEX_DEATH_CHAT = Requiem.id("phenex_death_chat");

    // Client -> Server
    public static final ResourceLocation HAURES_DIMENSION_COMPORT_SAVE = Requiem.id("haures_dimension_comport_save");
    public static final ResourceLocation HOMUNCULUS_BRAIN_SAVE = Requiem.id("homunculus_brain_save");
    public static final ResourceLocation GOD_FOV_TARGETS = Requiem.id("god_fov_targets");
    public static final ResourceLocation GOD_LUNGE_REQUEST = Requiem.id("god_lunge_request");
    public static final ResourceLocation GOD_CUTSCENE_INPUT = Requiem.id("god_cutscene_input");
    public static final ResourceLocation GOD_PICKUP_SEVERED_HEAD = Requiem.id("god_pickup_severed_head");
    public static final ResourceLocation AMON_SIMULATION_INPUT = Requiem.id("amon_simulation_input");

    // Client -> Server
    public static final ResourceLocation DIALOGUE_ACTION = Requiem.id("dialogue_action");
    public static final ResourceLocation ETHEREAL_FRACTURE = Requiem.id("ethereal_fracture");
    public static final ResourceLocation OPEN_CRAFTING_MENU = Requiem.id("open_crafting");
    public static final ResourceLocation USE_INDIRECT_ABILITY = Requiem.id("indirect_ability");
    public static final ResourceLocation USE_RIFT = Requiem.id("use_rift");
    public static final ResourceLocation CONSTRUCT_ACTION = Requiem.id("construct_action");
    public static final ResourceLocation LOCKI_PLANT_CHOICE = Requiem.id("locki_plant_choice");

    public record SpeechBubblePayload(int entityId, String text, int color, float pitch) implements CustomPacketPayload {
        public SpeechBubblePayload(int entityId, String text) {
            this(entityId, text, ladysnake.requiem.common.SpeechBubbleColor.DEFAULT_OUTLINE, ladysnake.requiem.common.SpeechBubbleColor.DEFAULT_PITCH);
        }

        public SpeechBubblePayload(int entityId, String text, int color) {
            this(entityId, text, color, ladysnake.requiem.common.SpeechBubbleColor.DEFAULT_PITCH);
        }

        public static final Type<SpeechBubblePayload> TYPE = new Type<>(SPEECH_BUBBLE);
        public static final StreamCodec<RegistryFriendlyByteBuf, SpeechBubblePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SpeechBubblePayload::entityId,
            ByteBufCodecs.STRING_UTF8, SpeechBubblePayload::text,
            ByteBufCodecs.INT, SpeechBubblePayload::color,
            ByteBufCodecs.FLOAT, SpeechBubblePayload::pitch,
            SpeechBubblePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client -> server: the language selected in Minecraft's language settings. */
    public record SpeechLanguagePayload(String language) implements CustomPacketPayload {
        public static final Type<SpeechLanguagePayload> TYPE = new Type<>(SPEECH_LANGUAGE);
        public static final StreamCodec<RegistryFriendlyByteBuf, SpeechLanguagePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, SpeechLanguagePayload::language,
            SpeechLanguagePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GodStatePayload(int entityId, boolean active, int primaryColor, int secondaryColor, float reach) implements CustomPacketPayload {
        public static final Type<GodStatePayload> TYPE = new Type<>(GOD_STATE);
        public static final StreamCodec<RegistryFriendlyByteBuf, GodStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GodStatePayload::entityId,
            ByteBufCodecs.BOOL, GodStatePayload::active,
            ByteBufCodecs.INT, GodStatePayload::primaryColor,
            ByteBufCodecs.INT, GodStatePayload::secondaryColor,
            ByteBufCodecs.FLOAT, GodStatePayload::reach,
            GodStatePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GodChatMessagePayload(String text, int primaryColor, int secondaryColor) implements CustomPacketPayload {
        public static final Type<GodChatMessagePayload> TYPE = new Type<>(GOD_CHAT_MESSAGE);
        public static final StreamCodec<RegistryFriendlyByteBuf, GodChatMessagePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, GodChatMessagePayload::text,
            ByteBufCodecs.INT, GodChatMessagePayload::primaryColor,
            ByteBufCodecs.INT, GodChatMessagePayload::secondaryColor,
            GodChatMessagePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GodFovTargetsPayload(List<Integer> targetEntityIds) implements CustomPacketPayload {
        public static final Type<GodFovTargetsPayload> TYPE = new Type<>(GOD_FOV_TARGETS);
        public static final StreamCodec<RegistryFriendlyByteBuf, GodFovTargetsPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), GodFovTargetsPayload::targetEntityIds,
            GodFovTargetsPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record AmonProjectionPayload(boolean active, List<List<BlockPos>> paths) implements CustomPacketPayload {
        private static final StreamCodec<RegistryFriendlyByteBuf, List<BlockPos>> PATH_CODEC = StreamCodec.of(
            (buf, path) -> {
                buf.writeVarInt(path.size());
                for (BlockPos pos : path) BlockPos.STREAM_CODEC.encode(buf, pos);
            },
            buf -> {
                int size = Math.min(buf.readVarInt(), 19);
                java.util.ArrayList<BlockPos> path = new java.util.ArrayList<>(size);
                for (int i = 0; i < size; i++) path.add(BlockPos.STREAM_CODEC.decode(buf));
                return path;
            }
        );
        private static final StreamCodec<RegistryFriendlyByteBuf, List<List<BlockPos>>> PATHS_CODEC = StreamCodec.of(
            (buf, paths) -> {
                buf.writeVarInt(paths.size());
                for (List<BlockPos> path : paths) PATH_CODEC.encode(buf, path);
            },
            buf -> {
                int size = Math.min(buf.readVarInt(), 24);
                java.util.ArrayList<List<BlockPos>> paths = new java.util.ArrayList<>(size);
                for (int i = 0; i < size; i++) paths.add(PATH_CODEC.decode(buf));
                return paths;
            }
        );
        public static final Type<AmonProjectionPayload> TYPE = new Type<>(AMON_PROJECTION);
        public static final StreamCodec<RegistryFriendlyByteBuf, AmonProjectionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, AmonProjectionPayload::active,
            PATHS_CODEC, AmonProjectionPayload::paths,
            AmonProjectionPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record AmonSimulationInputPayload(boolean pressed) implements CustomPacketPayload {
        public static final Type<AmonSimulationInputPayload> TYPE = new Type<>(AMON_SIMULATION_INPUT);
        public static final StreamCodec<RegistryFriendlyByteBuf, AmonSimulationInputPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, AmonSimulationInputPayload::pressed,
            AmonSimulationInputPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public enum AmonPastAction { SEEK, APPLY, CANCEL, OPEN_FROM_DEATH }

    public record AmonPastInputPayload(int sessionId, int ticks, AmonPastAction action) implements CustomPacketPayload {
        public static final Type<AmonPastInputPayload> TYPE = new Type<>(Requiem.id("amon_past_input"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AmonPastInputPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AmonPastInputPayload::sessionId,
            ByteBufCodecs.VAR_INT, AmonPastInputPayload::ticks,
            ByteBufCodecs.idMapper(id -> switch (id) {
                case 1 -> AmonPastAction.APPLY;
                case 2 -> AmonPastAction.CANCEL;
                case 3 -> AmonPastAction.OPEN_FROM_DEATH;
                default -> AmonPastAction.SEEK;
            }, AmonPastAction::ordinal), AmonPastInputPayload::action, AmonPastInputPayload::new);

        @Override public Type<AmonPastInputPayload> type() { return TYPE; }
    }

    public record AmonPastTimelinePayload(int sessionId, int maxTicks, int cursorTicks, boolean open)
            implements CustomPacketPayload {
        public static final Type<AmonPastTimelinePayload> TYPE = new Type<>(Requiem.id("amon_past_timeline"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AmonPastTimelinePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AmonPastTimelinePayload::sessionId,
            ByteBufCodecs.VAR_INT, AmonPastTimelinePayload::maxTicks,
            ByteBufCodecs.VAR_INT, AmonPastTimelinePayload::cursorTicks,
            ByteBufCodecs.BOOL, AmonPastTimelinePayload::open, AmonPastTimelinePayload::new);

        @Override public Type<AmonPastTimelinePayload> type() { return TYPE; }
    }

    public record AmonPastVisualPayload(int entityId, boolean active) implements CustomPacketPayload {
        public static final Type<AmonPastVisualPayload> TYPE = new Type<>(Requiem.id("amon_past_visual"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AmonPastVisualPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AmonPastVisualPayload::entityId,
            ByteBufCodecs.BOOL, AmonPastVisualPayload::active, AmonPastVisualPayload::new);

        @Override public Type<AmonPastVisualPayload> type() { return TYPE; }
    }

    public record AmonPastPlayerTrace(int entityId, Vec3 position, float yaw, boolean alive) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Vec3> POSITION =
            StreamCodec.of(RegistryFriendlyByteBuf::writeVec3, RegistryFriendlyByteBuf::readVec3);
        private static final StreamCodec<RegistryFriendlyByteBuf, AmonPastPlayerTrace> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AmonPastPlayerTrace::entityId, POSITION, AmonPastPlayerTrace::position,
            ByteBufCodecs.FLOAT, AmonPastPlayerTrace::yaw, ByteBufCodecs.BOOL, AmonPastPlayerTrace::alive,
            AmonPastPlayerTrace::new);
    }

    public record AmonPastTracesPayload(int sessionId, List<AmonPastPlayerTrace> players) implements CustomPacketPayload {
        public static final int LIMIT = 32;
        public static final Type<AmonPastTracesPayload> TYPE = new Type<>(Requiem.id("amon_past_traces"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AmonPastTracesPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AmonPastTracesPayload::sessionId,
            AmonPastPlayerTrace.CODEC.apply(ByteBufCodecs.list(LIMIT)), AmonPastTracesPayload::players,
            AmonPastTracesPayload::new);

        @Override public Type<AmonPastTracesPayload> type() { return TYPE; }
    }

    public record AmonPastPlaybackPayload(boolean active) implements CustomPacketPayload {
        public static final Type<AmonPastPlaybackPayload> TYPE = new Type<>(Requiem.id("amon_past_playback"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AmonPastPlaybackPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.BOOL, AmonPastPlaybackPayload::active, AmonPastPlaybackPayload::new);

        @Override public Type<AmonPastPlaybackPayload> type() { return TYPE; }
    }

    public record AmonPastAccessPayload(boolean allowed) implements CustomPacketPayload {
        public static final Type<AmonPastAccessPayload> TYPE = new Type<>(Requiem.id("amon_past_access"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AmonPastAccessPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.BOOL, AmonPastAccessPayload::allowed, AmonPastAccessPayload::new);

        @Override public Type<AmonPastAccessPayload> type() { return TYPE; }
    }

    public record AmonPastRevivePayload() implements CustomPacketPayload {
        public static final Type<AmonPastRevivePayload> TYPE = new Type<>(Requiem.id("amon_past_revive"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AmonPastRevivePayload> STREAM_CODEC =
            StreamCodec.unit(new AmonPastRevivePayload());

        @Override public Type<AmonPastRevivePayload> type() { return TYPE; }
    }

    public enum AmonVisualMode { NONE, FUTURE, PRESENT }

    public record AmonSimulationStatePayload(AmonVisualMode mode) implements CustomPacketPayload {
        public static final Type<AmonSimulationStatePayload> TYPE = new Type<>(AMON_SIMULATION_STATE);
        public static final StreamCodec<RegistryFriendlyByteBuf, AmonSimulationStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.map(
                id -> id == 1 ? AmonVisualMode.FUTURE : id == 2 ? AmonVisualMode.PRESENT : AmonVisualMode.NONE,
                AmonVisualMode::ordinal), AmonSimulationStatePayload::mode,
            AmonSimulationStatePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GodLungeRequestPayload(int targetEntityId) implements CustomPacketPayload {
        public static final Type<GodLungeRequestPayload> TYPE = new Type<>(GOD_LUNGE_REQUEST);
        public static final StreamCodec<RegistryFriendlyByteBuf, GodLungeRequestPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GodLungeRequestPayload::targetEntityId,
            GodLungeRequestPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GodCutsceneInputPayload(int actionType) implements CustomPacketPayload {
        public static final int ACTION_TAP_DEFENSE = 0;
        public static final int ACTION_HOLD_FLEE_S = 1;
        public static final int ACTION_HOLD_FINISH_SHIFT = 2;
        public static final int ACTION_DEBUG_PASS_1 = 10;
        public static final int ACTION_DEBUG_FAIL_2 = 11;

        public static final Type<GodCutsceneInputPayload> TYPE = new Type<>(GOD_CUTSCENE_INPUT);
        public static final StreamCodec<RegistryFriendlyByteBuf, GodCutsceneInputPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GodCutsceneInputPayload::actionType,
            GodCutsceneInputPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GodCutsceneStatePayload(
        int godEntityId,
        int targetEntityId,
        int stageId,
        int stageTicks,
        int stageDuration,
        int qteProgress,
        int qteGoal,
        int primaryColor,
        int secondaryColor,
        boolean targetIsMobDebug
    ) implements CustomPacketPayload {
        public static final Type<GodCutsceneStatePayload> TYPE = new Type<>(GOD_CUTSCENE_STATE);
        public static final StreamCodec<RegistryFriendlyByteBuf, GodCutsceneStatePayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.godEntityId());
                buf.writeVarInt(p.targetEntityId());
                buf.writeVarInt(p.stageId());
                buf.writeVarInt(p.stageTicks());
                buf.writeVarInt(p.stageDuration());
                buf.writeVarInt(p.qteProgress());
                buf.writeVarInt(p.qteGoal());
                buf.writeInt(p.primaryColor());
                buf.writeInt(p.secondaryColor());
                buf.writeBoolean(p.targetIsMobDebug());
            },
            buf -> new GodCutsceneStatePayload(
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readInt(),
                buf.readInt(),
                buf.readBoolean()
            )
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GodDustTransitionPayload(
        int entityId,
        boolean materializing,
        double x,
        double y,
        double z,
        float yaw,
        int primaryColor,
        int secondaryColor
    ) implements CustomPacketPayload {
        public static final Type<GodDustTransitionPayload> TYPE = new Type<>(GOD_DUST_TRANSITION);
        public static final StreamCodec<RegistryFriendlyByteBuf, GodDustTransitionPayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.entityId());
                buf.writeBoolean(p.materializing());
                buf.writeDouble(p.x());
                buf.writeDouble(p.y());
                buf.writeDouble(p.z());
                buf.writeFloat(p.yaw());
                buf.writeInt(p.primaryColor());
                buf.writeInt(p.secondaryColor());
            },
            buf -> new GodDustTransitionPayload(
                buf.readVarInt(),
                buf.readBoolean(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readFloat(),
                buf.readInt(),
                buf.readInt()
            )
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GodPickupSeveredHeadPayload(String victimName, boolean isMobHead) implements CustomPacketPayload {
        public static final Type<GodPickupSeveredHeadPayload> TYPE = new Type<>(GOD_PICKUP_SEVERED_HEAD);
        public static final StreamCodec<RegistryFriendlyByteBuf, GodPickupSeveredHeadPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, GodPickupSeveredHeadPayload::victimName,
            ByteBufCodecs.BOOL, GodPickupSeveredHeadPayload::isMobHead,
            GodPickupSeveredHeadPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record LockiStatePayload(int playerEntityId, String mode, int cameraEntityId, int cameraMode, int rotStage) implements CustomPacketPayload {
        public static final Type<LockiStatePayload> TYPE = new Type<>(LOCKI_STATE);
        public static final StreamCodec<RegistryFriendlyByteBuf, LockiStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LockiStatePayload::playerEntityId,
            ByteBufCodecs.STRING_UTF8, LockiStatePayload::mode,
            ByteBufCodecs.VAR_INT, LockiStatePayload::cameraEntityId,
            ByteBufCodecs.VAR_INT, LockiStatePayload::cameraMode,
            ByteBufCodecs.VAR_INT, LockiStatePayload::rotStage,
            LockiStatePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record HomunculusBrainOpenPayload(int entityId, String program) implements CustomPacketPayload {
        public static final Type<HomunculusBrainOpenPayload> TYPE = new Type<>(HOMUNCULUS_BRAIN_OPEN);
        public static final StreamCodec<RegistryFriendlyByteBuf, HomunculusBrainOpenPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, HomunculusBrainOpenPayload::entityId,
            ByteBufCodecs.STRING_UTF8, HomunculusBrainOpenPayload::program,
            HomunculusBrainOpenPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record HomunculusBrainSavePayload(int entityId, String program) implements CustomPacketPayload {
        public static final Type<HomunculusBrainSavePayload> TYPE = new Type<>(HOMUNCULUS_BRAIN_SAVE);
        public static final StreamCodec<RegistryFriendlyByteBuf, HomunculusBrainSavePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, HomunculusBrainSavePayload::entityId,
            ByteBufCodecs.STRING_UTF8, HomunculusBrainSavePayload::program,
            HomunculusBrainSavePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record LockiPlantChoicePayload(int choice) implements CustomPacketPayload {
        public static final Type<LockiPlantChoicePayload> TYPE = new Type<>(LOCKI_PLANT_CHOICE);
        public static final StreamCodec<RegistryFriendlyByteBuf, LockiPlantChoicePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LockiPlantChoicePayload::choice,
            LockiPlantChoicePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ConstructActionPayload(int actionId) implements CustomPacketPayload {
        public static final Type<ConstructActionPayload> TYPE = new Type<>(CONSTRUCT_ACTION);
        public static final StreamCodec<RegistryFriendlyByteBuf, ConstructActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ConstructActionPayload::actionId,
            ConstructActionPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record AnchorDamagePayload(boolean dead) implements CustomPacketPayload {
        public static final Type<AnchorDamagePayload> TYPE = new Type<>(ANCHOR_DAMAGE);
        public static final StreamCodec<RegistryFriendlyByteBuf, AnchorDamagePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, AnchorDamagePayload::dead,
            AnchorDamagePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record DataSyncPayload(byte[] data) implements CustomPacketPayload {
        public static final Type<DataSyncPayload> TYPE = new Type<>(DATA_SYNC);
        public static final StreamCodec<RegistryFriendlyByteBuf, DataSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BYTE_ARRAY, DataSyncPayload::data,
            DataSyncPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record OpusUsePayload(int rawId, boolean showBook) implements CustomPacketPayload {
        public static final Type<OpusUsePayload> TYPE = new Type<>(OPUS_USE);
        public static final StreamCodec<RegistryFriendlyByteBuf, OpusUsePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OpusUsePayload::rawId,
            ByteBufCodecs.BOOL, OpusUsePayload::showBook,
            OpusUsePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record EtherealAnimationPayload() implements CustomPacketPayload {
        public static final Type<EtherealAnimationPayload> TYPE = new Type<>(ETHEREAL_ANIMATION);
        public static final StreamCodec<RegistryFriendlyByteBuf, EtherealAnimationPayload> STREAM_CODEC = StreamCodec.unit(new EtherealAnimationPayload());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record BodyCurePayload(int entityId) implements CustomPacketPayload {
        public static final Type<BodyCurePayload> TYPE = new Type<>(BODY_CURE);
        public static final StreamCodec<RegistryFriendlyByteBuf, BodyCurePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BodyCurePayload::entityId,
            BodyCurePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ObeliskPowerUpdatePayload(BlockPos pos, int coreWidth, int coreHeight, float powerRate) implements CustomPacketPayload {
        public static final Type<ObeliskPowerUpdatePayload> TYPE = new Type<>(OBELISK_POWER_UPDATE);
        public static final StreamCodec<RegistryFriendlyByteBuf, ObeliskPowerUpdatePayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ObeliskPowerUpdatePayload::pos,
            ByteBufCodecs.VAR_INT, ObeliskPowerUpdatePayload::coreWidth,
            ByteBufCodecs.VAR_INT, ObeliskPowerUpdatePayload::coreHeight,
            ByteBufCodecs.FLOAT, ObeliskPowerUpdatePayload::powerRate,
            ObeliskPowerUpdatePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record RiftWitnessedPayload(Component obeliskName) implements CustomPacketPayload {
        public static final Type<RiftWitnessedPayload> TYPE = new Type<>(RIFT_WITNESSED);
        public static final StreamCodec<RegistryFriendlyByteBuf, RiftWitnessedPayload> STREAM_CODEC = StreamCodec.composite(
            ComponentSerialization.STREAM_CODEC, RiftWitnessedPayload::obeliskName,
            RiftWitnessedPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record DialogueActionPayload(int choice) implements CustomPacketPayload {
        public static final Type<DialogueActionPayload> TYPE = new Type<>(DIALOGUE_ACTION);
        public static final StreamCodec<RegistryFriendlyByteBuf, DialogueActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DialogueActionPayload::choice,
            DialogueActionPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record EtherealFracturePayload() implements CustomPacketPayload {
        public static final Type<EtherealFracturePayload> TYPE = new Type<>(ETHEREAL_FRACTURE);
        public static final StreamCodec<RegistryFriendlyByteBuf, EtherealFracturePayload> STREAM_CODEC = StreamCodec.unit(new EtherealFracturePayload());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ParmenidesSwitchPayload() implements CustomPacketPayload {
        public static final Type<ParmenidesSwitchPayload> TYPE = new Type<>(PARMENIDES_SWITCH);
        public static final StreamCodec<RegistryFriendlyByteBuf, ParmenidesSwitchPayload> STREAM_CODEC = StreamCodec.unit(new ParmenidesSwitchPayload());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ParmenidesStatePayload(int entityId, boolean active) implements CustomPacketPayload {
        public static final Type<ParmenidesStatePayload> TYPE = new Type<>(PARMENIDES_STATE);
        public static final StreamCodec<RegistryFriendlyByteBuf, ParmenidesStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ParmenidesStatePayload::entityId,
            ByteBufCodecs.BOOL, ParmenidesStatePayload::active,
            ParmenidesStatePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record MarbasStatePayload(boolean active) implements CustomPacketPayload {
        public static final Type<MarbasStatePayload> TYPE = new Type<>(MARBAS_STATE);
        public static final StreamCodec<RegistryFriendlyByteBuf, MarbasStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, MarbasStatePayload::active,
            MarbasStatePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }


    public record ParmenidesPreviewRequestPayload(boolean active, int chunkX, int chunkZ) implements CustomPacketPayload {
        public static final Type<ParmenidesPreviewRequestPayload> TYPE = new Type<>(PARMENIDES_PREVIEW_REQUEST);
        public static final StreamCodec<RegistryFriendlyByteBuf, ParmenidesPreviewRequestPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, ParmenidesPreviewRequestPayload::active,
            ByteBufCodecs.VAR_INT, ParmenidesPreviewRequestPayload::chunkX,
            ByteBufCodecs.VAR_INT, ParmenidesPreviewRequestPayload::chunkZ,
            ParmenidesPreviewRequestPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ParmenidesPreviewDataPayload(int chunkX, int chunkZ, boolean playerInNether, int minY, int height, List<Integer> states) implements CustomPacketPayload {
        public static final Type<ParmenidesPreviewDataPayload> TYPE = new Type<>(PARMENIDES_PREVIEW_DATA);
        public static final StreamCodec<RegistryFriendlyByteBuf, ParmenidesPreviewDataPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ParmenidesPreviewDataPayload::chunkX,
            ByteBufCodecs.VAR_INT, ParmenidesPreviewDataPayload::chunkZ,
            ByteBufCodecs.BOOL, ParmenidesPreviewDataPayload::playerInNether,
            ByteBufCodecs.VAR_INT, ParmenidesPreviewDataPayload::minY,
            ByteBufCodecs.VAR_INT, ParmenidesPreviewDataPayload::height,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), ParmenidesPreviewDataPayload::states,
            ParmenidesPreviewDataPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record OutOfBodyBodyPayload(int entityId, boolean active) implements CustomPacketPayload {
        public static final Type<OutOfBodyBodyPayload> TYPE = new Type<>(OUT_OF_BODY_BODY);
        public static final StreamCodec<RegistryFriendlyByteBuf, OutOfBodyBodyPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OutOfBodyBodyPayload::entityId,
            ByteBufCodecs.BOOL, OutOfBodyBodyPayload::active,
            OutOfBodyBodyPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record OpenCraftingPayload() implements CustomPacketPayload {
        public static final Type<OpenCraftingPayload> TYPE = new Type<>(OPEN_CRAFTING_MENU);
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenCraftingPayload> STREAM_CODEC = StreamCodec.unit(new OpenCraftingPayload());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record UseIndirectAbilityPayload(AbilityType abilityType) implements CustomPacketPayload {
        public static final Type<UseIndirectAbilityPayload> TYPE = new Type<>(USE_INDIRECT_ABILITY);
        public static final StreamCodec<RegistryFriendlyByteBuf, UseIndirectAbilityPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8.map(AbilityType::valueOf, AbilityType::name), UseIndirectAbilityPayload::abilityType,
            UseIndirectAbilityPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record UseRiftPayload(ObeliskDescriptor target) implements CustomPacketPayload {
        public static final Type<UseRiftPayload> TYPE = new Type<>(USE_RIFT);
        public static final StreamCodec<RegistryFriendlyByteBuf, UseRiftPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.fromCodecWithRegistries(ObeliskDescriptor.CODEC), UseRiftPayload::target,
            UseRiftPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void sendToServer(CustomPacketPayload payload) {
        PacketDistributor.sendToServer(payload);
    }

    public static void sendLockiPlantChoice(int choice) {
        PacketDistributor.sendToServer(new LockiPlantChoicePayload(choice));
    }

    public static void sendHomunculusBrainOpen(ServerPlayer player, int entityId, String program) {
        PacketDistributor.sendToPlayer(player, new HomunculusBrainOpenPayload(entityId, program == null ? "" : program));
    }

    public static void sendHomunculusBrain(int entityId, String program) {
        PacketDistributor.sendToServer(new HomunculusBrainSavePayload(entityId, program == null ? "" : program));
    }

    public static void sendTo(ServerPlayer player, Packet<?> message) {
        if (player.connection != null) {
            player.connection.send(message);
        }
    }

    public static Packet<?> createOpusUsePacket(RemnantType chosenType, boolean showBook) {
        return new ClientboundCustomPayloadPacket(new OpusUsePayload(RemnantTypes.getRawId(chosenType), showBook));
    }

    public static Packet<?> createDataSyncMessage(SubDataManagerHelper helper) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(buffer(), net.minecraft.core.RegistryAccess.EMPTY);
        List<SubDataManager<?>> managers = helper.streamDataManagers().toList();
        buf.writeVarInt(managers.size());
        for (SubDataManager<?> manager : managers) {
            Requiem.LOGGER.info("[Requiem] Synchronizing data for {} ({})", manager.getFabricId(), manager);
            buf.writeResourceLocation(manager.getFabricId());
            manager.toPacket(buf);
        }
        byte[] bytes = new byte[buf.readableBytes()];
        buf.readBytes(bytes);
        return new ClientboundCustomPayloadPacket(new DataSyncPayload(bytes));
    }

    public static void sendDialogueActionMessage(int choice) {
        PacketDistributor.sendToServer(new DialogueActionPayload(choice));
    }

    public static void sendRiftUseMessage(ObeliskDescriptor target) {
        PacketDistributor.sendToServer(new UseRiftPayload(target));
    }

    public static void sendIndirectAbilityUseMessage(AbilityType type) {
        PacketDistributor.sendToServer(new UseIndirectAbilityPayload(type));
    }

    public static void sendSupercrafterMessage() {
        PacketDistributor.sendToServer(new OpenCraftingPayload());
    }

    public static void sendEtherealAnimationMessage(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new EtherealAnimationPayload());
    }

    public static void sendBodyCureMessage(LivingEntity entity) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity, new BodyCurePayload(entity.getId()));
    }

    public record OpenDialoguePayload(String dialogueId) implements CustomPacketPayload {
        public static final Type<OpenDialoguePayload> TYPE = new Type<>(OPEN_DIALOGUE);
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenDialoguePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, OpenDialoguePayload::dialogueId,
            OpenDialoguePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void sendOpenDialogueMessage(ServerPlayer player, String dialogueId) {
        PacketDistributor.sendToPlayer(player, new OpenDialoguePayload(dialogueId));
    }

    public static void sendAnchorDamageMessage(ServerPlayer player, boolean dead) {
        PacketDistributor.sendToPlayer(player, new AnchorDamagePayload(dead));
    }

    public static void sendObeliskPowerUpdateMessage(RunestoneBlockEntity runestone) {
        if (runestone.getLevel() instanceof ServerLevel serverLevel) {
            PacketDistributor.sendToPlayersTrackingChunk(
                serverLevel,
                new ChunkPos(runestone.getBlockPos()),
                new ObeliskPowerUpdatePayload(runestone.getBlockPos(), runestone.getCoreWidth(), runestone.getCoreHeight(), runestone.getPowerRate())
            );
        }
    }

    public static void sendRiftWitnessedMessage(ServerPlayer player, Component obeliskName) {
        PacketDistributor.sendToPlayer(player, new RiftWitnessedPayload(obeliskName));
    }

    public record ShellProfileSyncPayload(int entityId, com.mojang.authlib.GameProfile profile) implements CustomPacketPayload {
        public static final Type<ShellProfileSyncPayload> TYPE = new Type<>(SHELL_PROFILE_SYNC);
        public static final StreamCodec<RegistryFriendlyByteBuf, ShellProfileSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ShellProfileSyncPayload::entityId,
            ByteBufCodecs.GAME_PROFILE.cast(), ShellProfileSyncPayload::profile,
            ShellProfileSyncPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void sendShellProfileSyncMessage(ServerPlayer player, int entityId, com.mojang.authlib.GameProfile profile) {
        PacketDistributor.sendToPlayer(player, new ShellProfileSyncPayload(entityId, profile));
    }

    public record HauresDimensionGuiOpenPayload(
        String currentDimension,
        List<String> availableDimensions,
        net.minecraft.nbt.CompoundTag configTag
    ) implements CustomPacketPayload {
        public static final Type<HauresDimensionGuiOpenPayload> TYPE = new Type<>(HAURES_DIMENSION_GUI_OPEN);
        public static final StreamCodec<RegistryFriendlyByteBuf, HauresDimensionGuiOpenPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, HauresDimensionGuiOpenPayload::currentDimension,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), HauresDimensionGuiOpenPayload::availableDimensions,
            ByteBufCodecs.COMPOUND_TAG, HauresDimensionGuiOpenPayload::configTag,
            HauresDimensionGuiOpenPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record HauresDimensionComportSavePayload(
        net.minecraft.nbt.CompoundTag configTag,
        boolean teleportToDimension
    ) implements CustomPacketPayload {
        public static final Type<HauresDimensionComportSavePayload> TYPE = new Type<>(HAURES_DIMENSION_COMPORT_SAVE);
        public static final StreamCodec<RegistryFriendlyByteBuf, HauresDimensionComportSavePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.COMPOUND_TAG, HauresDimensionComportSavePayload::configTag,
            ByteBufCodecs.BOOL, HauresDimensionComportSavePayload::teleportToDimension,
            HauresDimensionComportSavePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void openHauresDimensionGui(ServerPlayer player, String currentDim, List<String> availableDims, net.minecraft.nbt.CompoundTag configTag) {
        PacketDistributor.sendToPlayer(player, new HauresDimensionGuiOpenPayload(currentDim, availableDims, configTag));
    }

    public static void sendHauresDimensionComportSave(net.minecraft.nbt.CompoundTag configTag, boolean teleportToDimension) {
        PacketDistributor.sendToServer(new HauresDimensionComportSavePayload(configTag, teleportToDimension));
    }

    public record BrainMazeOpenPayload(String sessionId, long seed, String sourceName, boolean trapsPlayer) implements CustomPacketPayload {
        public static final Type<BrainMazeOpenPayload> TYPE = new Type<>(BRAIN_MAZE_OPEN);
        public static final StreamCodec<RegistryFriendlyByteBuf, BrainMazeOpenPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, BrainMazeOpenPayload::sessionId,
            ByteBufCodecs.VAR_LONG, BrainMazeOpenPayload::seed,
            ByteBufCodecs.STRING_UTF8, BrainMazeOpenPayload::sourceName,
            ByteBufCodecs.BOOL, BrainMazeOpenPayload::trapsPlayer,
            BrainMazeOpenPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record BrainMazeCompletePayload(String sessionId, int claimedSouls, int elapsedTicks) implements CustomPacketPayload {
        public static final Type<BrainMazeCompletePayload> TYPE = new Type<>(BRAIN_MAZE_COMPLETE);
        public static final StreamCodec<RegistryFriendlyByteBuf, BrainMazeCompletePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, BrainMazeCompletePayload::sessionId,
            ByteBufCodecs.VAR_INT, BrainMazeCompletePayload::claimedSouls,
            ByteBufCodecs.VAR_INT, BrainMazeCompletePayload::elapsedTicks,
            BrainMazeCompletePayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record BrainItemPunchPayload(int itemEntityId) implements CustomPacketPayload {
        public static final Type<BrainItemPunchPayload> TYPE = new Type<>(BRAIN_ITEM_PUNCH);
        public static final StreamCodec<RegistryFriendlyByteBuf, BrainItemPunchPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BrainItemPunchPayload::itemEntityId,
            BrainItemPunchPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record OrbitingSoulsSyncPayload(
        int entityId,
        List<Integer> tintColors,
        boolean hasBoundSoul,
        boolean hasHeldSoul,
        int heldTintRgb,
        boolean heldBound,
        String heldBoundName
    ) implements CustomPacketPayload {
        public static final Type<OrbitingSoulsSyncPayload> TYPE = new Type<>(ORBITING_SOULS_SYNC);
        public static final StreamCodec<RegistryFriendlyByteBuf, OrbitingSoulsSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.entityId());
                int n = Math.min(16, payload.tintColors().size());
                buf.writeVarInt(n);
                for (int i = 0; i < n; i++) {
                    buf.writeInt(payload.tintColors().get(i));
                }
                buf.writeBoolean(payload.hasBoundSoul());
                buf.writeBoolean(payload.hasHeldSoul());
                buf.writeInt(payload.heldTintRgb());
                buf.writeBoolean(payload.heldBound());
                buf.writeUtf(payload.heldBoundName() == null ? "" : payload.heldBoundName());
            },
            buf -> {
                int entityId = buf.readVarInt();
                int n = Math.min(16, Math.max(0, buf.readVarInt()));
                List<Integer> tints = new java.util.ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    tints.add(buf.readInt());
                }
                boolean bound = buf.readBoolean();
                boolean held = buf.readBoolean();
                int heldTint = buf.readInt();
                boolean heldBound = buf.readBoolean();
                String heldName = buf.readUtf();
                return new OrbitingSoulsSyncPayload(entityId, tints, bound, held, heldTint, heldBound, heldName);
            }
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record CatchOrbitingSoulPayload(int ownerEntityId, int orbIndex) implements CustomPacketPayload {
        public static final Type<CatchOrbitingSoulPayload> TYPE = new Type<>(CATCH_ORBITING_SOUL);
        public static final StreamCodec<RegistryFriendlyByteBuf, CatchOrbitingSoulPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CatchOrbitingSoulPayload::ownerEntityId,
            ByteBufCodecs.VAR_INT, CatchOrbitingSoulPayload::orbIndex,
            CatchOrbitingSoulPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record PhenexSoulActionPayload(boolean sneaking) implements CustomPacketPayload {
        public static final Type<PhenexSoulActionPayload> TYPE = new Type<>(PHENEX_SOUL_ACTION);
        public static final StreamCodec<RegistryFriendlyByteBuf, PhenexSoulActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, PhenexSoulActionPayload::sneaking,
            PhenexSoulActionPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record SoulReactorTrapPayload(
        boolean trapped,
        double centerX,
        double centerY,
        double centerZ,
        boolean axisX,
        float soulOffset,
        float agitation,
        int soulCount
    ) implements CustomPacketPayload {
        public static final Type<SoulReactorTrapPayload> TYPE = new Type<>(SOUL_REACTOR_TRAP);
        public static final StreamCodec<RegistryFriendlyByteBuf, SoulReactorTrapPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeBoolean(payload.trapped());
                buf.writeDouble(payload.centerX());
                buf.writeDouble(payload.centerY());
                buf.writeDouble(payload.centerZ());
                buf.writeBoolean(payload.axisX());
                buf.writeFloat(payload.soulOffset());
                buf.writeFloat(payload.agitation());
                buf.writeVarInt(payload.soulCount());
            },
            buf -> new SoulReactorTrapPayload(
                buf.readBoolean(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readBoolean(),
                buf.readFloat(),
                buf.readFloat(),
                buf.readVarInt()
            )
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record PhenexImpactFramePayload(
        double x,
        double y,
        double z,
        int tintRgb,
        int durationTicks,
        int style,
        float intensity
    ) implements CustomPacketPayload {
        public static final Type<PhenexImpactFramePayload> TYPE = new Type<>(PHENEX_IMPACT_FRAME);
        public static final StreamCodec<RegistryFriendlyByteBuf, PhenexImpactFramePayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeDouble(payload.x());
                buf.writeDouble(payload.y());
                buf.writeDouble(payload.z());
                buf.writeInt(payload.tintRgb());
                buf.writeVarInt(payload.durationTicks());
                buf.writeVarInt(payload.style());
                buf.writeFloat(payload.intensity());
            },
            buf -> new PhenexImpactFramePayload(
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readFloat()
            )
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void sendPhenexImpactFrame(
        ServerLevel level,
        Vec3 pos,
        double radius,
        int tintRgb,
        int durationTicks,
        int style,
        float intensity
    ) {
        if (level == null || pos == null) return;
        PacketDistributor.sendToPlayersNear(
            level, null, pos.x, pos.y, pos.z, radius,
            new PhenexImpactFramePayload(pos.x, pos.y, pos.z, tintRgb, durationTicks, style, intensity)
        );
    }

    public record CatSkinSyncPayload(int entityId, int variant) implements CustomPacketPayload {
        public static final Type<CatSkinSyncPayload> TYPE = new Type<>(CAT_SKIN_SYNC);
        public static final StreamCodec<RegistryFriendlyByteBuf, CatSkinSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CatSkinSyncPayload::entityId,
            ByteBufCodecs.VAR_INT, CatSkinSyncPayload::variant,
            CatSkinSyncPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record PhenexDeathAccessPayload(boolean allowed) implements CustomPacketPayload {
        public static final Type<PhenexDeathAccessPayload> TYPE = new Type<>(PHENEX_DEATH_ACCESS);
        public static final StreamCodec<RegistryFriendlyByteBuf, PhenexDeathAccessPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, PhenexDeathAccessPayload::allowed,
            PhenexDeathAccessPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record PhenexDeathChatPayload(String message) implements CustomPacketPayload {
        public static final Type<PhenexDeathChatPayload> TYPE = new Type<>(PHENEX_DEATH_CHAT);
        public static final StreamCodec<RegistryFriendlyByteBuf, PhenexDeathChatPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, PhenexDeathChatPayload::message,
            PhenexDeathChatPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
