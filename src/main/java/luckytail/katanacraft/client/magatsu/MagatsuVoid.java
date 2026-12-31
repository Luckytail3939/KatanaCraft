package luckytail.katanacraft.client.magatsu;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.client.DepthCopy;
import luckytail.katanacraft.combat.MagatsuPlan;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import static luckytail.katanacraft.combat.MagatsuPlan.*;

/**
 * 禍津大蜘蛛: 影の世界。
 * 足もとからあふれた影が、地も空も呑みこんでいき（VOID 〜 VOID_FULL）、あとは一面の黒い水と、月の昇る空だけになる。
 * 大蜘蛛はとても大きく、カメラは 200 ブロック以上も離れる。本物の地形の中では、山や建物に埋まってしまうので、
 * 撃った本人の画面では、地形をまるごと塗りつぶして、この世界に置き換える（サーバーのワールドも、ほかの人の画面も変えない）。
 */
public final class MagatsuVoid {
    private MagatsuVoid() {}

    /** ClientModEvents で登録（assets/katanacraft/shaders/core/magatsu_void.json） */
    public static ShaderInstance SHADER;

    /** 影の世界に入り始めてから、出るまで（撃った本人の画面だけ） */
    static boolean on(float t) {
        return SHADER != null && t >= VOID && t < CAM_END;
    }

    /** すっかり呑みこまれたか（本物の地形は、もう見えない） */
    static boolean full(float t) {
        return on(t) && t >= VOID_FULL;
    }

    private static TextureTarget color, depth;

