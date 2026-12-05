package ladysnake.requiem.mixin.common;

import ladysnake.requiem.common.god.AmonFutureSimulation;
import ladysnake.requiem.common.god.AmonPresentConstruction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Commands can mutate global server state, so simulated timelines cannot execute them. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class AmonSimulationCommandsMixin {
    @Inject(method = {"handleContainerClick", "handleSetCreativeModeSlot", "handlePickItem", "handlePlaceRecipe"},
        at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V", shift = At.Shift.AFTER),
        cancellable = true)
    private void requiem$lockPresentReplayInventory(CallbackInfo ci) {
        ServerPlayer player = ((ServerGamePacketListenerImpl) (Object) this).getPlayer();
        if (AmonPresentConstruction.isCommitting(player)) {
            player.containerMenu.broadcastFullState();
            ci.cancel();
        }
    }

    @Inject(method = "handlePlayerAction",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;resetLastActionTime()V", shift = At.Shift.AFTER),
        cancellable = true)
    private void requiem$lockPresentReplayHands(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        ServerPlayer player = ((ServerGamePacketListenerImpl) (Object) this).getPlayer();
        if (!AmonPresentConstruction.isCommitting(player)) return;
        switch (packet.getAction()) {
            case DROP_ITEM, DROP_ALL_ITEMS, SWAP_ITEM_WITH_OFFHAND, RELEASE_USE_ITEM -> {
                player.inventoryMenu.broadcastFullState();
                ci.cancel();
            }
        }
    }

    @Inject(method = "handleChatCommand", at = @At("HEAD"), cancellable = true)
    private void requiem$denySimulationCommands(ServerboundChatCommandPacket packet, CallbackInfo ci) {
        ServerGamePacketListenerImpl listener = (ServerGamePacketListenerImpl) (Object) this;
        if (AmonFutureSimulation.isProtected(listener.getPlayer())) {
            listener.getPlayer().displayClientMessage(
                net.minecraft.network.chat.Component.literal("Commands are unavailable during Amon's temporal ability."), true);
            ci.cancel();
        }
    }
}
