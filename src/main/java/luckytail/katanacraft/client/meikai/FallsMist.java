package luckytail.katanacraft.client.meikai;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.meikai.MeikaiLayout;
import luckytail.katanacraft.meikai.MeikaiTravel;
import luckytail.katanacraft.registry.ModParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 大穴の縁の霧。上から落ちる滝のしぶきが、崖ぞいに薄い霧になって漂う。
 * 縁に近いほど多く、大きく淡いもやが、崖の穴の側をゆっくり昇っていく。霧の遠さは MeikaiSky の霧で少し近づける。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class FallsMist {
    private FallsMist() {}

    /** 縁からこの距離までが霧のかかる所 */
    public static final double RANGE = 140;

    /** 縁の霧の濃さ（0..1）。カメラ・プレイヤーの位置から */
    public static float strength(double x, double z) {
        double r = Math.sqrt(x * x + z * z);
        double rh = MeikaiLayout.holeRadius(Math.atan2(z, x));
        return (float) Mth.clamp(1 - Math.abs(r - rh) / RANGE, 0, 1);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel lv = mc.level;
        if (p == null || lv == null || mc.isPaused() || lv.dimension() != MeikaiTravel.MEIKAI) return;
        float m = strength(p.getX(), p.getZ());
        if (m <= 0) return;
        RandomSource rnd = lv.random;
        double ang0 = Math.atan2(p.getZ(), p.getX());
        int n = (int) (m * 5 + rnd.nextFloat());
        for (int i = 0; i < n; i++) {
            // 崖（大穴の壁）ぞいの穴の側
            double ang = ang0 + (rnd.nextDouble() - 0.5) * 2 * 90 / MeikaiLayout.R_HOLE;
            double rr = MeikaiLayout.holeRadius(ang) - 2 - rnd.nextDouble() * rnd.nextDouble() * 40;
            double x = Math.cos(ang) * rr, z = Math.sin(ang) * rr;
            double y = p.getY() + (rnd.nextDouble() - 0.6) * 90;
            if (y < MeikaiLayout.CLOUD_Y + 4) continue;
            if (!lv.getBlockState(BlockPos.containing(x, y, z)).isAir()) continue;
            double inX = -Math.cos(ang) * 0.012, inZ = -Math.sin(ang) * 0.012;
            lv.addParticle(ModParticles.FALLS_MIST.get(), x, y, z, inX, 0.012 + rnd.nextDouble() * 0.02, inZ);
        }
    }

    /** 大きく淡いもや。ふつうの半透明（光らない） */
    public static class MistParticle extends TextureSheetParticle {
        private final float maxAlpha;
        private final float grow;

        protected MistParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, SpriteSet sprites) {
            super(level, x, y, z, 0, 0, 0);
            xd = vx;
            yd = vy;
            zd = vz;
            float c = 0.86F + random.nextFloat() * 0.08F;
            rCol = c;
            gCol = c + 0.02F;
            bCol = Math.min(1F, c + 0.08F);
            quadSize = 3.5F + random.nextFloat() * 4.5F;
            grow = 1.0F + random.nextFloat() * 0.6F;
            lifetime = 160 + random.nextInt(120);
            hasPhysics = false;
            gravity = 0F;
            friction = 0.99F;
            maxAlpha = 0.07F + random.nextFloat() * 0.07F;
            alpha = 0F;
            roll = random.nextFloat() * Mth.TWO_PI;
            oRoll = roll;
            pickSprite(sprites);
        }

        @Override
        public void tick() {
            super.tick();
            float t = (float) age / lifetime;
            // ゆっくり現れて、ゆっくり消える
            alpha = maxAlpha * Mth.clamp(Math.min(t * 5F, (1F - t) * 2.5F), 0F, 1F);
            oRoll = roll;
            roll += 0.002F;
        }

        @Override
        public float getQuadSize(float partial) {
            float t = (age + partial) / lifetime;
            return quadSize * (1F + (grow - 1F) * t);
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType t, ClientLevel lv, double x, double y, double z, double vx, double vy, double vz) {
            return new MistParticle(lv, x, y, z, vx, vy, vz, sprites);
        }
    }
}
