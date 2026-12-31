package luckytail.katanacraft.client.mizuchi;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/** 体から噴き出す蒸気: 勢いよく出て、すぐに空気に止められ、膨らみながら昇って薄れる */
public class SteamParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final float size0, alpha0;

    protected SteamParticle(ClientLevel lv, double x, double y, double z, double vx, double vy, double vz, SpriteSet sprites) {
        super(lv, x, y, z);
        this.sprites = sprites;
        xd = vx;
        yd = vy;
        zd = vz;
        friction = 0.84F;
        gravity = -0.11F;      // 熱いので昇る
        hasPhysics = false;
        lifetime = 16 + random.nextInt(10);
        size0 = 0.10F + random.nextFloat() * 0.06F;
        alpha0 = 0.40F + random.nextFloat() * 0.14F;
        quadSize = size0;
        float c = 0.90F + random.nextFloat() * 0.10F;
        setColor(c * 0.97F, c * 0.99F, c);
        roll = oRoll = random.nextInt(4) * Mth.HALF_PI;
        setAlpha(alpha0);
        setSpriteFromAge(sprites);
    }

    @Override
    public float getQuadSize(float partial) {
        float u = (age + partial) / lifetime;
        return quadSize * (1F + 2.6F * (1F - (1F - u) * (1F - u)));
    }

    @Override
    public void tick() {
        super.tick();
        if (removed) return;
        float u = age / (float) lifetime;
        setAlpha(alpha0 * (1F - u * u));
        setSpriteFromAge(sprites);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType t, ClientLevel lv, double x, double y, double z, double vx, double vy, double vz) {
            return new SteamParticle(lv, x, y, z, vx, vy, vz, sprites);
        }
    }
}
