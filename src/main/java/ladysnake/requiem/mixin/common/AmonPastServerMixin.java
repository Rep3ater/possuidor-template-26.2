package ladysnake.requiem.mixin.common;

import ladysnake.requiem.common.god.AmonPastRewind;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftServer.class)
abstract class AmonPastServerMixin {
    @Inject(method = "saveEverything", at = @At("HEAD"), cancellable = true)
    private void requiem$skipPastPreviewSave(boolean quiet, boolean flush, boolean force, CallbackInfoReturnable<Boolean> cir) {
        if (AmonPastRewind.isScrubbing((MinecraftServer) (Object) this)) cir.setReturnValue(false);
    }
}
