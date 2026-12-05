package ladysnake.requiem.compat.fabric.api.event.player;

import ladysnake.requiem.compat.fabric.api.event.Event;
import ladysnake.requiem.compat.fabric.api.event.EventFactory;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;

@FunctionalInterface
public interface UseEntityCallback {
    Event<UseEntityCallback> EVENT = EventFactory.createArrayBacked(UseEntityCallback.class,
        listeners -> (player, world, hand, entity, hitResult) -> {
            for (UseEntityCallback listener : listeners) {
                InteractionResult result = listener.interact(player, world, hand, entity, hitResult);
                if (result != InteractionResult.PASS) return result;
            }
            return InteractionResult.PASS;
        }
    );

    InteractionResult interact(Player player, Level world, InteractionHand hand, Entity entity, @Nullable EntityHitResult hitResult);
}
