package luckytail.katanacraft.client.magatsu;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import luckytail.katanacraft.Katanacraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 禍津大蜘蛛の終わり: 大蜘蛛に食われたカメラが壊れて、通信が途切れる。
 *  - 映像の乱れ・砂嵐・収束は shaders/core/magatsu_lost.fsh（画面いっぱいの画）
 *  - 噛む牙と、割れるレンズは、本物の立体として描く（質感は magatsu_glass.fsh）。レンズは厚みのあるガラスの破片の集まりで、
 *    噛まれるたびに、割れた欠片ごとに傾いてへこみ、最後の一噛み（BURST）で一枚ずつ飛び散る。飛び散った直後は、時間がゆっくりになる
 *  - 破片の形は tools/magatsu/glass.py で作ったもの（fx/magatsu_shards.json と、細かいひびの textures/fx/magatsu_glass_*.png）
 * 時刻 t は、カメラが噛み砕かれてからの tick（その前は負）。
 */
public final class MagatsuLost {
    private MagatsuLost() {}

    /** ClientModEvents で登録 */
    public static ShaderInstance SHADER, GLASS;

    /** 噛む時刻 / 破片が飛び散り始める時刻 / 破片が全部落ちる時刻 / 牙が見えなくなる時刻 */
    private static final float[] BITE = {0F, 10F, 18F};
    private static final float BURST = 18.6F, GONE = 44F, FANG_END = 23F;
    /** 破片の形を作った画面の縦横比 */
    private static final float MADE = 16F / 9F;
    /** 目からレンズまでの距離・ガラスの厚み（画面の高さ = 1） */
    private static final float EYE = 1.15F, THICK = 0.0135F;

    private static final ResourceLocation[] CRACKS = {tex(1), tex(2), tex(3)};

    private static ResourceLocation tex(int i) {
        return ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/fx/magatsu_glass_" + i + ".png");
    }

    /** 今の画面の写し（ガラスの向こうに透ける） / 呑まれる直前にカメラが映していた画 / ガラスに映っている、壊れかけの画 */
    private static TextureTarget copy, feed, panel;
    /** 縦横 2 倍で描いてから縮める画面（破片の輪郭のギザギザをなくす） */
    private static TextureTarget fine;
    /** feed を撮った技（別の技の画を使わないように） */
    private static Object feedOf;

    private static TextureTarget copyScreen(TextureTarget to) {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (to == null || to.width != main.width || to.height != main.height) {
            if (to != null) to.destroyBuffers();
            to = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
            to.setFilterMode(GL11.GL_LINEAR);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, to.width, to.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        main.bindWrite(true);
        return to;
    }

    private static void resize(RenderTarget from, RenderTarget to) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, from.width, from.height, 0, 0, to.width, to.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
    }

    /** 口の奥が迫る画を撮っておく（白く光に呑まれる前。壊れた映像の元になる）。画面の演出を描く前に、毎フレーム呼ぶ */
    static void capture(Object cast, float t) {
        if (t >= -14 && t < -6 || t >= -6 && feedOf != cast) {
            feed = copyScreen(feed);
            feedOf = cast;
            load();                      // 破片の形は、噛まれる前に読んでおく（噛まれた瞬間に止まらないように）
        }
    }

