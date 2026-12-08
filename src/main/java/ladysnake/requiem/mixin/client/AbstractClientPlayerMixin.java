package ladysnake.requiem.mixin.client;

import ladysnake.requiem.client.locki.CatSkinClientState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {

    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void requiem$applyHauresCatSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        AbstractClientPlayer self = (AbstractClientPlayer) (Object) this;
        int variant = CatSkinClientState.getActiveVariant(self);
        if (variant >= 0) {
            cir.setReturnValue(CatSkinClientState.resolveOverrideSkin(self, cir.getReturnValue()));
        }
    }
}
