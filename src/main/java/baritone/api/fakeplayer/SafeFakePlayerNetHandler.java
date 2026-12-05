package baritone.api.fakeplayer;

import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.neoforged.neoforge.network.connection.ConnectionType;

public class SafeFakePlayerNetHandler extends ServerGamePacketListenerImpl {
    private static final Connection DUMMY_CONNECTION = new SafeFakeConnection();

    public SafeFakePlayerNetHandler(MinecraftServer server, ServerPlayer player) {
        super(server, DUMMY_CONNECTION, player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
        try {
            this.connectionType = ConnectionType.OTHER;
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void tick() {
        // no-op
    }

    @Override
    public void resetPosition() {
        // no-op
    }

    @Override
    public void disconnect(Component reason) {
        // no-op
    }

    @Override
    public void send(Packet<?> packet) {
        // no-op
    }

    @Override
    public void send(Packet<?> packet, PacketSendListener listener) {
        // no-op
    }

    public void send(Packet<?> packet, ChannelFutureListener listener) {
        // no-op
    }

    @Override
    public void send(CustomPacketPayload payload) {
        // no-op
    }

    @Override
    public boolean hasChannel(ResourceLocation id) {
        return false;
    }

    @Override
    public boolean hasChannel(CustomPacketPayload.Type<?> type) {
        return false;
    }

    @Override
    public boolean hasChannel(CustomPacketPayload payload) {
        return false;
    }

    @Override
    public ConnectionType getConnectionType() {
        return ConnectionType.OTHER;
    }
}
