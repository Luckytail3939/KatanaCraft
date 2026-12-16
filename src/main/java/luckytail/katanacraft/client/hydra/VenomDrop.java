package luckytail.katanacraft.client.hydra;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/** 毒の血のしずく: 与えた勢いのまま飛び、重さで落ちる。地面に着いたら消える */
public class VenomDrop extends TextureSheetParticle {
    protected VenomDrop(ClientLevel lv, double x, double y, double z, double vx, double vy, double vz, SpriteSet sprites) {
        super(lv, x, y, z);
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.gravity = 1.1F;
        this.friction = 0.985F;
        this.lifetime = 24 + random.nextInt(16);
        this.quadSize = 0.12F + random.nextFloat() * 0.12F;
        this.hasPhysics = true;
        pickSprite(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        if (onGround) {
            // 地面に落ちたら、少しつぶれて消える
            quadSize *= 0.8F;
            if (quadSize < 0.05F) remove();
        }
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
    }

    @Override
    protected int getLightColor(float partial) {
        return 0xF000A0;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType t, ClientLevel lv, double x, double y, double z, double vx, double vy, double vz) {
            return new VenomDrop(lv, x, y, z, vx, vy, vz, sprites);
        }
    }
}
