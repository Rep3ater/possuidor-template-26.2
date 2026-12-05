package ladysnake.requiem.client.render.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;

/** Uses the vanilla player renderer so shell entities retain their captured player skin. */
public class PlayerShellEntityRenderer extends PlayerRenderer {
    public PlayerShellEntityRenderer(EntityRendererProvider.Context context) {
        super(context, false);
    }

    @Override
    public ResourceLocation getTextureLocation(AbstractClientPlayer entity) {
        try {
            PlayerSkin skin = entity.getSkin();
            if (skin != null && skin.texture() != null) {
                return skin.texture();
            }
        } catch (Throwable ignored) {
        }
        return DefaultPlayerSkin.getDefaultTexture();
    }

    @Override
    public void render(AbstractClientPlayer entity, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        try {
            super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
        } catch (Throwable ignored) {
        }
    }
}
