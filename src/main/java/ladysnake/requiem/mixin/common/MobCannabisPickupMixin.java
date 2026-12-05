package ladysnake.requiem.mixin.common;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import ladysnake.requiem.common.locki.MarbasCannabisFarming;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Mob.class)
public abstract class MobCannabisPickupMixin {
    @WrapWithCondition(method = "aiStep",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;pickUpItem(Lnet/minecraft/world/entity/item/ItemEntity;)V"))
    private boolean requiem$requirePlayerForCannabisPickup(Mob mob, ItemEntity item) {
        return !MarbasCannabisFarming.isRestrictedHarvest(item.getItem());
    }
}