    /** 画面全体を、壊れていくカメラの映像にする */
    static void draw(Object cast, float t) {
        if (SHADER == null || GLASS == null || feed == null) return;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        float aspect = main.width / (float) Math.max(1, main.height);
        if (t < 0) {
            copy = copyScreen(copy);
            screen(t, copy, 1F);
        } else {
            if (t < GONE) {
                // ガラスに映る画（砕けた後は、その瞬間の画のまま）
                if (panel == null || panel.width != main.width || panel.height != main.height) {
                    if (panel != null) panel.destroyBuffers();
                    panel = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
                    panel.setFilterMode(GL11.GL_LINEAR);
                }
                panel.bindWrite(true);
                screen(Math.min(t, BURST), feed, 1F);
                main.bindWrite(true);
            }
            // ガラスの奥の画面: 割れ目からのぞく間は暗く、砕けた後にだんだん明るくなる
            screen(t, feed, t < BURST ? 0.10F : 0.16F + 0.84F * smooth((t - BURST - 3F) / 14F));
        }
        if (t < GONE && t > -2.6F) solid(t, aspect);
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    private static float smooth(float x) {
        x = Mth.clamp(x, 0F, 1F);
        return x * x * (3F - 2F * x);
    }

    private static void flatState() {
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
    }

    private static void screen(float t, RenderTarget now, float dim) {
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        ShaderInstance sh = SHADER;
        flatState();
        RenderSystem.disableBlend();
        RenderSystem.setShader(() -> sh);
        RenderSystem.setShaderTexture(0, now.getColorTextureId());
        RenderSystem.setShaderTexture(1, feed.getColorTextureId());
        sh.safeGetUniform("T").set(t);
        sh.safeGetUniform("Aspect").set(main.width / (float) Math.max(1, main.height));
        sh.safeGetUniform("Height").set((float) main.height);
        sh.safeGetUniform("Dim").set(dim);
        // 「稲妻の点滅を隠す」設定の時は、閃光をほとんど出さない
        sh.safeGetUniform("Flash").set(mc.options.hideLightningFlash().get() ? 0.12F : 1F);
        quad();
    }

    /** 画面いっぱいの四角（座標は -1〜1 のまま使うシェーダー用） */
    static void quad() {
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.vertex(-1, -1, 0).uv(0, 0).endVertex();
        b.vertex(1, -1, 0).uv(1, 0).endVertex();
        b.vertex(1, 1, 0).uv(1, 1).endVertex();
        b.vertex(-1, 1, 0).uv(0, 1).endVertex();
        BufferUploader.drawWithShader(b.end());
    }

    // ------------------------------------------------------------------ 割れるレンズの形

    /** ひびで分かれた欠片。c = 中心、t = 傾き、d = 噛まれた所からの距離 */
    private record Cell(float cx, float cy, float tx, float ty, float d) {}

    /** 厚みのあるガラスの破片。座標は 画面の高さ = 1、中心が (0, 0)、z は手前が + */
    private static final class Shard {
        float[] x, y;
        /** 表の面を分けた三角 / 辺ごとの、割れる段（0〜2） / 属する欠片（ひびごと） */
        int[] tri, edge, cell;
        float cx, cy, thick, bevel, rnd, start, vx, vy, vz, spin;
        Vector3f axis;
    }

    /** ガラスの粉 */
    private static final class Grain {
        float x, y, start, vx, vy, vz, size, spin, phase;
        Vector3f axis;
    }

    private static List<Shard> shards;
    private static Cell[][] cells;
    private static List<Grain> grains;

    /** リソースの再読み込み（F3+T）で読み直す */
    public static void invalidate() {
        shards = null;
    }

    private static void load() {
        if (shards != null) return;
        List<Shard> out = new ArrayList<>();
        cells = new Cell[3][0];
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "fx/magatsu_shards.json");
        try (Reader rd = Minecraft.getInstance().getResourceManager().openAsReader(id)) {
            JsonObject root = JsonParser.parseReader(rd).getAsJsonObject();
            JsonArray cs = root.getAsJsonArray("cells");
            for (int k = 0; k < 3; k++) {
                JsonArray a = cs.get(k).getAsJsonArray();
                cells[k] = new Cell[a.size()];
                for (int i = 0; i < a.size(); i++) {
                    float[] v = floats(a.get(i));
                    cells[k][i] = new Cell(v[0], v[1], v[2], v[3], v[4]);
                }
            }
            Random r = new Random(4);
            for (JsonElement e : root.getAsJsonArray("shards")) {
                JsonObject o = e.getAsJsonObject();
                float[] p = floats(o.get("p"));
                int n = p.length / 2;
                Shard s = new Shard();
                s.x = new float[n];
                s.y = new float[n];
                for (int i = 0; i < n; i++) {
                    s.x[i] = p[i * 2];
                    s.y[i] = p[i * 2 + 1];
                    s.cx += s.x[i] / n;
                    s.cy += s.y[i] / n;
                }
                s.tri = ints(o.get("t"));
                s.edge = ints(o.get("e"));
                s.cell = ints(o.get("g"));
                float area = 0F;
                for (int i = 0, j = n - 1; i < n; j = i++) area += s.x[j] * s.y[i] - s.x[i] * s.y[j];
                move(s, Math.abs(area) / 2F, r);
                out.add(s);
            }
        } catch (Exception ex) {
            Katanacraft.LOGGER.error("禍津大蜘蛛の破片の形を読めませんでした", ex);
            out.clear();
        }
        shards = out;
        grains = powder();
    }

