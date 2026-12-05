package ladysnake.requiem.mixin.common;

import ladysnake.requiem.common.god.AmonFutureSimulation;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Advancements are saved outside the player entity NBT, so suppress awards in discarded timelines. */
@Mixin(PlayerAdvancements.class)
abstract class AmonSimulationAdvancementsMixin {
    @Shadow @Final private ServerPlayer player;

    @Inject(method = "award", at = @At("HEAD"), cancellable = true)
    private void requiem$discardSimulatedAdvancement(AdvancementHolder advancement, String criterion,
            CallbackInfoReturnable<Boolean> cir) {
        if (AmonFutureSimulation.isProtected(player)) cir.setReturnValue(false);
    }
}
