package ladysnake.requiem.mixin.common;

import ladysnake.requiem.common.entity.effect.UnsteadyAimStatusEffect;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Projectile.class)
public abstract class UnsteadyAimProjectileMixin {
    @ModifyVariable(method = "getMovementToShoot(DDDFF)Lnet/minecraft/world/phys/Vec3;",
        at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private float requiem$adjustShotSpread(float spread) {
        if ((Object) this instanceof AbstractArrow projectile && projectile.getOwner() instanceof ServerPlayer shooter) {
            return UnsteadyAimStatusEffect.adjustSpread(shooter, spread);
        }
        return spread;
    }
}