    private static float[] floats(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        float[] v = new float[a.size()];
        for (int i = 0; i < v.length; i++) v[i] = a.get(i).getAsFloat();
        return v;
    }

    private static int[] ints(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        int[] v = new int[a.size()];
        for (int i = 0; i < v.length; i++) v[i] = a.get(i).getAsInt();
        return v;
    }

    /** 飛び方を決める: 噛まれた所（ほぼ中心）から外へ、順に外れる。小さい破片ほど速く回って飛び、大きい破片は遅れて重く落ちる */
    private static void move(Shard s, float area, Random r) {
        float dx = s.cx + 0.03F, dy = s.cy - 0.02F, dist = Mth.sqrt(dx * dx + dy * dy) + 1e-5F;
        dx /= dist;
        dy /= dist;
        float small = Math.min(1F, 0.045F / Mth.sqrt(area + 1e-6F)), late = r.nextFloat(), near = Math.max(0.22F, 1.25F - dist);
        s.rnd = r.nextFloat();
        s.thick = Math.min(THICK, 0.24F * Mth.sqrt(area));
        s.bevel = Math.min(0.0042F, 0.10F * Mth.sqrt(area));
        s.start = dist * 0.9F + r.nextFloat() * 0.4F + late * late * late * 4F * Math.min(1F, dist * 1.6F);
        float sp = (0.030F + 0.095F * r.nextFloat()) * (0.5F + 0.8F * small) * near;
        s.vx = dx * sp + (r.nextFloat() - 0.5F) * 0.014F;
        s.vy = dy * sp + (r.nextFloat() - 0.5F) * 0.014F + 0.005F;
        // ほとんどは手前（目の方）へ飛んでくる
        s.vz = (0.030F + 0.190F * r.nextFloat() * r.nextFloat() * (0.6F + small)) * near * (r.nextInt(5) == 0 ? -0.7F : 1F);
        s.axis = new Vector3f((float) r.nextGaussian(), (float) r.nextGaussian(), (float) r.nextGaussian() * 0.35F);
        if (s.axis.lengthSquared() < 1e-6F) s.axis.set(1, 0, 0);
        s.axis.normalize();
        s.spin = (0.07F + 0.24F * r.nextFloat()) * (0.45F + 0.9F * small);
    }

    private static final float[][] IMPACT = {{-0.42F, 0.20F}, {0.46F, -0.16F}, {-0.03F, 0.02F}};

    private static List<Grain> powder() {
        List<Grain> out = new ArrayList<>();
        Random r = new Random(9);
        for (int i = 0; i < 420; i++) {
            int b = i < 60 ? 0 : i < 120 ? 1 : 2;
            Grain g = new Grain();
            double a = r.nextDouble() * Math.PI * 2, d = Math.abs(r.nextGaussian()) * (b == 2 ? 0.22 : 0.04);
            g.x = IMPACT[b][0] + (float) (Math.cos(a) * d);
            g.y = IMPACT[b][1] + (float) (Math.sin(a) * d);
            g.start = b == 2 ? (float) d * 1.3F : BITE[b] + r.nextFloat() * 0.6F;
            float sp = 0.012F + 0.055F * r.nextFloat() * r.nextFloat() * (b == 2 ? 1.7F : 1F);
            g.vx = (float) Math.cos(a) * sp;
            g.vy = (float) Math.sin(a) * sp + 0.006F;
            g.vz = 0.012F + 0.075F * r.nextFloat();
            g.size = 0.0014F + 0.0065F * r.nextFloat() * r.nextFloat();
            g.spin = 0.4F + 1.2F * r.nextFloat();
            g.phase = r.nextFloat() * 6.28F;
            g.axis = new Vector3f((float) r.nextGaussian(), (float) r.nextGaussian(), (float) r.nextGaussian() + 0.01F).normalize();
            out.add(g);
        }
        return out;
    }

    // ------------------------------------------------------------------ 動き

