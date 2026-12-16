package luckytail.katanacraft.client.meikai;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.meikai.MeikaiLayout;
import luckytail.katanacraft.meikai.MeikaiTravel;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 冥界第一層の空と霧。
 * <ul>
 *   <li>空: 暗い紺。大穴の真上（天井の穴の中心）に、大きな月（球）が浮かぶ。向きは世界に固定。</li>
 *   <li>雲海: 大穴の底に、重なった雲の層がゆっくり流れる（大穴の上だけ）。</li>
 *   <li>深い霧: 雲海に近づく・潜るほど霧が濃くなり、向こうが見えなくなる。</li>
 *   <li>縁の霧: 大穴の縁の近くは、滝のしぶきで遠くが少しかすむ（もやの粒は FallsMist）。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class MeikaiSky {
    private MeikaiSky() {}

    public static final ResourceLocation EFFECTS_ID = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "meikai");
    private static final ResourceLocation MOON_SURFACE = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/environment/meikai_moon_surface.png");
    private static final ResourceLocation HALO = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/environment/meikai_moon_halo.png");
    private static final ResourceLocation CLOUDS = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/environment/meikai_clouds.png");

    public static boolean inMeikai() {
        ClientLevel lv = Minecraft.getInstance().level;
        return lv != null && lv.dimension() == MeikaiTravel.MEIKAI;
    }

    /** 次元の見た目（dimension_type の effects = katanacraft:meikai） */
    public static class Effects extends DimensionSpecialEffects {
        public Effects() {
            super(Float.NaN, false, SkyType.NONE, false, false);
        }

        @Override
        public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) {
            return color;
        }

        @Override
        public boolean isFoggyAt(int x, int z) {
            return false;
        }

        @Override
        public boolean renderClouds(ClientLevel level, int ticks, float partial, PoseStack ps, double camX, double camY, double camZ, Matrix4f proj) {
            return true;   // ふつうの雲は出さない
        }

        @Override
        public boolean renderSky(ClientLevel level, int ticks, float partial, PoseStack ps, Camera camera, Matrix4f proj, boolean foggy, Runnable setupFog) {
            drawMoon(ps, camera.getPosition(), ticks + partial);
            return true;
        }
    }

    // ------------------------------------------------------------------ 月

    /**
     * 月は大穴の中心の真上 (0, MOON_Y, 0) に浮かぶ球。向きは世界に固定（見る位置で模様が回らない）。
     * 本当の距離だと描画の範囲を越えるので、カメラから見た形はそのままに、近くへ縮めて描く。
     */
    private static void drawMoon(PoseStack ps, Vec3 cam, float t) {
        Vector3f c = new Vector3f((float) -cam.x, (float) (MeikaiLayout.MOON_Y - cam.y), (float) -cam.z);
        float dist = c.length();
        float R = (float) MeikaiLayout.MOON_R;
        if (dist < R * 1.05F) return;
        float k = MOON_DRAW_DIST / dist;
        Vector3f n = new Vector3f(c).div(dist);
        float ang = (float) Math.asin(R / dist);

        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        Matrix4f m = ps.last().pose();
        // まわりの光（加算・月の後ろ）
        Vector3f u = new Vector3f(n).cross(0, 0, 1);
        if (u.lengthSquared() < 1e-6F) u.set(1, 0, 0);
        u.normalize();
        Vector3f v = new Vector3f(u).cross(n).normalize();
        RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.SRC_ALPHA, com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, HALO);
        float pulse = 0.85F + 0.1F * Mth.sin(t * 0.01F);
        float hd = MOON_DRAW_DIST * 1.9F;
        quad(m, n, u, v, hd, hd * (float) Math.tan(Math.min(1.0F, ang * 2.6F)), 0.6F * pulse);
        // 月の球
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderTexture(0, MOON_SURFACE);
        drawSphere(m, new Vector3f(c).mul(k), R * k);
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    private static final float MOON_DRAW_DIST = 60F;
    private static final int LON = 48, LAT = 24;

    /** 世界に固定した向きの球（カメラから見えない裏側の面は描かない） */
    private static void drawSphere(Matrix4f m, Vector3f ctr, float rad) {
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        Vector3f view = new Vector3f(ctr).normalize();
        for (int i = 0; i < LAT; i++) {
            float la0 = (float) (Math.PI / 2 - Math.PI * i / LAT), la1 = (float) (Math.PI / 2 - Math.PI * (i + 1) / LAT);
            for (int j = 0; j < LON; j++) {
                float lo0 = (float) (2 * Math.PI * j / LON), lo1 = (float) (2 * Math.PI * (j + 1) / LON);
                float lm = (la0 + la1) / 2, om = (lo0 + lo1) / 2;
                float nx = Mth.cos(lm) * Mth.cos(om), ny = Mth.sin(lm), nz = Mth.cos(lm) * Mth.sin(om);
                // 表の面だけ: 面の外向きがカメラの方を向いている
                float px = ctr.x + nx * rad, py = ctr.y + ny * rad, pz = ctr.z + nz * rad;
                if (nx * px + ny * py + nz * pz > 0) continue;
                sv(b, m, ctr, rad, view, la0, lo0, (float) j / LON, (float) i / LAT);
                sv(b, m, ctr, rad, view, la1, lo0, (float) j / LON, (float) (i + 1) / LAT);
                sv(b, m, ctr, rad, view, la1, lo1, (float) (j + 1) / LON, (float) (i + 1) / LAT);
                sv(b, m, ctr, rad, view, la0, lo1, (float) (j + 1) / LON, (float) i / LAT);
            }
        }
        BufferUploader.drawWithShader(b.end());
    }

    private static void sv(BufferBuilder b, Matrix4f m, Vector3f c, float rad, Vector3f view, float la, float lo, float tu, float tv) {
        float nx = Mth.cos(la) * Mth.cos(lo), ny = Mth.sin(la), nz = Mth.cos(la) * Mth.sin(lo);
        // ふちほど少し暗く（球らしく見せる）。光っている月なので暗くしすぎない
        float facing = Math.max(0F, -(nx * view.x + ny * view.y + nz * view.z));
        float l = 0.62F + 0.38F * (float) Math.sqrt(facing);
        b.vertex(m, c.x + nx * rad, c.y + ny * rad, c.z + nz * rad).uv(tu, tv).color(l * 0.97F, l * 0.98F, l, 1F).endVertex();
    }

    private static void quad(Matrix4f m, Vector3f n, Vector3f u, Vector3f v, float d, float s, float a) {
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        float cx = n.x * d, cy = n.y * d, cz = n.z * d;
        b.vertex(m, cx - u.x * s - v.x * s, cy - u.y * s - v.y * s, cz - u.z * s - v.z * s).uv(0, 1).color(1F, 1F, 1F, a).endVertex();
        b.vertex(m, cx + u.x * s - v.x * s, cy + u.y * s - v.y * s, cz + u.z * s - v.z * s).uv(1, 1).color(1F, 1F, 1F, a).endVertex();
        b.vertex(m, cx + u.x * s + v.x * s, cy + u.y * s + v.y * s, cz + u.z * s + v.z * s).uv(1, 0).color(1F, 1F, 1F, a).endVertex();
        b.vertex(m, cx - u.x * s + v.x * s, cy - u.y * s + v.y * s, cz - u.z * s + v.z * s).uv(0, 0).color(1F, 1F, 1F, a).endVertex();
        BufferUploader.drawWithShader(b.end());
    }

    // ------------------------------------------------------------------ 雲海

    private static final float[] LAYERS = {MeikaiLayout.CLOUD_Y, MeikaiLayout.CLOUD_Y - 6, MeikaiLayout.CLOUD_Y - 13, MeikaiLayout.CLOUD_Y - 21};

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || !inMeikai()) return;
        Vec3 cam = e.getCamera().getPosition();
        float t = (Minecraft.getInstance().level.getGameTime() % 240000L) + e.getPartialTick();
        float reach = Math.min(Minecraft.getInstance().options.getEffectiveRenderDistance() * 16F, 640F);
        // 大穴の近くでなければ描かない
        double rc = Math.sqrt(cam.x * cam.x + cam.z * cam.z);
        if (rc > MeikaiLayout.R_HOLE + 400 + reach) return;

        PoseStack ps = e.getPoseStack();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f m = ps.last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, CLOUDS);
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int cell = 32;
        int gx0 = Mth.floor((cam.x - reach) / cell), gx1 = Mth.floor((cam.x + reach) / cell);
        int gz0 = Mth.floor((cam.z - reach) / cell), gz1 = Mth.floor((cam.z + reach) / cell);
        for (int li = 0; li < LAYERS.length; li++) {
            float y = LAYERS[li];
            float drift = t * (0.012F + li * 0.006F);
            float scale = 1F / (140F + li * 40F);
            float base = li == 0 ? 0.62F : 0.5F;
            float shade = 1F - li * 0.07F;
            for (int gx = gx0; gx <= gx1; gx++) {
                for (int gz = gz0; gz <= gz1; gz++) {
                    double x0 = gx * cell, z0 = gz * cell, x1 = x0 + cell, z1 = z0 + cell;
                    double mx = x0 + cell / 2.0, mz = z0 + cell / 2.0;
                    // 大穴の上だけ（縁は少しはみ出してもよい: 崖の下に隠れる）
                    if (!MeikaiLayout.inHole(mx, mz) && Math.sqrt(mx * mx + mz * mz) > MeikaiLayout.holeRadius(Math.atan2(mz, mx)) + 48) continue;
                    v(b, m, x0, y, z0, cam, reach, drift, scale, base, shade, li);
                    v(b, m, x1, y, z0, cam, reach, drift, scale, base, shade, li);
                    v(b, m, x1, y, z1, cam, reach, drift, scale, base, shade, li);
                    v(b, m, x0, y, z1, cam, reach, drift, scale, base, shade, li);
                }
            }
        }
        BufferUploader.drawWithShader(b.end());
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        ps.popPose();
    }

    private static void v(BufferBuilder b, Matrix4f m, double x, float y, double z, Vec3 cam, float reach, float drift, float scale,
                          float base, float shade, int li) {
        double dx = x - cam.x, dz = z - cam.z;
        float fade = Mth.clamp(1F - (float) Math.sqrt(dx * dx + dz * dz) / reach, 0F, 1F);
        float a = base * (0.35F + 0.65F * fade);
        float u = (float) ((x + drift * (li % 2 == 0 ? 1 : -0.7)) * scale), w = (float) ((z + drift * 0.4) * scale + li * 0.37F);
        b.vertex(m, (float) x, y, (float) z).uv(u, w).color(0.86F * shade, 0.85F * shade, 0.95F * shade, a).endVertex();
    }

    // ------------------------------------------------------------------ 深い霧

    /** 雲海に近づくほど濃くなる霧の強さ（0..1） */
    private static float deepFog(Vec3 cam) {
        float top = MeikaiLayout.CLOUD_Y + 10;
        return Mth.clamp((top - (float) cam.y) / 26F, 0F, 1F);
    }

    @SubscribeEvent
    public static void onFog(ViewportEvent.RenderFog e) {
        if (!inMeikai() || e.getCamera().getFluidInCamera() != FogType.NONE) return;
        Vec3 cp = e.getCamera().getPosition();
        // 大穴の縁: 滝のしぶきの薄い霧（遠くがかすむ）
        float mist = FallsMist.strength(cp.x, cp.z);
        float k = deepFog(cp);
        if (k <= 0F && mist > 0F) {
            float far = e.getFarPlaneDistance();
            float target = Math.min(far, far * 0.55F + 60F);
            e.setNearPlaneDistance(Mth.lerp(mist, e.getNearPlaneDistance(), 20F));
            e.setFarPlaneDistance(Mth.lerp(mist, far, target));
            e.setCanceled(true);
            return;
        }
        if (k <= 0F) return;
        e.setNearPlaneDistance(Mth.lerp(k, e.getNearPlaneDistance(), 0F));
        e.setFarPlaneDistance(Mth.lerp(k * k, e.getFarPlaneDistance(), 3.5F));
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onFogColor(ViewportEvent.ComputeFogColor e) {
        if (!inMeikai()) return;
        Vec3 cp = e.getCamera().getPosition();
        float k = deepFog(cp);
        float mist = FallsMist.strength(cp.x, cp.z) * 0.35F;
        if (k <= 0F && mist > 0F) {
            e.setRed(Mth.lerp(mist, e.getRed(), 0.66F));
            e.setGreen(Mth.lerp(mist, e.getGreen(), 0.70F));
            e.setBlue(Mth.lerp(mist, e.getBlue(), 0.80F));
            return;
        }
        if (k <= 0F) return;
        e.setRed(Mth.lerp(k, e.getRed(), 0.80F));
        e.setGreen(Mth.lerp(k, e.getGreen(), 0.79F));
        e.setBlue(Mth.lerp(k, e.getBlue(), 0.90F));
    }
}
