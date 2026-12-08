package ladysnake.requiem.common.item;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;

public class CannabisSeasoningRecipe extends CustomRecipe {
    public static final RecipeSerializer<CannabisSeasoningRecipe> SERIALIZER =
        new SimpleCraftingRecipeSerializer<>(CannabisSeasoningRecipe::new);

    public CannabisSeasoningRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return !meal(input).stack().isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        MealMatch match = meal(input);
        return match.stack().isEmpty() ? ItemStack.EMPTY
            : CannabisSeasoning.infuse(match.stack().copyWithCount(1), BigInteger.valueOf(match.flowers()));
    }

    private record MealMatch(ItemStack stack, int flowers) {
        static final MealMatch EMPTY = new MealMatch(ItemStack.EMPTY, 0);
    }

    private static MealMatch meal(CraftingInput input) {
        if (input.ingredientCount() < 2) {
            return MealMatch.EMPTY;
        }
        int flowers = 0;
        ItemStack meal = ItemStack.EMPTY;
        for (ItemStack stack : input.items()) {
            if (stack.isEmpty()) continue;
            if (CannabisSeasoning.isFlower(stack)) {
                flowers++;
            } else if (CannabisSeasoning.canInfuse(stack) && meal.isEmpty()) {
                meal = stack;
            } else {
                return MealMatch.EMPTY;
            }
        }
        return flowers > 0 && !meal.isEmpty() ? new MealMatch(meal, flowers) : MealMatch.EMPTY;
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        // The seasoned meal still includes its original bowl or bottle.
        return NonNullList.withSize(input.size(), ItemStack.EMPTY);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }

    public static Optional<RecipeHolder<CraftingRecipe>> findVariant(RecipeManager manager, CraftingInput input, Level level) {
        var stripped = withoutFlower(input);
        if (stripped == null || stripped.input().isEmpty()) return Optional.empty();
        for (RecipeHolder<CraftingRecipe> holder : manager.getAllRecipesFor(RecipeType.CRAFTING)) {
            if (holder.id().getNamespace().equals("farmersdelight") && holder.value().matches(stripped.input(), level)
                && CannabisSeasoning.canInfuse(holder.value().assemble(stripped.input(), level.registryAccess()))) {
                return Optional.of(new RecipeHolder<>(holder.id(), new SeasonedRecipe(holder.value())));
            }
        }
        return Optional.empty();
    }

    private static CraftingInput.Positioned withoutFlower(CraftingInput input) {
        int flower = -1;
        for (int i = 0; i < input.size(); i++) {
            if (!CannabisSeasoning.isFlower(input.getItem(i))) continue;
            if (flower >= 0) return null;
            flower = i;
        }
        if (flower < 0) return null;
        var stacks = new ArrayList<>(input.items());
        stacks.set(flower, ItemStack.EMPTY);
        return CraftingInput.ofPositioned(input.width(), input.height(), stacks);
    }

    private static final class SeasonedRecipe extends CannabisSeasoningRecipe {
        private final CraftingRecipe original;

        private SeasonedRecipe(CraftingRecipe original) {
            super(original.category());
            this.original = original;
        }

        @Override
        public boolean matches(CraftingInput input, Level level) {
            var stripped = withoutFlower(input);
            return stripped != null && original.matches(stripped.input(), level)
                && CannabisSeasoning.canInfuse(original.assemble(stripped.input(), level.registryAccess()));
        }

        @Override
        public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
            var stripped = withoutFlower(input);
            if (stripped == null) return ItemStack.EMPTY;
            ItemStack result = original.assemble(stripped.input(), registries);
            return CannabisSeasoning.canInfuse(result) ? CannabisSeasoning.infuse(result) : ItemStack.EMPTY;
        }

        @Override
        public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
            var result = NonNullList.withSize(input.size(), ItemStack.EMPTY);
            var stripped = withoutFlower(input);
            if (stripped == null) return result;

            var reducedInput = stripped.input();
            var remainders = original.getRemainingItems(reducedInput);
            for (int row = 0; row < reducedInput.height(); row++) {
                for (int col = 0; col < reducedInput.width(); col++) {
                    int originalSlot = (row + stripped.top()) * input.width() + col + stripped.left();
                    result.set(originalSlot, remainders.get(row * reducedInput.width() + col));
                }
            }
            return result;
        }
    }
}
