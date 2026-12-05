package ladysnake.requiem.mixin.client;

import ladysnake.requiem.client.god.AmonFutureSimulationClient;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Prevents targeting, colliding with, or pushing frozen entities on the client during Present mode. */
@Mixin(Entity.class)
abstract class AmonFrozenEntityClientMixin {
    @Inject(method = "isPickable", at = @At("HEAD"), cancellable = true)
    private void requiem$ignoreFrozenEntityPick(CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (!(self instanceof Player) && self.level().isClientSide() && AmonFutureSimulationClient.isPresentMode()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private void requiem$ignoreFrozenEntityPush(CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (!(self instanceof Player) && self.level().isClientSide() && AmonFutureSimulationClient.isPresentMode()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "canBeCollidedWith", at = @At("HEAD"), cancellable = true)
    private void requiem$ignoreFrozenEntityCollision(CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (!(self instanceof Player) && self.level().isClientSide() && AmonFutureSimulationClient.isPresentMode()) {
            cir.setReturnValue(false);
        }
    }
}
