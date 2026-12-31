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
            // 月と天井の霧は MeikaiMoon で描く（影MOD・Distant Horizons でも出るように）
            return true;
        }
    }

    // ------------------------------------------------------------------ 月

    /**
     * 月は大穴の中心の真上 (0, MOON_Y, 0) に浮かぶ球。向きは世界に固定（見る位置で模様が回らない）。
     * 本当の距離だと描画の範囲を越えるので、カメラから見た形はそのままに、近くへ縮めて描く。
     */
    static void drawMoon(PoseStack ps, Vec3 cam, float t, boolean depthTest) {
        Vector3f c = new Vector3f((float) -cam.x, (float) (MeikaiLayout.MOON_Y - cam.y), (float) -cam.z);
        float dist = c.length();
        float R = (float) MeikaiLayout.MOON_R;
        if (dist < R * 1.05F) return;
        // 球のいちばん奥でも MOON_DRAW_DIST に収まるように縮める
        // （影MOD・Distant Horizons で描画の範囲が変わっても欠けないように、ずっと手前に描く）
        float k = MOON_DRAW_DIST / (dist + R);
        Vector3f n = new Vector3f(c).div(dist);
        float ang = (float) Math.asin(R / dist);

        if (!depthTest) RenderSystem.disableDepthTest();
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
        float hd = MOON_DRAW_DIST * 0.8F;
        quad(m, n, u, v, hd, hd * (float) Math.tan(Math.min(1.0F, ang * 2.6F)), 0.6F * pulse);
        // 月の球
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderTexture(0, MOON_SURFACE);
        drawSphere(m, new Vector3f(c).mul(k), R * k);
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }

    private static final float MOON_DRAW_DIST = 24F;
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
    // 雲海は雲のブロック（MeikaiClouds）。ここでは近づいた時の霧だけ

    // ------------------------------------------------------------------ 深い霧

    /** Distant Horizons が入っているか */
    public static final boolean DH = net.minecraftforge.fml.ModList.get().isLoaded("distanthorizons");

    /** 模様つきの雲の層を描く距離（ふつうの描画距離。地形の奥行きがわかる所まで） */
    public static float nearReach() {
        return Math.min(Minecraft.getInstance().options.getEffectiveRenderDistance() * 16F, DH ? 1000F : 640F);
    }

    private static final boolean DH_BOXES = false;

    /** Distant Horizons の遠くの雲（クライアントの毎 tick） */
    @SubscribeEvent
    public static void onClientTick(net.minecraftforge.event.TickEvent.ClientTickEvent e) {
        // 雲海も天井の雲もブロックになったので、Distant Horizons の雲の箱はもう使わない
        if (!DH_BOXES || e.phase != net.minecraftforge.event.TickEvent.Phase.END || !DH || !inMeikai()) return;
        if (luckytail.katanacraft.client.meikai.dh.MeikaiDh.disabled) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        luckytail.katanacraft.client.meikai.dh.MeikaiDh.tick(mc.gameRenderer.getMainCamera().getPosition(), nearReach() * 0.85);
    }

    /** 天井の霧の強さ（0..1） */
    public static float ceilFog(Vec3 cam) {
        return (float) MeikaiLayout.ceilingFog(cam.x, cam.y, cam.z);
    }

    /** 雲海に近づくほど濃くなる霧の強さ（0..1） */
    public static float deepFog(Vec3 cam) {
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
        float ceil = ceilFog(cp);
        if (ceil > 0F) {
            // 天井の霧: 上へ行くほど濃く、まわりがまったく見えなくなる
            e.setNearPlaneDistance(Mth.lerp(ceil, e.getNearPlaneDistance(), 0F));
            e.setFarPlaneDistance(Mth.lerp(ceil * (2 - ceil), e.getFarPlaneDistance(), 4F));
            e.setCanceled(true);
            return;
        }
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
        float ceil = ceilFog(cp);
        if (ceil > 0F) {
            e.setRed(Mth.lerp(ceil, e.getRed(), CEIL_COLOR[0]));
            e.setGreen(Mth.lerp(ceil, e.getGreen(), CEIL_COLOR[1]));
            e.setBlue(Mth.lerp(ceil, e.getBlue(), CEIL_COLOR[2]));
            return;
        }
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

    /** 天井の霧・深い霧の色 */
    static final float[] CEIL_COLOR = {0.58F, 0.58F, 0.68F}, DEEP_COLOR = {0.80F, 0.79F, 0.90F};

    /**
     * 影MOD・Distant Horizons では、ふつうの霧（遠くを霧の色にする）が効かない。
     * 霧の中にいる間は、画面そのものを霧の色で覆って、ちゃんと何も見えなくする。
     */
    static final float[] WHITE = {0.93F, 0.93F, 0.97F};

    /** 天井の霧で真っ白になった度合い（真っ白になったら、霧から出ても少しずつ戻る） */
    private static float white;
    private static long whiteNanos;

    /**
     * 霧の画面:
     *  - 天井の霧: 上へ行くほど白くなり、てっぺん（CEIL_FOG_Y1）では真っ白で上下もわからなくなる。
     *    真っ白の間に下へ移され、そこから数秒かけてゆっくり見えるようになる。
     *  - 影MOD・Distant Horizons では、ふつうの霧が効かないので、霧の中では画面そのものを霧の色で覆う。
     */
    public static final net.minecraftforge.client.gui.overlay.IGuiOverlay FOG_OVERLAY = (gui, g, partial, w, h) -> {
        if (!inMeikai()) {
            white = 0;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Vec3 cp = mc.gameRenderer.getMainCamera().getPosition();
        float ceil = ceilFog(cp), deep = deepFog(cp);
        long now = System.nanoTime();
        float dt = whiteNanos == 0 ? 0 : Math.min(0.1F, (now - whiteNanos) / 1e9F);
        whiteNanos = now;
        // 上のほう（霧の 6 割より上）から白くなっていく
        float up = Mth.clamp((ceil - 0.6F) / 0.4F, 0F, 1F);
        if (up >= 0.98F) white = 1F;
        else white = Math.max(up, white - dt / 3.5F);     // 3.5 秒かけて戻る
        boolean alt = DH || luckytail.katanacraft.client.ShaderCompat.shaderPack();
        float fogA = alt ? (float) Math.pow(Math.max(ceil, deep), 1.3) * 0.96F : 0F;
        float wa = white * white * (3 - 2 * white);
        if (fogA <= 0.01F && wa <= 0.01F) return;
        float[] c;
        float a;
        if (wa >= fogA) {
            c = WHITE;
            a = wa;
        } else {
            c = ceil >= deep ? CEIL_COLOR : DEEP_COLOR;
            a = fogA;
        }
        int argb = ((int) (Mth.clamp(a, 0, 1) * 255) << 24) | ((int) (c[0] * 255) << 16) | ((int) (c[1] * 255) << 8) | (int) (c[2] * 255);
        g.fill(0, 0, w, h, argb);
    };

}
