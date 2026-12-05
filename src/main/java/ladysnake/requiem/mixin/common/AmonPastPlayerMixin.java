package ladysnake.requiem.mixin.common;

import ladysnake.requiem.common.god.AmonPastRewind;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
abstract class AmonPastPlayerMixin {
    @Inject(method = {"tick", "doTick"}, at = @At("HEAD"), cancellable = true)
    private void requiem$freezePlayerDuringPast(CallbackInfo ci) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (AmonPastRewind.isScrubbing(player.serverLevel().getServer())) ci.cancel();
    }
}