    /** 砕けた後の時間の進み: 一気に飛び散る → 宙でゆっくり回る → だんだん速く落ちていく */
    private static float slowmo(float u) {
        if (u <= 0F) return 0F;
        if (u < 1.6F) return u * 1.7F;
        float a = 1.6F * 1.7F;
        if (u < 9.5F) return a + 0.30F * (u - 1.6F);
        float x = u - 9.5F;
        return a + 0.30F * 7.9F + 0.30F * x + 0.125F * x * x;
    }

    /** 噛まれて動く度合い: 行き過ぎて、揺れながら止まる */
    private static float settle(float x) {
        return x <= 0F ? 0F : 1F - (float) (Math.exp(-0.75 * x) * Math.cos(1.7 * x));
    }

    /** レンズを画面より大きくしておく割合。振動しても、端や角が画面の中へ入ってこない */
    private static final float OVER = 1.13F;

    /** レンズ全体の動き: 傾けずに、噛まれるたびに細かく激しく震える（だんだん収まる）。奥へは引かず、手前へだけ跳ねる */
    private static Matrix4f body(float t) {
        float x = 0F, y = 0F, z = 0F;
        for (int i = 0; i < BITE.length; i++) {
            float a = t - BITE[i];
            if (a <= 0F) continue;
            float g = (i == 2 ? 1.35F : 1F) * (float) Math.exp(-0.34F * a) * Math.min(1F, a * 3F);
            x += g * (0.0190F * Mth.sin(a * 5.3F + i * 2.1F) + 0.0105F * Mth.sin(a * 8.9F + i));
            y += g * (0.0170F * Mth.sin(a * 6.1F + 1.3F + i * 1.7F) + 0.0095F * Mth.sin(a * 9.7F + i * 0.6F));
            z += g * 0.030F * (0.5F + 0.5F * Mth.sin(a * 4.7F));
        }
        return new Matrix4f().translation(Mth.clamp(x, -0.035F, 0.035F), Mth.clamp(y, -0.032F, 0.032F), z - EYE).scale(OVER, OVER, 1F);
    }

    /** k 噛み目で割れた欠片の動き（噛まれた所ほど深くへこみ、欠片ごとに傾く） */
    private static Matrix4f[] bitten(int k, float t) {
        Matrix4f[] out = new Matrix4f[cells[k].length];
        for (int i = 0; i < out.length; i++) {
            Cell c = cells[k][i];
            float a = settle(t - BITE[k] - c.d * 0.9F);
            Matrix4f m = new Matrix4f();
            if (a != 0F) {
                float tilt = (0.045F + 0.19F * (float) Math.exp(-c.d / 0.30F)) * a, dent = 0.085F * (float) Math.exp(-c.d / 0.13F) * a;
                float step = 0.010F * (c.tx * 0.7F - c.ty * 0.5F) * a;      // となりの欠片との段差（割れ目に厚みが見える）
                m.translation(c.cx, c.cy, step - dent).rotateY(c.tx * tilt).rotateX(-c.ty * tilt).translate(-c.cx, -c.cy, 0F);
            }
            out[i] = m;
        }
        return out;
    }

    // ------------------------------------------------------------------ 立体を描く

    /** 光の来る向き（手前の左上から。magatsu_glass.fsh の key と同じ） */
    private static final Vector3f LIGHT = new Vector3f(-0.42F, 0.70F, 0.58F).normalize();
    private static final float FACE = 0F, REAR_FACE = 0.2F, CUT = 0.4F, BEVEL = 0.6F, POWDER = 0.8F, FANG = 1F;

