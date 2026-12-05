package ladysnake.requiem.mixin.common;

import ladysnake.requiem.common.god.AmonFutureSimulation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.portal.DimensionTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Prevent a copied portal or gateway from escaping the discarded same-dimension timeline. */
@Mixin(Entity.class)
abstract class AmonSimulationDimensionMixin {
    @Inject(method = "changeDimension", at = @At("HEAD"), cancellable = true)
    private void requiem$keepSimulationInItsDimension(DimensionTransition transition,
            CallbackInfoReturnable<Entity> cir) {
        if ((Object) this instanceof ServerPlayer player && AmonFutureSimulation.isProtected(player)) {
            cir.setReturnValue(null);
        }
    }
}
