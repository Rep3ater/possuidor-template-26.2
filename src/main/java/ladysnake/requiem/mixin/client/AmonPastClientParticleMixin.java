package ladysnake.requiem.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import ladysnake.requiem.client.god.AmonPastClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
abstract class AmonPastClientParticleMixin {
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/Minecraft;isLevelRunningNormally()Z", ordinal = 2))
    private boolean requiem$animatePastParticles(boolean ticking) {
        return ticking || AmonPastClient.isPlayingBack();
    }
}
