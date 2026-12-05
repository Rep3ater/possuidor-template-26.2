package ladysnake.requiem.client.render.entity;

import ladysnake.requiem.Requiem;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.PiglinRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;

public class CuredPiglinRenderer extends PiglinRenderer {
    private static final ResourceLocation CURED_PIGLIN_LOCATION = Requiem.id("textures/entity/cured_piglin.png");
    private static final ResourceLocation CURED_PIGLIN_BRUTE_LOCATION = Requiem.id("textures/entity/cured_piglin_brute.png");
    private final boolean brute;

    public CuredPiglinRenderer(EntityRendererProvider.Context context, ModelLayerLocation modelLayer, ModelLayerLocation innerArmor, ModelLayerLocation outerArmor, boolean zombified, boolean brute) {
        super(context, modelLayer, innerArmor, outerArmor, zombified);
        this.brute = brute;
    }

    @Override
    public ResourceLocation getTextureLocation(Mob entity) {
        return this.brute ? CURED_PIGLIN_BRUTE_LOCATION : CURED_PIGLIN_LOCATION;
    }
}
