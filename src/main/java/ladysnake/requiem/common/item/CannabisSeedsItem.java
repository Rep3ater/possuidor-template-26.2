package ladysnake.requiem.common.item;

import java.util.List;
import ladysnake.requiem.common.locki.MarbasCannabisFarming;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemNameBlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;

public final class CannabisSeedsItem extends ItemNameBlockItem {
    public CannabisSeedsItem(Block crop, Properties properties) {
        super(crop, properties);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        if (!context.getLevel().isClientSide() && !MarbasCannabisFarming.canFarm(context.getPlayer())) {
            MarbasCannabisFarming.showDenial(context.getPlayer());
            return InteractionResult.FAIL;
        }
        return super.place(context);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.requiem.cannabis_seeds.harvest").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.requiem.cannabis_seeds.wild").withStyle(ChatFormatting.DARK_GRAY));
    }
}
