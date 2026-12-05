package ladysnake.requiem.compat.fabric.api.event.player;

import ladysnake.requiem.compat.fabric.api.event.Event;
import ladysnake.requiem.compat.fabric.api.event.EventFactory;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

@FunctionalInterface
public interface UseBlockCallback {
    Event<UseBlockCallback> EVENT = EventFactory.createArrayBacked(UseBlockCallback.class,
        listeners -> (player, world, hand, hitResult) -> {
            for (UseBlockCallback listener : listeners) {
                InteractionResult result = listener.interact(player, world, hand, hitResult);
                if (result != InteractionResult.PASS) return result;
            }
            return InteractionResult.PASS;
        }
    );

    InteractionResult interact(Player player, Level world, InteractionHand hand, BlockHitResult hitResult);
}
