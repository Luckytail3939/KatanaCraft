package luckytail.katanacraft.particle;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Locale;
import java.util.function.Supplier;

/**
 * 奥義の演出用の粒子の設定: 色・大きさ・寿命。
 *  glow  … 光の粒（加算で光る）
 *  mist  … モヤ（柔らかい煙。加算で淡く光る）
 *  ash   … 黒い煤（普通の重ね方で暗く残る）
 */
public record FxParticleOptions(ParticleType<FxParticleOptions> type, float r, float g, float b, float size, int life)
        implements ParticleOptions {

    public static FxParticleOptions of(Supplier<ParticleType<FxParticleOptions>> type, int rgb, float size, int life) {
        return new FxParticleOptions(type.get(), ((rgb >> 16) & 0xFF) / 255F, ((rgb >> 8) & 0xFF) / 255F, (rgb & 0xFF) / 255F, size, life);
    }

    @Override
    public ParticleType<?> getType() {
        return type;
    }

    @Override
    public void writeToNetwork(FriendlyByteBuf buf) {
        buf.writeFloat(r);
        buf.writeFloat(g);
        buf.writeFloat(b);
        buf.writeFloat(size);
        buf.writeVarInt(life);
    }

    @Override
    public String writeToString() {
        return String.format(Locale.ROOT, "%s %.2f %.2f %.2f %.2f %d", ForgeRegistries.PARTICLE_TYPES.getKey(type), r, g, b, size, life);
    }

    public static Codec<FxParticleOptions> codec(ParticleType<FxParticleOptions> type) {
        return RecordCodecBuilder.create(i -> i.group(
                Codec.FLOAT.fieldOf("r").forGetter(FxParticleOptions::r),
                Codec.FLOAT.fieldOf("g").forGetter(FxParticleOptions::g),
                Codec.FLOAT.fieldOf("b").forGetter(FxParticleOptions::b),
                Codec.FLOAT.fieldOf("size").forGetter(FxParticleOptions::size),
                Codec.INT.fieldOf("life").forGetter(FxParticleOptions::life)
        ).apply(i, (r, g, b, s, l) -> new FxParticleOptions(type, r, g, b, s, l)));
    }

    @SuppressWarnings("deprecation")
    public static final ParticleOptions.Deserializer<FxParticleOptions> DESERIALIZER = new ParticleOptions.Deserializer<>() {
        @Override
        public FxParticleOptions fromCommand(ParticleType<FxParticleOptions> type, StringReader reader) throws CommandSyntaxException {
            reader.expect(' ');
            float r = reader.readFloat();
            reader.expect(' ');
            float g = reader.readFloat();
            reader.expect(' ');
            float b = reader.readFloat();
            reader.expect(' ');
            float s = reader.readFloat();
            reader.expect(' ');
            int l = reader.readInt();
            return new FxParticleOptions(type, r, g, b, s, l);
        }

        @Override
        public FxParticleOptions fromNetwork(ParticleType<FxParticleOptions> type, FriendlyByteBuf buf) {
            return new FxParticleOptions(type, buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt());
        }
    };

    /** 種類ごとの ParticleType */
    public static ParticleType<FxParticleOptions> newType() {
        return new ParticleType<>(false, DESERIALIZER) {
            @Override
            public Codec<FxParticleOptions> codec() {
                return FxParticleOptions.codec(this);
            }
        };
    }
}
