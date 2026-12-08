package ladysnake.requiem.common.entity.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * Temporary status effect applied by Haures (Duke) that swaps the target player's rendered
 * vanilla skin to one of 5 cat skin variations (0..3 cat skins + 4 tiger variation) without
 * modifying hitbox, attributes, model geometry, or movement.
 */
public class CatSkinStatusEffect extends MobEffect {
    public static final int VARIANT_COUNT = 5;
    public static final int TIGER_VARIANT = 4;

    public CatSkinStatusEffect() {
        super(MobEffectCategory.NEUTRAL, 0xE89B4C);
    }

    public static int clampVariant(int amplifier) {
        if (amplifier < 0) return 0;
        return amplifier % VARIANT_COUNT;
    }
}
