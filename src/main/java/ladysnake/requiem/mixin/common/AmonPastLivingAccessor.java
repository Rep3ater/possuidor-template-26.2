package ladysnake.requiem.mixin.common;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface AmonPastLivingAccessor {
    @Accessor("dead")
    void requiem$setPastDead(boolean dead);

    @Accessor("hurtTime")
    void requiem$setHurtTime(int hurtTime);

    @Accessor("hurtDuration")
    void requiem$setHurtDuration(int hurtDuration);

    @Accessor("deathTime")
    void requiem$setDeathTime(int deathTime);

    @Accessor("lastHurtByMobTimestamp")
    int requiem$getLastHurtByMobTimestamp();

    @Accessor("lastHurtByMobTimestamp")
    void requiem$setLastHurtByMobTimestamp(int timestamp);

    @Accessor("lastHurtByPlayer")
    @Nullable Player requiem$getLastHurtByPlayer();

    @Accessor("lastHurtByPlayer")
    void requiem$setLastHurtByPlayer(@Nullable Player player);

    @Accessor("lastHurtByPlayerTime")
    int requiem$getLastHurtByPlayerTime();

    @Accessor("lastHurtByPlayerTime")
    void requiem$setLastHurtByPlayerTime(int time);
}
