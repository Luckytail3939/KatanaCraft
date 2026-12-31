package luckytail.katanacraft.client.meishi;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.client.ult.FxTypes;
import luckytail.katanacraft.combat.MeishiTechs;
import luckytail.katanacraft.combat.YomigaeriManager;
import luckytail.katanacraft.network.S2CMeishiPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

import static luckytail.katanacraft.combat.YomigaeriManager.*;

/**
 * 奥義「冥糸・黄泉還り」（クライアント側）。
 *  - ムービー: 刀を腰へ引き、左手をかざすと黒い門が開く → 踏み込んで刀を手首まで突き入れる → 引き抜くと大太刀 → 斬り上げて掲げる（技名）
 *  - 強化中: 大太刀のモデル（ItemProperties "katanacraft:odachi"）、刀身から黒い靄
 *  - 強化版 黄泉刃: 刀身が赤黒く光る（赤黒い大太刀のモデル）。カメラは動かさない（一人称のまま）
 *  - 強化版 月輪八脚: 12本の脚の演出カメラ
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class YomigaeriClient {
    private YomigaeriClient() {}

    private static final class Movie {
        final int casterId;
        final long start;
        final Vec3 pos;
        final float yaw;
        final int len;
        final java.util.Set<Integer> fired = new java.util.HashSet<>();
        Movie(int casterId, long start, Vec3 pos, float yaw, int len) {
            this.casterId = casterId;
            this.start = start;
            this.pos = pos;
            this.yaw = yaw;
            this.len = len;
        }
        float time(float partial) {
            return ClientKatanaState.clientTicks - start + partial;
        }
        Vec3 fwd() {
            float r = yaw * Mth.DEG_TO_RAD;
            return new Vec3(-Mth.sin(r), 0, Mth.cos(r));
        }
        Vec3 right() {
            Vec3 f = fwd();
            return new Vec3(-f.z, 0, f.x);
        }
        /** 黒い門の中心（動かない。突き入れた手首もここに来る） */
        Vec3 gate() {
            return pos.add(fwd().scale(GATE_DIST)).add(right().scale(GATE_SIDE)).add(0, GATE_Y, 0);
        }
    }

    private static final Map<Integer, Movie> MOVIES = new HashMap<>();
    /** 大太刀・赤黒く光る間の終わり（clientTicks） */
    private static final Map<Integer, Long> ODACHI = new HashMap<>();
    private static final Map<Integer, Long> CRIMSON_END = new HashMap<>();

    // ------------------------------------------------------------------ 通信

    public static void handle(S2CMeishiPacket p) {
        Minecraft mc = Minecraft.getInstance();
        long now = ClientKatanaState.clientTicks;
        Entity e = mc.level == null ? null : mc.level.getEntity(p.casterId);
        switch (p.kind) {
            case S2CMeishiPacket.YOMIGAERI_MOVIE -> {
                Movie m = new Movie(p.casterId, now, new Vec3(p.x, p.y, p.z), p.f1, p.a);
                MOVIES.put(p.casterId, m);
                if (e instanceof Player pl) {
                    luckytail.katanacraft.client.ClientDrawState.forceDraw(pl, 0, p.a + 4);
                    // 直立: 今の動きを止める
                    luckytail.katanacraft.client.KatanaAnimationHooks.stop(pl, 4);
                    if (pl == mc.player) {
                        startCamera(now, p.a, YomigaeriClient::movieShot);
                        lockYaw = p.f1;
                    }
                }
            }
            case S2CMeishiPacket.ODACHI -> {
                if (p.a > 0) ODACHI.put(p.casterId, now + p.a);
                else {
                    ODACHI.remove(p.casterId);
                    CRIMSON_END.remove(p.casterId);
                }
            }
            case S2CMeishiPacket.CRIMSON -> {
                if (p.a > 0) CRIMSON_END.put(p.casterId, now + p.a);
                else CRIMSON_END.remove(p.casterId);
            }
            default -> { }
        }
    }

    /** 強化した月輪八脚（MeishiFx から）: 12本の脚の演出カメラ */
    static void getsurinMovie(S2CMeishiPacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || p.casterId != mc.player.getId()) return;
        Vec3 pos = new Vec3(p.x, p.y, p.z);
        float yaw = p.f2;
        startCamera(ClientKatanaState.clientTicks, MeishiTechs.GETSURIN_TICKS + 6, (t, partial) -> getsurinShot(pos, yaw, t));
        lockYaw = yaw;
    }

    /** 刀のモデル: 0 = ふつう / 0.5 = 大太刀 / 1 = 赤黒く光る大太刀 */
    public static float odachiState(LivingEntity e) {
        if (e == null) return 0F;
        long now = ClientKatanaState.clientTicks;
        // 黒い門に手首まで包まれている間は、刀は見えない（門の中で大太刀になる）
        Movie mv = MOVIES.get(e.getId());
        if (mv != null) {
            float t = mv.time(0);
            if (t >= INSERT + INSERT_LEN - 1 && t < PULL) return 0.25F;
        }
        Long c = CRIMSON_END.get(e.getId());
        if (c != null && c > now) return 1F;
        Long o = ODACHI.get(e.getId());
        return o != null && o > now ? 0.5F : 0F;
    }

    /** 手に持つモデルの選び方（models/item/<刀>.json の odachi。冥糸以外の刀も、冥糸の大太刀になる）。自分の一人称だけ、刀身の長いモデルにする */
    public static float odachiModel(LivingEntity e) {
        float s = odachiState(e);
        if (s < 0.5F) return s;
        Minecraft mc = Minecraft.getInstance();
        boolean fp = e == mc.player && mc.options.getCameraType().isFirstPerson();
        return s >= 1F ? (fp ? 1F : 0.8F) : (fp ? 0.6F : 0.5F);
    }

    /** 自分のムービーの最中（操作できない） */
    public static boolean localActive() {
        return camActive();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        MOVIES.clear();
        ODACHI.clear();
        CRIMSON_END.clear();
        endCamera();
    }

    // ------------------------------------------------------------------ 毎tick: 動き・音・靄

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        long now = ClientKatanaState.clientTicks;
        ODACHI.values().removeIf(end -> end < now - 2);
        CRIMSON_END.values().removeIf(end -> end < now - 2);
        MOVIES.values().removeIf(m -> now - m.start > m.len + 30);
        RandomSource r = mc.level.random;
        for (Movie m : MOVIES.values()) {
            float t = m.time(0);
            Entity e = mc.level.getEntity(m.casterId);
            Player pl = e instanceof Player pp ? pp : null;
            // 体の動き: 構え → 突き入れ → 引き抜き → 斬り上げ → 掲げる（一つのアニメーション）
            if (pl != null) {
                if (t >= READY && m.fired.add(2)) luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl, "yomigaeri_insert", 3);
                if (t >= MOVIE - 2 && m.fired.add(5)) luckytail.katanacraft.client.KatanaAnimationHooks.stop(pl, 10);
            }
            // 門が開くまで: 黒い靄と魂が、まわりから体へ吸い寄せられる
            if (t < GATE_T) {
                Vec3 hand = m.pos.add(m.right().scale(0.35)).add(0, 1.0, 0);
                for (int i = 0; i < 3; i++) {
                    double a = r.nextDouble() * Math.PI * 2, d = 2.5 + r.nextDouble() * 2;
                    Vec3 from = hand.add(Math.cos(a) * d, (r.nextDouble() - 0.3) * 2, Math.sin(a) * d);
                    Vec3 v = hand.subtract(from).scale(0.12);
                    mc.level.addParticle(i == 0 ? ParticleTypes.SOUL : ParticleTypes.SQUID_INK, from.x, from.y, from.z, v.x, v.y, v.z);
                }
            }
            // 門が開いている間: 縁から魂と黒い靄がこぼれる
            if (t > GATE_T && t < PULL + REVEAL_LEN) {
                Vec3 g = m.gate();
                float R = gateR(t);
                for (int i = 0; i < 2; i++) {
                    double a = r.nextDouble() * Math.PI * 2;
                    Vec3 sp = g.add(m.right().scale(Math.cos(a) * R)).add(0, Math.sin(a) * R, 0);
                    mc.level.addParticle(r.nextBoolean() ? ParticleTypes.SOUL : ParticleTypes.SQUID_INK, sp.x, sp.y, sp.z,
                            -m.fwd().x * 0.03, 0.01, -m.fwd().z * 0.03);
                }
            }
        }
        // 強化中: 刀身から黒い靄（赤黒く光る間は赤い火の粉も）
        for (Map.Entry<Integer, Long> en : ODACHI.entrySet()) {
            if (en.getValue() < now) continue;
            Entity e = mc.level.getEntity(en.getKey());
            if (!(e instanceof Player pl) || !luckytail.katanacraft.client.ClientDrawState.isDrawn(pl)) continue;
            boolean first = pl == mc.player && mc.options.getCameraType().isFirstPerson();
            boolean crimson = odachiState(pl) >= 1F;
            float yaw = pl.getYRot() * Mth.DEG_TO_RAD;
            Vec3 f = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw)), rt = new Vec3(-f.z, 0, f.x);
            Vec3 hand = pl.position().add(rt.scale(0.4)).add(0, 1.0, 0).add(f.scale(0.2));
            Vec3 tip = hand.add(f.scale(first ? 2.6 : 2.2)).add(0, first ? 0.3 : 0.9, 0);
            int n = first ? 1 : 3;
            for (int i = 0; i < n; i++) {
                double u = 0.2 + r.nextDouble() * 0.8;
                Vec3 sp = hand.lerp(tip, u).add((r.nextDouble() - 0.5) * 0.2, (r.nextDouble() - 0.5) * 0.2, (r.nextDouble() - 0.5) * 0.2);
                mc.level.addParticle(luckytail.katanacraft.particle.FxParticleOptions.of(luckytail.katanacraft.registry.ModParticles.ASH,
                        crimson ? 0x1A0306 : 0x0A0410, 0.25F + r.nextFloat() * 0.25F, 18 + r.nextInt(12)), sp.x, sp.y, sp.z, 0, 0.03, 0);
                if (crimson && r.nextInt(2) == 0) mc.level.addParticle(luckytail.katanacraft.particle.FxParticleOptions.of(
                        luckytail.katanacraft.registry.ModParticles.GLOW, 0xE01828, 0.12F + r.nextFloat() * 0.1F, 10 + r.nextInt(8)), sp.x, sp.y, sp.z, 0, 0.02, 0);
            }
        }
    }

    // ------------------------------------------------------------------ 描画: 黒い門（歪んだ空間）

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (MOVIES.isEmpty() || luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        VertexConsumer dv = buf.getBuffer(FxTypes.DARK);
        for (Movie m : MOVIES.values()) gate(ps, dv, cam, m, m.time(partial), false);
        buf.endBatch(FxTypes.DARK);
        VertexConsumer gv = buf.getBuffer(FxTypes.GLOW);
        for (Movie m : MOVIES.values()) gate(ps, gv, cam, m, m.time(partial), true);
        buf.endBatch(FxTypes.GLOW);
    }

    private static float k(float t, float a, float len) {
        float x = Mth.clamp((t - a) / len, 0F, 1F);
        return x * x * (3 - 2 * x);
    }

    /** 門の開き（0..1） */
    private static float gateOpen(float t) {
        return k(t, GATE_T, GATE_OPEN) * (1 - k(t, PULL + REVEAL_LEN - 3, 6));
    }

    /** 門の半径（大太刀になる瞬間に脈打つ） */
    private static float gateR(float t) {
        float bump = t >= PULL && t < PULL + 8 ? Mth.sin((t - PULL) / 8F * Mth.PI) : 0F;
        float hold = t >= INSERT + INSERT_LEN && t < PULL ? 0.06F * Mth.sin(t * 0.9F) : 0F;
        return 1.0F * (0.3F + 0.7F * gateOpen(t)) * (1F + 0.35F * bump + hold);
    }

    private static float gateWob(float a, float t, float ph) {
        return 1F + 0.07F * Mth.sin(5F * a + t * 0.25F + ph) + 0.05F * Mth.sin(9F * a - t * 0.37F + ph * 2F) + 0.03F * Mth.sin(13F * a + t * 0.6F);
    }

    /**
     * 黒い門: 神刻断ちの門と同じ作り（手前へ少し盛り上がる水面・縁・内から外へ広がる波紋）で、色は黒。
     * 水面は濃い黒なので、門の向こうへ入った刀身は隠れる。まわりの空間の歪みは onRenderWarp
     */
    private static void gate(PoseStack ps, VertexConsumer vc, Vec3 cam, Movie mv, float t, boolean glow) {
        float open = gateOpen(t);
        if (open <= 0.01F) return;
        Vec3 c = mv.gate().subtract(cam);
        Vec3 n = mv.fwd().scale(-1);   // こちら（体の方）を向く
        Vec3 e1 = mv.right(), e2 = new Vec3(0, 1, 0);
        float r = gateR(t);
        Matrix4f m = ps.last().pose();
        int N = 24;
        float ph = (mv.casterId % 100) * 0.1F;
        // 刀が入っている間は、水面が手前へ少し盛り上がり、波紋が速くなる
        float ready = t >= INSERT + INSERT_LEN && t < PULL + 2 ? 0.5F + 0.5F * k(t, INSERT + INSERT_LEN, PULL - INSERT - INSERT_LEN) : 0F;
        Vec3 bulge = c.add(n.scale(r * (0.08F + 0.1F * ready)));
        Vec3 prev = null;
        for (int i = 0; i <= N; i++) {
            float a = i / (float) N * Mth.TWO_PI;
            float wob = 1F + 0.05F * Mth.sin(5F * a + t * 0.35F + ph);
            Vec3 p = c.add(e1.scale(Mth.cos(a) * r * wob)).add(e2.scale(Mth.sin(a) * r * wob));
            if (prev != null) {
                Vec3 po = prev.add(prev.subtract(c).normalize().scale(0.3 * r)), pp = p.add(p.subtract(c).normalize().scale(0.3 * r));
                if (!glow) {
                    // 水面（黒。中ほどほど濃い）と縁（黒い帯）
                    quad(m, vc, bulge, bulge, p, prev, 0.01F, 0F, 0.02F, 0.97F * open, 0.9F * open);
                    quad(m, vc, prev, p, pp, po, 0.0F, 0F, 0.01F, 0.92F * open, 0.92F * open);
                } else {
                    // 縁のごく淡い光（暗い所でも門の形が分かるように）
                    quad(m, vc, po, pp, pp.add(p.subtract(c).normalize().scale(0.08 * r)), po.add(prev.subtract(c).normalize().scale(0.08 * r)),
                            0.45F, 0.3F, 0.6F, 0.35F * open, 0F);
                }
            }
            prev = p;
        }
        if (!glow) return;
        // 内側から外へ広がる波紋（3つ。包み込んでいる間は速い）
        float speed = 0.06F + 0.12F * ready;
        for (int j = 0; j < 3; j++) {
            float fr = (t * speed + j / 3F + ph) % 1F;
            Vec3 rc = c.add(n.scale(r * 0.15F * (1F - fr)));
            ring(m, vc, rc, e1, e2, r * fr, 0.04F + 0.06F * (1F - fr), 0.55F, 0.45F, 0.7F, Mth.sin(fr * Mth.PI) * open * (0.35F + 0.25F * ready), t, ph + j);
        }
    }

    /** うねる輪（e1・e2 の面。w = 太さ） */
    private static void ring(Matrix4f m, VertexConsumer vc, Vec3 c, Vec3 e1, Vec3 e2, float r, float w, float cr, float cg, float cb, float al,
                             float t, float ph) {
        if (al <= 0.01F || r <= 0.02F) return;
        int n = 32;
        for (int i = 0; i < n; i++) {
            float a0 = i / (float) n * Mth.TWO_PI, a1 = (i + 1) / (float) n * Mth.TWO_PI;
            float w0 = gateWob(a0, t, ph), w1 = gateWob(a1, t, ph);
            Vec3 d0 = e1.scale(Mth.cos(a0) * w0).add(e2.scale(Mth.sin(a0) * w0)), d1 = e1.scale(Mth.cos(a1) * w1).add(e2.scale(Mth.sin(a1) * w1));
            quad(m, vc, c.add(d0.scale(r - w)), c.add(d1.scale(r - w)), c.add(d1.scale(r)), c.add(d0.scale(r)), cr, cg, cb, al * 0.4F, al);
            quad(m, vc, c.add(d0.scale(r)), c.add(d1.scale(r)), c.add(d1.scale(r + w * 2.5)), c.add(d0.scale(r + w * 2.5)), cr, cg, cb, al, 0F);
        }
    }

    // ------------------------------------------------------------------ 門のまわりの空間のゆがみ（神刻断ちの鎖の門と同じ）

    private static com.mojang.blaze3d.pipeline.TextureTarget dispTarget, warpCopy;

    @SubscribeEvent
    public static void onRenderWarp(RenderLevelStageEvent event) {
        if (MOVIES.isEmpty() || luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        net.minecraft.client.renderer.ShaderInstance warp = luckytail.katanacraft.client.shinkoku.ShinkokuClient.WARP_SHADER;
        net.minecraft.client.renderer.ShaderInstance dispSh = luckytail.katanacraft.client.shinkoku.ShinkokuClient.GATE_DISP_SHADER;
        if (warp == null || dispSh == null) return;
        Minecraft mc = Minecraft.getInstance();
        float partial = event.getPartialTick();
        net.minecraft.client.Camera camera = event.getCamera();
        Vec3 cp = camera.getPosition();
        Matrix4f view = new Matrix4f().rotation(com.mojang.math.Axis.ZP.rotationDegrees(director != null ? cRoll : 0F))
                .rotate(com.mojang.math.Axis.XP.rotationDegrees(camera.getXRot()))
                .rotate(com.mojang.math.Axis.YP.rotationDegrees(camera.getYRot() + 180F));
        Matrix4f vp = new Matrix4f(event.getProjectionMatrix()).mul(view);
        org.joml.Vector3f lv = camera.getLeftVector(), uv = camera.getUpVector();
        Vec3 right = new Vec3(-lv.x(), -lv.y(), -lv.z()), up = new Vec3(uv.x(), uv.y(), uv.z());
        com.mojang.blaze3d.pipeline.RenderTarget main = mc.getMainRenderTarget();
        int w = Math.max(1, main.width / 2), h = Math.max(1, main.height / 2);
        com.mojang.blaze3d.vertex.BufferBuilder b = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
        b.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR_TEX);
        int count = 0;
        float tMax = 0;
        for (Movie mv : MOVIES.values()) {
            float t = mv.time(partial);
            float open = gateOpen(t);
            if (open <= 0.02F || mv.pos.distanceToSqr(cp) > 64 * 64) continue;
            tMax = t;
            Vec3 p = mv.gate().subtract(cp);
            float R = gateR(t) * 2.6F;
            Vec3 rx = right.scale(R), uy = up.scale(R);
            Vec3[] q = {p.subtract(rx).subtract(uy), p.add(rx).subtract(uy), p.add(rx).add(uy), p.subtract(rx).add(uy)};
            float[][] tc = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
            float[][] nd = new float[4][];
            boolean ok = true;
            for (int k = 0; k < 4; k++) {
                org.joml.Vector4f v = vp.transform(new org.joml.Vector4f((float) q[k].x, (float) q[k].y, (float) q[k].z, 1F));
                if (v.w <= 0.1F) {
                    ok = false;
                    break;
                }
                nd[k] = new float[] {v.x / v.w, v.y / v.w};
            }
            if (!ok) continue;
            float s = open * (t >= INSERT + INSERT_LEN && t < PULL + 6 ? 1.3F : 1F);
            for (int k = 0; k < 4; k++) b.vertex(nd[k][0], nd[k][1], 0).color(0.3F, 0F, 0F, Math.min(1F, s)).uv(tc[k][0], tc[k][1]).endVertex();
            count++;
        }
        if (count == 0) {
            b.end().release();
            return;
        }
        if (dispTarget == null || dispTarget.width != w || dispTarget.height != h) {
            if (dispTarget != null) dispTarget.destroyBuffers();
            dispTarget = new com.mojang.blaze3d.pipeline.TextureTarget(w, h, false, Minecraft.ON_OSX);
            dispTarget.setFilterMode(org.lwjgl.opengl.GL11.GL_LINEAR);
        }
        dispTarget.setClearColor(0.5F, 0.5F, 0F, 1F);
        dispTarget.clear(Minecraft.ON_OSX);
        dispTarget.bindWrite(true);
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        com.mojang.blaze3d.systems.RenderSystem.disableCull();
        com.mojang.blaze3d.systems.RenderSystem.setShader(() -> dispSh);
        dispSh.safeGetUniform("Time").set(tMax / 20F);
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(b.end());
        // 画面を写して、ずらしながら描き戻す
        if (warpCopy == null || warpCopy.width != main.width || warpCopy.height != main.height) {
            if (warpCopy != null) warpCopy.destroyBuffers();
            warpCopy = new com.mojang.blaze3d.pipeline.TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
            warpCopy.setFilterMode(org.lwjgl.opengl.GL11.GL_LINEAR);
        }
        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, warpCopy.frameBufferId);
        com.mojang.blaze3d.platform.GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, warpCopy.width, warpCopy.height,
                org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT, org.lwjgl.opengl.GL11.GL_NEAREST);
        main.bindWrite(true);
        com.mojang.blaze3d.systems.RenderSystem.depthMask(false);
        com.mojang.blaze3d.systems.RenderSystem.setShader(() -> warp);
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, warpCopy.getColorTextureId());
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(1, dispTarget.getColorTextureId());
        warp.safeGetUniform("C").set(0.5F, 0.5F);
        warp.safeGetUniform("A").set(0F, 0F);
        warp.safeGetUniform("B").set(0F, 0F);
        warp.safeGetUniform("Band").set(0F);
        warp.safeGetUniform("Ripple").set(0F);
        warp.safeGetUniform("DispOn").set(1F);
        warp.safeGetUniform("Strength").set(0F);
        warp.safeGetUniform("Time").set(tMax / 20F);
        warp.safeGetUniform("Aspect").set(main.width / (float) Math.max(1, main.height));
        com.mojang.blaze3d.vertex.BufferBuilder fb = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
        fb.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX);
        fb.vertex(-1, -1, 0).uv(0, 0).endVertex();
        fb.vertex(1, -1, 0).uv(1, 0).endVertex();
        fb.vertex(1, 1, 0).uv(1, 1).endVertex();
        fb.vertex(-1, 1, 0).uv(0, 1).endVertex();
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(fb.end());
        com.mojang.blaze3d.systems.RenderSystem.enableCull();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(true);
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
    }

    private static void quad(Matrix4f m, VertexConsumer vc, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float r, float g, float bl, float a0, float a1) {
        vc.vertex(m, (float) a.x, (float) a.y, (float) a.z).color(r, g, bl, a0).endVertex();
        vc.vertex(m, (float) b.x, (float) b.y, (float) b.z).color(r, g, bl, a0).endVertex();
        vc.vertex(m, (float) c.x, (float) c.y, (float) c.z).color(r, g, bl, a1).endVertex();
        vc.vertex(m, (float) d.x, (float) d.y, (float) d.z).color(r, g, bl, a1).endVertex();
    }

    // ================================================================== カメラ（ムービー）

    /** カメラの一場面 */
    public record Shot(int id, Vec3 pos, Vec3 look, float fov, float follow, float roll, float shake) {}

    /** 技名など、黒帯の上に描くもの（t = ムービーが始まってからの tick） */
    public interface Overlay {
        void draw(net.minecraft.client.gui.GuiGraphics g, int w, int h, float t);
    }

    private static Overlay overlay;

    /** 他の奥義のムービー（水蛟ノ匣）から使う */
    public static void startCamera(long start, int len, float yaw, Director d, Overlay o) {
        startCamera(start, len, d);
        lockYaw = yaw;
        overlay = o;
    }

    public interface Director {
        Shot shot(float t, float partial);

        /** カメラが壁に入らないように調べる、始まりの点（ふつうは撃った者の顔。遠くを映す場面では、映す物の所） */
        default Vec3 anchor(Vec3 player) {
            return player;
        }
    }

    private static Director director;
    /** カメラの間、自分の体を向ける向き */
    private static float lockYaw;
    private static long camStart;
    private static int camLen;
    private static net.minecraft.world.entity.Marker cam;
    private static float camEye, cYaw, cPitch, cRoll, cFov;
    private static Vec3 smPos, smLook;
    private static int lastShot = -1;
    private static float lastFrame = -1;
    private static net.minecraft.client.CameraType savedType;

    static boolean camActive() {
        return director != null;
    }

    private static float camTime(float partial) {
        return ClientKatanaState.clientTicks - camStart + partial;
    }

    private static void startCamera(long start, int len, Director d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (director == null) savedType = mc.options.getCameraType();
        director = d;
        overlay = null;
        camStart = start;
        camLen = len;
        camEye = mc.player.getEyeHeight();
        cam = new net.minecraft.world.entity.Marker(net.minecraft.world.entity.EntityType.MARKER, mc.level) {
            @Override
            protected float getEyeHeight(net.minecraft.world.entity.Pose pose, net.minecraft.world.entity.EntityDimensions dims) {
                return camEye;
            }
        };
        cam.refreshDimensions();
        smPos = mc.player.getEyePosition();
        smLook = smPos.add(mc.player.getViewVector(1F).scale(6));
        cFov = (float) (double) mc.options.fov().get();
        lastShot = -1;
        lastFrame = -1;
        mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        mc.setCameraEntity(cam);
    }

    private static void endCamera() {
        if (director == null) return;
        Minecraft mc = Minecraft.getInstance();
        director = null;
        overlay = null;
        cam = null;
        cRoll = 0F;
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (savedType != null) mc.options.setCameraType(savedType);
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || director == null || cam == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.player.isAlive()) {
            endCamera();
            return;
        }
        float t = camTime(event.renderTickTime);
        if (t >= camLen) {
            endCamera();
            return;
        }
        if (mc.getCameraEntity() != cam) mc.setCameraEntity(cam);
        // 体の向きを固定（刀が敵の方＝門の方を向き続ける）
        Player me = mc.player;
        me.setYRot(lockYaw);
        me.yRotO = lockYaw;
        me.yBodyRot = me.yBodyRotO = lockYaw;
        me.yHeadRot = me.yHeadRotO = lockYaw;
        me.setXRot(0F);
        me.xRotO = 0F;
        float dt = lastFrame < 0 ? 1F : Mth.clamp(t - lastFrame, 0F, 2F);
        lastFrame = t;
        Shot sh = director.shot(t, event.renderTickTime);
        Vec3 anchor = director.anchor(mc.player.position().add(0, 1.4, 0));
        Vec3 wantPos = unclip(anchor, sh.pos());
        if (sh.id() != lastShot) {
            lastShot = sh.id();
            smPos = wantPos;
            smLook = sh.look();
            cFov = sh.fov();
        }
        float kk = 1F - (float) Math.pow(1F - sh.follow(), dt);
        smPos = smPos.add(wantPos.subtract(smPos).scale(kk));
        smLook = smLook.add(sh.look().subtract(smLook).scale(Math.min(1F, kk * 1.5F)));
        cFov = Mth.lerp(Math.min(1F, kk), cFov, sh.fov());
        cRoll = sh.roll();
        double feetY = smPos.y - camEye;
        cam.setPos(smPos.x, feetY, smPos.z);
        cam.xo = cam.xOld = smPos.x;
        cam.yo = cam.yOld = feetY;
        cam.zo = cam.zOld = smPos.z;
        Vec3 d = smLook.subtract(smPos);
        double hz = Math.sqrt(d.x * d.x + d.z * d.z);
        cYaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
        cPitch = (float) (-Mth.atan2(d.y, hz) * Mth.RAD_TO_DEG);
        if (sh.shake() > 0) {
            cYaw += (float) Math.sin(t * 7.3) * sh.shake();
            cPitch += (float) Math.cos(t * 9.1) * sh.shake();
        }
        cam.setYRot(cYaw);
        cam.setXRot(cPitch);
        cam.yRotO = cYaw;
        cam.xRotO = cPitch;
    }

    /** 壁の中に入らないよう、anchor から want までの間で止める */
    private static Vec3 unclip(Vec3 anchor, Vec3 want) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return want;
        var hit = mc.level.clip(new net.minecraft.world.level.ClipContext(anchor, want, net.minecraft.world.level.ClipContext.Block.VISUAL,
                net.minecraft.world.level.ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) return want;
        Vec3 dir = want.subtract(anchor);
        double len = dir.length();
        return len < 1e-4 ? want : anchor.add(dir.scale(Math.max(0.2, hit.getLocation().distanceTo(anchor) - 0.3) / len));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCameraAngles(net.minecraftforge.client.event.ViewportEvent.ComputeCameraAngles event) {
        if (director == null) return;
        event.setYaw(cYaw);
        event.setPitch(cPitch);
        event.setRoll(cRoll);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFov(net.minecraftforge.client.event.ViewportEvent.ComputeFov event) {
        if (director != null && event.usedConfiguredFov()) event.setFOV(cFov);
    }

    @SubscribeEvent
    public static void onRenderHand(net.minecraftforge.client.event.RenderHandEvent event) {
        if (director != null) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onOverlay(net.minecraftforge.client.event.RenderGuiOverlayEvent.Pre event) {
        if (director != null) event.setCanceled(true);
    }

    // ------------------------------------------------------------------ 各ムービーの場面

    @javax.annotation.Nullable
    private static Movie localMovie() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? null : MOVIES.get(mc.player.getId());
    }

    /** 奥義「黄泉還り」のムービー */
    private static Shot movieShot(float t, float partial) {
        Movie m = localMovie();
        Minecraft mc = Minecraft.getInstance();
        if (m == null) return new Shot(0, mc.player.getEyePosition(), mc.player.getEyePosition().add(mc.player.getViewVector(1F)), 70F, 1F, 0F, 0F);
        Vec3 P = m.pos, f = m.fwd(), s = m.right();
        Vec3 g = m.gate();
        // 門の向こうへ出た刀身は、門の黒い水面で隠している。INSERT 以降のカメラは、必ず門のこちら側（体の側）に置く
        if (t < GATE_T - 3) {
            // 右前から: 刀を腰へ引き、左手をかざす（ゆっくり寄る）
            float u = k(t, 0, GATE_T);
            Vec3 pos = P.add(s.scale(2.9 - 0.5 * u)).add(f.scale(1.9)).add(0, 1.25, 0);
            return new Shot(1, pos, P.add(f.scale(0.2)).add(0, 1.1, 0), 58F, 0.2F, 0F, 0F);
        }
        if (t < INSERT + INSERT_LEN - 3) {
            // 右肩の後ろから: 門が開き、踏み込んで刀を突き入れる（突きに合わせて寄る）
            float in = k(t, INSERT, 8);
            Vec3 pos = P.subtract(f.scale(2.3 - 0.7 * in)).add(s.scale(1.75 - 0.25 * in)).add(0, 1.75 - 0.15 * in, 0);
            float sh = t >= INSERT + 2 && t < INSERT + 8 ? 1.0F * (1 - (t - INSERT - 2) / 6F) : 0F;
            return new Shot(2, pos, g.subtract(f.scale(0.2)), 62F - 6F * in, 0.35F, 0F, sh);
        }
        if (t < PULL + 1) {
            // 手もとに寄る: 手首まで門に沈んだ腕が、震える
            float u = k(t, INSERT + INSERT_LEN - 3, PULL - INSERT - INSERT_LEN + 3);
            Vec3 pos = g.subtract(f.scale(1.9 - 0.35 * u)).add(s.scale(1.3)).add(0, 0.45, 0);
            return new Shot(3, pos, g.subtract(f.scale(0.15)), 54F - 6F * u, 0.25F, 0F, 0.1F + 0.3F * u);
        }
        if (t < PULL + REVEAL_LEN + 10) {
            // 引いて: 大太刀が引き抜かれ、門を斬り上げる
            float u = k(t, PULL, 14);
            Vec3 pos = P.subtract(f.scale(1.5 + 0.7 * u)).add(s.scale(1.9 + 0.4 * u)).add(0, 1.5, 0);
            Vec3 look = P.add(f.scale(0.7)).add(s.scale(GATE_SIDE)).add(0, 1.2 + 0.5 * k(t, PULL + REVEAL_LEN, 6), 0);
            float sh = t >= PULL + REVEAL_LEN && t < PULL + REVEAL_LEN + 8 ? 1.4F * (1 - (t - PULL - REVEAL_LEN) / 8F) : 0F;
            return new Shot(4, pos, look, 66F, 0.3F, 0F, sh);
        }
        // 正面の低い所から: 大太刀を掲げる（少しずつ引く）
        float u = k(t, PULL + REVEAL_LEN + 10, MOVIE - PULL - REVEAL_LEN - 10);
        Vec3 pos = P.add(f.scale(4.0 + 1.4 * u)).add(s.scale(1.2)).add(0, 0.5, 0);
        return new Shot(5, pos, P.add(0, 2.0, 0), 66F, 0.2F, 0F, 0F);
    }

    /** 強化した月輪八脚のカメラ */
    private static Shot getsurinShot(Vec3 P, float yaw, float t) {
        float r = yaw * Mth.DEG_TO_RAD;
        Vec3 f = new Vec3(-Mth.sin(r), 0, Mth.cos(r)), s = new Vec3(-f.z, 0, f.x);
        if (t < 10) {
            return new Shot(1, P.add(f.scale(3.2)).add(0, 0.6, 0), P.add(0, 1.9, 0), 62F, 0.25F, 0F, 0F);
        }
        if (t < 38) {
            // まわりをゆっくり回る
            float u = k(t, 10, 28);
            double a = Math.toRadians(30 + 110 * u);
            Vec3 dir = f.scale(Math.cos(a)).add(s.scale(Math.sin(a)));
            return new Shot(2, P.add(dir.scale(7.0)).add(0, 2.4, 0), P.add(0, 1.6, 0), 68F, 0.2F, 0F, 0.15F);
        }
        // 真上に近い高い所から: 全方位へ走る月の輪
        float sh = t >= 40 && t < 48 ? 1.2F * (1 - (t - 40) / 8F) : 0F;
        return new Shot(3, P.add(0, 11, 0).subtract(f.scale(5)), P, 78F, 0.25F, 0F, sh);
    }

    // ================================================================== 画面: 黒帯・技名

    private static final ResourceLocation TITLE_JA = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/yomigaeri_title_ja.png");
    private static final ResourceLocation TITLE_EN = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/yomigaeri_title_en.png");
    private static final float[] SPLIT_JA = {0.159F, 0.295F, 0.432F, 0.568F, 0.705F, 0.841F};
    private static final float[] SPLIT_EN = {0.138F, 0.254F, 0.399F, 0.466F, 0.578F, 0.689F, 0.788F, 0.9F};
    /** 技名が出る時刻（斬り上げた所） */
    private static final int TITLE_T = PULL + REVEAL_LEN + 2;

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onFrameEnd(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END || director == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.screen != null) return;
        var win = mc.getWindow();
        int w = win.getGuiScaledWidth(), h = win.getGuiScaledHeight();
        mc.getMainRenderTarget().bindWrite(true);
        com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        com.mojang.blaze3d.systems.RenderSystem.backupProjectionMatrix();
        com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0F, (float) (win.getWidth() / win.getGuiScale()),
                (float) (win.getHeight() / win.getGuiScale()), 0F, 1000F, 21000F), com.mojang.blaze3d.vertex.VertexSorting.ORTHOGRAPHIC_Z);
        PoseStack mv = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        mv.translate(0F, 0F, -2000F);
        com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
        try {
            net.minecraft.client.gui.GuiGraphics g = new net.minecraft.client.gui.GuiGraphics(mc, mc.renderBuffers().bufferSource());
            float t = camTime(event.renderTickTime);
            float bars = Mth.clamp(Math.min(t / 5F, (camLen - t) / 5F), 0F, 1F);
            int bh = Math.round(h * 0.1F * bars);
            if (bh > 0) {
                g.fill(0, 0, w, bh, 0xFF000000);
                g.fill(0, h - bh, w, h, 0xFF000000);
            }
            if (overlay != null) overlay.draw(g, w, h, t);
            Movie m = localMovie();
            if (m != null && overlay == null && director != null && camLen == m.len) {
                float tt = t - TITLE_T;
                if (tt >= 0 && tt < 42) {
                    boolean ja = mc.getLanguageManager().getSelected().startsWith("ja");
                    g.flush();
                    luckytail.katanacraft.client.magatsu.MagatsuClient.drawBrushTitle(g, w, h, tt, ja ? TITLE_JA : TITLE_EN,
                            ja ? 1760F : 1169F, ja ? 368F : 230F, ja ? SPLIT_JA : SPLIT_EN, ja ? 0.2F : 0.11F);
                }
            }
            g.flush();
        } finally {
            mv.popPose();
            com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
            com.mojang.blaze3d.systems.RenderSystem.restoreProjectionMatrix();
        }
    }
}
