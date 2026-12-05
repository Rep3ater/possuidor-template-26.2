package ladysnake.requiem.mixin.common.compat;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import ladysnake.requiem.common.item.CannabisSeasoning;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.RecipeWrapper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

@Pseudo
@Mixin(targets = "vectorwing.farmersdelight.common.block.entity.CookingPotBlockEntity", remap = false)
public abstract class FarmersDelightCookingPotMixin {
    @Unique
    private static final int requiem$INPUT_SLOTS = 6;

    @Shadow @Final private ItemStackHandler inventory;
    @Shadow @Final private RecipeManager.CachedCheck<RecipeWrapper, Recipe<RecipeWrapper>> quickCheck;

    @Inject(method = "getMatchingRecipe", at = @At("RETURN"), cancellable = true)
    private void requiem$matchWithSeasoning(RecipeWrapper input,
        CallbackInfoReturnable<Optional<RecipeHolder<Recipe<RecipeWrapper>>>> cir) {
        if (cir.getReturnValue().isPresent()) return;
        var level = ((BlockEntity) (Object) this).getLevel();
        int flowerSlot = requiem$flowerSlot();
        if (level == null || flowerSlot < 0) return;

        var ingredients = new ItemStackHandler(requiem$INPUT_SLOTS);
        for (int slot = 0; slot < requiem$INPUT_SLOTS; slot++) {
            if (slot != flowerSlot) ingredients.setStackInSlot(slot, input.getItem(slot));
        }
        var stripped = new RecipeWrapper(ingredients);
        cir.setReturnValue(quickCheck.getRecipeFor(stripped, level)
            .filter(match -> CannabisSeasoning.canInfuse(match.value().assemble(stripped, level.registryAccess()))));
    }

    @ModifyExpressionValue(method = {"canCook", "processCooking"}, at = @At(value = "INVOKE",
        target = "Lvectorwing/farmersdelight/common/crafting/CookingPotRecipe;assemble(Lnet/neoforged/neoforge/items/wrapper/RecipeWrapper;Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack requiem$seasonOutput(ItemStack output) {
        // Requiem's own consumables already carry Buzz through their item behavior.
        return CannabisSeasoning.canInfuse(output) && requiem$flowerSlot() >= 0
            ? CannabisSeasoning.infuse(output) : output;
    }

    @Redirect(method = {"canCook", "processCooking"}, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/ItemStack;isSameItem(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z"), require = 0)
    private boolean requiem$keepSeasonedServingsSeparate(ItemStack existing, ItemStack result) {
        return ItemStack.isSameItemSameComponents(existing, result);
    }

    @Inject(method = {"moveMealToOutput", "useStoredContainersOnMeal"}, at = @At("HEAD"), cancellable = true, require = 0)
    private void requiem$keepPlatedServingsSeparate(CallbackInfo ci) {
        ItemStack meal = inventory.getStackInSlot(6);
        ItemStack plated = inventory.getStackInSlot(8);
        if (!plated.isEmpty() && ItemStack.isSameItem(meal, plated)
            && CannabisSeasoning.isInfused(meal) != CannabisSeasoning.isInfused(plated)) {
            ci.cancel();
        }
    }

    @Unique
    private int requiem$flowerSlot() {
        int flower = -1;
        for (int slot = 0; slot < requiem$INPUT_SLOTS; slot++) {
            if (!CannabisSeasoning.isFlower(inventory.getStackInSlot(slot))) continue;
            if (flower >= 0) return -1;
            flower = slot;
        }
        return flower;
    }
}
