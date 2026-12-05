package ladysnake.requiem.mixin.common;

import ladysnake.requiem.common.god.AmonFutureSimulation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Player statistics are persisted outside the entity NBT, so discard all awards in the sandbox. */
@Mixin(Player.class)
abstract class AmonSimulationStatsMixin {
    @Inject(method = "awardStat(Lnet/minecraft/stats/Stat;)V", at = @At("HEAD"), cancellable = true)
    private void requiem$discardSimulatedStat(Stat<?> stat, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player && AmonFutureSimulation.isProtected(player)) ci.cancel();
    }

    @Inject(method = "awardStat(Lnet/minecraft/stats/Stat;I)V", at = @At("HEAD"), cancellable = true)
    private void requiem$discardSimulatedStat(Stat<?> stat, int amount, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player && AmonFutureSimulation.isProtected(player)) ci.cancel();
    }
}
