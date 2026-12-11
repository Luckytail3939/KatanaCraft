package luckytail.katanacraft.client.ult;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.particle.FxParticleOptions;
import luckytail.katanacraft.registry.ModParticles;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.RandomSource;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.combat.UltimateManager;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * 奥義の見た目。
 *  1. 白黒（止まった時）… 画面全体のシェーダー。領域が広がるのに合わせて、画面の中心から円形に色が抜けていく。
 *     時が動き出すと、中心から色が戻る。半透明のブロックまで描いた後にかけるので、粒子や光の演出は色付きのまま。
 *  2. 代わりの演出 … AAA Particles のエフェクトが無い時に使う、光の帯と粒子とモヤ
 *     足元の魔法陣（八芒星）・斬撃の三日月・飛ぶ光波・空間の裂け目・時が動き出す閃光・ロックオンの印
 *  3. 焦げ跡 … 光波の通り道と敵のいた場所の地面に残る（ScorchMarks）
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class UltRenderer {
    private UltRenderer() {}

    /** ClientModEvents で登録（assets/katanacraft/shaders/core/domain_gray.json） */
    public static ShaderInstance GRAY_SHADER;
    private static TextureTarget copy;

    private static final int PURPLE = 0x9B4DFF, VIOLET = 0xC9A2FF, WHITE = 0xFFFFFF, GOLD = 0xFFE680, RED = 0xFF4A4A, PINK = 0xF0A0FF;

    @SubscribeEvent
    public static void onStage(RenderLevelStageEvent event) {
        if (luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        if (UltClient.DOMAINS.isEmpty() && UltClient.charge <= 0F && UltClient.lockedId < 0 && ScorchMarks.isEmpty()
                && !luckytail.katanacraft.client.shinkoku.ShinkokuClient.any()) return;
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRIPWIRE_BLOCKS) {
            grayPass(event.getPartialTick(), event.getPoseStack(), event.getProjectionMatrix());
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            Vec3 cp = event.getCamera().getPosition();
            ScorchMarks.render(event.getPoseStack(), cp, event.getPartialTick());
            drawFx(event.getPoseStack(), event.getCamera(), event.getPartialTick());
        }
    }

    // ------------------------------------------------------------------ 画面の閃光（斬撃・空間が裂ける・時が動き出す瞬間）

    @SubscribeEvent
    public static void onGui(net.minecraftforge.client.event.RenderGuiEvent.Post event) {
        float partial = event.getPartialTick();
        float flash = 0F;
        for (UltClient.ClientDomain d : UltClient.DOMAINS) {
            if (!UltSounds.inside(d)) continue;
            float t = d.time(partial), sr = d.sinceResume(partial);
            if (t >= UltimateManager.SLASH && t < UltimateManager.SLASH + 5) flash = Math.max(flash, 0.55F * (1F - (t - UltimateManager.SLASH) / 5F));
            if (t >= UltimateManager.HIT && t < UltimateManager.HIT + 6) flash = Math.max(flash, 0.45F * (1F - (t - UltimateManager.HIT) / 6F));
            if (sr >= 0 && sr < 14 && t >= UltimateManager.HIT) flash = Math.max(flash, 0.95F * (1F - sr / 14F));
        }
        if (flash <= 0.01F) return;
        int a = (int) (flash * 255);
        event.getGuiGraphics().fill(0, 0, event.getWindow().getGuiScaledWidth(), event.getWindow().getGuiScaledHeight(),
                (a << 24) | 0xF4ECFF);
    }

    // ------------------------------------------------------------------ 暗い空と血の月

    /** 空の暗さ 0〜1（時の中から見ている時だけ。領域が広がるのに合わせて暗くなり、時が動き出すと戻る） */
    public static float skyDarkness(float partial) {
        float k = 0F;
        for (UltClient.ClientDomain d : UltClient.DOMAINS) {
            if (d.resumeAt >= 0 || d.ended || !UltSounds.inside(d)) continue;
            float f = Mth.clamp(d.time(partial) / UltimateManager.EXPAND, 0F, 1F);
            k = Math.max(k, f * f * (3 - 2 * f));
        }
        return Math.max(k, luckytail.katanacraft.client.shinkoku.ShinkokuClient.darkness(partial));
    }

    /** 霧（遠くと空の色）を暗い赤黒に */
    @SubscribeEvent
    public static void onFogColor(net.minecraftforge.client.event.ViewportEvent.ComputeFogColor event) {
        float k = skyDarkness((float) event.getPartialTick());
        if (k <= 0F) return;
        event.setRed(Mth.lerp(k, event.getRed(), 0.05F));
        event.setGreen(Mth.lerp(k, event.getGreen(), 0.015F));
        event.setBlue(Mth.lerp(k, event.getBlue(), 0.02F));
    }

    // ------------------------------------------------------------------ 満天の星（神刻断ちで夜へ巻き戻った空）

    /** 星 {x, y, z, 大きさ, 明るさ, 色(0=青白 1=白 2=暖色), 瞬きの速さ, 位相} */
    private static float[][] STARS;

    private static float[][] stars() {
        if (STARS != null) return STARS;
        java.util.Random r = new java.util.Random(0x57A125L);
        java.util.List<float[]> out = new java.util.ArrayList<>();
        // 天の川の帯（傾いた大円）
        Vec3 bandN = new Vec3(0.35, 0.55, 0.76).normalize();
        for (int i = 0; i < 5200; i++) {
            Vec3 d;
            boolean band = i < 2600;
            if (band) {
                // 帯の上に集まる細かな星
                Vec3 a = bandN.cross(new Vec3(0, 1, 0)).normalize(), b = bandN.cross(a).normalize();
                double th = r.nextDouble() * Math.PI * 2;
                double off = r.nextGaussian() * 0.12;
                d = a.scale(Math.cos(th)).add(b.scale(Math.sin(th))).add(bandN.scale(off)).normalize();
            } else {
                d = new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).normalize();
            }
            if (d.y < -0.08) continue;
            double m = Math.pow(r.nextDouble(), band ? 3.0 : 2.2); // 暗い星ほど多い
            float size = (float) (0.0012 + m * (band ? 0.0022 : 0.0045));
            float bright = (float) (0.25 + 0.75 * m);
            float col = r.nextFloat() < 0.18F ? 0F : r.nextFloat() < 0.85F ? 1F : 2F;
            out.add(new float[] {(float) d.x, (float) d.y, (float) d.z, size, bright, col, 0.05F + r.nextFloat() * 0.25F, r.nextFloat() * 6.28F});
        }
        // 天の川の淡い光のもや
        for (int i = 0; i < 90; i++) {
            Vec3 a = bandN.cross(new Vec3(0, 1, 0)).normalize(), b = bandN.cross(a).normalize();
            double th = i / 90.0 * Math.PI * 2 + r.nextGaussian() * 0.02;
            Vec3 d = a.scale(Math.cos(th)).add(b.scale(Math.sin(th))).add(bandN.scale(r.nextGaussian() * 0.05)).normalize();
            if (d.y < -0.05) continue;
            out.add(new float[] {(float) d.x, (float) d.y, (float) d.z, 0.06F + r.nextFloat() * 0.05F, 0.05F + r.nextFloat() * 0.04F, 3F, 0F, 0F});
        }
        STARS = out.toArray(new float[0][]);
        return STARS;
    }

    private static void starField(MultiBufferSource.BufferSource src, PoseStack ps, Camera camera, float partial) {
        float alpha = luckytail.katanacraft.client.shinkoku.ShinkokuClient.stars(partial);
        if (alpha <= 0.01F) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 cp = camera.getPosition();
        double rdBlocks = mc.options.getEffectiveRenderDistance() * 16.0;
        double dist = Math.max(60, Math.min(mc.gameRenderer.getDepthFar() * 0.5, rdBlocks * 1.7));
        Vector3f l = camera.getLeftVector(), u = camera.getUpVector();
        Vec3 left = new Vec3(l.x(), l.y(), l.z()), up = new Vec3(u.x(), u.y(), u.z());
        float fogStart = RenderSystem.getShaderFogStart();
        RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        Matrix4f m = ps.last().pose();
        VertexConsumer v = src.getBuffer(FxTypes.GLOW);
        float time = (mc.level != null ? mc.level.getGameTime() : 0) + partial;
        for (float[] s : stars()) {
            Vec3 c = new Vec3(s[0], s[1], s[2]).scale(dist);
            // 地平に近いほど薄く
            float hor = Mth.clamp((s[1] + 0.08F) / 0.25F, 0F, 1F);
            float tw = s[6] > 0 ? 0.7F + 0.3F * Mth.sin(time * s[6] + s[7]) : 1F;
            float a = alpha * s[4] * tw * hor;
            if (a <= 0.004F) continue;
            float cr, cg, cb;
            if (s[5] == 0F) { cr = 0.7F; cg = 0.8F; cb = 1F; }
            else if (s[5] == 1F) { cr = 1F; cg = 1F; cb = 1F; }
            else if (s[5] == 2F) { cr = 1F; cg = 0.85F; cb = 0.65F; }
            else { cr = 0.55F; cg = 0.5F; cb = 0.85F; }
            double rad = dist * s[3];
            Vec3 L = left.scale(rad), U = up.scale(rad);
            Vec3 p0 = c.subtract(L).subtract(U), p1 = c.add(L).subtract(U), p2 = c.add(L).add(U), p3 = c.subtract(L).add(U);
            if (s[5] == 3F) {
                // もやは中心だけ明るく（四角が見えないよう、外側の頂点は透明）
                v.vertex(m, (float) c.x, (float) c.y, (float) c.z).color(cr, cg, cb, a).endVertex();
                v.vertex(m, (float) p0.x, (float) p0.y, (float) p0.z).color(cr, cg, cb, 0F).endVertex();
                v.vertex(m, (float) p1.x, (float) p1.y, (float) p1.z).color(cr, cg, cb, 0F).endVertex();
                v.vertex(m, (float) c.x, (float) c.y, (float) c.z).color(cr, cg, cb, a).endVertex();
                v.vertex(m, (float) c.x, (float) c.y, (float) c.z).color(cr, cg, cb, a).endVertex();
                v.vertex(m, (float) p2.x, (float) p2.y, (float) p2.z).color(cr, cg, cb, 0F).endVertex();
                v.vertex(m, (float) p3.x, (float) p3.y, (float) p3.z).color(cr, cg, cb, 0F).endVertex();
                v.vertex(m, (float) c.x, (float) c.y, (float) c.z).color(cr, cg, cb, a).endVertex();
                // 残りの二辺
                v.vertex(m, (float) c.x, (float) c.y, (float) c.z).color(cr, cg, cb, a).endVertex();
                v.vertex(m, (float) p1.x, (float) p1.y, (float) p1.z).color(cr, cg, cb, 0F).endVertex();
                v.vertex(m, (float) p2.x, (float) p2.y, (float) p2.z).color(cr, cg, cb, 0F).endVertex();
                v.vertex(m, (float) c.x, (float) c.y, (float) c.z).color(cr, cg, cb, a).endVertex();
                v.vertex(m, (float) c.x, (float) c.y, (float) c.z).color(cr, cg, cb, a).endVertex();
                v.vertex(m, (float) p3.x, (float) p3.y, (float) p3.z).color(cr, cg, cb, 0F).endVertex();
                v.vertex(m, (float) p0.x, (float) p0.y, (float) p0.z).color(cr, cg, cb, 0F).endVertex();
                v.vertex(m, (float) c.x, (float) c.y, (float) c.z).color(cr, cg, cb, a).endVertex();
                continue;
            }
            v.vertex(m, (float) p0.x, (float) p0.y, (float) p0.z).color(cr, cg, cb, a).endVertex();
            v.vertex(m, (float) p1.x, (float) p1.y, (float) p1.z).color(cr, cg, cb, a).endVertex();
            v.vertex(m, (float) p2.x, (float) p2.y, (float) p2.z).color(cr, cg, cb, a).endVertex();
            v.vertex(m, (float) p3.x, (float) p3.y, (float) p3.z).color(cr, cg, cb, a).endVertex();
            // 明るい星には小さな光芒
            if (s[4] > 0.8F) {
                Vec3 L2 = left.scale(rad * 4), U2 = up.scale(rad * 0.35);
                float ga = a * 0.35F;
                v.vertex(m, (float) (c.x - L2.x - U2.x), (float) (c.y - L2.y - U2.y), (float) (c.z - L2.z - U2.z)).color(cr, cg, cb, 0F).endVertex();
                v.vertex(m, (float) (c.x + L2.x - U2.x), (float) (c.y + L2.y - U2.y), (float) (c.z + L2.z - U2.z)).color(cr, cg, cb, 0F).endVertex();
                v.vertex(m, (float) (c.x + U2.x), (float) (c.y + U2.y), (float) (c.z + U2.z)).color(cr, cg, cb, ga).endVertex();
                v.vertex(m, (float) (c.x - U2.x), (float) (c.y - U2.y), (float) (c.z - U2.z)).color(cr, cg, cb, ga).endVertex();
            }
        }
        src.endBatch(FxTypes.GLOW);
        RenderSystem.setShaderFogStart(fogStart);
    }

    /** 月面の絵（海・クレーター・光条。灰色で描いてあり、赤く染めて使う） */
    private static final net.minecraft.resources.ResourceLocation MOON =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(luckytail.katanacraft.Katanacraft.MODID, "textures/fx/blood_moon.png");
    private static final int BLOOD = 0xFF2A1E, BLOOD_DARK = 0xA00A08;

    /** 血の月の大きさ（見かけの半径、度）と高さ（度） */
    public static final double MOON_SIZE_DEG = 16, MOON_ELEVATION_DEG = 22;
    /** 斬撃の方向から右へずらす角度（度） */
    public static final double MOON_RIGHT_DEG = 35;

    /** 血の月: 技を放つ方向から少し右の空。白黒の後に描くので、月だけ色が残る */
    private static void bloodMoon(MultiBufferSource.BufferSource src, PoseStack ps, Camera camera, float partial) {
        UltClient.ClientDomain dom = null;
        float alpha = 0F;
        for (UltClient.ClientDomain d : UltClient.DOMAINS) {
            if (d.ended || !UltSounds.inside(d)) continue;
            float sr = d.sinceResume(partial);
            float a = sr < 0 ? Mth.clamp(d.time(partial) / UltimateManager.EXPAND, 0F, 1F) : 1F - Mth.clamp(sr / 14F, 0F, 1F);
            if (a > alpha) { alpha = a; dom = d; }
        }
        Vec3 dir;
        float moonTime;
        if (dom != null && alpha > 0.01F) {
            dir = moonDir(dom);
            moonTime = dom.time(partial);
        } else {
            // 神刻断ちの月
            float[] sm = luckytail.katanacraft.client.shinkoku.ShinkokuClient.moon(partial);
            if (sm == null || sm[0] <= 0.01F) return;
            alpha = sm[0];
            float r = sm[1] * Mth.DEG_TO_RAD;
            dir = moonDir(new Vec3(-Mth.sin(r), 0, Mth.cos(r)));
            moonTime = sm[2];
        }
        Minecraft mc = Minecraft.getInstance();
        Vec3 cp = camera.getPosition();
        // Distant Horizons などで描画の奥行きがとても遠くなっても、月が描画範囲の外へ出て消えないように上限を付ける
        double rdBlocks = mc.options.getEffectiveRenderDistance() * 16.0;
        double dist = Math.max(60, Math.min(mc.gameRenderer.getDepthFar() * 0.45, rdBlocks * 1.6));
        Vec3 c = cp.add(dir.scale(dist));
        double rad = dist * Math.tan(Math.toRadians(MOON_SIZE_DEG));
        Vector3f l = camera.getLeftVector(), u = camera.getUpVector();
        Vec3 left = new Vec3(l.x(), l.y(), l.z()), up = new Vec3(u.x(), u.y(), u.z());

        // 月は遠く（描画距離の半分ほど先）にあるので、そのままでは距離の霧で完全に消えてしまう。
        // 月を描く間だけ霧を切る（終わったら元に戻す）
        float fogStart = RenderSystem.getShaderFogStart();
        RenderSystem.setShaderFogStart(Float.MAX_VALUE);

        ps.pushPose();
        ps.translate(-cp.x, -cp.y, -cp.z);
        Matrix4f m = ps.last().pose();
        // にじむ赤い光: 月の縁から外側にだけ、淡く広げる（月面には重ねない＝模様を消さない）
        mat = m;
        vc = src.getBuffer(FxTypes.GLOW);
        // 月のすぐ外の明るさは変えずに、遠くまでなだらかに薄れていく（光の範囲を広く）
        int n = 64;
        double[] radii = {0.6, 1.1, 1.9, 3.0, 4.4, 6.0};
        float[] alphas = {0.22F, 0.15F, 0.09F, 0.045F, 0.018F, 0F};
        int[] cols = {BLOOD, BLOOD, BLOOD_DARK, BLOOD_DARK, BLOOD_DARK, BLOOD_DARK};
        for (int k = 0; k < radii.length - 1; k++) {
            double ri = rad * radii[k], ro = rad * radii[k + 1];
            float ai = alpha * alphas[k], ao = alpha * alphas[k + 1];
            for (int i = 0; i < n; i++) {
                double a0 = Math.PI * 2 * i / n, a1 = Math.PI * 2 * (i + 1) / n;
                Vec3 d0 = left.scale(Math.cos(a0)).add(up.scale(Math.sin(a0)));
                Vec3 d1 = left.scale(Math.cos(a1)).add(up.scale(Math.sin(a1)));
                v(c.add(d0.scale(ri)), cols[k], ai); v(c.add(d1.scale(ri)), cols[k], ai);
                v(c.add(d1.scale(ro)), cols[k + 1], ao); v(c.add(d0.scale(ro)), cols[k + 1], ao);
            }
        }
        src.endBatch(FxTypes.GLOW);
        // 月面（海やクレーターの模様）。絵の明るさに赤を掛け、絵の丸い形のとおりに貼る
        net.minecraft.client.renderer.RenderType rt = net.minecraft.client.renderer.RenderType.text(MOON);
        VertexConsumer mv = src.getBuffer(rt);
        float pulse = 0.95F + 0.05F * Mth.sin(moonTime * 0.15F);
        int rr = (int) (225 * pulse), gg = (int) (52 * pulse), bb = (int) (42 * pulse), aa = (int) (255 * alpha);
        double mr = rad * 0.62;
        Vec3[] q = {c.add(left.scale(mr)).add(up.scale(mr)), c.subtract(left.scale(mr)).add(up.scale(mr)),
                c.subtract(left.scale(mr)).subtract(up.scale(mr)), c.add(left.scale(mr)).subtract(up.scale(mr))};
        float[][] uv = {{0F, 0F}, {1F, 0F}, {1F, 1F}, {0F, 1F}};
        // 表向き（カメラから見て反時計回り）になる順で並べる。逆だと裏面として省かれて描かれない
        for (int k = 0; k < 4; k++) {
            int i = (4 - k) % 4; // 0, 3, 2, 1
            mv.vertex(m, (float) q[i].x, (float) q[i].y, (float) q[i].z).color(rr, gg, bb, aa).uv(uv[i][0], uv[i][1])
                    .uv2(0xF000F0).endVertex();
        }
        src.endBatch(rt);
        ps.popPose();
        RenderSystem.setShaderFogStart(fogStart);
    }

    // ------------------------------------------------------------------ 白黒

    private static void grayPass(float partial, PoseStack ps, Matrix4f proj) {
        if (GRAY_SHADER == null) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 cp = mc.gameRenderer.getMainCamera().getPosition();
        float radius = -1F, invert = 0F;
        UltClient.ClientDomain mirrorDom = null;
        float mirror = 0F;
        for (UltClient.ClientDomain d : UltClient.DOMAINS) {
            boolean inside = d.local || UltClient.frozenLocal || cp.distanceTo(d.center) <= d.radius + 1;
            if (!inside) continue;
            float t = d.time(partial), sr = d.sinceResume(partial);
            if (sr < 0) {
                float f = Mth.clamp(t / UltimateManager.EXPAND, 0F, 1F);
                radius = 1.3F * (1F - (1F - f) * (1F - f));
                invert = 0F;
            } else if (sr < 14) {
                float f = sr / 14F;
                radius = 1.3F * (1F - (1F - f) * (1F - f));
                invert = 1F;
            } else {
                continue;
            }
            mirrorDom = d;
            mirror = sr < 0 ? 1F : Math.max(0F, 1F - sr / 14F);
            break;
        }
        float[] sg = null;
        // 影 MOD や Distant Horizons では霧の色で空と遠くを暗くできないので、画面そのものを暗く沈める
        boolean darkPass = luckytail.katanacraft.client.ShaderCompat.shaderPack()
                || net.minecraftforge.fml.ModList.get().isLoaded("distanthorizons");
        float dark = darkPass ? skyDarkness(partial) * 0.85F : 0F;
        if (radius < 0) {
            sg = luckytail.katanacraft.client.shinkoku.ShinkokuClient.gray(partial);
            if (sg != null) {
                radius = sg[0];
                invert = sg[1];
            } else if (dark > 0.01F) {
                radius = 0F;
                invert = 0F;
            } else {
                return;
            }
        }

        RenderTarget main = mc.getMainRenderTarget();
        if (copy == null || copy.width != main.width || copy.height != main.height) {
            if (copy != null) copy.destroyBuffers();
            copy = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        }
        // 今の画面を写し取り、写しを読みながら白黒にして描き戻す
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, copy.width, copy.height,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        luckytail.katanacraft.client.DepthCopy.copy(main, copy); // 鏡の反射に使う奥行き（影MODで形式が違っても写す）
        main.bindWrite(false);

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.setShader(() -> GRAY_SHADER);
        RenderSystem.setShaderTexture(0, copy.getColorTextureId());
        GRAY_SHADER.safeGetUniform("Radius").set(radius);
        GRAY_SHADER.safeGetUniform("Invert").set(invert);
        GRAY_SHADER.safeGetUniform("Aspect").set(main.width / (float) Math.max(1, main.height));
        GRAY_SHADER.safeGetUniform("Dark").set(dark);
        if (sg != null) {
            // 神刻断ちの鏡（ウユニ塩湖）: {半径, 反転, 鏡の濃さ, 鏡の半径, 中心x, 中心y, 中心z, 向き, 時間}
            setupMirrorRaw(sg[2], sg[3], new Vec3(sg[4], sg[5], sg[6]), null,
                    moonDir(new Vec3(-Mth.sin(sg[7] * Mth.DEG_TO_RAD), 0, Mth.cos(sg[7] * Mth.DEG_TO_RAD))), sg[8], cp, ps, proj);
        } else {
            setupMirror(mirrorDom, mirror, cp, ps, proj, partial);
        }
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.vertex(-1, -1, 0).uv(0, 0).endVertex();
        b.vertex(1, -1, 0).uv(1, 0).endVertex();
        b.vertex(1, 1, 0).uv(1, 1).endVertex();
        b.vertex(-1, 1, 0).uv(0, 1).endVertex();
        BufferUploader.drawWithShader(b.end());
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    /** 鏡の地面（ウユニ塩湖）の設定。領域が広がるのに合わせて鏡も広がり、時が動き出すと消える */
    private static void setupMirror(UltClient.ClientDomain d, float mirror, Vec3 cp, PoseStack ps, Matrix4f proj, float partial) {
        ShaderInstance sh = GRAY_SHADER;
        Minecraft mc = Minecraft.getInstance();
        if (d == null) mirror = 0F;
        sh.safeGetUniform("Mirror").set(mirror);
        if (d == null) return;
        float r = d.resumeAt >= 0 ? d.radius : d.radius * easeOut(seg(d.time(partial), 0, UltimateManager.EXPAND));
        if (UltMarble.active() && UltMarble.covers(d.center.x + 1.0e5, d.center.z)) r = 1.0e5F; // 結界が地平線まで広がったら、鏡も果てまで
        sh.safeGetUniform("MirrorR").set(r);
        sh.safeGetUniform("Center").set((float) (d.center.x - cp.x), (float) (mirrorY(d.center) - cp.y), (float) (d.center.z - cp.z));
        if (d.targetId >= 0) sh.safeGetUniform("Target").set((float) (d.targetPos.x - cp.x), (float) (d.targetPos.y - cp.y), (float) (d.targetPos.z - cp.z));
        else sh.safeGetUniform("Target").set(0F, -9999F, 1.0e5F);
        Vec3 md = moonDir(d);
        sh.safeGetUniform("MoonDir").set((float) md.x, (float) md.y, (float) md.z);
        sh.safeGetUniform("MoonSize").set((float) (0.62 * Math.tan(Math.toRadians(MOON_SIZE_DEG))));
        sh.safeGetUniform("Time").set(d.time(partial) / 20F);
        Matrix4f view = new Matrix4f(ps.last().pose());
        sh.safeGetUniform("ViewM").set(view);
        sh.safeGetUniform("InvViewM").set(new Matrix4f(view).invert());
        sh.safeGetUniform("ProjM").set(proj);
        sh.safeGetUniform("InvProjM").set(new Matrix4f(proj).invert());
        RenderSystem.setShaderTexture(1, copy.getDepthTextureId());
        RenderSystem.setShaderTexture(2, mc.getTextureManager().getTexture(MOON).getId());
    }

    /** 鏡の設定（領域に頼らない版） */
    /**
     * 鏡（平らな水面）の高さ: 技を放った所の真下の地面の高さ。空中で放っても、地面の高さに水面を張る。
     * 結果は少しの間覚えておく（毎フレーム地面を調べない）
     */
    private static Vec3 mirrorAt;
    private static double mirrorYCache;

    static double mirrorY(Vec3 c) {
        if (mirrorAt != null && mirrorAt.distanceToSqr(c) < 1e-4) return mirrorYCache;
        Minecraft mc = Minecraft.getInstance();
        double y = c.y;
        if (mc.level != null) {
            net.minecraft.world.phys.BlockHitResult hit = mc.level.clip(new net.minecraft.world.level.ClipContext(c.add(0, 0.6, 0), c.add(0, -24, 0),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.ANY, null));
            if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS) y = hit.getLocation().y;
        }
        mirrorAt = c;
        mirrorYCache = y + 0.02;
        return mirrorYCache;
    }

    private static void setupMirrorRaw(float mirror, float r, Vec3 center, Vec3 target, Vec3 md, float time, Vec3 cp, PoseStack ps, Matrix4f proj) {
        ShaderInstance sh = GRAY_SHADER;
        Minecraft mc = Minecraft.getInstance();
        sh.safeGetUniform("Mirror").set(mirror);
        sh.safeGetUniform("MirrorR").set(r);
        sh.safeGetUniform("Center").set((float) (center.x - cp.x), (float) (mirrorY(center) - cp.y), (float) (center.z - cp.z));
        if (target != null) sh.safeGetUniform("Target").set((float) (target.x - cp.x), (float) (target.y - cp.y), (float) (target.z - cp.z));
        else sh.safeGetUniform("Target").set(0F, -9999F, 1.0e5F);
        sh.safeGetUniform("MoonDir").set((float) md.x, (float) md.y, (float) md.z);
        sh.safeGetUniform("MoonSize").set((float) (0.62 * Math.tan(Math.toRadians(MOON_SIZE_DEG))));
        sh.safeGetUniform("Time").set(time / 20F);
        Matrix4f view = new Matrix4f(ps.last().pose());
        sh.safeGetUniform("ViewM").set(view);
        sh.safeGetUniform("InvViewM").set(new Matrix4f(view).invert());
        sh.safeGetUniform("ProjM").set(proj);
        sh.safeGetUniform("InvProjM").set(new Matrix4f(proj).invert());
        RenderSystem.setShaderTexture(1, copy.getDepthTextureId());
        RenderSystem.setShaderTexture(2, mc.getTextureManager().getTexture(MOON).getId());
    }

    /** 血の月の方向（技を放つ方向から MOON_RIGHT_DEG 右、高さ MOON_ELEVATION_DEG） */
    static Vec3 moonDir(UltClient.ClientDomain d) {
        return moonDir(d.forward());
    }

    static Vec3 moonDir(Vec3 fw) {
        Vec3 right = new Vec3(-fw.z, 0, fw.x);
        double side = Math.toRadians(MOON_RIGHT_DEG);
        Vec3 f = fw.scale(Math.cos(side)).add(right.scale(Math.sin(side)));
        double el = Math.toRadians(MOON_ELEVATION_DEG);
        return new Vec3(f.x * Math.cos(el), Math.sin(el), f.z * Math.cos(el));
    }

    // ------------------------------------------------------------------ 光の演出（帯）

    private static Matrix4f mat;
    private static VertexConsumer vc;

    private static void drawFx(PoseStack ps, Camera camera, float partial) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 cp = camera.getPosition();
        MultiBufferSource.BufferSource src = mc.renderBuffers().bufferSource();
        ps.pushPose();
        ps.translate(-cp.x, -cp.y, -cp.z);
        mat = ps.last().pose();

        // 裂け目の奥の闇
        vc = src.getBuffer(FxTypes.DARK);
        for (UltClient.ClientDomain d : UltClient.DOMAINS) if (!VfxBridge.has("ult_rift")) RiftRenderer.drawDark(vc, mat, d, cp, partial);
        src.endBatch(FxTypes.DARK);

        // 光（加算）
        vc = src.getBuffer(FxTypes.GLOW);
        for (UltClient.ClientDomain d : UltClient.DOMAINS) {
            magicCircle(d, partial);
            slashArc(d, partial);
            wave(d, partial);
            if (!VfxBridge.has("ult_rift")) RiftRenderer.drawGlow(vc, mat, d, cp, partial);
            releaseFlash(d, camera, partial);
        }
        chargeRing(mc, partial);
        src.endBatch(FxTypes.GLOW);

        // ロックオンの印（壁越しでも見える）
        vc = src.getBuffer(FxTypes.GLOW_XRAY);
        lockMarker(mc, camera, partial);
        src.endBatch(FxTypes.GLOW_XRAY);

        vc = null;
        ps.popPose();

        starField(src, ps, camera, partial);
        bloodMoon(src, ps, camera, partial);
        vc = null;
    }

    private static void v(Vec3 p, int rgb, float a) {
        vc.vertex(mat, (float) p.x, (float) p.y, (float) p.z)
                .color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, Mth.clamp((int) (a * 255), 0, 255)).endVertex();
    }

    private static void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, float alpha) {
        v(a, rgb, alpha); v(b, rgb, alpha); v(c, rgb, alpha); v(d, rgb, alpha);
    }

    /** 地面に寝かせた線 */
    private static void flatLine(Vec3 p0, Vec3 p1, double w, int rgb, float alpha) {
        Vec3 d = p1.subtract(p0);
        Vec3 n = new Vec3(-d.z, 0, d.x);
        if (n.lengthSqr() < 1e-8) return;
        n = n.normalize().scale(w / 2);
        quad(p0.add(n), p1.add(n), p1.subtract(n), p0.subtract(n), rgb, alpha);
    }

    private static void flatRing(Vec3 c, double r, double w, int seg, float rot, int rgb, float alpha) {
        for (int i = 0; i < seg; i++) {
            double a0 = rot + Math.PI * 2 * i / seg, a1 = rot + Math.PI * 2 * (i + 1) / seg;
            Vec3 o0 = new Vec3(Math.cos(a0), 0, Math.sin(a0)), o1 = new Vec3(Math.cos(a1), 0, Math.sin(a1));
            quad(c.add(o0.scale(r - w / 2)), c.add(o1.scale(r - w / 2)), c.add(o1.scale(r + w / 2)), c.add(o0.scale(r + w / 2)), rgb, alpha);
        }
    }

    private static void octagram(Vec3 c, double r, double w, float rot, int rgb, float alpha) {
        Vec3[] p = new Vec3[8];
        for (int i = 0; i < 8; i++) {
            double a = rot + Math.PI * 2 * i / 8;
            p[i] = c.add(Math.cos(a) * r, 0, Math.sin(a) * r);
        }
        for (int i = 0; i < 8; i++) flatLine(p[i], p[(i + 3) % 8], w, rgb, alpha);
    }

    private static float seg(float t, float a, float b) {
        return Mth.clamp((t - a) / (b - a), 0F, 1F);
    }

    private static float easeOut(float f) {
        return 1F - (1F - f) * (1F - f);
    }

    // ---- 足元の魔法陣 ----
    private static void magicCircle(UltClient.ClientDomain d, float partial) {
        if (VfxBridge.has("ult_domain")) return;
        float t = d.time(partial), sr = d.sinceResume(partial);
        float alpha = sr < 0 ? 1F : 1F - sr / 12F;
        if (alpha <= 0) return;
        float r = d.radius * easeOut(seg(t, 0, UltimateManager.EXPAND));
        if (r < 0.2F) return;
        Vec3 c = d.center.add(0, 0.06, 0);
        float rot = t * 0.01F;
        float a = 0.75F * alpha;
        // 太い光のにじみ ＋ 芯（領域が広いので、線の太さは半径に合わせる）
        double w = Math.max(1.0, r / 20.0);
        flatRing(c, r, 0.9 * w, 256, rot, PURPLE, a * 0.25F);
        flatRing(c, r, 0.22 * w, 256, rot, VIOLET, a);
        flatRing(c, r * 0.93, 0.08 * w, 256, rot, VIOLET, a * 0.8F);
        octagram(c, r * 0.93, 0.4 * w, rot, PURPLE, a * 0.25F);
        octagram(c, r * 0.93, 0.12 * w, rot, VIOLET, a * 0.8F);
        flatRing(c, r * 0.42, 0.1 * w, 128, -rot, VIOLET, a);
        octagram(c, r * 0.42, 0.08 * w, -rot * 2F + 0.2F, WHITE, a * 0.6F);
        // 八芒星の頂点から立ちのぼる光
        float pillar = (1F - seg(t, 10, 50)) * alpha;
        if (pillar > 0) {
            for (int i = 0; i < 8; i++) {
                double ang = rot + Math.PI * 2 * i / 8;
                Vec3 p = c.add(Math.cos(ang) * r * 0.93, 0, Math.sin(ang) * r * 0.93);
                for (int k = 0; k < 2; k++) {
                    Vec3 side = k == 0 ? new Vec3(0.25 * w, 0, 0) : new Vec3(0, 0, 0.25 * w);
                    Vec3 top = p.add(0, 6 + r * 0.15, 0);
                    v(p.subtract(side), VIOLET, 0.5F * pillar); v(p.add(side), VIOLET, 0.5F * pillar);
                    v(top.add(side), VIOLET, 0F); v(top.subtract(side), VIOLET, 0F);
                }
            }
        }
    }

    /** 縦の三日月（ribbon）。中心 c、前 f、高さ h、ふくらみ bow、厚み w */
    private static void crescent(Vec3 c, Vec3 f, double h, double bow, double w, int rgb, float alpha) {
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 side = new Vec3(-f.z, 0, f.x);
        if (side.lengthSqr() < 1e-6) side = new Vec3(1, 0, 0);
        side = side.normalize();
        int n = 24;
        for (int i = 0; i < n; i++) {
            double a0 = -Math.PI / 2 + Math.PI * i / n, a1 = -Math.PI / 2 + Math.PI * (i + 1) / n;
            Vec3 p0 = c.add(up.scale(Math.sin(a0) * h)).add(f.scale(Math.cos(a0) * bow));
            Vec3 p1 = c.add(up.scale(Math.sin(a1) * h)).add(f.scale(Math.cos(a1) * bow));
            double w0 = w * Math.cos(a0), w1 = w * Math.cos(a1);
            quad(p0.add(side.scale(w0)), p1.add(side.scale(w1)), p1.subtract(side.scale(w1)), p0.subtract(side.scale(w0)), rgb, alpha);
            quad(p0.add(f.scale(w0 * 0.6)), p1.add(f.scale(w1 * 0.6)), p1.subtract(f.scale(w1 * 0.6)), p0.subtract(f.scale(w0 * 0.6)), rgb, alpha * 0.7F);
        }
    }

    /** 光の厚みを出すため、太く淡い層から細く明るい層へ重ねる */
    private static void thickCrescent(Vec3 c, Vec3 f, double h, double bow, double scale, float alpha) {
        crescent(c, f, h * 1.08, bow, 1.6 * scale, PURPLE, 0.12F * alpha);
        crescent(c, f, h * 1.04, bow, 1.0 * scale, PURPLE, 0.25F * alpha);
        crescent(c, f, h, bow, 0.55 * scale, VIOLET, 0.55F * alpha);
        crescent(c, f, h * 0.97, bow, 0.22 * scale, WHITE, alpha);
    }

    // ---- 斬撃の瞬間の三日月 ----
    private static void slashArc(UltClient.ClientDomain d, float partial) {
        if (VfxBridge.has("ult_slash")) return;
        float t = d.time(partial);
        if (t < UltimateManager.SLASH - 1 || t > UltimateManager.SLASH + 14) return;
        float a = t < UltimateManager.SLASH ? 0.5F : 1F - (t - UltimateManager.SLASH) / 14F;
        Vec3 f = d.forward();
        Vec3 c = d.center.add(0, 1.3, 0).add(f.scale(1.0));
        float grow = 1F + Math.max(0F, t - UltimateManager.SLASH) * 0.04F;
        thickCrescent(c, f, 3.4 * grow, 2.2 * grow, 1.8, a);
        thickCrescent(c.add(f.scale(0.4)), f, 2.6 * grow, 1.6 * grow, 0.9, a * 0.6F);
        // 足元から広がる衝撃の輪
        float u = Math.max(0F, t - UltimateManager.SLASH) / 14F;
        flatRing(d.center.add(0, 0.08, 0), 1 + 9 * easeOut(u), 0.9, 64, 0F, VIOLET, (1F - u) * 0.7F);
        flatRing(d.center.add(0, 0.08, 0), 1 + 9 * easeOut(u), 3.0, 64, 0F, PURPLE, (1F - u) * 0.2F);
    }

    // ---- 飛ぶ光波 ----
    private static void wave(UltClient.ClientDomain d, float partial) {
        if (VfxBridge.has("ult_wave")) return;
        float t = d.time(partial);
        if (t < UltimateManager.SLASH || t > UltimateManager.HIT + 1) return;
        Vec3 from = d.center.add(0, 1.3, 0).add(d.forward().scale(1.2));
        Vec3 dir = d.targetPos.subtract(from);
        dir = dir.lengthSqr() < 1e-4 ? d.forward() : dir.normalize();
        for (int k = 6; k >= 0; k--) {
            float tk = t - k * 0.7F;
            if (tk < UltimateManager.SLASH) continue;
            Vec3 w = UltCamera.wavePos(d, tk);
            float a = k == 0 ? 1F : 0.45F / k;
            thickCrescent(w, dir, 4.6, 1.4, 1.8, a);
        }
        // 通り道に残る光の筋（十字に交差させて、どこから見ても帯に見える）
        Vec3 w = UltCamera.wavePos(d, t);
        Vec3 side = new Vec3(-dir.z, 0, dir.x).normalize();
        Vec3 up = new Vec3(0, 1, 0);
        for (double wd : new double[] {1.2, 0.5, 0.15}) {
            float a = wd > 0.3 ? 0.18F : 0.6F;
            quad(from.add(up.scale(wd)), w.add(up.scale(wd)), w.subtract(up.scale(wd)), from.subtract(up.scale(wd)), wd > 0.3 ? PURPLE : WHITE, a);
            quad(from.add(side.scale(wd)), w.add(side.scale(wd)), w.subtract(side.scale(wd)), from.subtract(side.scale(wd)), wd > 0.3 ? PURPLE : VIOLET, a);
        }
    }

    // ---- 時が動き出す閃光 ----
    private static void releaseFlash(UltClient.ClientDomain d, Camera camera, float partial) {
        if (VfxBridge.has("ult_release")) return;
        float sr = d.sinceResume(partial);
        if (sr < 0 || sr > 24 || d.time(partial) < UltimateManager.HIT) return;
        // 地面を走る衝撃波（3重）
        for (int k = 0; k < 3; k++) {
            float u = Mth.clamp((sr - k * 3F) / 18F, 0F, 1F);
            if (u <= 0 || u >= 1) continue;
            Vec3 g = new Vec3(d.targetPos.x, d.center.y + 0.1 + k * 0.02, d.targetPos.z);
            double rr = 3 + 45 * easeOut(u);
            flatRing(g, rr, 1.6, 96, 0F, WHITE, (1F - u) * 0.8F);
            flatRing(g, rr, 5.0, 96, 0F, PURPLE, (1F - u) * 0.3F);
        }
        if (sr > 16) return;
        float f = sr / 16F;
        double r = 3 + 50 * easeOut(f);
        float a = 1F - f;
        Vector3f l = camera.getLeftVector(), u = camera.getUpVector();
        Vec3 left = new Vec3(l.x(), l.y(), l.z()), up = new Vec3(u.x(), u.y(), u.z());
        Vec3 c = d.targetPos.add(0, RiftRenderer.bottom() + RiftRenderer.HEIGHT / 2, 0);
        int n = 32;
        for (int i = 0; i < n; i++) {
            double a0 = Math.PI * 2 * i / n, a1 = Math.PI * 2 * (i + 1) / n;
            Vec3 p0 = c.add(left.scale(Math.cos(a0) * r)).add(up.scale(Math.sin(a0) * r));
            Vec3 p1 = c.add(left.scale(Math.cos(a1) * r)).add(up.scale(Math.sin(a1) * r));
            v(c, WHITE, a); v(c, WHITE, a); v(p1, PURPLE, 0F); v(p0, PURPLE, 0F);
        }

    }

    // ---- 溜め（足元の輪） ----
    private static void chargeRing(Minecraft mc, float partial) {
        float ch = Mth.lerp(partial, UltClient.chargeO, UltClient.charge);
        if (ch <= 0 || mc.player == null) return;
        Vec3 c = mc.player.getPosition(partial).add(0, 0.05, 0);
        float t = mc.player.tickCount + partial;
        if (ch < 1F) {
            flatRing(c, 0.6 + 1.6 * (1 - ch), 0.1, 48, 0F, VIOLET, ch);
        } else {
            float pulse = 0.7F + 0.3F * Mth.sin(t * 0.4F);
            flatRing(c, 0.9, 0.35, 48, t * 0.05F, PURPLE, pulse * 0.3F);
            flatRing(c, 0.9, 0.08, 48, t * 0.05F, VIOLET, pulse);
            octagram(c, 0.85, 0.05, t * 0.05F, WHITE, pulse * 0.8F);
        }
    }

    // ---- ロックオンの印 ----
    private static void lockMarker(Minecraft mc, Camera camera, float partial) {
        UltClient.ClientDomain cast = UltClient.localCast();
        int id = UltClient.lockedId;
        boolean casting = cast != null;
        if (casting) {
            id = cast.targetId;
            if (cast.time(partial) > UltimateManager.HIT) return;
        } else if (!UltClient.charged()) {
            return;
        }
        if (id < 0 || mc.level == null || mc.player == null) return;
        Entity e = mc.level.getEntity(id);
        if (e == null) return;
        Vec3 c = e.getPosition(partial).add(0, e.getBbHeight() * 0.5 + UltMarble.offset(e, partial), 0);
        float t = mc.player.tickCount + partial;
        float since = UltClient.lockTime < 0 ? 99 : (luckytail.katanacraft.client.ClientKatanaState.clientTicks - UltClient.lockTime + partial);
        double size = e.getBbHeight() * 0.55 + 0.4 + Math.max(0, 1 - since / 5F) * 1.2; // 狙った瞬間は大きく、すぼまる
        Vector3f l = camera.getLeftVector(), u = camera.getUpVector();
        Vec3 left = new Vec3(l.x(), l.y(), l.z()), up = new Vec3(u.x(), u.y(), u.z());
        int rgb = casting ? RED : GOLD;
        float a = 0.75F + 0.25F * Mth.sin(t * 0.5F);
        double rot = t * 0.06;
        double w = 0.06;
        for (int i = 0; i < 4; i++) {
            double ang = rot + Math.PI / 2 * i;
            Vec3 dirA = left.scale(Math.cos(ang)).add(up.scale(Math.sin(ang)));
            Vec3 dirB = left.scale(Math.cos(ang + Math.PI / 2)).add(up.scale(Math.sin(ang + Math.PI / 2)));
            Vec3 corner = c.add(dirA.scale(size)).add(dirB.scale(size));
            Vec3 alongA = dirA.scale(-size * 0.4), alongB = dirB.scale(-size * 0.4);
            quad(corner, corner.add(alongA), corner.add(alongA).add(dirB.scale(-w)), corner.add(dirB.scale(-w)), rgb, a);
            quad(corner, corner.add(alongB), corner.add(alongB).add(dirA.scale(-w)), corner.add(dirA.scale(-w)), rgb, a);
        }
        // 中心の小さな菱形
        double s = 0.12;
        quad(c.add(up.scale(s)), c.add(left.scale(s)), c.subtract(up.scale(s)), c.subtract(left.scale(s)), rgb, a);
    }

    // ------------------------------------------------------------------ 毎tick: 粒子・モヤ・焦げ跡・AAA Particles

    private static void glow(Vec3 p, Vec3 vel, int rgb, float size, int life) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        mc.level.addParticle(FxParticleOptions.of(ModParticles.GLOW, rgb, size, life), true, p.x, p.y, p.z, vel.x, vel.y, vel.z);
    }

    private static void mist(Vec3 p, Vec3 vel, int rgb, float size, int life) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        mc.level.addParticle(FxParticleOptions.of(ModParticles.MIST, rgb, size, life), true, p.x, p.y, p.z, vel.x, vel.y, vel.z);
    }

    private static void ash(Vec3 p, Vec3 vel, float size, int life) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        mc.level.addParticle(FxParticleOptions.of(ModParticles.ASH, 0x202020, size, life), true, p.x, p.y, p.z, vel.x, vel.y, vel.z);
    }

    private static Vec3 rnd(RandomSource r, double s) {
        return new Vec3((r.nextDouble() - 0.5) * s, (r.nextDouble() - 0.5) * s, (r.nextDouble() - 0.5) * s);
    }

    static void tickEffects(UltClient.ClientDomain d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        RandomSource r = mc.level.random;
        float t = d.time(0F);
        float sr = d.sinceResume(0F);
        Vec3 f = d.forward();
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 side = new Vec3(-f.z, 0, f.x);
        boolean aaa;

        // ---- 領域の展開 ----
        if (d.once("domain")) VfxBridge.play("ult_domain", d.center, d.yaw, 1F);
        if (!VfxBridge.has("ult_domain") && sr < 0) {
            float rad = d.radius * easeOut(seg(t, 0, UltimateManager.EXPAND));
            if (t <= UltimateManager.EXPAND + 1) {
                // 広がる縁に、光の粒とモヤ
                for (int i = 0; i < 60; i++) {
                    double ang = r.nextDouble() * Math.PI * 2;
                    Vec3 p = d.center.add(Math.cos(ang) * rad, 0.2 + r.nextDouble() * 1.5, Math.sin(ang) * rad);
                    glow(p, new Vec3(Math.cos(ang) * 0.05, 0.03 + r.nextDouble() * 0.05, Math.sin(ang) * 0.05), r.nextBoolean() ? VIOLET : PURPLE,
                            0.25F + rad / 120F, 20 + r.nextInt(15));
                }
                for (int i = 0; i < 6; i++) {
                    double ang = r.nextDouble() * Math.PI * 2;
                    mist(d.center.add(Math.cos(ang) * rad, 0.5, Math.sin(ang) * rad), new Vec3(0, 0.02, 0), PURPLE, 2.2F + rad / 25F, 40);
                }
            } else if (t < d.resumeTick()) {
                // 止まった時の中に漂う光（領域が広いので、見ている人の周り40mに）
                Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
                for (int i = 0; i < 5; i++) {
                    double ang = r.nextDouble() * Math.PI * 2, dist = Math.sqrt(r.nextDouble()) * 40;
                    Vec3 p = new Vec3(eye.x + Math.cos(ang) * dist, d.center.y + 0.3 + r.nextDouble() * 4, eye.z + Math.sin(ang) * dist);
                    if (p.distanceTo(d.center) < d.radius) glow(p, Vec3.ZERO, VIOLET, 0.12F, 50);
                }
                if (r.nextInt(2) == 0) {
                    double ang = r.nextDouble() * Math.PI * 2;
                    mist(d.center.add(Math.cos(ang) * d.radius, 0.4, Math.sin(ang) * d.radius), new Vec3(0, 0.01, 0), PURPLE, 3F, 60);
                }
            }
        }

        // ---- 抜刀: 刀身から立つ光 ----
        if (t >= UltimateManager.DRAW && d.once("draw")) VfxBridge.play("ult_draw", d.center.add(0, 1.1, 0).add(f.scale(0.4)), d.yaw, 1F);
        if (t >= UltimateManager.DRAW && t < UltimateManager.RAISE && !VfxBridge.has("ult_draw")) {
            for (int i = 0; i < 3; i++) {
                Vec3 p = d.center.add(0, 1.0 + r.nextDouble() * 0.6, 0).add(f.scale(0.5)).add(side.scale((r.nextDouble() - 0.5) * 0.8));
                glow(p, new Vec3(0, 0.02, 0), WHITE, 0.08F, 20);
            }
        }
        // ---- 振りかぶり: 周りの光が頭上に集まる ----
        if (t >= UltimateManager.RAISE && t < UltimateManager.SLASH) {
            Vec3 focus = d.center.add(0, 2.8, 0);
            for (int i = 0; i < 8; i++) {
                Vec3 p = focus.add(rnd(r, 7));
                glow(p, focus.subtract(p).scale(0.12), r.nextBoolean() ? WHITE : VIOLET, 0.15F, 9);
            }
            if (r.nextInt(2) == 0) mist(focus.add(rnd(r, 3)), Vec3.ZERO, PURPLE, 1.5F, 20);
        }

        // ---- 斬撃 ----
        if (t >= UltimateManager.SLASH && d.once("slash")) {
            aaa = VfxBridge.play("ult_slash", d.center.add(0, 1.3, 0).add(f.scale(0.8)), d.yaw, 1F);
            if (!aaa) {
                Vec3 c = d.center.add(0, 1.2, 0).add(f.scale(0.9));
                for (int i = 0; i < 260; i++) {
                    double a = -Math.PI / 2 + Math.PI * r.nextDouble();
                    Vec3 p = c.add(up.scale(Math.sin(a) * 3.4)).add(f.scale(Math.cos(a) * 2.2));
                    Vec3 vel = p.subtract(c).normalize().scale(0.05 + r.nextDouble() * 0.15).add(side.scale((r.nextDouble() - 0.5) * 0.2));
                    glow(p, vel, r.nextInt(3) == 0 ? WHITE : VIOLET, 0.12F + r.nextFloat() * 0.15F, 10 + r.nextInt(12));
                }
                for (int i = 0; i < 30; i++) mist(c.add(rnd(r, 3.5)), rnd(r, 0.12), PURPLE, 3F, 35);
                for (int i = 0; i < 40; i++) {
                    double ang = r.nextDouble() * Math.PI * 2;
                    mist(d.center.add(0, 0.3, 0), new Vec3(Math.cos(ang) * 0.5, 0.01, Math.sin(ang) * 0.5), VIOLET, 2F, 25);
                }
            }
        }

        // ---- 飛ぶ光波 ----
        if (t >= UltimateManager.SLASH && t <= UltimateManager.HIT) {
            Vec3 w = UltCamera.wavePos(d, t);
            Vec3 dir = d.targetPos.subtract(w);
            dir = dir.lengthSqr() < 1e-4 ? f : dir.normalize();
            if (d.once("wave" + (int) (t / 2))) {
                VfxBridge.play("ult_wave", w, (float) (Mth.atan2(-dir.x, dir.z) * Mth.RAD_TO_DEG), 1F);
            }
            if (!VfxBridge.has("ult_wave")) {
                Vec3 ws = new Vec3(-dir.z, 0, dir.x).normalize();
                for (int i = 0; i < 70; i++) {
                    double a = -Math.PI / 2 + Math.PI * r.nextDouble();
                    Vec3 p = w.add(up.scale(Math.sin(a) * 4.6)).add(dir.scale(Math.cos(a) * 1.4)).add(ws.scale((r.nextDouble() - 0.5) * 0.4));
                    glow(p, dir.scale(-0.05).add(rnd(r, 0.06)), r.nextInt(3) == 0 ? WHITE : VIOLET, 0.15F + r.nextFloat() * 0.15F, 8 + r.nextInt(10));
                }
                for (int i = 0; i < 10; i++) mist(w.add(rnd(r, 3.5)), dir.scale(-0.03), PURPLE, 3.5F, 40);
            }
        }

        // ---- 空間が裂ける: 焦げ跡と、裂け目へ吸い込まれる光 ----
        if (t >= UltimateManager.HIT && d.once("rift")) {
            Vec3 dir = d.targetPos.subtract(d.center);
            VfxBridge.play("ult_rift", d.targetPos, (float) (Mth.atan2(-dir.x, dir.z) * Mth.RAD_TO_DEG), 1F);
            long tag = d.start * 31 + d.casterId;
            ScorchMarks.addPath(d.center.add(f.scale(1.0)), d.targetPos, tag, tag);
            ScorchMarks.addRound(d.targetPos, 2.4, tag, tag + 1);
            if (!VfxBridge.has("ult_rift")) {
                // 裂けた瞬間: 縁の全体から光が噴き出す
                for (int i = 0; i < 400; i++) {
                    float y = RiftRenderer.bottom() + r.nextFloat() * RiftRenderer.HEIGHT;
                    Vec3 p = d.targetPos.add((r.nextDouble() - 0.5) * 4, y, (r.nextDouble() - 0.5) * 4);
                    glow(p, rnd(r, 1.0), r.nextInt(3) == 0 ? WHITE : (r.nextBoolean() ? VIOLET : PINK), 0.2F + r.nextFloat() * 0.25F, 14 + r.nextInt(14));
                }
                for (int i = 0; i < 40; i++) {
                    float y = RiftRenderer.bottom() + r.nextFloat() * RiftRenderer.HEIGHT;
                    mist(d.targetPos.add((r.nextDouble() - 0.5) * 4, y, (r.nextDouble() - 0.5) * 4), rnd(r, 0.12), PURPLE, 4F, 50);
                }
            }
        }
        if (t > UltimateManager.HIT && sr < 0 && !VfxBridge.has("ult_rift")) {
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            int n = RiftRenderer.points();
            // 周りの光が裂け目へ吸い込まれる
            for (int i = 0; i < 24; i++) {
                int k = 2 + r.nextInt(n - 4);
                Vec3 e = RiftRenderer.edgePoint(d, cam, k, r.nextBoolean() ? -1 : 1);
                Vec3 p = e.add(rnd(r, 14));
                glow(p, e.subtract(p).scale(0.14), r.nextBoolean() ? VIOLET : PINK, 0.12F + r.nextFloat() * 0.1F, 7);
            }
            // 縁からこぼれ落ちる火花
            for (int i = 0; i < 12; i++) {
                int k = 2 + r.nextInt(n - 4);
                Vec3 e = RiftRenderer.edgePoint(d, cam, k, r.nextBoolean() ? -1 : 1);
                glow(e, new Vec3((r.nextDouble() - 0.5) * 0.1, -0.12 - r.nextDouble() * 0.1, (r.nextDouble() - 0.5) * 0.1), WHITE, 0.08F, 18);
            }
            // 渦を巻いて吸い込まれる光とモヤ
            for (int i = 0; i < 40; i++) {
                double ang = r.nextDouble() * Math.PI * 2, rad = 10 + r.nextDouble() * 18;
                float y = RiftRenderer.bottom() + 1 + r.nextFloat() * (RiftRenderer.HEIGHT - 2);
                Vec3 p = d.targetPos.add(Math.cos(ang) * rad, y, Math.sin(ang) * rad);
                Vec3 tan = new Vec3(-Math.sin(ang), 0, Math.cos(ang)).scale(0.35 + r.nextDouble() * 0.2);
                Vec3 in = new Vec3(-Math.cos(ang), 0, -Math.sin(ang)).scale(0.3 + r.nextDouble() * 0.2);
                glow(p, tan.add(in), r.nextInt(3) == 0 ? WHITE : VIOLET, 0.1F + r.nextFloat() * 0.12F, 22);
            }
            for (int i = 0; i < 3; i++) {
                double ang = r.nextDouble() * Math.PI * 2, rad = 10 + r.nextDouble() * 12;
                float y = RiftRenderer.bottom() + 2 + r.nextFloat() * (RiftRenderer.HEIGHT - 4);
                Vec3 p = d.targetPos.add(Math.cos(ang) * rad, y, Math.sin(ang) * rad);
                Vec3 v = new Vec3(-Math.sin(ang), 0, Math.cos(ang)).scale(0.25).add(new Vec3(-Math.cos(ang), 0, -Math.sin(ang)).scale(0.25));
                mist(p, v, PURPLE, 4.5F, 40);
            }
            // 地面のかけらが剥がれて吸い込まれる
            for (int i = 0; i < 10; i++) {
                double ang = r.nextDouble() * Math.PI * 2, rad = 3 + r.nextDouble() * 16;
                Vec3 p = new Vec3(d.targetPos.x + Math.cos(ang) * rad, d.center.y + 0.2, d.targetPos.z + Math.sin(ang) * rad);
                net.minecraft.core.BlockPos bp = net.minecraft.core.BlockPos.containing(p.x, p.y - 0.5, p.z);
                for (int k = 0; k < 4 && mc.level.getBlockState(bp).isAir(); k++) bp = bp.below();
                var state = mc.level.getBlockState(bp);
                if (state.isAir()) continue;
                Vec3 v = new Vec3(-Math.cos(ang) * 0.5, 0.5 + r.nextDouble() * 0.7, -Math.sin(ang) * 0.5);
                mc.level.addParticle(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, state),
                        true, p.x, bp.getY() + 1.05, p.z, v.x, v.y, v.z);
            }
        }

        // ---- 時が動き出す ----
        if (sr >= 0 && d.time(0F) >= UltimateManager.HIT && d.once("release")) {
            long tag = d.start * 31 + d.casterId;
            ScorchMarks.ignite(tag);
            aaa = VfxBridge.play("ult_release", d.targetPos, d.yaw, 1F);
            Vec3 c = d.targetPos;
            if (!aaa) {
                for (int i = 0; i < 600; i++) {
                    Vec3 vel = rnd(r, 2).normalize().scale(0.4 + r.nextDouble() * 1.8);
                    Vec3 from = c.add(0, RiftRenderer.bottom() + r.nextFloat() * RiftRenderer.HEIGHT, 0);
                    glow(from, vel, r.nextInt(3) == 0 ? WHITE : (r.nextBoolean() ? VIOLET : 0xFFB060), 0.2F + r.nextFloat() * 0.2F, 12 + r.nextInt(16));
                }
                for (int i = 0; i < 140; i++) {
                    double ang = r.nextDouble() * Math.PI * 2;
                    double sp = 0.6 + r.nextDouble() * 0.9;
                    mist(new Vec3(c.x, d.center.y + 0.5, c.z), new Vec3(Math.cos(ang) * sp, 0.03, Math.sin(ang) * sp), r.nextBoolean() ? PURPLE : VIOLET, 5F, 50);
                }
                for (int i = 0; i < 120; i++) {
                    float y = RiftRenderer.bottom() + r.nextFloat() * RiftRenderer.HEIGHT;
                    mist(c.add(0, y, 0), rnd(r, 1.2), PURPLE, 8F, 50);
                }
            }
            for (int i = 0; i < 160; i++) ash(c.add(rnd(r, 5)), new Vec3(0, 0.08 + r.nextDouble() * 0.2, 0).add(rnd(r, 0.25)), 0.4F, 60 + r.nextInt(40));
        }
        // 焦げ跡から立つ煙（時が動き出してから3秒ほど）
        if (sr >= 0 && sr < 60) {
            java.util.List<Vec3> ps = ScorchMarks.positions(d.start * 31 + d.casterId);
            if (!ps.isEmpty()) {
                for (int i = 0; i < 4; i++) {
                    Vec3 p = ps.get(r.nextInt(ps.size()));
                    ash(p.add((r.nextDouble() - 0.5) * 0.6, 0.1, (r.nextDouble() - 0.5) * 0.6), new Vec3(0, 0.03 + r.nextDouble() * 0.03, 0), 0.25F, 40 + r.nextInt(30));
                    if (r.nextInt(3) == 0) glow(p.add(0, 0.05, 0), new Vec3(0, 0.04, 0), 0xFF8A30, 0.06F, 15);
                }
            }
        }
    }
}
