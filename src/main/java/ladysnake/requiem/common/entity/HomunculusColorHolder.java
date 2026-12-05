package ladysnake.requiem.common.entity;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

/**
 * Interface implemented by homunculus entities that support skin tone, hue, and brightness variations.
 */
public interface HomunculusColorHolder {
    int getSkinColor();
    void setSkinColor(int color);
    String getSkinToneName();
    void setSkinToneName(String name);
    void initializeSkinTone(Holder<Biome> biome);
}