    /** 影の世界を描く。mode: 0 = 広がっている間、1 = 色だけ、2 = 水面の奥行きだけ（magatsu_void.fsh） */
    static void draw(int mode, Frame f, Vec3 caster, float t, Vec3 cam, Matrix4f pose, Matrix4f proj) {
        ShaderInstance sh = SHADER;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (mode == 0) copyWorld(main);
        Matrix4f vp = new Matrix4f(proj).mul(pose);
        float u = Mth.clamp((t - VOID) / (VOID_FULL - VOID), 0F, 1F);
        // 月は、大蜘蛛が這い出る場面のカメラから見て、ちょうど背中に昇る
        Vec3 h = f.sf.scale(-95).add(f.sr.scale(-75)).normalize();
        double el = Math.toRadians(21);
        Vec3 moon = new Vec3(h.x * Math.cos(el), Math.sin(el), h.z * Math.cos(el));
        main.bindWrite(true);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        if (mode == 2) RenderSystem.colorMask(false, false, false, false);
        RenderSystem.setShader(() -> sh);
        RenderSystem.setShaderTexture(0, color != null ? color.getColorTextureId() : 0);
        RenderSystem.setShaderTexture(1, depth != null ? depth.getDepthTextureId() : 0);
        sh.safeGetUniform("InvVP").set(new Matrix4f(vp).invert());
        sh.safeGetUniform("VP").set(vp);
        sh.safeGetUniform("Mode").set((float) mode);
        sh.safeGetUniform("Time").set(t / 20F);
        sh.safeGetUniform("Radius").set((float) MagatsuPlan.blotR(t) * 0.85F * Mth.clamp(u * 5F, 0F, 1F) + 60F * u * u * u);
        sh.safeGetUniform("SkyK").set(MagatsuPlan.k(t, VOID + 10, VOID_FULL - VOID - 10));
        sh.safeGetUniform("Feet").set((float) (caster.x - cam.x), (float) (caster.y - cam.y), (float) (caster.z - cam.z));
        sh.safeGetUniform("Base").set((float) (f.base.x - cam.x), (float) (caster.y - cam.y), (float) (f.base.z - cam.z));
        sh.safeGetUniform("Moon").set((float) moon.x, (float) moon.y, (float) moon.z);
        sh.safeGetUniform("MoonK").set(k(t, RISE - 14, 26));
        sh.safeGetUniform("Stir").set(k(t, RISE, 14) * (1F - k(t, RISE + RISE_LEN, 40)));
        MagatsuLost.quad();
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.enableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    /** 元の画面と奥行きを写しておく（影の縁より外は、元の世界のまま残すため） */
    private static void copyWorld(RenderTarget main) {
        if (color == null || color.width != main.width || color.height != main.height) {
            if (color != null) color.destroyBuffers();
            if (depth != null) depth.destroyBuffers();
            color = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
            depth = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, color.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, color.width, color.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        DepthCopy.copy(main, depth);
    }

    /** 塗りつぶした世界の上に、撃った本人と標的、粒子を描き直す */
    static void actors(PoseStack ps, MultiBufferSource.BufferSource buf, Camera camera, float partial, int casterId, int[] targets) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = camera.getPosition();
        FogRenderer.setupNoFog();
        Lighting.setupLevel(ps.last().pose());
        var disp = mc.getEntityRenderDispatcher();
        boolean shadow = mc.options.entityShadows().get();
        disp.setRenderShadow(false);
        try {
            actor(ps, buf, cam, partial, mc.level.getEntity(casterId));
            for (int id : targets) actor(ps, buf, cam, partial, mc.level.getEntity(id));
        } finally {
            disp.setRenderShadow(shadow);
        }
        buf.endBatch();
        try {
            mc.particleEngine.render(ps, buf, mc.gameRenderer.lightTexture(), camera, partial, null);
        } catch (Throwable ignored) {
            // 粒子を描けなくても、演出は続ける
        }
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    private static void actor(PoseStack ps, MultiBufferSource buf, Vec3 cam, float partial, Entity e) {
        if (e == null || !e.isAlive() || e.isInvisible()) return;
        PoseStack own = new PoseStack();                       // 途中で失敗しても、元の行列を壊さない
        own.last().pose().set(ps.last().pose());
        own.last().normal().set(ps.last().normal());
        Vec3 p = e.getPosition(partial);
        try {
            Minecraft.getInstance().getEntityRenderDispatcher().render(e, p.x - cam.x, p.y - cam.y, p.z - cam.z,
                    Mth.lerp(partial, e.yRotO, e.getYRot()), partial, own, buf, LightTexture.pack(5, 11));
        } catch (Throwable ignored) {
            // 描けない姿の者は、影の中に隠れたことにする
        }
    }

    /** 水面に映る姿: 上下を返して描く（水面より下の所は映さない）。y は水面の高さ（カメラからの相対位置） */
    static final class Mirror implements VertexConsumer {
        private final VertexConsumer d;
        private final float y, alpha;
        private float show = 1F;

        Mirror(VertexConsumer d, float y, float alpha) {
            this.d = d;
            this.y = y;
            this.alpha = alpha;
        }

        @Override
        public VertexConsumer vertex(Matrix4f m, float px, float py, float pz) {
            // 水面ぎわは薄く、水に入った所は消える
            show = Mth.clamp((py - y) / 1.5F, 0F, 1F);
            d.vertex(m, px, 2F * y - Math.max(py, y), pz);
            return this;
        }

        @Override
        public VertexConsumer vertex(double px, double py, double pz) {
            d.vertex(px, py, pz);
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            d.color(r, g, b, Math.round(a * alpha * show));
            return this;
        }

        @Override public VertexConsumer uv(float u, float v) { d.uv(u, v); return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { d.overlayCoords(u, v); return this; }
        @Override public VertexConsumer uv2(int u, int v) { d.uv2(u, v); return this; }
        @Override public VertexConsumer normal(float nx, float ny, float nz) { d.normal(nx, ny, nz); return this; }
        @Override public void endVertex() { d.endVertex(); }
        @Override public void defaultColor(int r, int g, int b, int a) { d.defaultColor(r, g, b, a); }
        @Override public void unsetDefaultColor() { d.unsetDefaultColor(); }
    }
}
