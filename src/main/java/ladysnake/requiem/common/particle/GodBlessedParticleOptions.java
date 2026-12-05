package ladysnake.requiem.common.particle;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Particle options for God's blessed ground tiny floating motes and big arrival bursts. */
public record GodBlessedParticleOptions(
    float red,
    float green,
    float blue,
    float size,
    int lifetime,
    float floatSpeed
) implements ParticleOptions {
    public static final MapCodec<GodBlessedParticleOptions> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        Codec.FLOAT.fieldOf("r").forGetter(GodBlessedParticleOptions::red),
        Codec.FLOAT.fieldOf("g").forGetter(GodBlessedParticleOptions::green),
        Codec.FLOAT.fieldOf("b").forGetter(GodBlessedParticleOptions::blue),
        Codec.FLOAT.fieldOf("size").forGetter(GodBlessedParticleOptions::size),
        Codec.INT.fieldOf("lifetime").forGetter(GodBlessedParticleOptions::lifetime),
        Codec.FLOAT.fieldOf("float_speed").forGetter(GodBlessedParticleOptions::floatSpeed)
    ).apply(instance, GodBlessedParticleOptions::new));

    public static final StreamCodec<ByteBuf, GodBlessedParticleOptions> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.FLOAT, GodBlessedParticleOptions::red,
        ByteBufCodecs.FLOAT, GodBlessedParticleOptions::green,
        ByteBufCodecs.FLOAT, GodBlessedParticleOptions::blue,
        ByteBufCodecs.FLOAT, GodBlessedParticleOptions::size,
        ByteBufCodecs.VAR_INT, GodBlessedParticleOptions::lifetime,
        ByteBufCodecs.FLOAT, GodBlessedParticleOptions::floatSpeed,
        GodBlessedParticleOptions::new
    );

    public static GodBlessedParticleOptions fromRgb(int rgb, float size, int lifetime, float floatSpeed) {
        float r = ((rgb >> 16) & 0xFF) / 255.0F;
        float g = ((rgb >> 8) & 0xFF) / 255.0F;
        float b = (rgb & 0xFF) / 255.0F;
        return new GodBlessedParticleOptions(r, g, b, size, lifetime, floatSpeed);
    }

    @Override
    public ParticleType<GodBlessedParticleOptions> getType() {
        return RequiemParticleTypes.GOD_BLESSED;
    }
}
