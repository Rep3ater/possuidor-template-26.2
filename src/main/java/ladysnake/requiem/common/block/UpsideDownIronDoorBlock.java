package ladysnake.requiem.common.block;

import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockSetType;

/**
 * An iron door with the same placement and open/close behaviour as a vanilla iron door,
 * rendered with the top and bottom halves swapped.
 */
public class UpsideDownIronDoorBlock extends DoorBlock {
    public UpsideDownIronDoorBlock(BlockBehaviour.Properties properties) {
        super(BlockSetType.IRON, properties);
    }
}