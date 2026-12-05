package ladysnake.requiem.client.render.entity;

import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;

/** Remaps the active resource pack's Vex pixels, preserving their alpha and shading. */
final class SmokeWraithTexture extends SimpleTexture {
    private static final int[] PALETTE = {0x161B10, 0x354321, 0x687436, 0xA29B46, 0xE0C877};
    private final ResourceLocation source;

    SmokeWraithTexture(ResourceLocation source) {
        super(source);
        this.source = source;
    }

    @Override
    protected TextureImage getTextureImage(ResourceManager resources) {
        TextureImage texture = TextureImage.load(resources, source);
        try {
            var image = texture.getImage();
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int pixel = image.getPixelRGBA(x, y);
                    if ((pixel >>> 24) == 0) continue;
                    // NativeImage packs RGBA pixels as ABGR.
                    float luminance = ((pixel & 255) * 0.2126F + ((pixel >>> 8) & 255) * 0.7152F
                        + ((pixel >>> 16) & 255) * 0.0722F) / 255;
                    float index = luminance * (PALETTE.length - 1);
                    int lower = Math.min((int) index, PALETTE.length - 2);
                    int from = PALETTE[lower];
                    int to = PALETTE[lower + 1];
                    float blend = index - lower;
                    int red = Mth.lerpInt(blend, from >> 16, to >> 16);
                    int green = Mth.lerpInt(blend, (from >> 8) & 255, (to >> 8) & 255);
                    int blue = Mth.lerpInt(blend, from & 255, to & 255);
                    image.setPixelRGBA(x, y, (pixel & 0xFF000000) | blue << 16 | green << 8 | red);
                }
            }
        } catch (java.io.IOException ignored) {
            // SimpleTexture reports the original resource load error.
        }
        return texture;
    }
}
