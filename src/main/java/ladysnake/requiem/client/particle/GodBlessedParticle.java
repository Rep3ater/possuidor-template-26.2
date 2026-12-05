package ladysnake.requiem.client.particle;

import ladysnake.requiem.common.particle.GodBlessedParticleOptions;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;

/** Emissive, softly fading colored particle for God's blessed ground. */
public class GodBlessedParticle extends TextureSheetParticle {
    private final float baseSize;
    private final float floatSpeed;

    public GodBlessedParticle(
        ClientLevel level,
        double x,
        double y,
        double z,
        double vx,
        double vy,
        double vz,
        GodBlessedParticleOptions options,
        SpriteSet sprites
    ) {
        super(level, x, y, z, vx, vy, vz);
        this.pickSprite(sprites);
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.friction = 0.97F;
        this.baseSize = Math.max(0.02F, options.size());
        this.quadSize = this.baseSize;
        this.lifetime = Math.max(8, options.lifetime());
        this.floatSpeed = options.floatSpeed();
        this.xd = vx;
        this.yd = vy != 0.0D ? vy : options.floatSpeed();
        this.zd = vz;
        this.setColor(options.red(), options.green(), options.blue());
        this.alpha = 0.0F;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        if (this.age++ >= this.lifetime) {
            this.remove();
            return;
        }

        // Gentle upward float with minimal drift
        this.yd = this.yd * 0.96D + this.floatSpeed * 0.04D;
        this.xd *= 0.94D;
        this.zd *= 0.94D;
        this.move(this.xd, this.yd, this.zd);

        float lifeFraction = (float) this.age / (float) this.lifetime;
        if (lifeFraction < 0.18F) {
            this.alpha = Mth.clamp(lifeFraction / 0.18F, 0.0F, 1.0F) * 0.92F;
        } else if (lifeFraction > 0.55F) {
            this.alpha = Mth.clamp(1.0F - (lifeFraction - 0.55F) / 0.45F, 0.0F, 1.0F) * 0.92F;
        } else {
            this.alpha = 0.92F;
        }
        this.quadSize = this.baseSize * (0.85F + 0.25F * (1.0F - lifeFraction));
    }

    public static final class Provider implements ParticleProvider<GodBlessedParticleOptions> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(
            GodBlessedParticleOptions options,
            ClientLevel level,
            double x,
            double y,
            double z,
            double vx,
            double vy,
            double vz
        ) {
            return new GodBlessedParticle(level, x, y, z, vx, vy, vz, options, this.sprites);
        }
    }
}
