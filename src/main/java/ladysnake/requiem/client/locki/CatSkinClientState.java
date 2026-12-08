package ladysnake.requiem.client.locki;

import ladysnake.requiem.Requiem;
import ladysnake.requiem.common.entity.effect.CatSkinStatusEffect;
import ladysnake.requiem.common.entity.effect.RequiemStatusEffects;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side tracker and skin resolver for Haures' temporary cat-skin potion effect.
 * Maps variants 0..3 (4 cat skins) and variant 4 (tiger variation) onto pure vanilla PlayerSkins.
 */
public final class CatSkinClientState {
    private static final ResourceLocation[] SKIN_TEXTURES = new ResourceLocation[]{
        Requiem.id("textures/entity/cat_skin/cat_0_gray.png"),
        Requiem.id("textures/entity/cat_skin/cat_1_orange.png"),
        Requiem.id("textures/entity/cat_skin/cat_2_black.png"),
        Requiem.id("textures/entity/cat_skin/cat_3_siamese.png"),
        Requiem.id("textures/entity/cat_skin/cat_4_tiger.png")
    };

    private static final PlayerSkin.Model[] SKIN_MODELS = new PlayerSkin.Model[]{
        PlayerSkin.Model.WIDE, // 0: gray tabby (64x64 wide)
        PlayerSkin.Model.SLIM, // 1: orange cat (64x64 slim)
        PlayerSkin.Model.SLIM, // 2: black cat (64x64 slim)
        PlayerSkin.Model.SLIM, // 3: siamese cat (64x64 slim)
        PlayerSkin.Model.WIDE  // 4: tiger / spotted cat (converted 64x64 wide)
    };

    private static final Map<Integer, Integer> SYNCED_VARIANTS = new ConcurrentHashMap<>();

    private CatSkinClientState() {}

    public static void acceptSync(int entityId, int variant) {
        if (variant < 0) {
            SYNCED_VARIANTS.remove(entityId);
        } else {
            SYNCED_VARIANTS.put(entityId, CatSkinStatusEffect.clampVariant(variant));
        }
    }

    public static void clear() {
        SYNCED_VARIANTS.clear();
    }

    /** Returns active variant 0..4, or -1 if the player is not under the cat-skin potion effect. */
    public static int getActiveVariant(AbstractClientPlayer player) {
        if (player == null) return -1;
        try {
            MobEffectInstance effect = player.getEffect(RequiemStatusEffects.CAT_DISGUISE);
            if (effect != null) {
                return CatSkinStatusEffect.clampVariant(effect.getAmplifier());
            }
        } catch (Throwable ignored) {}
        Integer synced = SYNCED_VARIANTS.get(player.getId());
        return synced != null ? synced : -1;
    }

    public static PlayerSkin resolveOverrideSkin(AbstractClientPlayer player, PlayerSkin base) {
        int variant = getActiveVariant(player);
        if (variant < 0 || variant >= SKIN_TEXTURES.length || base == null) {
            return base;
        }
        return new PlayerSkin(
            SKIN_TEXTURES[variant],
            null,
            base.capeTexture(),
            base.elytraTexture(),
            SKIN_MODELS[variant],
            base.secure()
        );
    }
}
