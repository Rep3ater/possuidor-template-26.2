package ladysnake.requiem.mixin.common;

import ladysnake.requiem.common.god.AmonPastRewind;
import ladysnake.requiem.common.network.RequiemNetworking.AmonPastInputPayload;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundChatAckPacket;
import net.minecraft.network.protocol.game.ServerboundChatSessionUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class AmonPastPacketMixin {
    @Inject(method = "shouldHandleMessage", at = @At("HEAD"), cancellable = true)
    private void requiem$guardPastPreview(Packet<?> packet, CallbackInfoReturnable<Boolean> cir) {
        ServerGamePacketListenerImpl listener = (ServerGamePacketListenerImpl) (Object) this;
        MinecraftServer server = listener.player.serverLevel().getServer();
        if (!AmonPastRewind.isScrubbing(server)) return;
        if (packet instanceof ServerboundCustomPayloadPacket custom && custom.payload() instanceof AmonPastInputPayload) return;
        if (packet instanceof ServerboundKeepAlivePacket || packet instanceof ServerboundPongPacket
                || packet instanceof ServerboundAcceptTeleportationPacket || packet instanceof ServerboundChunkBatchReceivedPacket
                || packet instanceof ServerboundChatAckPacket || packet instanceof ServerboundChatSessionUpdatePacket
                || packet instanceof ServerboundClientInformationPacket || packet instanceof ServerboundResourcePackPacket) return;
        cir.setReturnValue(false);
    }
}
