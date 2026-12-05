package ladysnake.requiem.mixin.common.compat;

import java.util.Optional;
import ladysnake.requiem.common.item.CannabisSeasoningRecipe;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RecipeManager.class)
public abstract class FarmersDelightCraftingMixin {
    @Inject(method = "getRecipeFor(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/crafting/RecipeHolder;)Ljava/util/Optional;",
        at = @At("RETURN"), cancellable = true)
    private <I extends RecipeInput, T extends Recipe<I>> void requiem$seasonCrafting(
        RecipeType<T> type, I input, Level level, RecipeHolder<T> previous,
        CallbackInfoReturnable<Optional<RecipeHolder<T>>> cir) {
        if (type != RecipeType.CRAFTING || cir.getReturnValue().isPresent() || !(input instanceof CraftingInput crafting)
            || !ModList.get().isLoaded("farmersdelight")) {
            return;
        }
        var manager = (RecipeManager) (Object) this;
        CannabisSeasoningRecipe.findVariant(manager, crafting, level).ifPresent(holder -> {
            // This branch accepts only the crafting recipe type, so its input is CraftingInput.
            @SuppressWarnings("unchecked")
            RecipeHolder<T> infused = (RecipeHolder<T>) holder;
            cir.setReturnValue(Optional.of(infused));
        });
    }
}