    private static void solid(float t, float aspect) {
        load();
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        boolean glass = t >= 0F && !shards.isEmpty();
        float tau = slowmo(t - BURST);
        List<Matrix4f> poses = new ArrayList<>();
        if (glass) {
            Matrix4f body = body(t);
            Matrix4f[][] bent = {bitten(0, t), bitten(1, t), bitten(2, t)};
            float wide = aspect / MADE;
            for (Shard s : shards) {
                Matrix4f m = new Matrix4f(body).scale(wide, 1F, 1F);
                float dt = tau - s.start;
                if (dt > 0F) {
                    float fly = (1F - (float) Math.exp(-0.16F * dt)) / 0.16F;      // 空気で少しずつ遅くなる
                    m.translate(s.vx * fly, s.vy * fly - 0.0036F * dt * dt, s.vz * fly);
                    m.translate(s.cx, s.cy, 0F).rotate(s.spin * dt, s.axis).translate(-s.cx, -s.cy, 0F);
                }
                m.mul(bent[2][s.cell[2]]).mul(bent[1][s.cell[1]]).mul(bent[0][s.cell[0]]);
                poses.add(m);
            }
        }
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.DISTANCE_TO_ORIGIN);
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        RenderSystem.applyModelViewMatrix();
        try {
            if (glass && t >= BURST) shadows(poses, aspect);
            if (glass || copy == null) copy = copyScreen(copy);
            RenderSystem.setProjectionMatrix(new Matrix4f().setPerspective(2F * (float) Math.atan(0.5F / EYE), aspect, 0.04F, 12F), VertexSorting.DISTANCE_TO_ORIGIN);
            // 画面が大きすぎる時は、そのままの大きさで描く
            int scale = main.height <= 1300 ? 2 : 1, w = main.width * scale, h = main.height * scale;
            if (scale > 1) {
                if (fine == null || fine.width != w || fine.height != h) {
                    if (fine != null) fine.destroyBuffers();
                    fine = new TextureTarget(w, h, true, Minecraft.ON_OSX);
                }
                resize(main, fine);
                fine.bindWrite(true);
            }
            RenderSystem.depthMask(true);        // 書きこみを止めたままだと、奥行きが消えない
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            Minecraft mc = Minecraft.getInstance();
            ShaderInstance sh = GLASS;
            RenderSystem.setShader(() -> sh);
            RenderSystem.setShaderTexture(0, copy.getColorTextureId());
            RenderSystem.setShaderTexture(1, (panel != null && glass ? panel : feed).getColorTextureId());
            for (int i = 0; i < CRACKS.length; i++) {
                mc.getTextureManager().getTexture(CRACKS[i]).setFilter(true, false);
                RenderSystem.setShaderTexture(2 + i, CRACKS[i]);
            }
            sh.safeGetUniform("T").set(t);
            sh.safeGetUniform("Aspect").set(aspect);
            sh.safeGetUniform("Flash").set(mc.options.hideLightningFlash().get() ? 0.12F : 1F);
            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
            if (glass) {
                int level = t < BITE[1] ? 0 : t < BITE[2] ? 1 : 2;
                for (int i = 0; i < shards.size(); i++) {
                    Shard s = shards.get(i);
                    piece(b, s, poses.get(i), level, Mth.clamp((tau - s.start) / 3F, 0F, 1F));
                }
                powder(b, t, tau, aspect / MADE);
            }
            if (t < FANG_END) fangs(b, t, aspect);
            BufferUploader.drawWithShader(b.end());
            if (scale > 1) resize(fine, main);
        } finally {
            main.bindWrite(true);
            mv.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        }
    }

    private static void put(BufferBuilder b, float x, float y, float z, float kind, float rnd, float aux, float fly, float u, float v, float nx, float ny, float nz) {
        float l = 1F / Math.max(1e-6F, Mth.sqrt(nx * nx + ny * ny + nz * nz));
        b.vertex(x, y, z).color(kind, rnd, aux, fly).uv(u, v).overlayCoords(0).uv2(0).normal(nx * l, ny * l, nz * l).endVertex();
    }

    /** 破片 1 枚: 表（画の面）か裏、見えている側の切り口、割れた角の面取り */
    private static void piece(BufferBuilder b, Shard s, Matrix4f m, int level, float fly) {
        int n = s.x.length;
        Vector3f c = m.transformPosition(new Vector3f(s.cx, s.cy, 0F));
        if (c.z > 0.25F || c.y < -2.2F - c.z) return;                    // 目の後ろへ抜けた・下へ落ちきった
        Vector3f nm = m.transformDirection(new Vector3f(0F, 0F, 1F)).normalize();
        boolean front = nm.dot(c) < 0F;
        Vector3f[] top = new Vector3f[n], low = new Vector3f[n];
        for (int i = 0; i < n; i++) {
            top[i] = m.transformPosition(new Vector3f(s.x[i], s.y[i], 0F));
            low[i] = m.transformPosition(new Vector3f(s.x[i], s.y[i], -s.thick));
        }
        Vector3f[] shown = front ? top : low;
        float sg = front ? 1F : -1F;
        for (int k : s.tri) {
            Vector3f p = shown[k];
            put(b, p.x, p.y, p.z, front ? FACE : REAR_FACE, s.rnd, 0F, fly, s.x[k] / MADE + 0.5F, s.y[k] + 0.5F, nm.x * sg, nm.y * sg, nm.z * sg);
        }
        Vector3f o = new Vector3f(), q0 = new Vector3f(), q1 = new Vector3f();
        for (int i = 0; i < n; i++) {
            if (s.edge[i] > level) continue;                              // まだつながっている辺
            int j = (i + 1) % n;
            float ex = s.x[j] - s.x[i], ey = s.y[j] - s.y[i], l = Mth.sqrt(ex * ex + ey * ey);
            if (l < 1e-5F) continue;
            float ox = ey / l, oy = -ex / l;                              // 外向き
            float u0 = s.x[i] / MADE + 0.5F, v0 = s.y[i] + 0.5F, u1 = s.x[j] / MADE + 0.5F, v1 = s.y[j] + 0.5F;
            m.transformDirection(o.set(ox, oy, 0F)).normalize();
            if (o.dot(top[i]) < 0F) {
                Vector3f a = top[i], d = top[j], e = low[j], f = low[i];
                put(b, a.x, a.y, a.z, CUT, s.rnd, 0F, fly, u0, v0, o.x, o.y, o.z);
                put(b, d.x, d.y, d.z, CUT, s.rnd, 0F, fly, u1, v1, o.x, o.y, o.z);
                put(b, e.x, e.y, e.z, CUT, s.rnd, 1F, fly, u1, v1, o.x, o.y, o.z);
                put(b, a.x, a.y, a.z, CUT, s.rnd, 0F, fly, u0, v0, o.x, o.y, o.z);
                put(b, e.x, e.y, e.z, CUT, s.rnd, 1F, fly, u1, v1, o.x, o.y, o.z);
                put(b, f.x, f.y, f.z, CUT, s.rnd, 1F, fly, u0, v0, o.x, o.y, o.z);
            }
            // 面取り: 角に沿った細い帯。面から外へ傾いた向きを持つので、光の当たる角だけが光る
            float w = s.bevel * (0.6F + 0.8F * ((i * 37 + 11) % 7) / 6F), in = Math.min(w, l * 0.3F) / l, z = front ? 0.0007F : -s.thick - 0.0007F;
            m.transformPosition(q0.set(s.x[i] - ox * w + ex * in, s.y[i] - oy * w + ey * in, z));
            m.transformPosition(q1.set(s.x[j] - ox * w - ex * in, s.y[j] - oy * w - ey * in, z));
            Vector3f a = m.transformPosition(new Vector3f(s.x[i], s.y[i], z)), d = m.transformPosition(new Vector3f(s.x[j], s.y[j], z));
            float bx = nm.x * sg + o.x * 0.95F, by = nm.y * sg + o.y * 0.95F, bz = nm.z * sg + o.z * 0.95F;
            put(b, a.x, a.y, a.z, BEVEL, s.rnd, 0F, fly, u0, v0, bx, by, bz);
            put(b, d.x, d.y, d.z, BEVEL, s.rnd, 0F, fly, u1, v1, bx, by, bz);
            put(b, q1.x, q1.y, q1.z, BEVEL, s.rnd, 1F, fly, u1, v1, bx, by, bz);
            put(b, a.x, a.y, a.z, BEVEL, s.rnd, 0F, fly, u0, v0, bx, by, bz);
            put(b, q1.x, q1.y, q1.z, BEVEL, s.rnd, 1F, fly, u1, v1, bx, by, bz);
            put(b, q0.x, q0.y, q0.z, BEVEL, s.rnd, 1F, fly, u0, v0, bx, by, bz);
        }
    }

    private static void powder(BufferBuilder b, float t, float tau, float wide) {
        Vector3f e0 = new Vector3f(), e1 = new Vector3f(), e2 = new Vector3f(), nm = new Vector3f();
        for (int i = 0; i < grains.size(); i++) {
            Grain g = grains.get(i);
            float dt = (i < 120 ? t : tau) - g.start;
            if (dt <= 0F || dt > 34F) continue;
            float fly = (1F - (float) Math.exp(-0.14F * dt)) / 0.14F;
            float x = (g.x + g.vx * fly) * wide, y = g.y + g.vy * fly - 0.0028F * dt * dt, z = g.vz * fly - EYE;
            if (z > -0.10F || y < 0.75F * z) continue;
            Matrix3f rot = new Matrix3f().rotation(g.phase + g.spin * dt, g.axis);
            rot.transform(e0.set(g.size, 0F, 0F));
            rot.transform(e1.set(-0.6F * g.size, 0.8F * g.size, 0F));
            rot.transform(e2.set(-0.3F * g.size, -0.9F * g.size, 0F));
            rot.transform(nm.set(0F, 0F, 1F));
            for (Vector3f e : new Vector3f[]{e0, e1, e2}) put(b, x + e.x, y + e.y, z + e.z, POWDER, 0F, 0F, 1F, 0F, 0F, nm.x, nm.y, nm.z);
        }
    }

    /** 破片が、奥の画面に落とす影（少しずつずらして重ね、輪郭をぼかす） */
    private static void shadows(List<Matrix4f> poses, float aspect) {
        flatState();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        float wall = -EYE - 0.32F;
        Vector3f p = new Vector3f();
        for (int k = 0; k < 4; k++) {
            float lx = LIGHT.x + 0.13F * (k % 2 == 0 ? 1 : -1), ly = LIGHT.y + 0.13F * (k < 2 ? 1 : -1);
            for (int i = 0; i < poses.size(); i++) {
                Shard s = shards.get(i);
                Matrix4f m = poses.get(i);
                m.transformPosition(p.set(s.cx, s.cy, 0F));
                float a = 0.17F * Mth.clamp(1F - (p.z - wall - 0.3F) / 0.8F, 0F, 1F);
                if (a <= 0.004F) continue;
                for (int v : s.tri) {
                    m.transformPosition(p.set(s.x[v], s.y[v], 0F));
                    float f = (p.z - wall) / LIGHT.z, q = EYE / -wall * 2F;
                    b.vertex((p.x - lx * f) * q / aspect, (p.y - ly * f) * q, 0F).color(0.01F, 0F, 0.02F, a).endVertex();
                }
            }
        }
        BufferUploader.drawWithShader(b.end());
    }

    // ------------------------------------------------------------------ 噛む牙（立体）

    /** 口の開き: 1.75 = 画面の外、0 = 閉じきった */
    private static float gape(float t) {
        float[] shut = {0.9F, 0.6F, 0.8F}, back = {3.6F, 3.4F, 3.0F};
        float open = 1.75F;
        for (int i = 0; i < 3; i++) {
            float c = smooth((t - BITE[i] + 2.4F) / 2.4F), o = smooth((t - BITE[i] - shut[i]) / back[i]);
            open = Math.min(open, Mth.lerp(c * c * (1F - o * (2F - o)), 1.75F, -0.06F));
        }
        return open;
    }

    private static float hash(int i) {
        float v = (float) Math.sin(i * 127.1 + 11.7) * 43758.547F;
        return v - (float) Math.floor(v);
    }

    private static void fangs(BufferBuilder b, float t, float aspect) {
        float open = gape(t);
        if (open > 1.70F) return;
        float shut = 1F - (open + 0.06F) / 1.81F;
        row(b, 17, open + 0.20F, 0.06F, t * 0.012F, shut, 0.75F, 40);        // 奥の列
        row(b, 11, open, 0.20F, -t * 0.02F, shut, 1F, 7);                    // 手前の列
        // 歯ぐき: 牙の根もとの、赤黒い肉の輪
        int n = 64, rings = 6;
        float in = Math.max(0.80F, open + 0.95F);
        Vector3f[][] p = new Vector3f[rings + 1][n + 1];
        for (int i = 0; i <= rings; i++) {
            for (int j = 0; j <= n; j++) {
                double a = j * Math.PI * 2 / n;
                float lump = 0.045F * (float) (Math.sin(a * 11 + 1.3) + 0.6 * Math.sin(a * 17 + i * 1.7) + 0.4 * Math.sin(a * 29 - i));
                float r = in + i * 0.24F + lump * (i == 0 ? 1F : 0.4F);
                float z = -EYE + 0.10F + 0.17F * (float) Math.sin(Math.min(1F, i / 2.2F) * Math.PI * 0.5) + lump;
                p[i][j] = new Vector3f((float) Math.cos(a) * r, (float) Math.sin(a) * r, z);
            }
        }
        for (int i = 0; i < rings; i++) for (int j = 0; j < n; j++) patch(b, p, i, j, 1F, 0F, 0F, (i + 0.5F) * 0.3F);
    }

    /** 輪に並んだ牙。根もとは太く、先は細く、内へ・奥へ反って、ガラスに突き立つ */
    private static void row(BufferBuilder b, int n, float open, float lift, float turn, float shut, float scale, int seed) {
        int segs = 9, sides = 12;
        for (int f = 0; f < n; f++) {
            float len = 0.65F + 0.7F * hash(seed + f), base = open + 1.20F, tip = open - 0.42F * len;
            double a = (f + 0.5 + 0.25 * (hash(seed + f + 90) - 0.5)) / n * Math.PI * 2 + turn;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a), wide = (float) (Math.PI * 2 / n) * Math.max(0.46F, base) * 0.56F * scale;
            wide = Math.min(wide, 0.62F * scale);
            float z0 = -EYE + lift, z1 = -EYE + Mth.lerp(shut, lift + 0.16F, -0.05F);
            Vector3f[][] p = new Vector3f[segs + 1][sides + 1];
            for (int i = 0; i <= segs; i++) {
                float u = i / (float) segs, r = Mth.lerp(u, base, tip), arch = 0.13F * scale * (float) Math.sin(Math.PI * Math.min(1F, u * 1.1F));
                float w = wide * (float) Math.pow(1F - u, 0.82F) + 0.0015F, z = Mth.lerp(u * u, z0, z1) + arch;
                float bend = 0.05F * (hash(seed + f + 50) - 0.5F) * u * u;
                for (int j = 0; j <= sides; j++) {
                    double th = j * Math.PI * 2 / sides;
                    // 断面は、手前に稜のある、つぶれた円
                    float sx = (float) Math.cos(th) * w + bend, sz = (float) Math.sin(th) * w * 0.72F * (1F + 0.22F * (float) Math.max(0, Math.sin(th)));
                    p[i][j] = new Vector3f(ca * r - sa * sx, sa * r + ca * sx, z + sz);
                }
            }
            for (int i = 0; i < segs; i++) for (int j = 0; j < sides; j++) patch(b, p, i, j, 0.9F * hash(seed + f + 20), i / (float) segs, 1F / segs, f * 0.37F);
        }
    }

    /** 網の目 1 つ。角ごとの向きを、まわりの点から出して、なめらかに見せる */
    private static void patch(BufferBuilder b, Vector3f[][] p, int i, int j, float rnd, float u0, float du, float tex) {
        int[][] q = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j}, {i + 1, j + 1}, {i, j + 1}};
        int I = p.length - 1, J = p[0].length - 1;
        Vector3f a = new Vector3f(), c = new Vector3f();
        for (int[] k : q) {
            int x = k[0], y = k[1];
            p[Math.min(I, x + 1)][y].sub(p[Math.max(0, x - 1)][y], a);
            p[x][y == J ? 1 : y + 1].sub(p[x][y == 0 ? J - 1 : y - 1], c);
            a.cross(c);
            Vector3f v = p[x][y];
            if (a.lengthSquared() < 1e-14F) a.set(0F, 0F, 1F);
            // 裏返っていたら、外（手前）を向かせる
            Vector3f mid = p[x][0].add(p[x][J / 2], new Vector3f()).mul(0.5F);
            boolean flesh = du == 0F;
            if (flesh ? a.z < 0F : a.dot(v.x - mid.x, v.y - mid.y, v.z - mid.z) < 0F) a.negate();
            put(b, v.x, v.y, v.z, FANG, rnd, u0 + (x - i) * du, 0F, tex + y / (float) J, (x + u0) * 0.4F, a.x, a.y, a.z);
        }
    }
}
