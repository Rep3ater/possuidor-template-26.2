package ladysnake.requiem.mixin.client;

import ladysnake.requiem.client.god.AmonPastClient;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TickRateManager.class)
abstract class AmonPastClientTickRateMixin {
    @Inject(method = "isEntityFrozen", at = @At("HEAD"), cancellable = true)
    private void requiem$allowPastInterpolation(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity.level().isClientSide() && AmonPastClient.isPlayingBack()) cir.setReturnValue(false);
    }
}
