package ladysnake.requiem.mixin.common;

import ladysnake.requiem.common.god.AmonPresentConstruction;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps real-world entities copied into Amon's Present sector completely frozen and non-interactable. */
@Mixin(Entity.class)
abstract class AmonFrozenEntityMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void requiem$freezePresentEntityTick(CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        if (!self.level().isClientSide() && self.getTags().contains(AmonPresentConstruction.FROZEN_ENTITY_TAG)) {
            ci.cancel();
        }
    }

    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private void requiem$freezePresentEntityPushable(CallbackInfoReturnable<Boolean> cir) {
        if (((Entity) (Object) this).getTags().contains(AmonPresentConstruction.FROZEN_ENTITY_TAG)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "canBeCollidedWith", at = @At("HEAD"), cancellable = true)
    private void requiem$freezePresentEntityCollision(CallbackInfoReturnable<Boolean> cir) {
        if (((Entity) (Object) this).getTags().contains(AmonPresentConstruction.FROZEN_ENTITY_TAG)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isPickable", at = @At("HEAD"), cancellable = true)
    private void requiem$freezePresentEntityPickable(CallbackInfoReturnable<Boolean> cir) {
        if (((Entity) (Object) this).getTags().contains(AmonPresentConstruction.FROZEN_ENTITY_TAG)) {
            cir.setReturnValue(false);
        }
    }
}
