package ladysnake.requiem.mixin.common;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface AmonPastLivingAccessor {
    @Accessor("dead")
    void requiem$setPastDead(boolean dead);
}
