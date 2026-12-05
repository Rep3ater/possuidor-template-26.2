package ladysnake.requiem.common.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.BushBlock;

public final class WildCannabisBlock extends BushBlock {
    private static final MapCodec<WildCannabisBlock> CODEC = simpleCodec(WildCannabisBlock::new);

    public WildCannabisBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<WildCannabisBlock> codec() {
        return CODEC;
    }
}
