package luckytail.katanacraft.client.particle;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import luckytail.katanacraft.particle.FxParticleOptions;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.Mth;

/**
 * 奥義の演出用の粒子（クライアント側）。
 *  GlowParticle … 光の粒。寿命の後半で小さく・暗くなる。加算で光る
 *  MistParticle … モヤ。ゆっくり膨らんで、ゆっくり回りながら消える。加算で淡く光る
 *  AshParticle  … 煤。黒くて、ゆっくり舞い上がって消える
 */
public final class FxParticles {
    private FxParticles() {}

    /** 加算合成（重なるほど明るくなる）。ブロックの奥行きは見るが、奥行きは書かない */
    public static final ParticleRenderType ADDITIVE = new ParticleRenderType() {
        @Override
        public void begin(BufferBuilder b, TextureManager tm) {
            RenderSystem.setShader(GameRenderer::getParticleShader);
            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        }

        @Override
        public void end(Tesselator t) {
            t.end();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(true);
        }

        @Override
        public String toString() {
            return "katanacraft:additive";
        }
    };

    // ------------------------------------------------------------------

    public static class GlowParticle extends TextureSheetParticle {
        private final float baseSize;

        protected GlowParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz,
                               FxParticleOptions o, SpriteSet sprites) {
            super(level, x, y, z, 0, 0, 0);
            this.xd = vx;
            this.yd = vy;
            this.zd = vz;
            this.rCol = o.r();
            this.gCol = o.g();
            this.bCol = o.b();
            this.baseSize = o.size();
            this.quadSize = o.size();
            this.lifetime = Math.max(1, o.life());
            this.hasPhysics = false;
            this.gravity = 0F;
            this.friction = 0.9F;
            this.alpha = 1F;
            pickSprite(sprites);
        }

        @Override
        public void tick() {
            super.tick();
            float f = age / (float) lifetime;
            quadSize = baseSize * (f < 0.5F ? 1F : 1F - (f - 0.5F) * 1.6F);
            alpha = f < 0.6F ? 1F : 1F - (f - 0.6F) / 0.4F;
        }

        @Override
        public int getLightColor(float partial) {
            return 0xF000F0; // 自分で光る
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ADDITIVE;
        }
    }

    public static class MistParticle extends TextureSheetParticle {
        private final float baseSize;
        private final float maxAlpha;
        private final float spin;

        protected MistParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz,
                               FxParticleOptions o, SpriteSet sprites) {
            super(level, x, y, z, 0, 0, 0);
            this.xd = vx;
            this.yd = vy;
            this.zd = vz;
            this.rCol = o.r();
            this.gCol = o.g();
            this.bCol = o.b();
            this.baseSize = o.size();
            this.quadSize = o.size() * 0.6F;
            this.lifetime = Math.max(1, o.life());
            this.hasPhysics = false;
            this.gravity = 0F;
            this.friction = 0.93F;
            this.maxAlpha = 0.35F;
            this.alpha = 0F;
            this.roll = random.nextFloat() * Mth.TWO_PI;
            this.oRoll = roll;
            this.spin = (random.nextFloat() - 0.5F) * 0.06F;
            pickSprite(sprites);
        }

        @Override
        public void tick() {
            super.tick();
            float f = age / (float) lifetime;
            oRoll = roll;
            roll += spin;
            quadSize = baseSize * (0.6F + 0.6F * f);
            alpha = maxAlpha * (f < 0.2F ? f / 0.2F : 1F - (f - 0.2F) / 0.8F);
        }

        @Override
        public int getLightColor(float partial) {
            return 0xF000F0;
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ADDITIVE;
        }
    }

    public static class AshParticle extends TextureSheetParticle {
        private final float baseSize;

        protected AshParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz,
                              FxParticleOptions o, SpriteSet sprites) {
            super(level, x, y, z, 0, 0, 0);
            this.xd = vx;
            this.yd = vy;
            this.zd = vz;
            this.rCol = o.r();
            this.gCol = o.g();
            this.bCol = o.b();
            this.baseSize = o.size();
            this.quadSize = o.size();
            this.lifetime = Math.max(1, o.life());
            this.hasPhysics = false;
            this.gravity = -0.01F; // ゆっくり舞い上がる
            this.friction = 0.92F;
            this.alpha = 0.8F;
            this.roll = random.nextFloat() * Mth.TWO_PI;
            this.oRoll = roll;
            pickSprite(sprites);
        }

        @Override
        public void tick() {
            super.tick();
            float f = age / (float) lifetime;
            quadSize = baseSize * (1F + f);
            alpha = 0.8F * (1F - f);
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }
    }

    // ------------------------------------------------------------------ 登録用

    public record GlowProvider(SpriteSet sprites) implements ParticleProvider<FxParticleOptions> {
        @Override
        public Particle createParticle(FxParticleOptions o, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            return new GlowParticle(level, x, y, z, vx, vy, vz, o, sprites);
        }
    }

    public record MistProvider(SpriteSet sprites) implements ParticleProvider<FxParticleOptions> {
        @Override
        public Particle createParticle(FxParticleOptions o, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            return new MistParticle(level, x, y, z, vx, vy, vz, o, sprites);
        }
    }

    public record AshProvider(SpriteSet sprites) implements ParticleProvider<FxParticleOptions> {
        @Override
        public Particle createParticle(FxParticleOptions o, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            return new AshParticle(level, x, y, z, vx, vy, vz, o, sprites);
        }
    }
}
