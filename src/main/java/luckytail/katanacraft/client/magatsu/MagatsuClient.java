package luckytail.katanacraft.client.magatsu;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.client.ult.FxTypes;
import luckytail.katanacraft.combat.MagatsuPlan;
import luckytail.katanacraft.network.S2CMagatsuPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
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
import java.util.Random;

import static luckytail.katanacraft.combat.MagatsuPlan.*;

/**
 * 神格の技「冥糸・禍津大蜘蛛」（クライアント側の見た目とカメラ）。筋書きは MagatsuPlan。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class MagatsuClient {
    private MagatsuClient() {}

    private static final Vec3 UP = new Vec3(0, 1, 0);

    static final class Cast {
        final int casterId;
        final Vec3 caster, sky, hangCenter, fwd, side, tip, drop;
        final float yaw;
        final int[] targets;
        final long start;
        long end = Long.MAX_VALUE;
        final Frame frame;
        Vec3 mainStart;
        boolean lowered;
        /** 円い口が向く向き（口から標的の方へ） */
        final Vec3 mawN;
        Debris[] debris;
        int sndStep;
        Sunk sunk;
        int silStep;
        final java.util.Set<Integer> fired = new java.util.HashSet<>();
        net.minecraft.client.resources.sounds.SoundInstance wind;
        Vec3 shardFrom;
        double camFar = -1;
        /** 自分が撃った技か（影の世界に入る。地形は沈めない） */
        boolean own;
        /** 標的に寄る場面で、地形を避けるために回りこむ角度と、上げる高さ */
        float turn, lift;

        Cast(S2CMagatsuPacket p, long now) {
            casterId = p.casterId;
            caster = p.caster;
            sky = p.sky;
            yaw = p.yaw;
            targets = p.targets;
            start = now;
            fwd = Vec3.directionFromRotation(0, p.yaw);
            side = new Vec3(-fwd.z, 0, fwd.x);
            frame = new Frame(caster, sky, yaw);
            hangCenter = frame.hangCenter;
            tip = dripTip(caster, yaw);
            drop = new Vec3(caster.x, caster.y + 0.02, caster.z);   // 影がにじみ出す所（足もと）
            mawN = frame.mawN;
        }

        float time(float partial) {
            return ClientKatanaState.clientTicks + partial - start;
        }
    }

    private static final Map<Integer, Cast> CASTS = new HashMap<>();

    public static void handle(S2CMagatsuPacket p) {
        Minecraft mc = Minecraft.getInstance();
        long now = ClientKatanaState.clientTicks;
        if (p.start) {
            Cast c = new Cast(p, now);
            CASTS.put(p.casterId, c);
            Entity main = mc.level != null && p.targets.length > 0 ? mc.level.getEntity(p.targets[0]) : null;
            c.mainStart = main != null ? main.position() : new Vec3(p.sky.x, p.caster.y, p.sky.z);
            if (mc.level != null && mc.level.getEntity(p.casterId) instanceof Player pl) {
                luckytail.katanacraft.client.ClientDrawState.forceDraw(pl, 0, END + 4);
                // 刀身を指でなぞって黒く染め、ゆっくり天へ掲げる（回さない）
                luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl, "magatsu_raise", 3);
                if (pl == mc.player) {
                    c.own = true;
                    beginCamera(c);
                }
            }
        } else {
            Cast c = CASTS.get(p.casterId);
            if (c != null && c.end == Long.MAX_VALUE) {
                c.end = now;
                if (c.time(0) >= SHAPE && mc.level != null)
                    REMNANTS.add(new Remnant(c.frame, c.caster.y, c.caster, now, c.casterId * 17 + (int) now, mc.level.dimension()));
                if (mc.level != null && mc.level.getEntity(p.casterId) instanceof Player pl) {
                    luckytail.katanacraft.client.KatanaAnimationHooks.stop(pl, 6);
                    luckytail.katanacraft.client.shinkoku.ShinkokuFx.shatterKatana(pl);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        CASTS.clear();
        REMNANTS.clear();
        endCamera();
        fxCast = null;
    }

    /** 自分が撃っている最中か（入力を止める） */
    public static boolean localActive() {
        if (camCast != null) return true;
        return fxCast != null && CASTS.containsValue(fxCast) && fxCast.end == Long.MAX_VALUE && fxCast.time(0) < END;
    }

    /** 刀身の黒さ（0..1）。アイテムモデルの切り替え（katanacraft:magatsu）に使う */
    public static float bladeDark(Entity e) {
        if (e == null) return 0F;
        Cast c = CASTS.get(e.getId());
        if (c == null) return 0F;
        return k(c.time(0), 6, 30);
    }

    // ================================================================== 描画

    /**
     * カメラの向きの行列。AFTER_LEVEL のイベントが持つ行列は、カメラの向きではなく「投影の行列」なので、
     * そのまま使うと大蜘蛛も影もまったく違う所へ描かれる。1 つ前の段階（AFTER_PARTICLES）の行列を覚えて使う。
     */
    private static final Matrix4f levelPose = new Matrix4f();
    private static final org.joml.Matrix3f levelNormal = new org.joml.Matrix3f();

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (CASTS.isEmpty() && REMNANTS.isEmpty() || luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        CASTS.values().removeIf(c -> {
            boolean gone = c.time(0) > END + 20 || c.end != Long.MAX_VALUE && ClientKatanaState.clientTicks - c.end > 30;
            if (gone) sinkRestore(c, true);
            return gone;
        });
        if (CASTS.isEmpty()) {
            // 技の後: 余韻の跡だけ
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) drawRemnants(event.getPoseStack(), buf, cam, partial);
            return;
        }

        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRIPWIRE_BLOCKS) {
            // 影MOD・Distant Horizons: 空の幕や霧では暗くならない（遠くの地形が明るく残る）ので、画面ごと暗く沈める
            if (darkPass()) darkScreen(skyDark(cam, partial));
            return;
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            if (darkPass()) return;
            // 空を暗くする（地形はこの後に描かれるので、空だけが暗くなる）
            float d = skyDark(cam, partial);
            if (d > 0.01F) {
                VertexConsumer vc = buf.getBuffer(FxTypes.DARK);
                dome(ps.last().pose(), vc, 160F, 0.02F, 0.0F, 0.04F, 0.82F * d);
                buf.endBatch(FxTypes.DARK);
            }
            return;
        }
        // 影の世界の間は、世界の描画が全部終わってから塗りつぶして描く（雲や雨も隠れるように）
        boolean inVoid = camCast != null && camCast.own && MagatsuVoid.on(camCast.time(partial));
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            levelPose.set(ps.last().pose());
            levelNormal.set(ps.last().normal());
        }
        if (event.getStage() != (inVoid ? RenderLevelStageEvent.Stage.AFTER_LEVEL : RenderLevelStageEvent.Stage.AFTER_PARTICLES)) return;
        if (inVoid) {
            ps = new PoseStack();
            ps.last().pose().set(levelPose);
            ps.last().normal().set(levelNormal);
        }
        flatGround = inVoid;
        try {
            if (inVoid) voidWorld(event, ps, buf, cam, partial);
            drawAll(event, ps, buf, cam, partial);
        } finally {
            flatGround = false;
        }
    }

    /** 影の世界を描く。すっかり呑まれた後は、水面に映る大蜘蛛 → 水面 → 撃った本人・標的・粒子 の順 */
    private static void voidWorld(RenderLevelStageEvent event, PoseStack ps, MultiBufferSource.BufferSource buf, Vec3 cam, float partial) {
        Cast c = camCast;
        float t = c.time(partial);
        Matrix4f m = ps.last().pose(), proj = event.getProjectionMatrix();
        if (!MagatsuVoid.full(t)) {
            MagatsuVoid.draw(0, c.frame, c.caster, t, cam, m, proj);
            return;
        }
        MagatsuVoid.draw(1, c.frame, c.caster, t, cam, m, proj);
        float y = (float) (c.caster.y - cam.y);
        if (t >= RISE && t < SWALLOW) {
            spider(m, new MagatsuVoid.Mirror(buf.getBuffer(FxTypes.DARK), y, 0.45F), cam, c, t, false);
            buf.endBatch(FxTypes.DARK);
            spider(m, new MagatsuVoid.Mirror(buf.getBuffer(FxTypes.GLOW), y, 0.35F), cam, c, t, true);
            buf.endBatch(FxTypes.GLOW);
        }
        MagatsuVoid.draw(2, c.frame, c.caster, t, cam, m, proj);
        MagatsuVoid.actors(ps, buf, event.getCamera(), partial, c.casterId, t < TAKE + 2 ? c.targets : new int[0]);
        // 影 MOD の時は、UI を描く直前にここへ来る: 光の当て方を UI 用に戻す
        if (event instanceof luckytail.katanacraft.client.ShaderCompat.Replay) com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
    }

    private static void drawAll(RenderLevelStageEvent event, PoseStack ps, MultiBufferSource.BufferSource buf, Vec3 cam, float partial) {
        drawSunk(ps, buf, cam, event.getFrustum(), partial);
        Matrix4f m = ps.last().pose();
        // 影の世界: 影の縁の紫の光 → 黒い影 の順（影どうしが重なった内側には、縁の光が残らない）
        if (flatGround) shadowRim(m, buf, cam, partial, 1.4F * k(camCast.time(partial), VOID, 16));
        VertexConsumer gv = buf.getBuffer(FxTypes.GROUND);
        for (Cast c : CASTS.values()) {
            // 地面の影は、地形の起伏に沿わせる
            drape(cam, c.caster.y);
            shadow(m, gv, cam, c, c.time(partial));
            undrape();
        }
        remnants(m, gv, cam, partial, false);
        buf.endBatch(FxTypes.GROUND);
        // 影MOD・DH: 暗い画面でも影の形が分かるよう、縁を紫に光らせる
        if (darkPass() && !flatGround) shadowRim(m, buf, cam, partial, 1F);
        VertexConsumer dv = buf.getBuffer(FxTypes.DARK);
        for (Cast c : CASTS.values()) {
            float t = c.time(partial);
            stain(m, dv, cam, c, t);
            swamp(m, dv, cam, c, t);
            swampDrips(m, dv, cam, c, t, false);
            cocoons(m, dv, cam, c, t, partial, false);
            spider(m, dv, cam, c, t, false);
            maw(m, dv, cam, c, t, false);
            debris(m, dv, cam, c, t);
            spiderlings(m, dv, cam, c, t, partial);
            shadowReturn(m, dv, cam, c, t, partial, false);
        }
        // 糸は冥糸・絡新婦と同じもの（黒い芯・紫のにじみ）
        VertexConsumer tv = new luckytail.katanacraft.client.jorogumo.JorogumoClient.DarkTint(dv);
        for (Cast c : CASTS.values()) {
            threads(ps, tv, cam, c, c.time(partial), partial);
            shards(ps, tv, cam, c, partial);
        }
        remnantThreads(ps, tv, cam, partial);
        buf.endBatch(FxTypes.DARK);
        VertexConsumer lv = buf.getBuffer(FxTypes.GLOW);
        for (Cast c : CASTS.values()) {
            float t = c.time(partial);
            swampGlow(m, lv, cam, c, t);
            swampDrips(m, lv, cam, c, t, true);
            cocoons(m, lv, cam, c, t, partial, true);
            drape(cam, c.caster.y);
            poolGlow(m, lv, cam, c, t);
            undrape();
            spider(m, lv, cam, c, t, true);
            maw(m, lv, cam, c, t, true);
            shadowReturn(m, lv, cam, c, t, partial, true);
        }
        remnants(m, lv, cam, partial, true);
        buf.endBatch(FxTypes.GLOW);
        souls(ps, buf, cam, partial);
    }

    /** 地面の影の縁だけを、紫の光で描く */
    private static void shadowRim(Matrix4f m, MultiBufferSource.BufferSource buf, Vec3 cam, float partial, float strength) {
        if (strength <= 0.01F) return;
        VertexConsumer rv = buf.getBuffer(FxTypes.GROUND_GLOW);
        rim = true;
        rimK = strength;
        try {
            for (Cast c : CASTS.values()) {
                drape(cam, c.caster.y);
                shadow(m, rv, cam, c, c.time(partial));
                undrape();
            }
            remnants(m, rv, cam, partial, false);
        } finally {
            rim = false;
            undrape();
        }
        buf.endBatch(FxTypes.GROUND_GLOW);
    }

    private static final boolean DH = net.minecraftforge.fml.ModList.get().isLoaded("distanthorizons");

    /** 空の幕と霧の代わりに、画面ごと暗くするか（影MOD・Distant Horizons） */
    public static boolean darkPass() {
        return DH || luckytail.katanacraft.client.ShaderCompat.shaderPack();
    }

    /** 画面全体を、紫がかった闇で沈める（演出はこの後に描くので明るいまま） */
    public static void darkScreen(float d) {
        if (d <= 0.01F) return;
        com.mojang.blaze3d.systems.RenderSystem.backupProjectionMatrix();
        com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(new Matrix4f(), com.mojang.blaze3d.vertex.VertexSorting.DISTANCE_TO_ORIGIN);
        PoseStack mv = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(false);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        com.mojang.blaze3d.vertex.BufferBuilder b = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
        b.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
        // 真ん中は薄く、縁ほど濃く（地面の黒い影が、暗い画面に埋もれないように）
        float ac = 0.42F * d, ae = 0.72F * d;
        b.vertex(0, 0, 0).color(0.02F, 0F, 0.04F, ac).endVertex();
        b.vertex(-1, -1, 0).color(0.02F, 0F, 0.04F, ae).endVertex();
        b.vertex(1, -1, 0).color(0.02F, 0F, 0.04F, ae).endVertex();
        b.vertex(0, 0, 0).color(0.02F, 0F, 0.04F, ac).endVertex();
        b.vertex(0, 0, 0).color(0.02F, 0F, 0.04F, ac).endVertex();
        b.vertex(1, -1, 0).color(0.02F, 0F, 0.04F, ae).endVertex();
        b.vertex(1, 1, 0).color(0.02F, 0F, 0.04F, ae).endVertex();
        b.vertex(0, 0, 0).color(0.02F, 0F, 0.04F, ac).endVertex();
        b.vertex(0, 0, 0).color(0.02F, 0F, 0.04F, ac).endVertex();
        b.vertex(1, 1, 0).color(0.02F, 0F, 0.04F, ae).endVertex();
        b.vertex(-1, 1, 0).color(0.02F, 0F, 0.04F, ae).endVertex();
        b.vertex(0, 0, 0).color(0.02F, 0F, 0.04F, ac).endVertex();
        b.vertex(0, 0, 0).color(0.02F, 0F, 0.04F, ac).endVertex();
        b.vertex(-1, 1, 0).color(0.02F, 0F, 0.04F, ae).endVertex();
        b.vertex(-1, -1, 0).color(0.02F, 0F, 0.04F, ae).endVertex();
        b.vertex(0, 0, 0).color(0.02F, 0F, 0.04F, ac).endVertex();
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(b.end());
        com.mojang.blaze3d.systems.RenderSystem.depthMask(true);
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
        mv.popPose();
        com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
        com.mojang.blaze3d.systems.RenderSystem.restoreProjectionMatrix();
    }

    /** 空の暗さ（0..1） */
    static float skyDark(Vec3 cam, float partial) {
        float d = 0F;
        for (Cast c : CASTS.values()) {
            if (cam.distanceTo(c.sky) > 220) continue;
            float t = c.time(partial);
            float a = k(t, STAIN, STAIN_LEN) * (1 - k(t, BLACK_END + 4, 30));
            if (c.end != Long.MAX_VALUE) a *= Mth.clamp(1F - (ClientKatanaState.clientTicks + partial - c.end) / 20F, 0F, 1F);
            d = Math.max(d, a);
        }
        return d;
    }

    // ------------------------------------------------------------------ 空のシミ・漆黒の沼

    private static void stain(Matrix4f m, VertexConsumer vc, Vec3 cam, Cast c, float t) {
        float g = k(t, STAIN, STAIN_LEN) * (1 - k(t, BLACK_END + 6, 24));
        if (g <= 0.005F) return;
        float R = STAIN_R * (0.15F + 0.85F * g);
        Vec3 o = c.sky.add(0, 1.6, 0).subtract(cam);
        int n = 72;
        Vec3 prev = null, prevMid = null;
        for (int i = 0; i <= n; i++) {
            double a = i * Math.PI * 2 / n;
            double rr = R * (0.78 + 0.1 * Math.sin(a * 5 + t * 0.02) + 0.07 * Math.sin(a * 13 - t * 0.04)
                    + 0.18 * Math.pow(Math.max(0, Math.sin(a * 7 + 1.3)), 8));
            Vec3 pt = o.add(Math.cos(a) * rr, Math.sin(a * 9 + t * 0.03) * 0.6, Math.sin(a) * rr);
            Vec3 mid = o.add(Math.cos(a) * rr * 0.55, 0, Math.sin(a) * rr * 0.55);
            if (prev != null) {
                quad(m, vc, o, o, prevMid, mid, 0.01F, 0F, 0.02F, 0.93F * g, 0.93F * g);
                quad(m, vc, prevMid, mid, pt, prev, 0.01F, 0F, 0.03F, 0.9F * g, 0F);
            }
            prev = pt;
            prevMid = mid;
        }
    }

    private static double rimR(float R, double a, float t) {
        return R * (0.9 + 0.07 * Math.sin(a * 6 + t * 0.05) + 0.05 * Math.sin(a * 11 - t * 0.08));
    }

    static float swampSize(float t) {
        return k(t, SWAMP, 22) * (1 - k(t, BLACK_END + 6, 24));
    }

    /** 漆黒の沼: 垂れ下がる、ぬめった黒い面（ゆっくり波打つ） */
    private static void swamp(Matrix4f m, VertexConsumer vc, Vec3 cam, Cast c, float t) {
        float s = swampSize(t);
        if (s <= 0.005F) return;
        float R = SWAMP_R * s;
        Vec3 o = c.sky.subtract(cam);
        int rings = 8, n = 56;
        for (int r = 0; r < rings; r++) {
            double u0 = r / (double) rings, u1 = (r + 1) / (double) rings;
            for (int i = 0; i < n; i++) {
                double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
                Vec3 p00 = swampPt(o, u0, a0, R, t, s), p01 = swampPt(o, u0, a1, R, t, s);
                Vec3 p10 = swampPt(o, u1, a0, R, t, s), p11 = swampPt(o, u1, a1, R, t, s);
                float sh = 0.015F + 0.035F * (float) Math.max(0, Math.sin(u1 * 9 - t * 0.12 + Math.sin(a0 * 3) * 0.6));
                quad(m, vc, p00, p01, p11, p10, sh * 0.6F, 0F, sh, 0.97F, 0.97F);
            }
        }
    }

    /** 沼の面の点（u: 0 = 中心, 1 = 縁）。中ほどが一番垂れ下がり、縁も重く垂れる */
    private static Vec3 swampPt(Vec3 o, double u, double a, float R, float t, float s) {
        double rr = rimR(R, a, t) * u;
        double h = -3.0 * s * (1 - u * u) - 0.9 * s * Math.pow(u, 6)
                + 0.28 * s * Math.sin(u * 8 - t * 0.12 + Math.sin(a * 3 + t * 0.03));
        return o.add(Math.cos(a) * rr, h, Math.sin(a) * rr);
    }

    /** 沼のぬめった照りとさざ波 */
    private static void swampGlow(Matrix4f m, VertexConsumer vc, Vec3 cam, Cast c, float t) {
        float s = swampSize(t);
        if (s <= 0.01F) return;
        float R = SWAMP_R * s;
        Vec3 o = c.sky.subtract(cam);
        int n = 40;
        for (int b = 0; b < 3; b++) {
            double u = 0.15 + 0.7 * ((t * 0.006 + b / 3.0) % 1);
            for (int i = 0; i < n; i++) {
                double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
                float al = (float) (0.2 * s * Math.max(0, Math.sin(a0 * 2 + t * 0.02 + b)));
                if (al < 0.01F) continue;
                Vec3 p0 = swampPt(o, u, a0, R, t, s).add(0, -0.04, 0), p1 = swampPt(o, u, a1, R, t, s).add(0, -0.04, 0);
                Vec3 q0 = swampPt(o, u + 0.03, a0, R, t, s).add(0, -0.04, 0), q1 = swampPt(o, u + 0.03, a1, R, t, s).add(0, -0.04, 0);
                quad(m, vc, p0, p1, q1, q0, 0.55F * al, 0.45F * al, 0.75F * al, al, al);
            }
        }
    }

    /** 沼の縁から滴る黒い液: 糸を引いて伸び、先にしずくがふくらみ、ちぎれて落ちる */
    private static void swampDrips(Matrix4f m, VertexConsumer vc, Vec3 cam, Cast c, float t, boolean glow) {
        if (t >= RISE) return;      // 大蜘蛛が現れた後は滴らせない（大蜘蛛から垂れているように見えてしまう）
        float s = swampSize(t);
        if (s <= 0.05F) return;
        float R = SWAMP_R * s;
        Vec3 o = c.sky.subtract(cam);
        Random rnd = new Random(c.casterId * 977L + 3);
        int n = 30;
        for (int i = 0; i < n; i++) {
            double a = (i + rnd.nextDouble() * 0.6) * Math.PI * 2 / n;
            double u = 0.78 + rnd.nextDouble() * 0.2;
            float period = 34 + rnd.nextInt(40), ph = rnd.nextFloat() * period;
            float maxL = (float) (1.6 + rnd.nextDouble() * 4.5) * s;
            float bulbR = (float) (0.16 + rnd.nextDouble() * 0.22) * s;
            Vec3 root = swampPt(o, u, a, R, t, s);
            float q = ((t - SWAMP + ph) % period) / period;
            float stretch = q < 0.75F ? ease(q / 0.75F) : 1F;
            float len = maxL * stretch;
            Vec3 bulb = root.add(0, -len, 0);
            liquidStrand(m, vc, root, bulb, 0.18F * s, bulbR * 0.35F, glow, 1F);
            blob(m, vc, bulb.add(0, -bulbR * 0.4, 0), bulbR, bulbR * (1.2F + 0.5F * stretch), glow);
            if (q > 0.75F) {
                float fq = (q - 0.75F) / 0.25F;
                blob(m, vc, bulb.add(0, -fq * fq * 10, 0), bulbR * 0.8F, bulbR * 1.6F, glow);
            }
        }
    }

    /** 液の糸（根もとが太く、先が細い。カメラを向く帯。a, b はカメラからの相対位置） */
    private static void liquidStrand(Matrix4f m, VertexConsumer vc, Vec3 a, Vec3 b, float wa, float wb, boolean glow, float al) {
        Vec3 d = b.subtract(a);
        if (d.lengthSqr() < 1e-4) return;
        Vec3 mid = a.add(b).scale(0.5);
        Vec3 sd = d.cross(mid);
        if (sd.lengthSqr() < 1e-6) sd = d.cross(new Vec3(1, 0, 0));
        if (sd.lengthSqr() < 1e-6) return;
        sd = sd.normalize();
        if (glow) {
            Vec3 e = sd.scale(-0.4);
            quad(m, vc, a.add(e.scale(wa)), a.add(e.scale(wa * 0.6)), b.add(e.scale(wb * 0.6)), b.add(e.scale(wb)), 0.35F * al, 0.25F * al, 0.5F * al, 0.3F * al, 0.3F * al);
        } else {
            quad(m, vc, a.add(sd.scale(wa)), a.subtract(sd.scale(wa)), b.subtract(sd.scale(wb)), b.add(sd.scale(wb)), 0.02F, 0F, 0.04F, 0.96F * al, 0.96F * al);
        }
    }

    /** しずく（縦に長い黒い玉。光の段では小さな照り。c はカメラからの相対位置） */
    private static void blob(Matrix4f m, VertexConsumer vc, Vec3 c, float rx, float ry, boolean glow) {
        if (glow) {
            softGlow(m, vc, c.add(-rx * 0.35, ry * 0.35, 0), rx * 0.48F, 0.6F, 0.45F, 0.85F, 0.7F);
            return;
        }
        int lat = 6, lon = 8;
        for (int i = 0; i < lat; i++) {
            double t0 = Math.PI * i / lat, t1 = Math.PI * (i + 1) / lat;
            for (int j = 0; j < lon; j++) {
                double p0 = j * Math.PI * 2 / lon, p1 = (j + 1) * Math.PI * 2 / lon;
                double s0 = 1 + 0.25 * (1 - Math.cos(t0)) / 2, s1 = 1 + 0.25 * (1 - Math.cos(t1)) / 2;
                Vec3 a = ell(c, rx * s0, ry, rx * s0, t0, p0), b = ell(c, rx * s0, ry, rx * s0, t0, p1);
                Vec3 cc = ell(c, rx * s1, ry, rx * s1, t1, p1), d = ell(c, rx * s1, ry, rx * s1, t1, p0);
                quad(m, vc, a, b, cc, d, 0.02F, 0F, 0.04F, 0.97F, 0.97F);
            }
        }
    }

    // ------------------------------------------------------------------ 糸・簀巻き

    private static void threads(PoseStack ps, VertexConsumer vc, Vec3 cam, Cast c, float t, float partial) {
        float s = k(t, THREAD, 16) * (1 - k(t, TAKE - 6, 6));
        if (s <= 0.01F) return;
        Minecraft mc = Minecraft.getInstance();
        float now = ClientKatanaState.clientTicks + partial;
        Vec3 o = c.sky;
        Random rnd = new Random(c.casterId * 31L + 7);
        // 沼から垂れる糸
        for (int i = 0; i < 20; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, r = 1.5 + rnd.nextDouble() * (SWAMP_R - 3);
            double len = 4 + rnd.nextDouble() * 12;
            float grow = k(t, THREAD + i * 0.6F, 18);
            if (grow <= 0.01F || t >= RISE) continue;       // 大蜘蛛が現れた後は出さない（顔の前に垂れて、滴りのように見えてしまう）
            Vec3 a0 = o.add(Math.cos(a) * r, -2.6 * (1 - r * r / (SWAMP_R * SWAMP_R)), Math.sin(a) * r);
            Vec3 a1 = a0.add(Math.sin(i * 1.7) * 0.8, -len, Math.cos(i * 2.3) * 0.8);
            luckytail.katanacraft.client.jorogumo.JorogumoClient.thread(ps, vc, cam, a0, a1, grow, now, 300 + i, 0.02F, 0.62F * s);
        }
        if (mc.level == null) return;
        // 標的へ伸びて、からめとる糸
        for (int ti = 0; ti < c.targets.length; ti++) {
            Entity e = mc.level.getEntity(c.targets[ti]);
            if (e == null) continue;
            Vec3 top = e.getPosition(partial).add(0, e.getBbHeight() + 0.2, 0);
            for (int j = 0; j < 5; j++) {
                double a = (ti * 1.7 + j * Math.PI * 2 / 5), r = 2 + (j % 3) * 1.6;
                Vec3 a0 = o.add(Math.cos(a) * r, -2.2, Math.sin(a) * r);
                float grow = k(t, THREAD + ti * 2 + j * 1.5F, 14);
                if (grow <= 0.01F) continue;
                Vec3 tp = top.add(Math.cos(a + j) * e.getBbWidth() * 0.4, -e.getBbHeight() * 0.25 * j / 5, Math.sin(a + j) * e.getBbWidth() * 0.4);
                luckytail.katanacraft.client.jorogumo.JorogumoClient.thread(ps, vc, cam, a0, tp, grow, now, ti * 7 + j, 0.02F, 0.7F * s);
            }
            // 体に巻きつく糸（らせん）
            if (t >= WRAP && t < TAKE) {
                float wp = k(t, WRAP + ti * 1.5F, WRAP_LEN);
                Vec3 p = e.getPosition(partial);
                double rx = Math.max(0.45, e.getBbWidth() * 0.68) * 1.06, hgt = e.getBbHeight() * 1.16 + 0.3;
                for (int strand = 0; strand < 3; strand++) {
                    Vec3 prev = null;
                    int steps = 36;
                    for (int q = 0; q <= steps; q++) {
                        double u = q / (double) steps;
                        if (u > wp) break;
                        double ang = u * Math.PI * 2 * 5 + strand * Math.PI * 2 / 3 + t * 0.05;
                        Vec3 pt = p.add(Math.cos(ang) * rx, -0.08 + u * hgt, Math.sin(ang) * rx);
                        if (prev != null) threadSeg(ps, vc, cam, prev, pt, ti * 97L + strand * 13 + q, 0.02F, 0.8F * s);
                        prev = pt;
                    }
                }
            }
        }
    }

    /** 冥糸の糸ひと区切り（DarkTint を通すと、白い芯 → 黒、紫のにじみ → 黒紫になる） */
    private static void threadSeg(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, long seed, float w, float al) {
        luckytail.katanacraft.client.raiju.RaijuFx.bolt(ps.last(), vc, a.subtract(cam), b.subtract(cam), seed, w, 1, 0F, 0.95F, 0.9F, 1F, al);
        luckytail.katanacraft.client.raiju.RaijuFx.bolt(ps.last(), vc, a.subtract(cam), b.subtract(cam), seed, w * 4F, 1, 0F, 0.55F, 0.2F, 0.9F, al * 0.3F);
    }

    /** 簀巻き: 足もとから頭へ、黒い糸の繭で包んでいく（吸い込まれる時は口へ細く伸びる） */
    private static void cocoons(Matrix4f m, VertexConsumer vc, Vec3 cam, Cast c, float t, float partial, boolean glow) {
        if (t < WRAP || t >= TAKE) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float suck = k(t, SUCK, TAKE - SUCK);
        for (int ti = 0; ti < c.targets.length; ti++) {
            Entity e = mc.level.getEntity(c.targets[ti]);
            if (e == null) continue;
            float wp = k(t, WRAP + ti * 1.5F, WRAP_LEN);
            if (wp <= 0) continue;
            Vec3 p = e.getPosition(partial);
            double rx = Math.max(0.45, e.getBbWidth() * 0.68) * (1 - 0.5 * suck), ry = (e.getBbHeight() * 0.58 + 0.15) * (1 + 1.2 * suck);
            Vec3 ce = p.add(0, e.getBbHeight() * 0.5, 0).subtract(cam);
            int lat = 12, lon = 16;
            float spin = t * 0.05F + ti + suck * suck * 20;
            for (int i = 0; i < lat; i++) {
                double v0 = i / (double) lat, v1 = (i + 1) / (double) lat;
                if (v0 > wp) break;
                double vv1 = Math.min(v1, wp);
                double th0 = Math.PI * (1 - v0), th1 = Math.PI * (1 - vv1);
                for (int j = 0; j < lon; j++) {
                    double ph0 = j * Math.PI * 2 / lon + spin, ph1 = (j + 1) * Math.PI * 2 / lon + spin;
                    double b0 = 1 + 0.07 * Math.sin(v0 * 40 + j), b1 = 1 + 0.07 * Math.sin(vv1 * 40 + j);
                    Vec3 a = ell(ce, rx * b0, ry, rx * b0, th0, ph0), b = ell(ce, rx * b0, ry, rx * b0, th0, ph1);
                    Vec3 cc = ell(ce, rx * b1, ry, rx * b1, th1, ph1), d = ell(ce, rx * b1, ry, rx * b1, th1, ph0);
                    if (glow) {
                        if ((i + j) % 4 != 0) continue;
                        quad(m, vc, a, b, b.add(cc.subtract(b).scale(0.18)), a.add(d.subtract(a).scale(0.18)), 0.3F, 0.1F, 0.5F, 0.5F, 0.5F);
                    } else {
                        float sh = 0.06F + 0.04F * (float) Math.sin(j * 1.7 + i);
                        quad(m, vc, a, b, cc, d, sh, sh * 0.7F, sh * 1.3F, 0.97F, 0.97F);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ 切っ先から滴る影・広がる影

    /** にじむ影: 足もとの影が黒く濃くなり、墨のように不揃いに広がる（細い筋が這い出し、まわりに小さなしみ） */
    private static void blot(Matrix4f m, VertexConsumer vc, Vec3 cam, Cast c, double y, float t, float bl, float sp, float al) {
        Vec3 o = new Vec3(c.drop.x, y, c.drop.z).subtract(cam);
        double rb = blotR(t) * (1 - 0.45 * sp);
        float dark = al * (0.55F + 0.45F * Mth.clamp(bl * 4F, 0F, 1F));
        int n = 56;
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            double k0 = blotEdge(a0, t), k1 = blotEdge(a1, t);
            Vec3 p0 = o.add(Math.cos(a0) * rb * k0, 0, Math.sin(a0) * rb * k0), p1 = o.add(Math.cos(a1) * rb * k1, 0, Math.sin(a1) * rb * k1);
            Vec3 q0 = o.add(Math.cos(a0) * rb * k0 * 1.22, 0, Math.sin(a0) * rb * k0 * 1.22), q1 = o.add(Math.cos(a1) * rb * k1 * 1.22, 0, Math.sin(a1) * rb * k1 * 1.22);
            quad(m, vc, o, o, p1, p0, 0F, 0F, 0.01F, dark, dark);
            quad(m, vc, p0, p1, q1, q0, 0F, 0F, 0.01F, dark, 0F);
        }
        if (bl <= 0.02F) return;
        Random rnd = new Random(c.casterId * 613L + 5);
        // 這い出す細い筋
        for (int i = 0; i < 11; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, len = rb * (0.7 + rnd.nextDouble() * 1.1);
            float g = k(t, BLEED + 6 + i * 2.2F, 20);
            if (g <= 0.01F) continue;
            double k0 = blotEdge(a, t) * 0.85;
            Vec3 a0 = c.drop.add(Math.cos(a) * rb * k0, 0, Math.sin(a) * rb * k0);
            double bend = (rnd.nextDouble() - 0.5) * 0.7;
            Vec3 a1 = a0.add(Math.cos(a + bend * 0.5) * len * 0.5 * g, 0, Math.sin(a + bend * 0.5) * len * 0.5 * g);
            Vec3 a2 = a1.add(Math.cos(a + bend) * len * 0.5 * g, 0, Math.sin(a + bend) * len * 0.5 * g);
            float w = (float) (rb * (0.08 + 0.06 * rnd.nextDouble()));
            flat(m, vc, cam, new Vec3(a0.x, y, a0.z), new Vec3(a1.x, y, a1.z), w, w * 0.6F, al);
            flat(m, vc, cam, new Vec3(a1.x, y, a1.z), new Vec3(a2.x, y, a2.z), w * 0.6F, 0.02F, al);
        }
        // まわりに点々と落ちる小さなしみ
        for (int i = 0; i < 9; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, d = rb * (1.15 + rnd.nextDouble() * 0.6);
            float g = k(t, BLEED + 8 + i * 2, 8);
            if (g <= 0.01F) continue;
            double sr = rb * (0.05 + 0.08 * rnd.nextDouble()) * g;
            disc(m, vc, cam, new Vec3(c.drop.x + Math.cos(a) * d, y, c.drop.z + Math.sin(a) * d), sr, sr * 1.2, a, al, t);
        }
    }

    private static double blotEdge(double a, float t) {
        return 1 + 0.18 * Math.sin(3 * a + 1.3) + 0.12 * Math.sin(7 * a + t * 0.05) + 0.08 * Math.sin(11 * a + 2.1) + 0.05 * Math.sin(17 * a - t * 0.08);
    }

    private static Vec3 streamPt(Cast c, double u, float t) {
        Vec3 a = c.drop, b = c.frame.base;
        Vec3 d = b.subtract(a);
        Vec3 sd = new Vec3(-d.z, 0, d.x);
        sd = sd.lengthSqr() > 1e-6 ? sd.normalize() : c.side;
        // 地を這うように、ゆるく蛇行する
        double wig = Math.sin(u * 9 + t * 0.05) * 0.9 * SF * Math.sin(Math.PI * u);
        return a.add(d.scale(u)).add(sd.scale(wig));
    }

    /** 地面の影: 雫が落ちた所に溜まり、細い流れになって後ろへ伸び、少し離れた所で広がって大蜘蛛の形になる */
    private static void shadow(Matrix4f m, VertexConsumer vc, Vec3 cam, Cast c, float t) {
        if (t < BLEED) return;
        float out = k(t, BLACK_END + 10, 26);
        if (out >= 1F) return;
        float al = 0.92F * (1 - out);
        double y = c.caster.y + 0.03;
        float sp = k(t, SPREAD, SPREAD_LEN), pool = k(t, POOL, POOL_LEN), sh = k(t, SHAPE, SHAPE_LEN);
        // 足もとの影がにじんで広がる（流れ出すと小さくなる）
        blot(m, vc, cam, c, y, t, k(t, BLEED, SPREAD - BLEED + 4), sp, al);
        // 後ろへ伸びる細い流れ（先が太く進む）
        if (sp > 0.001F) {
            int n = 40;
            double head = sp;
            Vec3 prev = null;
            for (int i = 0; i <= n; i++) {
                double u = head * i / n;
                Vec3 p = streamPt(c, u, t);
                p = new Vec3(p.x, y, p.z);
                if (prev != null) {
                    // 足もとでは細く、大蜘蛛の方へ行くほど太く
                    float w0 = (float) (0.5 + (0.12 + 0.9 * (SF - 1)) * (i - 1) / n * head), w1 = (float) (0.5 + (0.12 + 0.9 * (SF - 1)) * i / n * head);
                    if (i == n) w1 = (float) (0.4 * SF);
                    flat(m, vc, cam, prev, p, w0, w1, al * (1 - 0.6F * sh));
                }
                prev = p;
            }
            // 流れの先の、ふくらんだ頭
            if (pool < 1F) {
                Vec3 hp = streamPt(c, head, t);
                disc(m, vc, cam, new Vec3(hp.x, y, hp.z), 0.45 * SF, 0.6 * SF, Math.atan2(c.frame.sf.z, c.frame.sf.x), al, t);
            }
        }
        // 少し離れた所で広がる影の溜まり
        Vec3 P = c.frame.base;
        if (pool > 0.001F) {
            double pr = (0.5 + 10 * SF * pool) * (1 - 0.12 * sh);
            disc(m, vc, cam, new Vec3(P.x, y, P.z), pr, pr * 1.1, Math.atan2(c.frame.sf.z, c.frame.sf.x), al, t);
        }
        if (sh <= 0.01F) return;
        // 大蜘蛛の形（胸・腹・脚）
        // 胸・腹・脚をまとめて、影の溜まりの中心から一つの影として大きくする（部分ごとに別々には広げない）
        float SS = (float) S * sh;
        Vec3 th = fromPool(c, new Vec3(0, 0, THORAX.z), sh), ab = fromPool(c, new Vec3(0, 0, ABDOMEN.z), sh);
        double ang = Math.atan2(c.frame.sf.z, c.frame.sf.x);
        disc(m, vc, cam, new Vec3(th.x, y, th.z), THORAX_R.x * SS, THORAX_R.z * SS, ang, al, t);
        disc(m, vc, cam, new Vec3(ab.x, y, ab.z), ABDOMEN_R.x * SS, ABDOMEN_R.z * SS, ang, al, t);
        Pose rest = new Pose(0, Vec3.ZERO, 0, 0, 0, 0);
        for (int s = -1; s <= 1; s += 2) {
            for (int i = 0; i < 4; i++) {
                Vec3[] lg = leg(rest, i, s, t);
                Vec3 prev = null;
                for (int j = 0; j < lg.length; j++) {
                    Vec3 w = fromPool(c, new Vec3(lg[j].x, 0, lg[j].z), sh);
                    w = new Vec3(w.x, y, w.z);
                    if (prev != null) flat(m, vc, cam, prev, w, (1.8F - 0.45F * (j - 1)) * SS, Math.max(0.3F, 1.8F - 0.45F * j) * SS, al);
                    prev = w;
                }
            }
        }
    }

    /** 大蜘蛛の形の上の点を、影の溜まりの中心から k 倍に広げた位置 */
    private static Vec3 fromPool(Cast c, Vec3 local, float k) {
        Vec3 o = c.frame.base;
        return o.add(c.frame.toWorld(local).subtract(o).scale(k));
    }

    /** 影の沼のさざ波（大蜘蛛が這い出る時は大きく波立つ） */
    private static void poolGlow(Matrix4f m, VertexConsumer vc, Vec3 cam, Cast c, float t) {
        float on = k(t, SHAPE + 10, 20) * (1 - k(t, BLACK_END + 10, 20));
        if (on <= 0.01F) return;
        Vec3 o = new Vec3(c.frame.base.x, c.caster.y + 0.06, c.frame.base.z).subtract(cam);
        float stir = 0.5F + 1.2F * k(t, RISE, 14) * (1 - k(t, RISE + RISE_LEN, 20));
        float SS = (float) S;
        for (int w = 0; w < 4; w++) {
            float f = ((t * 0.02F) + w / 4F) % 1F;
            ring(m, vc, o, (3 + 26 * f) * SS, 0.18F * SS, 0.3F, 0.08F, 0.5F, 0.35F * on * stir * (1 - f));
        }
        ring(m, vc, o.add(0, 0.01, 0), (9 + 2 * Mth.sin(t * 0.07F)) * SS, 0.5F * SS, 0.25F, 0.2F, 0.4F, 0.12F * on);
    }

    private static void disc(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 c, double rx, double rz, double ang, float al, float t) {
        if (rx < 0.03) return;
        Vec3 o = c.subtract(cam);
        int n = 40;
        double ca = Math.cos(ang), sa = Math.sin(ang);
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            Vec3 p0 = ellFlat(o, rx, rz, ca, sa, a0, 1 + 0.07 * Math.sin(a0 * 6 + t * 0.1));
            Vec3 p1 = ellFlat(o, rx, rz, ca, sa, a1, 1 + 0.07 * Math.sin(a1 * 6 + t * 0.1));
            Vec3 q0 = ellFlat(o, rx, rz, ca, sa, a0, 1.25), q1 = ellFlat(o, rx, rz, ca, sa, a1, 1.25);
            quad(m, vc, o, o, p1, p0, 0F, 0F, 0.01F, al, al);
            quad(m, vc, p0, p1, q1, q0, 0F, 0F, 0.01F, al, 0F);
        }
    }

    private static Vec3 ellFlat(Vec3 o, double rx, double rz, double ca, double sa, double a, double k) {
        double lx = Math.sin(a) * rx * k, lz = Math.cos(a) * rz * k;
        return o.add(lz * ca - lx * sa, 0, lz * sa + lx * ca);
    }

    private static void flat(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, float wa, float wb, float al) {
        Vec3 d = b.subtract(a);
        Vec3 sd = new Vec3(-d.z, 0, d.x);
        if (sd.lengthSqr() < 1e-6) return;
        sd = sd.normalize();
        Vec3 pa = a.subtract(cam), pb = b.subtract(cam);
        quad(m, vc, pa.add(sd.scale(wa)), pa.subtract(sd.scale(wa)), pb.subtract(sd.scale(wb)), pb.add(sd.scale(wb)), 0F, 0F, 0.01F, al, al);
        quad(m, vc, pa.add(sd.scale(wa)), pb.add(sd.scale(wb)), pb.add(sd.scale(wb * 1.6)), pa.add(sd.scale(wa * 1.6)), 0F, 0F, 0.01F, al, 0F);
        quad(m, vc, pa.subtract(sd.scale(wa)), pb.subtract(sd.scale(wb)), pb.subtract(sd.scale(wb * 1.6)), pa.subtract(sd.scale(wa * 1.6)), 0F, 0F, 0.01F, al, 0F);
    }

    // ------------------------------------------------------------------ 影の大蜘蛛

    private static final Vec3[] EYE_POS = {new Vec3(1.3, 13.6, 15.2), new Vec3(-1.3, 13.6, 15.2), new Vec3(3.1, 13.1, 14.3), new Vec3(-3.1, 13.1, 14.3),
            new Vec3(2.1, 14.8, 13.6), new Vec3(-2.1, 14.8, 13.6), new Vec3(4.2, 14.2, 12.4), new Vec3(-4.2, 14.2, 12.4)};

    private static void spider(Matrix4f m, VertexConsumer vc, Vec3 cam, Cast c, float t, boolean glow) {
        if (t < RISE) return;
        float al = k(t, RISE, 10) * (1 - k(t, SWALLOW + 8, 26));
        if (al <= 0.01F) return;
        Frame f = c.frame;
        Pose p = f.pose(t);
        double groundY = c.caster.y;
        if (glow) {
            float pulse = 0.75F + 0.25F * Mth.sin(t * 0.3F);
            // 八つの眼（一つずつ灯る）
            for (int i = 0; i < EYE_POS.length; i++) {
                Vec3 e = f.at(p, EYE_POS[i]).subtract(cam);
                float sz = (i < 2 ? 0.75F : 0.5F) * (float) S;
                float since = t - (EYES + 3 + EYE_RANK[i] * EYE_GAP);
                eye(m, vc, e, sz, eyeOpen(i, t), since, al, pulse);
            }
            float fv = 1 - k(t, MAW + 4, 12);
            // 顎の先: 眼の紫とは違う、赤黒い丸い光（外へ暗くにじみ、芯だけ熾火のように明るい）
            float fp = 0.8F + 0.2F * Mth.sin(t * 0.21F + 1.3F);
            for (int s = -1; s <= 1; s += 2) {
                Vec3 e = f.at(p, fangTip(p, s)).subtract(cam);
                softGlow(m, vc, e, 1.9F * (float) S, 0.42F, 0.015F, 0.04F, 0.5F * al * fv * fp);
                softGlow(m, vc, e, 1.0F * (float) S, 0.7F, 0.04F, 0.06F, 0.75F * al * fv * fp);
                softGlow(m, vc, e, 0.4F * (float) S, 1F, 0.28F, 0.2F, 0.8F * al * fv);
            }
            // 体の表面を、上から下へゆっくり流れる照り
            for (int b = 0; b < 3; b++) {
                double th = Math.PI * (0.12 + 0.5 * ((t * 0.012 + b / 3.0) % 1));
                wetBand(m, vc, cam, f, p, ABDOMEN, ABDOMEN_R, th, 0.22F * al);
                wetBand(m, vc, cam, f, p, THORAX, THORAX_R, th, 0.18F * al);
            }
        } else {
            for (int pass = 0; pass < 2; pass++) {
                double sc = pass == 0 ? 1.0 : 1.12;
                float a = pass == 0 ? 0.97F * al : 0.3F * al;
                float r = pass == 0 ? 0.012F : 0.05F, g = pass == 0 ? 0.008F : 0.015F, b = pass == 0 ? 0.03F : 0.09F;
                ellipsoid(m, vc, cam, f, p, ABDOMEN, ABDOMEN_R.scale(sc), r, g, b, a, t);
                ellipsoid(m, vc, cam, f, p, THORAX, THORAX_R.scale(sc), r, g, b, a, t);
                ellipsoid(m, vc, cam, f, p, new Vec3(0, 12, 13.5), new Vec3(4.6, 3.6, 3.6).scale(sc), r, g, b, a, t);
                ellipsoid(m, vc, cam, f, p, new Vec3(0, 11.5, -2.5), new Vec3(3, 3, 3).scale(sc), r, g, b, a, t);
                for (int s = -1; s <= 1; s += 2) {
                    for (int i = 0; i < 4; i++) {
                        Vec3[] lg = leg(p, i, s, t);
                        float[] rad = {1.9F, 1.4F, 0.9F, 0.18F};
                        for (int j = 0; j < 3; j++) prism(m, vc, cam, f.at(p, lg[j]), f.at(p, lg[j + 1]), rad[j] * (float) (sc * S), rad[j + 1] * (float) (sc * S), r, g, b, a);
                    }
                }
                float fa = a * (1 - k(t, MAW + 4, 12));
                for (int s = -1; s <= 1 && fa > 0.01F; s += 2) {
                    Vec3 root = new Vec3(s * 1.8, 10.6, 15.5);
                    Vec3 mid = new Vec3(s * (2.2 + 2.6 * p.fang()), 8.2, 17.4 + 0.8 * p.fang());
                    // 顎は口が開くにつれ外へめくれ、形を失っていく
                    double melt = k(t, MAW, MAW_LEN);
                    Vec3 mid2 = mid.add(s * 2.5 * melt, 0, 0);
                    Vec3 tip = fangTip(p, s).add(s * 4 * melt, -2 * melt, -1.5 * melt);
                    prism(m, vc, cam, f.at(p, root), f.at(p, mid2), 1.1F * (float) (sc * S), 0.7F * (float) (sc * S), r, g, b, fa);
                    prism(m, vc, cam, f.at(p, mid2), f.at(p, tip), 0.7F * (float) (sc * S), 0.2F, r, g, b, fa);
                }
            }
        }
    }

    /** ぬれた照りの帯（楕円体の緯線） */
    private static void wetBand(Matrix4f m, VertexConsumer vc, Vec3 cam, Frame f, Pose p, Vec3 ctr, Vec3 rad, double th, float al) {
        int lon = 24;
        double th2 = th + 0.07, s = 1.01;
        for (int j = 0; j < lon; j++) {
            double p0 = j * Math.PI * 2 / lon, p1 = (j + 1) * Math.PI * 2 / lon;
            float a = (float) (al * (0.4 + 0.6 * Math.max(0, Math.sin(p0 * 2 + th * 5))));
            if (a < 0.01F) continue;
            Vec3 a0 = f.at(p, ctr.add(ell(Vec3.ZERO, rad.x * s, rad.y * s, rad.z * s, th, p0))).subtract(cam);
            Vec3 a1 = f.at(p, ctr.add(ell(Vec3.ZERO, rad.x * s, rad.y * s, rad.z * s, th, p1))).subtract(cam);
            Vec3 b1 = f.at(p, ctr.add(ell(Vec3.ZERO, rad.x * s, rad.y * s, rad.z * s, th2, p1))).subtract(cam);
            Vec3 b0 = f.at(p, ctr.add(ell(Vec3.ZERO, rad.x * s, rad.y * s, rad.z * s, th2, p0))).subtract(cam);
            quad(m, vc, a0, a1, b1, b0, 0.5F * a, 0.4F * a, 0.7F * a, a, a);
        }
    }

    private static Vec3 fangTip(Pose p, int s) {
        return new Vec3(s * (1.2 + 1.6 * p.fang()), 5.6 + 1.5 * p.fang(), 18.6 + 1.2 * p.fang());
    }

    private static void ellipsoid(Matrix4f m, VertexConsumer vc, Vec3 cam, Frame f, Pose p, Vec3 ctr, Vec3 rad, float r, float g, float b, float a, float t) {
        int lat = 10, lon = 16;
        double br = 1 + 0.025 * Math.sin(t * 0.12);
        Vec3[][] pts = new Vec3[lat + 1][lon];
        for (int i = 0; i <= lat; i++) {
            double th = Math.PI * i / lat;
            for (int j = 0; j < lon; j++) {
                double ph = j * Math.PI * 2 / lon;
                double wob = 1 + 0.04 * Math.sin(th * 7 + ph * 3 + t * 0.15);   // 液をかぶった表面のゆらぎ
                Vec3 l = ctr.add(rad.x * br * wob * Math.sin(th) * Math.cos(ph), rad.y * br * wob * Math.cos(th), rad.z * wob * Math.sin(th) * Math.sin(ph));
                pts[i][j] = f.at(p, l).subtract(cam);
            }
        }
        for (int i = 0; i < lat; i++) {
            for (int j = 0; j < lon; j++) {
                int j1 = (j + 1) % lon;
                float sh = (float) (0.6 + 0.4 * Math.cos(Math.PI * i / lat));
                quad(m, vc, pts[i][j], pts[i][j1], pts[i + 1][j1], pts[i + 1][j], r * sh, g * sh, b * sh, a, a);
            }
        }
    }

    private static void prism(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, float ra, float rb, float r, float g, float bl, float al) {
        Vec3 d = b.subtract(a);
        if (d.lengthSqr() < 1e-6) return;
        Vec3 ax = d.normalize();
        Vec3 u = ax.cross(Math.abs(ax.y) > 0.9 ? new Vec3(1, 0, 0) : UP).normalize(), v = ax.cross(u).normalize();
        Vec3 pa = a.subtract(cam), pb = b.subtract(cam);
        int n = 6;
        for (int i = 0; i < n; i++) {
            double t0 = i * Math.PI * 2 / n, t1 = (i + 1) * Math.PI * 2 / n;
            Vec3 o0 = u.scale(Math.cos(t0)).add(v.scale(Math.sin(t0))), o1 = u.scale(Math.cos(t1)).add(v.scale(Math.sin(t1)));
            quad(m, vc, pa.add(o0.scale(ra)), pa.add(o1.scale(ra)), pb.add(o1.scale(rb)), pb.add(o0.scale(rb)), r, g, bl, al, al);
        }
    }

    // ------------------------------------------------------------------ 大蜘蛛の口（顎が開き → 形が崩れ → 完全な円の口）

    /** 口が円くなっていく度合い（0..1） */
    static float mawOpen(float t) {
        return k(t, MAW, MAW_LEN);
    }

    /** 口の半径（ブロック） */
    static float mawR(float t) {
        return (float) S * (1.0F + 7.5F * mawOpen(t)) * (1F + 0.6F * k(t, TAKE, SWALLOW - TAKE));
    }

    /** 口の中心（世界） */
    static Vec3 mawCenter(Cast c, float t) {
        return c.frame.mouth(t).add(c.mawN.scale(1.2 * S));
    }

    /** 口の縁の形: 最初は縦長の裂け目（牙の間）→ 波打って崩れる → 完全な円 */
    private static double mawShape(double th, float o, float t) {
        double rx = 0.3 + 0.7 * o;
        double cs = Math.cos(th) / rx, sn = Math.sin(th);
        double e = 1 / Math.sqrt(cs * cs + sn * sn);
        double melt = Math.sin(Math.PI * Mth.clamp(o * 1.15F, 0F, 1F));
        double wob = melt * (0.24 * Math.sin(5 * th + t * 0.35) + 0.13 * Math.sin(9 * th - t * 0.5) + 0.09 * Math.sin(2 * th + t * 0.21));
        // 開ききった後も真円にはならず、絡新婦の空の穴のように歪んで揺らぐ
        double gate = o * (0.08 * Math.sin(5 * th + t * 0.11) + 0.06 * Math.sin(9 * th - t * 0.17 + 2) + 0.05 * Math.sin(2 * th + t * 0.05)
                + 0.035 * Math.sin(13 * th + t * 0.23 + 1) + 0.025 * Math.sin(21 * th - t * 0.31));
        return e * (1 + wob + gate);
    }

    private static final int MAW_SEG = 72, MAW_RINGS = 7, MAW_TEETH = 32;

    /** 喉の輪 s（0 = 縁、大きいほど奥）・角度 th の点（カメラからの相対位置） */
    private static Vec3 mawPt(Vec3 o, Vec3 u, Vec3 v, Vec3 n, float R, double s, double th, float op, float t, double inward) {
        double rad = R * mawShape(th, op, t) / (1 + 0.42 * s) * (1 - inward);
        return o.add(u.scale(Math.cos(th) * rad)).add(v.scale(Math.sin(th) * rad)).subtract(n.scale(R * 0.36 * s));
    }

    private static void maw(Matrix4f m, VertexConsumer vc, Vec3 cam, Cast c, float t, boolean glow) {
        if (t < REAR || t > SWALLOW + 3) return;
        float op = mawOpen(t);
        float fang = (float) c.frame.pose(t).fang();
        float show = Math.max(op, 0.3F * fang) * (1 - k(t, SWALLOW + 1, 2));
        if (show <= 0.01F) return;
        float R = mawR(t) * (0.45F + 0.55F * Math.min(1F, show * 1.4F));
        Vec3 n = c.mawN;
        Vec3 u = n.cross(UP);
        u = u.lengthSqr() > 1e-4 ? u.normalize() : c.frame.sr;
        Vec3 v = u.cross(n).normalize();
        Vec3 o = mawCenter(c, t).subtract(cam);
        float teeth = Mth.clamp((op - 0.12F) / 0.45F, 0F, 1F);
        float scroll = (t * 0.055F) % 1F;
        int base = (int) Math.floor(t * 0.055F);
        float pulse = 0.85F + 0.15F * Mth.sin(t * 0.45F);

        if (!glow) {
            // 外の唇（体へなじむ黒）
            for (int i = 0; i < MAW_SEG; i++) {
                double a0 = i * Math.PI * 2 / MAW_SEG, a1 = (i + 1) * Math.PI * 2 / MAW_SEG;
                Vec3 p0 = mawPt(o, u, v, n, R, 0, a0, op, t, 0), p1 = mawPt(o, u, v, n, R, 0, a1, op, t, 0);
                Vec3 q0 = mawPt(o, u, v, n, R * 1.2F, 0, a0, op, t, 0), q1 = mawPt(o, u, v, n, R * 1.2F, 0, a1, op, t, 0);
                quad(m, vc, p0, p1, q1, q0, 0.01F, 0F, 0.02F, 0.98F * show, 0F);
            }
            // 喉の壁（奥から手前へ。奥ほど紫）
            for (int s = MAW_RINGS - 1; s >= 0; s--) {
                float f0 = s / (float) MAW_RINGS;
                for (int i = 0; i < MAW_SEG; i++) {
                    double a0 = i * Math.PI * 2 / MAW_SEG, a1 = (i + 1) * Math.PI * 2 / MAW_SEG;
                    Vec3 p0 = mawPt(o, u, v, n, R, s, a0, op, t, 0), p1 = mawPt(o, u, v, n, R, s, a1, op, t, 0);
                    Vec3 q0 = mawPt(o, u, v, n, R, s + 1, a0, op, t, 0), q1 = mawPt(o, u, v, n, R, s + 1, a1, op, t, 0);
                    quad(m, vc, p0, p1, q1, q0, 0.02F + 0.16F * f0, 0.0F + 0.03F * f0, 0.03F + 0.24F * f0, 0.98F * show, 0.98F * show);
                }
            }
            // 喉の底
            Vec3 bottom = o.subtract(n.scale(R * 0.36 * MAW_RINGS));
            for (int i = 0; i < MAW_SEG; i++) {
                double a0 = i * Math.PI * 2 / MAW_SEG, a1 = (i + 1) * Math.PI * 2 / MAW_SEG;
                Vec3 p0 = mawPt(o, u, v, n, R, MAW_RINGS, a0, op, t, 0), p1 = mawPt(o, u, v, n, R, MAW_RINGS, a1, op, t, 0);
                quad(m, vc, bottom, bottom, p1, p0, 0.3F, 0.06F, 0.4F, show, show);
            }
        }
        if (teeth <= 0.01F) {
            if (glow) {
                mawRim(m, vc, o, u, v, n, R, op, t, show, pulse);
                mawCore(m, vc, o, n, R, show * 0.5F, pulse, t, c);
            }
            return;
        }
        // 牙の輪: 奥から手前へ描く（奥ほど妖しく光る）。輪はゆっくり奥へ流れていく（吸い込む）
        for (int ri = MAW_RINGS - 1; ri >= 0; ri--) {
            double s = ri + scroll;
            float depth = (float) (s / MAW_RINGS);
            float fade = Mth.clamp((float) s / 0.6F, 0F, 1F) * Mth.clamp((MAW_RINGS - 0.3F - (float) s) / 0.8F, 0F, 1F);
            if (fade <= 0.01F) continue;
            int id = ri - base;
            Random rnd = new Random(c.casterId * 977L + id * 131L);
            double off = rnd.nextDouble() * Math.PI * 2 + t * 0.012 * ((id & 1) == 0 ? 1 : -1);
            float glowK = (float) Math.pow(depth, 1.3);
            for (int i = 0; i < MAW_TEETH; i++) {
                double th = off + i * Math.PI * 2 / MAW_TEETH;
                double jit = (rnd.nextDouble() - 0.5) * Math.PI * 2 / MAW_TEETH * 0.7;
                th += jit;
                double hw = Math.PI / MAW_TEETH * (0.35 + 0.65 * rnd.nextDouble());
                double lr = rnd.nextDouble();
                double len = (0.14 + 0.55 * lr * lr + (lr > 0.92 ? 0.2 : 0)) * teeth;
                double twist = (rnd.nextDouble() - 0.5) * 0.6;
                Vec3 b0 = mawPt(o, u, v, n, R, s, th - hw, op, t, 0), b1 = mawPt(o, u, v, n, R, s, th + hw, op, t, 0);
                Vec3 tip = mawPt(o, u, v, n, R, s + 0.7, th + twist, op, t, len);
                if (!glow) {
                    float a = 0.98F * show * fade;
                    quad(m, vc, b0, b1, tip, tip, 0.015F + 0.2F * glowK, 0.005F + 0.04F * glowK, 0.03F + 0.28F * glowK, a, a);
                } else {
                    // 牙の芯の光: 縁から先へ、奥ほど明るい桃紫
                    float a = (0.3F + 0.7F * glowK) * show * fade * pulse;
                    Vec3 bm = b0.add(b1).scale(0.5);
                    Vec3 w = b1.subtract(b0).scale(0.18);
                    float wr = 0.75F + 0.25F * glowK, wg = 0.25F + 0.35F * glowK * glowK, wb = 0.95F;
                    quad(m, vc, bm.add(w), bm.subtract(w), tip, tip, wr * a, wg * a, wb * a, a, a);
                    if (glowK > 0.3F) softGlow(m, vc, tip, R * 0.045F * (1 + glowK), 1F, 0.6F, 1F, 0.9F * a);
                }
            }
            if (glow) {
                // 輪の縁の細い光
                float a = (0.05F + 0.45F * glowK) * show * fade;
                for (int i = 0; i < MAW_SEG; i++) {
                    double a0 = i * Math.PI * 2 / MAW_SEG, a1 = (i + 1) * Math.PI * 2 / MAW_SEG;
                    Vec3 p0 = mawPt(o, u, v, n, R, s, a0, op, t, 0), p1 = mawPt(o, u, v, n, R, s, a1, op, t, 0);
                    Vec3 q0 = mawPt(o, u, v, n, R, s, a0, op, t, 0.035), q1 = mawPt(o, u, v, n, R, s, a1, op, t, 0.035);
                    quad(m, vc, p0, p1, q1, q0, 0.6F * a, 0.2F * a, 0.9F * a, a, a);
                }
            }
        }
        rimBlades(m, vc, o, u, v, n, R, op, t, show, teeth, glow, c);
        if (glow) {
            mawRim(m, vc, o, u, v, n, R, op, t, show, pulse);
            mawCore(m, vc, o, n, R, show * teeth, pulse, t, c);
        }
    }

    /** 口の縁の不揃いな刃: 内へ鉤のように反るもの・外へ突き出るもの。長さも幅もばらばら */
    private static void rimBlades(Matrix4f m, VertexConsumer vc, Vec3 o, Vec3 u, Vec3 v, Vec3 n, float R, float op, float t, float show, float grow, boolean glow, Cast c) {
        if (grow <= 0.01F) return;
        Random rnd = new Random(c.casterId * 4241L + 17);
        int N = 64;
        double step = Math.PI * 2 / N;
        for (int j = 0; j < N; j++) {
            double th = j * step + (rnd.nextDouble() - 0.5) * step * 0.9;
            double r1 = rnd.nextDouble(), r2 = rnd.nextDouble(), r3 = rnd.nextDouble(), r4 = rnd.nextDouble();
            boolean outward = r1 < 0.28;
            double len = (0.05 + 0.32 * Math.pow(r2, 1.6)) * (outward ? 0.55 : 1.0);
            if (r2 > 0.93 && !outward) len *= 1.6;   // ときどき、ひときわ長い刃
            len *= grow * (1 + 0.08 * Math.sin(t * 0.3 + j));
            double hw = step * (0.18 + 0.5 * r3);
            double hook = (r4 - 0.5) * 0.5;   // 鉤のように横へ反る
            Vec3 b0 = mawPt(o, u, v, n, R, 0, th - hw, op, t, -0.01), b1 = mawPt(o, u, v, n, R, 0, th + hw, op, t, -0.01);
            Vec3 tip, mid;
            if (outward) {
                tip = mawPt(o, u, v, n, R, -0.6 * len, th + hook * 0.6, op, t, -len);
                mid = mawPt(o, u, v, n, R, -0.25 * len, th + hook * 0.2, op, t, -len * 0.5);
            } else {
                tip = mawPt(o, u, v, n, R, 0.35 + len * 2, th + hook, op, t, len);
                mid = mawPt(o, u, v, n, R, 0.15 + len, th + hook * 0.35, op, t, len * 0.5);
            }
            Vec3 bm = b0.add(b1).scale(0.5);
            Vec3 mw = b1.subtract(b0).scale(0.32);
            if (!glow) {
                float a = 0.98F * show;
                // 根もと → 中ほど → 先（少し反った刃）
                quad(m, vc, b0, b1, mid.add(mw), mid.subtract(mw), 0.02F, 0.005F, 0.04F, a, a);
                quad(m, vc, mid.subtract(mw), mid.add(mw), tip, tip, 0.03F, 0.01F, 0.06F, a, a);
            } else {
                // 刃の片側の縁が光る
                float a = (0.45F + 0.35F * (float) r3) * show * grow;
                Vec3 e0 = b0.add(bm.subtract(b0).scale(0.75)), e1 = mid.subtract(mw.scale(0.6));
                quad(m, vc, b0, e0, e1, mid.subtract(mw), 0.85F, 0.45F, 1F, a, a);
                quad(m, vc, mid.subtract(mw), e1, tip, tip, 0.95F, 0.6F, 1F, a, a * 1.2F);
            }
        }
    }


    /** 口の縁取り: 体の黒と見分けがつくよう、明るい紫の線と、外へにじむ光、内へ差す光 */
    private static void mawRim(Matrix4f m, VertexConsumer vc, Vec3 o, Vec3 u, Vec3 v, Vec3 n, float R, float op, float t, float show, float pulse) {
        float a = show * (0.75F + 0.25F * pulse);
        if (a <= 0.01F) return;
        // 外にかかる、ゆっくり回る細い輪（二重・逆回り）
        for (int ring = 0; ring < 2; ring++) {
            double rr = 1.32 + ring * 0.14, spin = t * (ring == 0 ? 0.01 : -0.016);
            float ra = a * op * (ring == 0 ? 0.55F : 0.35F);
            for (int i = 0; i < MAW_SEG; i++) {
                if ((i + ring) % 9 == 0) continue;   // ところどころ途切れる
                double a0 = i * Math.PI * 2 / MAW_SEG + spin, a1 = (i + 1) * Math.PI * 2 / MAW_SEG + spin;
                Vec3 p0 = o.add(u.scale(Math.cos(a0) * R * rr)).add(v.scale(Math.sin(a0) * R * rr)), p1 = o.add(u.scale(Math.cos(a1) * R * rr)).add(v.scale(Math.sin(a1) * R * rr));
                Vec3 q0 = o.add(u.scale(Math.cos(a0) * R * (rr + 0.012))).add(v.scale(Math.sin(a0) * R * (rr + 0.012)));
                Vec3 q1 = o.add(u.scale(Math.cos(a1) * R * (rr + 0.012))).add(v.scale(Math.sin(a1) * R * (rr + 0.012)));
                quad(m, vc, p0, p1, q1, q0, 0.75F, 0.35F, 1F, ra, ra);
            }
        }
        for (int i = 0; i < MAW_SEG; i++) {
            double a0 = i * Math.PI * 2 / MAW_SEG, a1 = (i + 1) * Math.PI * 2 / MAW_SEG;
            // 縁でちらちら走る光
            float flick = 0.8F + 0.2F * Mth.sin((float) (a0 * 7 + t * 0.6));
            Vec3 l0 = mawPt(o, u, v, n, R, 0, a0, op, t, 0.025), l1 = mawPt(o, u, v, n, R, 0, a1, op, t, 0.025);
            Vec3 e0 = mawPt(o, u, v, n, R, 0, a0, op, t, -0.025), e1 = mawPt(o, u, v, n, R, 0, a1, op, t, -0.025);
            Vec3 h0 = mawPt(o, u, v, n, R, 0, a0, op, t, -0.3), h1 = mawPt(o, u, v, n, R, 0, a1, op, t, -0.3);
            Vec3 i0 = mawPt(o, u, v, n, R, 0.6, a0, op, t, 0.12), i1 = mawPt(o, u, v, n, R, 0.6, a1, op, t, 0.12);
            // 芯の明るい線
            quad(m, vc, l0, l1, e1, e0, 0.95F, 0.6F, 1F, a * flick, a * flick);
            // 外へにじむ紫
            quad(m, vc, e0, e1, h1, h0, 0.6F, 0.15F, 0.95F, 0.55F * a, 0F);
            // 内へ差しこむ桃紫（喉の入口）
            quad(m, vc, l0, l1, i1, i0, 0.9F, 0.3F, 0.85F, 0.45F * a, 0F);
        }
    }

    /** 喉の奥の光と、中心へ集まっていく光の破片 */
    private static void mawCore(Matrix4f m, VertexConsumer vc, Vec3 o, Vec3 n, float R, float al, float pulse, float t, Cast c) {
        if (al <= 0.01F) return;
        Vec3 deep = o.subtract(n.scale(R * 0.36 * (MAW_RINGS - 0.5)));
        softGlow(m, vc, deep, R * 1.1F * pulse, 0.55F, 0.12F, 0.85F, 0.45F * al);
        softGlow(m, vc, deep, R * 0.55F * pulse, 1F, 0.35F, 0.85F, 0.8F * al);
        softGlow(m, vc, deep, R * 0.22F, 1F, 0.88F, 1F, 1F * al);
        // 光の破片: 縁から中心へ、すぼまりながら流れ込む
        Vec3 u = n.cross(UP);
        u = u.lengthSqr() > 1e-4 ? u.normalize() : c.frame.sr;
        Vec3 v = u.cross(n).normalize();
        Random rnd = new Random(c.casterId * 53L + 11);
        for (int i = 0; i < 54; i++) {
            double th = rnd.nextDouble() * Math.PI * 2;
            float sp = 0.03F + rnd.nextFloat() * 0.04F, ph = rnd.nextFloat();
            float q = (ph + t * sp) % 1F;
            double r0 = R * (0.04 + 1.1 * Math.pow(1 - q, 1.4)), r1 = r0 + R * (0.12 + 0.4 * (1 - q));
            Vec3 dir = u.scale(Math.cos(th)).add(v.scale(Math.sin(th)));
            Vec3 tan = u.scale(-Math.sin(th)).add(v.scale(Math.cos(th)));
            // 外ほど手前、中心ほど奥（すり鉢）
            Vec3 a = deep.add(dir.scale(r0)).add(n.scale(R * 2.2 * r0 / R * 0.9));
            Vec3 b = deep.add(dir.scale(r1)).add(n.scale(R * 2.2 * r1 / R * 0.9));
            float w = (float) (R * (0.012 + 0.03 * (1 - q)));
            float a0 = al * (0.2F + 0.8F * q);
            int kind = i % 3;
            float r = kind == 0 ? 1F : kind == 1 ? 0.85F : 0.6F, g = kind == 0 ? 0.85F : kind == 1 ? 0.35F : 0.3F, bl = 1F;
            quad(m, vc, a, a, b.add(tan.scale(w)), b.subtract(tan.scale(w)), r * a0, g * a0, bl * a0, a0, 0F);
        }
    }

    // ------------------------------------------------------------------ 吸い込まれる砂埃・土くれ・小石

    static final class Debris {
        Vec3 p0;
        float launch, dur, arc, swirl, ph, size, spin, r, g, b;
        boolean dust;
    }

    private static void initDebris(Cast c) {
        Minecraft mc = Minecraft.getInstance();
        Random rnd = new Random(c.casterId * 7919L + 3);
        Vec3 nh = new Vec3(c.mawN.x, 0, c.mawN.z);
        nh = nh.lengthSqr() > 1e-4 ? nh.normalize() : c.frame.sf;
        double far = camFar(c);
        Vec3 g0 = c.hangCenter.add(nh.scale(far * 0.45));
        Debris[] out = new Debris[260];
        for (int i = 0; i < out.length; i++) {
            Debris d = new Debris();
            d.dust = i >= 190;
            double a = rnd.nextDouble() * Math.PI * 2, rr = Math.sqrt(rnd.nextDouble()) * far * 0.7;
            double x = g0.x + Math.cos(a) * rr, z = g0.z + Math.sin(a) * rr;
            double y = c.caster.y;
            int col = 0x6B5437;
            if (c.own) col = d.dust ? 0x4A2068 : 0x1A0A26;
            else if (mc.level != null) {
                int hy = mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
                if (hy > mc.level.getMinBuildHeight() + 1 && Math.abs(hy - c.caster.y) < 24) {
                    y = hy;
                    net.minecraft.core.BlockPos bp = net.minecraft.core.BlockPos.containing(x, hy - 1, z);
                    int mcol = mc.level.getBlockState(bp).getMapColor(mc.level, bp).col;
                    if (mcol != 0) col = mcol;
                }
            }
            if (!d.dust && !c.own && rnd.nextInt(3) == 0) col = 0x6E6E72;  // 小石
            float dk = 0.5F + rnd.nextFloat() * 0.25F;
            d.r = ((col >> 16) & 255) / 255F * dk;
            d.g = ((col >> 8) & 255) / 255F * dk;
            d.b = (col & 255) / 255F * dk;
            d.p0 = new Vec3(x, y + 0.1, z);
            d.launch = SUCK - 4 + rnd.nextFloat() * (SWALLOW - SUCK - 4);
            d.dur = 9 + rnd.nextFloat() * 15;
            d.arc = (float) ((1 + rnd.nextFloat() * 6) * SF);
            d.swirl = (float) ((0.5F + rnd.nextFloat() * 3.5F) * SF);
            d.ph = rnd.nextFloat() * 6.28F;
            d.spin = 0.2F + rnd.nextFloat() * 0.6F;
            d.size = d.dust ? (0.9F + rnd.nextFloat() * 2.2F) * (float) SF : (rnd.nextInt(8) == 0 ? 0.45F + rnd.nextFloat() * 0.5F : 0.07F + rnd.nextFloat() * 0.3F);
            out[i] = d;
        }
        c.debris = out;
    }

    private static void debris(Matrix4f m, VertexConsumer vc, Vec3 cam, Cast c, float t) {
        if (t < SUCK - 8 || t > SWALLOW + 2) return;
        if (c.debris == null) initDebris(c);
        Vec3 M = mawCenter(c, t);
        float R = mawR(t);
        for (int i = 0; i < c.debris.length; i++) {
            Debris d = c.debris[i];
            float q = (t - d.launch) / d.dur;
            if (q < -0.2F || q >= 1F) continue;
            Vec3 p;
            Vec3 vel = UP;
            if (q < 0) {
                // 飛ぶ前: 地面でかたかた震える
                if (d.dust) continue;
                p = d.p0.add(0, 0.06 * Math.abs(Math.sin(t * 3.1 + i)), 0);
            } else {
                Vec3 dest = M.add(c.mawN.scale(-R * 0.5)).add(Math.sin(d.ph) * R * 0.25, Math.cos(d.ph * 1.3) * R * 0.25, 0);
                Vec3 path = dest.subtract(d.p0);
                float e = q * q;
                p = d.p0.add(path.scale(e)).add(0, Math.sin(Math.PI * q) * d.arc, 0);
                Vec3 ax = path.normalize();
                Vec3 a1 = ax.cross(UP);
                a1 = a1.lengthSqr() > 1e-4 ? a1.normalize() : c.frame.sr;
                Vec3 a2 = ax.cross(a1);
                double ang = d.ph + q * 9, sr = d.swirl * Math.sin(Math.PI * Math.min(1F, q * 1.2F));
                p = p.add(a1.scale(Math.cos(ang) * sr)).add(a2.scale(Math.sin(ang) * sr));
                vel = path.scale(2 * q).add(0, Math.cos(Math.PI * q) * d.arc * Math.PI, 0);
                vel = vel.lengthSqr() > 1e-4 ? vel.normalize() : UP;
            }
            Vec3 o = p.subtract(cam);
            if (d.dust) {
                // 砂埃: 薄い茶色のもや（飛ぶ向きに伸びる）
                float a = 0.32F * Mth.clamp(q * 5F, 0F, 1F) * (1 - q);
                float sz = d.size * (0.6F + 0.8F * q);
                Vec3 st = vel.scale(sz * (1 + 2.5 * q));
                Vec3 sd = vel.cross(o);
                sd = sd.lengthSqr() > 1e-6 ? sd.normalize().scale(sz * 0.6) : new Vec3(sz * 0.6, 0, 0);
                quad(m, vc, o.subtract(st).add(sd), o.subtract(st).subtract(sd), o.add(st).subtract(sd.scale(0.5)), o.add(st).add(sd.scale(0.5)),
                        d.r * 1.3F, d.g * 1.3F, d.b * 1.3F, 0F, a);
                continue;
            }
            // 土くれ・小石: 回りながら飛ぶ小さな塊（口に近づくと縮んで消える）
            float sz = d.size * (q > 0.8F ? (1 - q) / 0.2F : 1F);
            if (sz <= 0.01F) continue;
            org.joml.Quaternionf rot = new org.joml.Quaternionf().rotateXYZ(t * d.spin + d.ph, t * d.spin * 0.7F, d.ph * 2);
            org.joml.Vector3f ex = rot.transform(new org.joml.Vector3f(sz, 0, 0)), ey = rot.transform(new org.joml.Vector3f(0, sz * 0.75F, 0)),
                    ez = rot.transform(new org.joml.Vector3f(0, 0, sz * 0.85F));
            Vec3 X = new Vec3(ex.x(), ex.y(), ex.z()), Y = new Vec3(ey.x(), ey.y(), ey.z()), Z = new Vec3(ez.x(), ez.y(), ez.z());
            cubeFace(m, vc, o, X, Y, Z, d, 1.0F);
            cubeFace(m, vc, o, X.scale(-1), Y, Z.scale(-1), d, 0.6F);
            cubeFace(m, vc, o, Y, Z, X, d, 0.85F);
            cubeFace(m, vc, o, Y.scale(-1), Z, X.scale(-1), d, 0.5F);
            cubeFace(m, vc, o, Z, X, Y, d, 0.75F);
            cubeFace(m, vc, o, Z.scale(-1), X, Y.scale(-1), d, 0.65F);
        }
    }

    /** 塊の一面（中心 o、面の向き f、面の広がり a・b） */
    private static void cubeFace(Matrix4f m, VertexConsumer vc, Vec3 o, Vec3 f, Vec3 a, Vec3 b, Debris d, float sh) {
        Vec3 c = o.add(f);
        if (f.dot(c) > 0) return;   // 裏を向いた面は描かない
        quad(m, vc, c.subtract(a).subtract(b), c.add(a).subtract(b), c.add(a).add(b), c.subtract(a).add(b), d.r * sh, d.g * sh, d.b * sh, 1F, 1F);
    }

    // ================================================================== 大蜘蛛を遮る地形・建物を、影へ沈める
    // クライアントの中だけで、足の高さより上のブロックを取りのけ、その姿を自分で描いて沈めていく。
    // 終わりには影から浮かび上がらせ、元のブロックへ戻す（サーバーのワールドは変えない）。

    private static final int SINK_MAX = 14000, SINK_BATCH = 2500;

    static final class Sunk {
        final java.util.List<net.minecraft.core.BlockPos> pos = new java.util.ArrayList<>();
        final java.util.List<net.minecraft.world.level.block.state.BlockState> st = new java.util.ArrayList<>();
        int[] light;
        boolean[] surf;
        int removed, restored, gy, depth;
        boolean done;
    }

    /** 沈める範囲を集める（大蜘蛛のまわり） */
    private static void sinkCapture(Cast c, net.minecraft.client.multiplayer.ClientLevel lv) {
        Sunk sk = new Sunk();
        c.sunk = sk;
        sk.gy = Mth.floor(c.caster.y + 0.01);
        Vec3 ctr = c.frame.toWorld(new Vec3(0, 0, THORAX.z));
        int R = (int) (20 * S);
        int cx = Mth.floor(ctr.x), cz = Mth.floor(ctr.z);
        java.util.List<int[]> cols = new java.util.ArrayList<>();
        for (int dx = -R; dx <= R; dx++)
            for (int dz = -R; dz <= R; dz++)
                if (dx * dx + dz * dz <= R * R) cols.add(new int[] {dx, dz, dx * dx + dz * dz});
        cols.sort(java.util.Comparator.comparingInt(a -> a[2]));
        java.util.Set<Long> set = new java.util.HashSet<>();
        int top = sk.gy;
        net.minecraft.core.BlockPos.MutableBlockPos mp = new net.minecraft.core.BlockPos.MutableBlockPos();
        outer:
        for (int[] col : cols) {
            int x = cx + col[0], z = cz + col[1];
            double hx = x + 0.5 - c.caster.x, hz = z + 0.5 - c.caster.z;
            if (hx * hx + hz * hz < 6.25) continue;   // 自分の足もとは残す
            if (!lv.hasChunk(x >> 4, z >> 4)) continue;
            int h = lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            for (int y = sk.gy; y <= h; y++) {
                mp.set(x, y, z);
                var s = lv.getBlockState(mp);
                if (s.isAir() || s.hasBlockEntity() || s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) continue;
                net.minecraft.core.BlockPos bp = mp.immutable();
                sk.pos.add(bp);
                sk.st.add(s);
                set.add(bp.asLong());
                top = Math.max(top, y);
                if (sk.pos.size() >= SINK_MAX) break outer;
            }
        }
        int n = sk.pos.size();
        sk.light = new int[n];
        sk.surf = new boolean[n];
        sk.depth = top - sk.gy + 3;
        for (int i = 0; i < n; i++) {
            net.minecraft.core.BlockPos p = sk.pos.get(i);
            // 外に面しているか（面していれば、その外の明るさで描く）
            boolean exposed = false;
            int bl = 0, sl = 0;
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                net.minecraft.core.BlockPos q = p.relative(d);
                if (set.contains(q.asLong())) continue;
                if (!lv.getBlockState(q).isSolidRender(lv, q)) {
                    exposed = true;
                    int l = net.minecraft.client.renderer.LevelRenderer.getLightColor(lv, q);
                    bl = Math.max(bl, l & 0xFFFF);
                    sl = Math.max(sl, (l >> 16) & 0xFFFF);
                }
            }
            sk.surf[i] = exposed;
            sk.light[i] = bl | (sl << 16);
        }
    }

    /** 毎tick: 少しずつ取りのけ、終わりには少しずつ戻す */
    private static void sinkTick(Cast c, float t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || c.own) return;      // 自分が撃った時は影の世界に変わるので、地形に手を付けない
        if (c.sunk == null) {
            if (t >= SINK - 2 && t < SWALLOW) sinkCapture(c, mc.level);
            else return;
        }
        Sunk sk = c.sunk;
        int n = sk.pos.size();
        if (sk.removed < n && t < CAM_END) {
            int e = Math.min(n, sk.removed + SINK_BATCH);
            for (int i = sk.removed; i < e; i++) mc.level.setBlock(sk.pos.get(i), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
            sk.removed = e;
        }
        if (t >= END - 3) sinkRestore(c, false);
        // 沈む間: 影の際から黒い靄
        if (t > SINK && t < SINK + SINK_LEN && n > 0) {
            var r = mc.level.random;
            for (int i = 0; i < 10; i++) {
                int j = r.nextInt(n);
                if (!sk.surf[j]) continue;
                net.minecraft.core.BlockPos p = sk.pos.get(j);
                mc.level.addParticle(r.nextBoolean() ? ParticleTypes.SQUID_INK : ParticleTypes.LARGE_SMOKE, p.getX() + r.nextDouble(), sk.gy + 0.2, p.getZ() + r.nextDouble(), 0, 0.06, 0);
            }
        }
    }

    /** 元のブロックへ戻す（all: いっぺんに） */
    private static void sinkRestore(Cast c, boolean all) {
        Sunk sk = c.sunk;
        if (sk == null || sk.done) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            sk.done = true;
            return;
        }
        int e = all ? sk.removed : Math.min(sk.removed, sk.restored + SINK_BATCH);
        for (int i = sk.restored; i < e; i++) mc.level.setBlock(sk.pos.get(i), sk.st.get(i), 2 | 16);
        sk.restored = e;
        if (sk.restored >= sk.removed && (all || sk.removed >= sk.pos.size() || c.time(0) >= CAM_END)) sk.done = true;
    }

    /** 沈んだ深さ（ブロック。0 = 元の位置） */
    private static float sinkDepth(Cast c, float t) {
        float down = k(t, SINK, SINK_LEN);
        float up = k(t, CAM_END, END - 4 - CAM_END);
        return c.sunk.depth * down * (1 - up);
    }

    /** 取りのけたブロックを、沈んでいく姿で描く */
    private static void drawSunk(PoseStack ps, MultiBufferSource.BufferSource buf, Vec3 cam, net.minecraft.client.renderer.culling.Frustum fr, float partial) {
        Minecraft mc = Minecraft.getInstance();
        var brd = mc.getBlockRenderer();
        boolean any = false;
        for (Cast c : CASTS.values()) {
            Sunk sk = c.sunk;
            if (sk == null || sk.done) continue;
            float t = c.time(partial);
            float d = sinkDepth(c, t);
            float darkK = Mth.clamp(d / Math.max(1F, sk.depth * 0.6F), 0F, 1F);
            int drawn = 0;
            for (int i = sk.restored; i < sk.removed; i++) {
                if (!sk.surf[i]) continue;
                net.minecraft.core.BlockPos p = sk.pos.get(i);
                double y = p.getY() - d;
                if (y + 1 < sk.gy - 0.05) continue;   // もう地の下
                if (fr != null && !fr.isVisible(new net.minecraft.world.phys.AABB(p.getX(), y, p.getZ(), p.getX() + 1, y + 1, p.getZ() + 1))) continue;
                if (++drawn > 9000) break;
                int l = sk.light[i];
                int bl = Math.round((l & 0xFFFF) / 16F * (1 - darkK)), sl = Math.round(((l >> 16) & 0xFFFF) / 16F * (1 - darkK));
                ps.pushPose();
                ps.translate(p.getX() - cam.x, y - cam.y, p.getZ() - cam.z);
                brd.renderSingleBlock(sk.st.get(i), ps, buf, net.minecraft.client.renderer.LightTexture.pack(bl, sl), net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
                ps.popPose();
                any = true;
            }
        }
        if (any) buf.endBatch();
    }

    // ------------------------------------------------------------------ 八つの眼

    /** 眼が灯る順（小さな外の眼から、最後に正面の大きな眼） */
    private static final int[] EYE_RANK = {7, 6, 5, 4, 3, 2, 1, 0};

    /** 眼 i の開き（0..1） */
    static float eyeOpen(int i, float t) {
        return k(t, EYES + 3 + EYE_RANK[i] * EYE_GAP, 3);
    }

    /** カメラを向く楕円（中心の色 → 縁の色。o はカメラからの相対位置） */
    private static void ellBill(Matrix4f m, VertexConsumer vc, Vec3 o, float rx, float ry, float r, float g, float b, float aIn, float aOut) {
        if (rx <= 0.001F || ry <= 0.001F || aIn <= 0.003F) return;
        org.joml.Quaternionf q = Minecraft.getInstance().gameRenderer.getMainCamera().rotation();
        org.joml.Vector3f ux = q.transform(new org.joml.Vector3f(1, 0, 0)), uy = q.transform(new org.joml.Vector3f(0, 1, 0));
        Vec3 x = new Vec3(ux.x(), ux.y(), ux.z()), y = new Vec3(uy.x(), uy.y(), uy.z());
        int n = 20;
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            Vec3 p0 = o.add(x.scale(Math.cos(a0) * rx)).add(y.scale(Math.sin(a0) * ry)), p1 = o.add(x.scale(Math.cos(a1) * rx)).add(y.scale(Math.sin(a1) * ry));
            quad(m, vc, o, o, p1, p0, r, g, b, aIn, aOut);
        }
    }

    /** 一つの眼: 奥から光がともる（ふっと灯り、少し揺らいでから落ち着く） */
    private static void eye(Matrix4f m, VertexConsumer vc, Vec3 o, float sz, float open, float since, float al, float pulse) {
        if (open <= 0.01F || al <= 0.01F) return;
        // 灯りはじめの揺らぎ（ろうそくに火が移るように）
        float flick = since < 8 ? 0.75F + 0.25F * Mth.sin(since * 2.9F) * (1 - since / 8F) : 1F;
        float b = open * flick * al;
        softGlow(m, vc, o, sz * (1.6F + 1.6F * open), 0.5F, 0.12F, 0.85F, 0.35F * b * pulse);
        softGlow(m, vc, o, sz * 1.05F, 0.8F, 0.45F, 1F, 0.8F * b * pulse);
        softGlow(m, vc, o, sz * 0.5F, 1F, 0.92F, 1F, b);
    }

    // ------------------------------------------------------------------ 小蜘蛛の群れ（沼から糸を伝って降り、標的に群がる）

    private static final int BROOD = 16;

    private static void spiderlings(Matrix4f m, VertexConsumer vc, Vec3 cam, Cast c, float t, float partial) {
        if (t < THREAD + 10 || t >= TAKE) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float fade = 1 - k(t, SUCK + 6, TAKE - SUCK - 8);
        org.joml.Quaternionf cq = mc.gameRenderer.getMainCamera().rotation();
        org.joml.Vector3f ux = cq.transform(new org.joml.Vector3f(1, 0, 0)), uy = cq.transform(new org.joml.Vector3f(0, 1, 0));
        Vec3 bx = new Vec3(ux.x(), ux.y(), ux.z()), by = new Vec3(uy.x(), uy.y(), uy.z());
        int total = 0;
        for (int ti = 0; ti < c.targets.length && total < 72; ti++) {
            Entity e = mc.level.getEntity(c.targets[ti]);
            if (e == null) continue;
            Vec3 p = e.getPosition(partial);
            double rx = Math.max(0.45, e.getBbWidth() * 0.68) * 1.08, ry = e.getBbHeight() * 0.58 + 0.2;
            Vec3 ctr = p.add(0, e.getBbHeight() * 0.5, 0);
            Vec3 top = p.add(0, e.getBbHeight() + 0.2, 0);
            int n = ti == 0 ? BROOD : 6;
            float scale = (float) Mth.clamp(Math.max(e.getBbWidth(), e.getBbHeight()) * 0.18, 0.22, 1.6);
            for (int j = 0; j < n && total < 72; j++, total++) {
                Random rnd = new Random(c.casterId * 31L + ti * 977L + j * 131L);
                float st = THREAD + 10 + j * 1.6F + rnd.nextFloat() * 3;
                float q = (t - st) / 16F;
                if (q <= 0) continue;
                // 降りてくる糸（からめとる糸と同じ所から）
                int ji = j % 5;
                double a = (ti * 1.7 + ji * Math.PI * 2 / 5), r = 2 + (ji % 3) * 1.6;
                Vec3 a0 = c.sky.add(Math.cos(a) * r, -2.2, Math.sin(a) * r);
                Vec3 tp = top.add(Math.cos(a + ji) * e.getBbWidth() * 0.4, -e.getBbHeight() * 0.25 * ji / 5, Math.sin(a + ji) * e.getBbWidth() * 0.4);
                Vec3 pos;
                double ang;
                if (q < 1) {
                    float u = ease(q);
                    pos = a0.add(tp.subtract(a0).scale(u));
                    ang = Math.PI * 0.5;   // 頭を下にして降りる
                } else {
                    // 標的の上を這い回る
                    double ph = rnd.nextDouble() * Math.PI * 2 + (t - st) * (0.04 + rnd.nextDouble() * 0.05) * (rnd.nextBoolean() ? 1 : -1);
                    double th = 0.5 + 2.1 * (0.5 + 0.5 * Math.sin((t - st) * 0.03 + j));
                    Vec3 sp = ell(ctr, rx, ry, rx, th, ph);
                    float blend = Mth.clamp((q - 1) * 2, 0F, 1F);
                    pos = tp.add(sp.subtract(tp).scale(blend));
                    ang = ph + j;
                }
                spiderSprite(m, vc, pos.subtract(cam), bx, by, scale * (0.8F + 0.4F * rnd.nextFloat()), ang, t * 0.9F + j, Mth.clamp(q * 3, 0F, 1F) * fade);
            }
        }
    }

    /** 影の小蜘蛛（カメラを向いた平たい姿: 腹・頭・八本の脚） */
    private static void spiderSprite(Matrix4f m, VertexConsumer vc, Vec3 o, Vec3 bx, Vec3 by, float sz, double ang, float walk, float al) {
        if (al <= 0.01F) return;
        double ca = Math.cos(ang), sa = Math.sin(ang);
        // 体の向き（画面の中で ang の方へ頭）
        Vec3 fw = bx.scale(ca).add(by.scale(sa)), sd = bx.scale(-sa).add(by.scale(ca));
        Vec3 abd = o.subtract(fw.scale(sz * 0.32)), head = o.add(fw.scale(sz * 0.22));
        blob2(m, vc, abd, fw, sd, sz * 0.34F, sz * 0.26F, al);
        blob2(m, vc, head, fw, sd, sz * 0.17F, sz * 0.15F, al);
        for (int s = -1; s <= 1; s += 2) {
            for (int i = 0; i < 4; i++) {
                double la = Math.toRadians(-55 + i * 37) + Math.sin(walk + i * 1.7 + (s > 0 ? 0 : 1.6)) * 0.25;
                Vec3 dir = fw.scale(Math.sin(la)).add(sd.scale(s * Math.cos(la)));
                Vec3 root = o.add(fw.scale(sz * 0.05 - i * 0.05 * sz));
                Vec3 knee = root.add(dir.scale(sz * 0.42)).add(fw.scale(sz * 0.1 * (i < 2 ? 1 : -1)));
                Vec3 foot = knee.add(dir.scale(sz * 0.38)).subtract(fw.scale(sz * 0.12 * (i < 2 ? -1 : 1)));
                band3(m, vc, root, knee, sz * 0.035F, sz * 0.025F, al);
                band3(m, vc, knee, foot, sz * 0.025F, sz * 0.008F, al);
            }
        }
    }

    private static void blob2(Matrix4f m, VertexConsumer vc, Vec3 o, Vec3 fw, Vec3 sd, float rf, float rs, float al) {
        int n = 12;
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            Vec3 p0 = o.add(fw.scale(Math.cos(a0) * rf)).add(sd.scale(Math.sin(a0) * rs)), p1 = o.add(fw.scale(Math.cos(a1) * rf)).add(sd.scale(Math.sin(a1) * rs));
            quad(m, vc, o, o, p1, p0, 0.02F, 0.0F, 0.04F, 0.97F * al, 0.97F * al);
        }
    }

    /** 画面に平たい細い帯（a → b） */
    private static void band3(Matrix4f m, VertexConsumer vc, Vec3 a, Vec3 b, float wa, float wb, float al) {
        Vec3 d = b.subtract(a);
        Vec3 n = d.cross(a.add(b).scale(0.5));
        if (n.lengthSqr() < 1e-9) return;
        n = n.normalize();
        quad(m, vc, a.add(n.scale(wa)), a.subtract(n.scale(wa)), b.subtract(n.scale(wb)), b.add(n.scale(wb)), 0.02F, 0F, 0.04F, 0.97F * al, 0.97F * al);
    }

    // ------------------------------------------------------------------ 魂が先に剥がれて吸い込まれる

    /** 吸い込まれる標的から、青白い残像（魂）が引き剥がされ、体より先に口の奥へ */
    private static void souls(PoseStack ps, MultiBufferSource.BufferSource buf, Vec3 cam, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var disp = mc.getEntityRenderDispatcher();
        boolean any = false;
        for (Cast c : CASTS.values()) {
            float t = c.time(partial);
            if (t < SUCK || t >= TAKE + 4) continue;
            Vec3 M = mawCenter(c, t).subtract(c.mawN.scale(mawR(t) * 0.5));
            for (int ti = 0; ti < c.targets.length; ti++) {
                Entity e = mc.level.getEntity(c.targets[ti]);
                if (e == null || !e.isAlive() && t > TAKE) continue;
                Vec3 p = e.getPosition(partial);
                // 残像を三つ重ねる（先頭ほど口に近く、濃い）
                for (int k = 0; k < 3; k++) {
                    float g = k(t, SUCK + 3 + ti * 0.7F + k * 2.4F, (TAKE - SUCK) * 0.6F);
                    if (g <= 0.01F || g >= 0.999F) continue;
                    float gg = g * g;
                    Vec3 at = p.add(M.subtract(p.add(0, e.getBbHeight() * 0.5, 0)).scale(gg));
                    float al = (0.55F - k * 0.15F) * Mth.clamp(g * 5F, 0F, 1F) * (1 - gg);
                    if (al <= 0.02F) continue;
                    float stretch = 1F + 1.6F * g;
                    Vec3 dir = M.subtract(at);
                    ps.pushPose();
                    ps.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
                    // 口の方へ引き伸ばす（縦方向だけ伸ばす簡単な形）
                    ps.scale(1F / (float) Math.sqrt(stretch), stretch, 1F / (float) Math.sqrt(stretch));
                    float yaw = Mth.lerp(partial, e.yRotO, e.getYRot());
                    MultiBufferSource ghost = type -> new SoulTint(buf.getBuffer(FxTypes.GLOW), al);
                    boolean sh = mc.options.entityShadows().get();
                    disp.setRenderShadow(false);
                    try {
                        disp.render(e, 0, 0, 0, yaw, partial, ps, ghost, net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
                    } catch (Throwable ignored) {
                        // 描けない姿の者は、魂を出さない
                    } finally {
                        disp.setRenderShadow(sh);
                    }
                    ps.popPose();
                    any = true;
                }
            }
        }
        if (any) buf.endBatch(FxTypes.GLOW);
    }

    /** 体の形だけを使い、青白く光る半透明（加算）で描く */
    static final class SoulTint implements VertexConsumer {
        private final VertexConsumer d;
        private final float al;

        SoulTint(VertexConsumer d, float al) {
            this.d = d;
            this.al = al;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            d.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            d.color(0.45F, 0.85F, 1F, al * 0.5F);
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            return this;
        }

        @Override
        public void endVertex() {
            d.endVertex();
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {
        }

        @Override
        public void unsetDefaultColor() {
        }
    }

    // ------------------------------------------------------------------ 影が刀へ還り、器が砕ける

    /** 刀（掲げた刀身）の位置。自分を一人称で見ている時は、画面の右下に持つ刀の位置 */
    private static Vec3 bladePoint(Cast c, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && c.casterId == mc.player.getId() && camCast == null && mc.options.getCameraType().isFirstPerson()) {
            net.minecraft.client.Camera cm = mc.gameRenderer.getMainCamera();
            Vec3 look = new Vec3(cm.getLookVector()), up = new Vec3(cm.getUpVector()), right = look.cross(up).normalize();
            return cm.getPosition().add(look.scale(0.9)).add(right.scale(0.42)).add(up.scale(-0.28));
        }
        return c.caster.add(c.side.scale(0.34)).add(c.fwd.scale(0.25)).add(0, 2.7, 0);
    }

    /** 沈む大蜘蛛から影が還る: まわりの地面から黒い筋が足もとへ這い寄り、渦を巻いて刀身へ昇る */
    private static void shadowReturn(Matrix4f m, VertexConsumer vc, Vec3 cam, Cast c, float t, float partial, boolean glow) {
        if (t < RETURN || t > END + 2) return;
        float u = k(t, RETURN, 12), up = k(t, RETURN + 8, END - RETURN - 8);
        float out = 1 - k(t, END - 2, 4);
        if (out <= 0.01F) return;
        Vec3 feet = c.caster.add(0, 0.05, 0);
        Vec3 blade = bladePoint(c, partial);
        Random rnd = new Random(c.casterId * 59L + 3);
        for (int i = 0; i < 14; i++) {
            double a = i * Math.PI * 2 / 14 + rnd.nextDouble() * 0.3;
            double r0 = 10 + rnd.nextDouble() * 10;
            float st = RETURN + rnd.nextFloat() * 4;
            float q = ease(Mth.clamp((t - st) / 10F, 0F, 1F));
            // 地を這う筋（外から足もとへ。頭が進み、尾が縮む）
            double head = r0 * (1 - q), tail = Math.min(r0, head + r0 * 0.5 * (1 - up));
            if (tail - head > 0.05) {
                Vec3 h = feet.add(Math.cos(a + head * 0.06) * head, 0, Math.sin(a + head * 0.06) * head);
                Vec3 tl = feet.add(Math.cos(a + tail * 0.06) * tail, 0, Math.sin(a + tail * 0.06) * tail);
                if (!glow) {
                    drape(cam, c.caster.y);
                    flat(m, vc, cam, tl, h, 0.05F, 0.22F, 0.9F * out);
                    undrape();
                }
            }
            // 足もとから刀身へ、渦を巻いて昇る
            if (q > 0.6F) {
                float rise = Mth.clamp((t - st - 6) / 10F, 0F, 1F);
                Vec3 prev = null;
                int seg = 10;
                for (int s = 0; s <= seg; s++) {
                    double f = s / (double) seg * rise;
                    double sw = (1 - f) * 0.6;
                    Vec3 base = feet.add(blade.subtract(feet).scale(f));
                    Vec3 pt = base.add(Math.cos(a + f * 6 + t * 0.2) * sw, 0, Math.sin(a + f * 6 + t * 0.2) * sw);
                    if (prev != null) {
                        Vec3 pa = prev.subtract(cam), pb = pt.subtract(cam);
                        liquidStrand(m, vc, pa, pb, 0.05F * (1 - (float) f * 0.6F), 0.03F, glow, out * (glow ? 0.6F : 0.9F));
                    }
                    prev = pt;
                }
            }
        }
        // 刀身にまとわりつく黒い靄と、紫のひび
        if (up > 0.05F) {
            Vec3 o = blade.subtract(cam);
            if (glow) softGlow(m, vc, o, 0.35F + 0.25F * up, 0.6F, 0.2F, 1F, 0.6F * up * out);
            else ellBill(m, vc, o, 0.3F * up, 0.3F * up, 0.01F, 0F, 0.02F, 0.6F * out, 0F);
        }
    }

    /** 砕けた刀の破片: 黒い糸になって、ほどけて消える（終わりの合図から 30 tick） */
    private static void shards(PoseStack ps, VertexConsumer vc, Vec3 cam, Cast c, float partial) {
        if (c.end == Long.MAX_VALUE) return;
        float dt = ClientKatanaState.clientTicks + partial - c.end;
        if (dt < 0 || dt > 30) return;
        if (c.shardFrom == null) c.shardFrom = bladePoint(c, partial);
        Random rnd = new Random(c.casterId * 7L + 1);
        float now = ClientKatanaState.clientTicks + partial;
        for (int i = 0; i < 22; i++) {
            Vec3 v = new Vec3(rnd.nextGaussian(), rnd.nextGaussian() * 0.6 + 0.5, rnd.nextGaussian()).normalize().scale(0.05 + rnd.nextDouble() * 0.06);
            float life = 18 + rnd.nextFloat() * 12, f = dt / life;
            if (f >= 1) continue;
            Vec3 p = c.shardFrom.add(v.scale(dt * (1 - f * 0.5))).add(0, -0.0015 * dt * dt, 0);
            // ほどける: 一本の糸が、だんだん短く、細くなり、くるりと巻く
            double len = (0.25 + rnd.nextDouble() * 0.3) * (1 - f);
            double ang = rnd.nextDouble() * Math.PI * 2 + dt * 0.4;
            Vec3 d1 = new Vec3(Math.cos(ang), Math.sin(ang * 1.3) * 0.6, Math.sin(ang)).normalize().scale(len);
            Vec3 mid = p.add(d1.scale(0.5)).add(d1.cross(new Vec3(0, 1, 0)).scale(0.6 * f));
            float al = 0.9F * (1 - f);
            threadSeg(ps, vc, cam, p, mid, i * 11L, 0.012F, al);
            threadSeg(ps, vc, cam, mid, p.add(d1), i * 11L + 5, 0.01F, al);
        }
    }

    // ------------------------------------------------------------------ 余韻の跡（大蜘蛛の焼け跡と、千切れた糸）

    record Remnant(Frame frame, double y, Vec3 caster, long start, int seed, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim) {}

    private static final java.util.List<Remnant> REMNANTS = new java.util.ArrayList<>();

    private static void remnants(Matrix4f m, VertexConsumer vc, Vec3 cam, float partial, boolean glow) {
        if (REMNANTS.isEmpty()) return;
        float now = ClientKatanaState.clientTicks + partial;
        REMNANTS.removeIf(r -> now - r.start() > REMNANT_LEN);
        var lvl = Minecraft.getInstance().level;
        for (Remnant r : REMNANTS) {
            if (lvl == null || r.dim() != lvl.dimension()) continue;
            float age = now - r.start();
            float al = k(age, 0, 20) * (1 - k(age, REMNANT_LEN - 240, 240));
            if (al <= 0.01F) continue;
            Frame f = r.frame();
            double y = r.y() + 0.025;
            float SS = (float) S;
            double ang = Math.atan2(f.sf.z, f.sf.x);
            Pose rest = new Pose(0, Vec3.ZERO, 0, 0, 0, 0);
            if (!glow) {
                drape(cam, r.y());
                // 焼け跡: 黒くすすけた大蜘蛛の形（真ん中ほど濃い）
                Vec3 th = f.toWorld(new Vec3(0, 0, THORAX.z)), ab = f.toWorld(new Vec3(0, 0, ABDOMEN.z));
                disc(m, vc, cam, new Vec3(th.x, y, th.z), THORAX_R.x * SS, THORAX_R.z * SS, ang, 0.55F * al, age);
                disc(m, vc, cam, new Vec3(ab.x, y, ab.z), ABDOMEN_R.x * SS, ABDOMEN_R.z * SS, ang, 0.5F * al, age);
                for (int s = -1; s <= 1; s += 2) {
                    for (int i = 0; i < 4; i++) {
                        Vec3[] lg = leg(rest, i, s, 0);
                        Vec3 prev = null;
                        for (int j = 0; j < lg.length; j++) {
                            Vec3 w = f.toWorld(new Vec3(lg[j].x, 0, lg[j].z));
                            w = new Vec3(w.x, y, w.z);
                            if (prev != null) flat(m, vc, cam, prev, w, (1.6F - 0.4F * (j - 1)) * SS, Math.max(0.25F, 1.6F - 0.4F * j) * SS, 0.45F * al);
                            prev = w;
                        }
                    }
                }
                undrape();
            } else {
                // くすぶる紫の燠（ゆっくり明滅して、だんだん消える）
                Random rnd = new Random(r.seed());
                for (int i = 0; i < 60; i++) {
                    Vec3 l = new Vec3((rnd.nextDouble() - 0.5) * 2 * ABDOMEN_R.x, 0, ABDOMEN.z + (rnd.nextDouble() - 0.3) * 40);
                    Vec3 w = f.toWorld(l);
                    float fl = 0.5F + 0.5F * Mth.sin(now * (0.05F + rnd.nextFloat() * 0.08F) + i);
                    float sz = (0.4F + rnd.nextFloat() * 1.2F) * SS * 0.3F;
                    softGlow(m, vc, new Vec3(w.x, groundAt(w.x, w.z, r.y()) + 0.12, w.z).subtract(cam), sz, 0.55F, 0.15F, 0.9F, 0.35F * al * fl);
                }
            }
        }
    }

    /** 千切れた糸（地面から斜めに突き出し、風に揺れる。DarkTint を通して描く） */
    private static void remnantThreads(PoseStack ps, VertexConsumer vc, Vec3 cam, float partial) {
        if (REMNANTS.isEmpty()) return;
        float now = ClientKatanaState.clientTicks + partial;
        var lvl = Minecraft.getInstance().level;
        for (Remnant r : REMNANTS) {
            if (lvl == null || r.dim() != lvl.dimension()) continue;
            float age = now - r.start();
            float al = k(age, 0, 20) * (1 - k(age, REMNANT_LEN - 240, 240));
            if (al <= 0.01F) continue;
            Random rnd = new Random(r.seed() * 3L + 1);
            for (int i = 0; i < 40; i++) {
                double a = rnd.nextDouble() * Math.PI * 2, d = 3 + rnd.nextDouble() * 40 * S / 2.6;
                Vec3 b = r.frame().base.add(Math.cos(a) * d, 0, Math.sin(a) * d);
                b = new Vec3(b.x, groundAt(b.x, b.z, r.y()) + 0.02, b.z);
                double len = 1.5 + rnd.nextDouble() * 5;
                double sway = Math.sin(now * 0.05 + i) * 0.3;
                Vec3 tip = b.add(Math.cos(a + 1.2) * len * 0.6 + sway, len * (0.3 + rnd.nextDouble() * 0.6), Math.sin(a + 1.2) * len * 0.6);
                luckytail.katanacraft.client.jorogumo.JorogumoClient.thread(ps, vc, cam, b, tip, 1F, now, 900 + i, 0.018F, 0.55F * al);
            }
            // 撃った所のまわりにも少し
            for (int i = 0; i < 10; i++) {
                double a = rnd.nextDouble() * Math.PI * 2, d = 1.5 + rnd.nextDouble() * 4;
                Vec3 b = r.caster().add(Math.cos(a) * d, 0, Math.sin(a) * d);
                b = new Vec3(b.x, groundAt(b.x, b.z, r.y()) + 0.02, b.z);
                Vec3 tip = b.add(Math.cos(a) * 0.8, 0.6 + rnd.nextDouble() * 1.2, Math.sin(a) * 0.8);
                luckytail.katanacraft.client.jorogumo.JorogumoClient.thread(ps, vc, cam, b, tip, 1F, now, 950 + i, 0.014F, 0.5F * al);
            }
        }
    }

    // ------------------------------------------------------------------ 無音の間（口を開けきって構える間は、心音と、引いていく声だけ）

    /** 演出で鳴らした音（無音の間でも鳴る） */
    private static final java.util.Set<net.minecraft.client.resources.sounds.SoundInstance> ALLOWED =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    private static boolean silent(float t) {
        return t >= PAUSE && t < SUCK || t >= CRT && t < CAM_END;
    }

    /** 大蜘蛛の声か（途中で切らず、長く尾を引かせる） */
    private static boolean voice(net.minecraft.resources.ResourceLocation id) {
        String s = id.getPath();
        return s.contains("roar") || s.contains("growl") || s.contains("angry") || s.contains("agitated")
                || s.contains("spider.ambient") || s.contains("spider.hurt") || s.contains("guardian.curse");
    }

    private static net.minecraft.client.resources.sounds.SoundInstance playAllowed(net.minecraft.sounds.SoundEvent ev, float pitch, float vol) {
        return playAllowed(ev, pitch, vol, voice(ev.getLocation()) ? FadingSound.Kind.VOICE : FadingSound.Kind.AROUND);
    }

    private static net.minecraft.client.resources.sounds.SoundInstance playAllowed(net.minecraft.sounds.SoundEvent ev, float pitch, float vol, FadingSound.Kind kind) {
        var s = new FadingSound(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(ev, pitch, vol), kind);
        ALLOWED.add(s);
        Minecraft.getInstance().getSoundManager().play(s);
        return s;
    }

    @SubscribeEvent
    public static void onPlaySound(net.minecraftforge.client.event.sound.PlaySoundEvent event) {
        var snd = event.getSound();
        if (camCast == null || snd == null || ALLOWED.contains(event.getOriginalSound())) return;
        if (silent(camCast.time(0))) {
            event.setSound(null);
            return;
        }
        // まわりで鳴る音も、あとでなめらかに引かせられるように包む
        if (snd instanceof net.minecraft.client.resources.sounds.TickableSoundInstance) return;
        switch (snd.getSource()) {
            case PLAYERS, HOSTILE, NEUTRAL, BLOCKS, WEATHER, AMBIENT ->
                    event.setSound(new FadingSound(snd, voice(snd.getLocation()) ? FadingSound.Kind.VOICE : FadingSound.Kind.AROUND));
            default -> { }
        }
    }

    /** ある時刻に一度だけ */
    private static boolean once(Cast c, int key, float t, float at) {
        if (t < at || c.fired.contains(key)) return false;
        c.fired.add(key);
        return t < at + 6;
    }

    /** 大蜘蛛の声（ドスの効いた低い唸り・咆哮）と、吸い込みの音。撃った本人の画面で、近くで鳴っているように */
    private static void voiceTick(Cast c, float t) {
        if (c != camCast) return;
        // 影の沼から這い出る: 地の底から響く唸り
        if (once(c, 1, t, RISE)) {
            playAllowed(net.minecraft.sounds.SoundEvents.WARDEN_AGITATED, 0.5F, 1.4F);
            playAllowed(net.minecraft.sounds.SoundEvents.RAVAGER_ROAR, 0.4F, 0.9F);
            playAllowed(net.minecraft.sounds.SoundEvents.SPIDER_AMBIENT, 0.3F, 1.4F);
        }
        if (once(c, 2, t, RISE + 22)) {
            playAllowed(net.minecraft.sounds.SoundEvents.SPIDER_AMBIENT, 0.25F, 1.5F);
            playAllowed(net.minecraft.sounds.SoundEvents.HOGLIN_ANGRY, 0.35F, 1.2F);
        }
        // 最後の眼が灯る: 咆哮
        if (once(c, 3, t, EYE_LAST)) {
            playAllowed(net.minecraft.sounds.SoundEvents.WARDEN_ROAR, 0.5F, 1.6F);
            playAllowed(net.minecraft.sounds.SoundEvents.RAVAGER_ROAR, 0.38F, 1.4F);
            playAllowed(net.minecraft.sounds.SoundEvents.ENDER_DRAGON_GROWL, 0.35F, 1.0F);
            playAllowed(net.minecraft.sounds.SoundEvents.SPIDER_AMBIENT, 0.26F, 1.6F);
        }
        // 顎が裂けて、円い口になる: 濡れた肉が裂ける音と、低い唸り
        if (once(c, 4, t, MAW)) {
            playAllowed(net.minecraft.sounds.SoundEvents.HONEY_BLOCK_BREAK, 0.4F, 1.3F);
            playAllowed(net.minecraft.sounds.SoundEvents.SLIME_BLOCK_BREAK, 0.45F, 1.2F);
            playAllowed(net.minecraft.sounds.SoundEvents.WARDEN_ANGRY, 0.45F, 1.4F);
        }
        if (once(c, 5, t, MAW + MAW_LEN - 6)) {
            playAllowed(net.minecraft.sounds.SoundEvents.SPIDER_HURT, 0.3F, 1.3F);
            playAllowed(net.minecraft.sounds.SoundEvents.WARDEN_AGITATED, 0.42F, 1.3F);
        }
        // 迫る: 咆哮
        if (once(c, 6, t, LUNGE)) {
            playAllowed(net.minecraft.sounds.SoundEvents.RAVAGER_ROAR, 0.36F, 1.5F);
            playAllowed(net.minecraft.sounds.SoundEvents.WARDEN_ROAR, 0.42F, 1.3F);
            playAllowed(net.minecraft.sounds.SoundEvents.SPIDER_AMBIENT, 0.24F, 1.5F);
        }
        // 吸い込み: 渦を巻いて引き込む音が、だんだん強く。途中で長い唸り
        if (t >= SUCK && t < SWALLOW) {
            float u = (t - SUCK) / (SWALLOW - SUCK);
            int n = (int) ((t - SUCK) / 10);
            if (once(c, 100 + n, t, SUCK + n * 10)) {
                playAllowed(net.minecraft.sounds.SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 0.5F + 0.3F * u, 0.8F + 0.8F * u);
                if (n % 2 == 0) playAllowed(net.minecraft.sounds.SoundEvents.PHANTOM_SWOOP, 0.45F + 0.2F * u, 0.7F + 0.5F * u);
            }
        }
        if (once(c, 7, t, SUCK + 12)) {
            playAllowed(net.minecraft.sounds.SoundEvents.WARDEN_ROAR, 0.38F, 1.3F);
            playAllowed(net.minecraft.sounds.SoundEvents.ELDER_GUARDIAN_CURSE, 0.4F, 0.6F);
        }
        // 呑む: 噛み砕く音
        if (once(c, 8, t, TAKE)) {
            playAllowed(net.minecraft.sounds.SoundEvents.GENERIC_EAT, 0.4F, 1.5F);
            playAllowed(net.minecraft.sounds.SoundEvents.BONE_BLOCK_BREAK, 0.5F, 1.4F);
            playAllowed(net.minecraft.sounds.SoundEvents.SLIME_BLOCK_BREAK, 0.4F, 1.2F);
            playAllowed(net.minecraft.sounds.SoundEvents.SPIDER_AMBIENT, 0.28F, 1.4F);
        }
    }

    /** 毎tick（自分の技だけ）: 音を引かせて心音を鳴らし、明けて一気に轟音。最後は噛み砕かれたカメラの音が途切れ、時が止まるような低い音とともに収束する */
    private static void silenceTick(Cast c, float t) {
        if (c != camCast) return;
        Minecraft mc = Minecraft.getInstance();
        if (c.silStep == 0 && t >= PAUSE) {
            c.silStep = 1;
            // まわりの音はすっと引く。大蜘蛛の声は途中で切らず、尾を引いて消えていく
            FadingSound.fadeAll(FadingSound.Kind.AROUND, 6);
            FadingSound.fadeAll(FadingSound.Kind.VOICE, 44);
            for (var src : new net.minecraft.sounds.SoundSource[] {net.minecraft.sounds.SoundSource.MUSIC, net.minecraft.sounds.SoundSource.RECORDS})
                mc.getSoundManager().stop(null, src);
            playAllowed(net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT, 0.7F, 1.6F);
        }
        if (c.silStep == 1 && t >= PAUSE + 8) {
            c.silStep = 2;
            playAllowed(net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT, 0.65F, 1.8F);
        }
        if (c.silStep == 2 && t >= SUCK) {
            c.silStep = 3;
            c.wind = playAllowed(net.minecraft.sounds.SoundEvents.ELYTRA_FLYING, 0.55F, 1.4F);
            playAllowed(net.minecraft.sounds.SoundEvents.WARDEN_SONIC_CHARGE, 0.6F, 1.2F);
            playAllowed(net.minecraft.sounds.SoundEvents.ENDER_DRAGON_GROWL, 0.45F, 0.9F);
        }
        // 口の奥から光が差す
        if (c.silStep == 3 && t >= LIGHT) {
            c.silStep = 4;
            playAllowed(net.minecraft.sounds.SoundEvents.BEACON_POWER_SELECT, 0.5F, 0.9F);
        }
        if (c.silStep == 4 && t >= SWALLOW - 6) {
            c.silStep = 5;
            playAllowed(net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE, 1.3F, 1.2F);
            playAllowed(net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6F, 1.4F);
        }
        // 噛み砕かれる: まわりの音はぷつりと切れ、壊れるカメラの音だけになる。大蜘蛛の声は切らずに、ゆっくり遠のく
        if (c.silStep == 5 && t >= CRT) {
            c.silStep = 6;
            FadingSound.fadeAll(FadingSound.Kind.AROUND, 4);
            FadingSound.fadeAll(FadingSound.Kind.VOICE, 44);
            playAllowed(luckytail.katanacraft.registry.ModSounds.MAGATSU_CAMERA_BREAK.get(), 1.0F, 1.0F, FadingSound.Kind.KEEP);
        }
        // 収束: 時が止まるような低い「ブーン」
        if (c.silStep == 6 && t >= TIME_STOP) {
            c.silStep = 7;
            playAllowed(luckytail.katanacraft.registry.ModSounds.MAGATSU_TIME_STOP.get(), 1.0F, 0.9F, FadingSound.Kind.KEEP);
        }
        // 映像が乱れ始める雑音 / 噛む音（マイクラの音を重ねて、骨とガラスが砕ける手ごたえを出す）
        if (once(c, 20, t, CRT - LOST_PRE)) playAllowed(luckytail.katanacraft.registry.ModSounds.MAGATSU_SIGNAL_NOISE.get(), 1.0F, 0.7F);
        for (int i = 0; i < BITES.length; i++) {
            if (!once(c, 21 + i, t, CRT + BITES[i])) continue;
            boolean last = i == BITES.length - 1;
            playAllowed(net.minecraft.sounds.SoundEvents.GENERIC_EAT, 0.4F, last ? 1.5F : 1.0F, FadingSound.Kind.KEEP);
            playAllowed(net.minecraft.sounds.SoundEvents.BONE_BLOCK_BREAK, 0.5F, 1.2F, FadingSound.Kind.KEEP);
            playAllowed(net.minecraft.sounds.SoundEvents.GLASS_BREAK, last ? 0.55F : 0.8F, last ? 1.2F : 0.8F, FadingSound.Kind.KEEP);
        }
    }

    /** カメラを噛む時刻（CRT から。シェーダーの B1, B2, B3 と同じ） */
    private static final int[] BITES = {0, 10, 18};

    /** 技の後の余韻だけを描く（技が終わって、演出が無い時） */
    private static void drawRemnants(PoseStack ps, MultiBufferSource.BufferSource buf, Vec3 cam, float partial) {
        Matrix4f m = ps.last().pose();
        remnants(m, buf.getBuffer(FxTypes.GROUND), cam, partial, false);
        buf.endBatch(FxTypes.GROUND);
        remnantThreads(ps, new luckytail.katanacraft.client.jorogumo.JorogumoClient.DarkTint(buf.getBuffer(FxTypes.DARK)), cam, partial);
        buf.endBatch(FxTypes.DARK);
        remnants(m, buf.getBuffer(FxTypes.GLOW), cam, partial, true);
        buf.endBatch(FxTypes.GLOW);
    }

    // ------------------------------------------------------------------ 地形に沿わせる（地面の影）

    /** これが null でない間、quad() は細かく分け、一つ一つの点を地面の高さへ下ろして描く */
    private static Vec3 drapeCam;
    /** 影の世界を描いている間: 地面は、平らな水面 */
    private static boolean flatGround;
    private static double drapeBase;
    private static final it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap GROUND_H = new it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap();
    private static long groundTick = Long.MIN_VALUE;

    /** 地面に沿わせ始める（base: 影を置いていた高さ。洞窟などで地表まで上がらないための目安にも使う） */
    private static void drape(Vec3 cam, double base) {
        drapeCam = cam;
        drapeBase = base;
    }

    private static void undrape() {
        drapeCam = null;
    }

    /** (x, z) の地面の高さ（世界の y） */
    static float groundAt(double x, double z, double ref) {
        if (flatGround) return (float) ref;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return (float) ref;
        long now = ClientKatanaState.clientTicks;
        // 地形が沈む・戻るので、ときどき覚え直す
        if (now - groundTick > 10 || now < groundTick) {
            GROUND_H.clear();
            groundTick = now;
        }
        int bx = Mth.floor(x), bz = Mth.floor(z);
        long key = ((long) bx << 32) ^ (bz & 0xFFFFFFFFL);
        if (GROUND_H.containsKey(key)) return GROUND_H.get(key);
        float h;
        if (!mc.level.hasChunk(bx >> 4, bz >> 4)) {
            h = (float) ref;
        } else {
            int hy = mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
            if (hy > ref + 40) {
                // 頭上に天井がある（洞窟・屋内）: 目安の高さから下へ、足場を探す
                h = (float) ref;
                net.minecraft.core.BlockPos.MutableBlockPos mp = new net.minecraft.core.BlockPos.MutableBlockPos();
                for (int y = Mth.floor(ref) + 6; y > Mth.floor(ref) - 24; y--) {
                    mp.set(bx, y, bz);
                    if (!mc.level.getBlockState(mp).getCollisionShape(mc.level, mp).isEmpty()) {
                        h = y + 1;
                        break;
                    }
                }
            } else {
                h = hy;
            }
        }
        GROUND_H.put(key, h);
        return h;
    }

    private static void drapeQuad(Matrix4f m, VertexConsumer vc, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float r, float g, float bl, float a0, float a1) {
        double ls = Math.max(a.distanceTo(b), d.distanceTo(c)), lr = Math.max(a.distanceTo(d), b.distanceTo(c));
        int ns = Mth.clamp((int) Math.ceil(ls / Math.max(1.25, ls / 20)), 1, 20);
        int nr = Mth.clamp((int) Math.ceil(lr / Math.max(1.25, lr / 20)), 1, 20);
        Vec3 cam = drapeCam;
        float[][] px = new float[nr + 1][ns + 1], py = new float[nr + 1][ns + 1], pz = new float[nr + 1][ns + 1];
        for (int i = 0; i <= nr; i++) {
            double rr = i / (double) nr;
            for (int j = 0; j <= ns; j++) {
                double ss = j / (double) ns;
                double qx = a.x * (1 - ss) * (1 - rr) + b.x * ss * (1 - rr) + c.x * ss * rr + d.x * (1 - ss) * rr;
                double qy = a.y * (1 - ss) * (1 - rr) + b.y * ss * (1 - rr) + c.y * ss * rr + d.y * (1 - ss) * rr;
                double qz = a.z * (1 - ss) * (1 - rr) + b.z * ss * (1 - rr) + c.z * ss * rr + d.z * (1 - ss) * rr;
                double off = Math.max(0.02, qy + cam.y - drapeBase);
                px[i][j] = (float) qx;
                py[i][j] = (float) (groundAt(qx + cam.x, qz + cam.z, drapeBase) + off + 0.02 - cam.y);
                pz[i][j] = (float) qz;
            }
        }
        for (int i = 0; i < nr; i++) {
            float al0 = a0 + (a1 - a0) * i / nr, al1 = a0 + (a1 - a0) * (i + 1) / nr;
            for (int j = 0; j < ns; j++) {
                vc.vertex(m, px[i][j], py[i][j], pz[i][j]).color(r, g, bl, al0).endVertex();
                vc.vertex(m, px[i][j + 1], py[i][j + 1], pz[i][j + 1]).color(r, g, bl, al0).endVertex();
                vc.vertex(m, px[i + 1][j + 1], py[i + 1][j + 1], pz[i + 1][j + 1]).color(r, g, bl, al1).endVertex();
                vc.vertex(m, px[i + 1][j], py[i + 1][j], pz[i + 1][j]).color(r, g, bl, al1).endVertex();
            }
        }
    }

    // ------------------------------------------------------------------ 描く道具

    private static Vec3 ell(Vec3 c, double rx, double ry, double rz, double th, double ph) {
        return c.add(rx * Math.sin(th) * Math.cos(ph), ry * Math.cos(th), rz * Math.sin(th) * Math.sin(ph));
    }

    /** 地面の影の縁だけを、紫の光として描く（影MOD・Distant Horizons で暗い画面でも影が見えるように） */
    private static boolean rim;
    private static float rimK = 1F;

    private static void quad(Matrix4f m, VertexConsumer vc, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float r, float g, float bl, float a0, float a1) {
        if (rim) {
            // 影の中身（濃さが一定の面）は描かず、外へ薄れていく縁だけを紫に光らせる
            if (r != 0F || g != 0F || bl != 0.01F || a0 == a1) return;
            r = 0.6F;
            g = 0.18F;
            bl = 0.95F;
            a0 *= 0.7F * rimK;
            a1 *= 0.7F * rimK;
        }
        if (drapeCam != null) {
            drapeQuad(m, vc, a, b, c, d, r, g, bl, a0, a1);
            return;
        }
        vc.vertex(m, (float) a.x, (float) a.y, (float) a.z).color(r, g, bl, a0).endVertex();
        vc.vertex(m, (float) b.x, (float) b.y, (float) b.z).color(r, g, bl, a0).endVertex();
        vc.vertex(m, (float) c.x, (float) c.y, (float) c.z).color(r, g, bl, a1).endVertex();
        vc.vertex(m, (float) d.x, (float) d.y, (float) d.z).color(r, g, bl, a1).endVertex();
    }

    private static void ring(Matrix4f m, VertexConsumer vc, Vec3 o, float rad, float w, float r, float g, float b, float al) {
        if (rad < 0.05F || al <= 0.01F) return;
        int n = 48;
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            Vec3 p0 = o.add(Math.cos(a0) * rad, 0, Math.sin(a0) * rad), p1 = o.add(Math.cos(a1) * rad, 0, Math.sin(a1) * rad);
            Vec3 q0 = o.add(Math.cos(a0) * (rad + w), 0, Math.sin(a0) * (rad + w)), q1 = o.add(Math.cos(a1) * (rad + w), 0, Math.sin(a1) * (rad + w));
            quad(m, vc, p0, p1, q1, q0, r * al, g * al, b * al, al, al);
        }
    }

    /** カメラを向く、中心が明るく外へ消えていく丸い光（o はカメラからの相対位置） */
    private static void softGlow(Matrix4f m, VertexConsumer vc, Vec3 o, float rad, float r, float g, float b, float al) {
        if (al <= 0.005F || rad <= 0.01F) return;
        org.joml.Quaternionf q = Minecraft.getInstance().gameRenderer.getMainCamera().rotation();
        org.joml.Vector3f ux = q.transform(new org.joml.Vector3f(rad, 0, 0)), uy = q.transform(new org.joml.Vector3f(0, rad, 0));
        Vec3 x = new Vec3(ux.x(), ux.y(), ux.z()), y = new Vec3(uy.x(), uy.y(), uy.z());
        int n = 24;
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            Vec3 p0 = o.add(x.scale(Math.cos(a0))).add(y.scale(Math.sin(a0))), p1 = o.add(x.scale(Math.cos(a1))).add(y.scale(Math.sin(a1)));
            quad(m, vc, o, o, p1, p0, r, g, b, al, 0F);
        }
    }

    public static void dome(Matrix4f m, VertexConsumer vc, float rad, float r, float g, float b, float al) {
        int lat = 8, lon = 16;
        for (int i = 0; i < lat; i++) {
            double t0 = Math.PI * i / lat, t1 = Math.PI * (i + 1) / lat;
            for (int j = 0; j < lon; j++) {
                double p0 = j * Math.PI * 2 / lon, p1 = (j + 1) * Math.PI * 2 / lon;
                Vec3 a = ell(Vec3.ZERO, rad, rad, rad, t0, p0), bb = ell(Vec3.ZERO, rad, rad, rad, t0, p1);
                Vec3 c = ell(Vec3.ZERO, rad, rad, rad, t1, p1), d = ell(Vec3.ZERO, rad, rad, rad, t1, p0);
                quad(m, vc, a, bb, c, d, r, g, b, al, al);
            }
        }
    }

    // ================================================================== 粒子・動きの切り替え（毎tick）

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || CASTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        var r = mc.level.random;
        for (Cast c : CASTS.values()) {
            float t = c.time(0);
            Entity ce = mc.level.getEntity(c.casterId);
            sinkTick(c, t);
            silenceTick(c, t);
            voiceTick(c, t);
            // 影が足もとへ還ってくる間: 黒い靄
            if (t > RETURN && t < END) {
                double a = r.nextDouble() * Math.PI * 2, rr = 0.5 + r.nextDouble() * 1.5;
                mc.level.addParticle(ParticleTypes.SQUID_INK, c.caster.x + Math.cos(a) * rr, c.caster.y + 0.1, c.caster.z + Math.sin(a) * rr, 0, 0.05, 0);
            }
            // 刀身から立ちのぼる黒い靄（胸の前に寝かせた刀 → 19〜34 で頭上へ。magatsu_raise と合わせる）
            if (t > 8 && t < SPREAD && ce != null) {
                float up = k(t, 19, 15);
                Vec3 hand = c.caster.add(c.side.scale(0.35)).add(c.fwd.scale(0.46 - 0.43 * up)).add(0, 1.24 + 0.63 * up, 0);
                Vec3 dir = c.side.scale(-0.98 * (1 - up)).add(c.fwd.scale(0.16 + 0.2 * up)).add(0, 0.10 + 0.83 * up, 0).normalize();
                Vec3 tipP = hand.add(dir.scale(1.27));
                // 細かい黒い灰と、ときどき紫の火の粉
                for (int i = 0; i < 3; i++) {
                    Vec3 p = hand.add(tipP.subtract(hand).scale(0.25 + r.nextDouble() * 0.75));
                    mc.level.addParticle(luckytail.katanacraft.particle.FxParticleOptions.of(luckytail.katanacraft.registry.ModParticles.ASH,
                                    r.nextInt(4) == 0 ? 0x3A1C58 : 0x0C0612, 0.025F + r.nextFloat() * 0.03F, 14 + r.nextInt(10)),
                            p.x + (r.nextDouble() - 0.5) * 0.06, p.y, p.z + (r.nextDouble() - 0.5) * 0.06,
                            (r.nextDouble() - 0.5) * 0.008, 0.008 + r.nextDouble() * 0.01, (r.nextDouble() - 0.5) * 0.008);
                }
                if (r.nextInt(4) == 0) {
                    Vec3 p = hand.add(tipP.subtract(hand).scale(r.nextDouble()));
                    mc.level.addParticle(luckytail.katanacraft.particle.FxParticleOptions.of(luckytail.katanacraft.registry.ModParticles.GLOW,
                            0x9A50FF, 0.03F, 10), p.x, p.y, p.z, 0, 0.01, 0);
                }
            }
            // 影がにじむ間: 縁から黒い靄
            if (t > BLEED && t < SPREAD) {
                double rb = blotR(t);
                if (((int) t & 1) == 0) {   // 靄は控えめに（影そのものが見えるように）
                    double a = r.nextDouble() * Math.PI * 2;
                    mc.level.addParticle(ParticleTypes.SQUID_INK, c.drop.x + Math.cos(a) * rb, c.caster.y + 0.08, c.drop.z + Math.sin(a) * rb, 0, 0.015, 0);
                }
            }
            // 影が、地も空も呑みこむ
            if (c == camCast && once(c, 30, t, VOID)) {
                playAllowed(net.minecraft.sounds.SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 0.4F, 1.4F);
                playAllowed(net.minecraft.sounds.SoundEvents.WARDEN_SONIC_CHARGE, 0.45F, 0.9F);
            }
            if (c == camCast && once(c, 31, t, VOID_FULL)) playAllowed(net.minecraft.sounds.SoundEvents.AMBIENT_UNDERWATER_ENTER, 0.5F, 1.2F);
            // 影が広がる間: 地を這う黒い靄
            if (t > SPREAD && t < POOL) {
                Vec3 hp = streamPt(c, k(t, SPREAD, SPREAD_LEN), t);
                mc.level.addParticle(ParticleTypes.SQUID_INK, hp.x, c.caster.y + 0.1, hp.z, 0, 0.02, 0);
            }
            if (t > POOL && t < RISE + 10) {
                for (int i = 0; i < 4; i++) {
                    double a = r.nextDouble() * Math.PI * 2, rr = r.nextDouble() * (t > SHAPE ? 16 * S : 10);
                    Vec3 o = c.frame.base;
                    mc.level.addParticle(ParticleTypes.SQUID_INK, o.x + Math.cos(a) * rr, c.caster.y + 0.15, o.z + Math.sin(a) * rr, 0, 0.03, 0);
                }
            }
            // 吸い込まれる: 地面から砂埃と土くれが舞い上がる
            if (t > SUCK - 6 && t < SWALLOW) {
                Vec3 nh = new Vec3(c.mawN.x, 0, c.mawN.z);
                nh = nh.lengthSqr() > 1e-4 ? nh.normalize() : c.frame.sf;
                double far = camFar(c);
                Vec3 g0 = c.hangCenter.add(nh.scale(far * 0.45));
                Vec3 M = mawCenter(c, t);
                float pw = k(t, SUCK - 6, TAKE - SUCK);
                for (int i = 0; i < 3 + (int) (9 * pw); i++) {
                    double a = r.nextDouble() * Math.PI * 2, rr = Math.sqrt(r.nextDouble()) * far * 0.7;
                    double x = g0.x + Math.cos(a) * rr, z = g0.z + Math.sin(a) * rr;
                    if (c.own) {
                        // 影の世界: 黒い水が巻き上がる
                        Vec3 to = M.subtract(x, c.caster.y, z).normalize();
                        mc.level.addParticle(luckytail.katanacraft.particle.FxParticleOptions.of(luckytail.katanacraft.registry.ModParticles.ASH,
                                        r.nextInt(3) == 0 ? 0x5A2A80 : 0x140820, 0.35F + r.nextFloat() * 0.5F, 18 + r.nextInt(12)),
                                x, c.caster.y + 0.2, z, to.x * 0.4 * pw, 0.15 + r.nextDouble() * 0.3, to.z * 0.4 * pw);
                        continue;
                    }
                    int hy = mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
                    if (Math.abs(hy - c.caster.y) > 16) continue;
                    net.minecraft.core.BlockPos bp = net.minecraft.core.BlockPos.containing(x, hy - 1, z);
                    var st = mc.level.getBlockState(bp);
                    Vec3 to = M.subtract(x, hy, z).normalize();
                    if (!st.isAir() && r.nextInt(3) != 0)
                        mc.level.addParticle(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, st), x, hy + 0.1, z,
                                to.x * 0.5 * pw, 0.35 + r.nextDouble() * 0.45, to.z * 0.5 * pw);
                    int col = st.isAir() ? 0x7A6448 : st.getMapColor(mc.level, bp).col;
                    mc.level.addParticle(luckytail.katanacraft.particle.FxParticleOptions.of(luckytail.katanacraft.registry.ModParticles.ASH,
                                    col == 0 ? 0x7A6448 : col, 0.25F + r.nextFloat() * 0.35F, 18 + r.nextInt(12)),
                            x, hy + 0.2, z, to.x * 0.25 * pw, 0.08 + r.nextDouble() * 0.12, to.z * 0.25 * pw);
                }
            }
            // 大蜘蛛: 体から影の煙が立ちのぼる（溶けて消える時は多く）
            if (t > RISE && t < END && (t < SWALLOW - 4 || t > CAM_END)) {
                Pose p = c.frame.pose(t);
                int n = t > BLACK_END ? 10 : 3;
                for (int i = 0; i < n; i++) {
                    Vec3 l;
                    if (r.nextBoolean()) l = ABDOMEN.add((r.nextDouble() - 0.5) * 18, -r.nextDouble() * 8, (r.nextDouble() - 0.5) * 22);
                    else {
                        Vec3[] lg = leg(p, r.nextInt(4), r.nextBoolean() ? 1 : -1, t);
                        int j = r.nextInt(3);
                        l = lg[j].add(lg[j + 1].subtract(lg[j]).scale(r.nextDouble()));
                    }
                    Vec3 w = c.frame.at(p, l);
                    mc.level.addParticle(r.nextInt(3) == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SQUID_INK,
                            w.x, w.y, w.z, 0, 0.08, 0);
                }
            }
        }
    }

    // ================================================================== 吸い込まれる画面のゆがみ（神刻断ちのシェーダーを使う）

    private static com.mojang.blaze3d.pipeline.TextureTarget warpCopy;

    /** ClientModEvents で登録（assets/katanacraft/shaders/core/magatsu_warp.json） */
    public static net.minecraft.client.renderer.ShaderInstance WARP_SHADER;

    /** ゆがみの強さ: 吸い込み始めはごくわずか、吸い込みが進むほど強く（0..1） */
    private static float warpStrength(float t) {
        if (t < SUCK - 6 || t > SWALLOW + 3) return 0F;
        float u = Mth.clamp((t - (SUCK - 6)) / (SWALLOW - SUCK + 6F), 0F, 1F);
        return 0.05F + 0.95F * (float) Math.pow(u, 2.2);
    }

    /** 影の世界と大蜘蛛を描いた後に（どちらも世界の描画の最後なので、順番を後にする） */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRenderWarp(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || camCast == null) return;
        if (luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        net.minecraft.client.renderer.ShaderInstance sh = WARP_SHADER;
        if (sh == null) return;
        float partial = event.getPartialTick();
        float t = camCast.time(partial);
        float str = warpStrength(t);
        if (str <= 0.005F) return;
        net.minecraft.client.Camera camera = event.getCamera();
        Vec3 cp = camera.getPosition();
        Matrix4f view = new Matrix4f().rotation(com.mojang.math.Axis.ZP.rotationDegrees(cRoll))
                .rotate(com.mojang.math.Axis.XP.rotationDegrees(camera.getXRot()))
                .rotate(com.mojang.math.Axis.YP.rotationDegrees(camera.getYRot() + 180F));
        Matrix4f proj = event.getProjectionMatrix();
        Vec3 wm = mawCenter(camCast, t).subtract(cp);
        org.joml.Vector4f vm = view.transform(new org.joml.Vector4f((float) wm.x, (float) wm.y, (float) wm.z, 1F));
        float cx = 0.5F, cy = 0.5F;
        if (vm.z < -0.5F) {
            org.joml.Vector4f cm = proj.transform(new org.joml.Vector4f(vm));
            cx = cm.x / cm.w * 0.5F + 0.5F;
            cy = cm.y / cm.w * 0.5F + 0.5F;
        }
        Minecraft mc = Minecraft.getInstance();
        com.mojang.blaze3d.pipeline.RenderTarget main = mc.getMainRenderTarget();
        if (warpCopy == null || warpCopy.width != main.width || warpCopy.height != main.height) {
            if (warpCopy != null) warpCopy.destroyBuffers();
            warpCopy = new com.mojang.blaze3d.pipeline.TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
            warpCopy.setFilterMode(org.lwjgl.opengl.GL11.GL_LINEAR);
        }
        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, warpCopy.frameBufferId);
        com.mojang.blaze3d.platform.GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, warpCopy.width, warpCopy.height,
                org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT, org.lwjgl.opengl.GL11.GL_NEAREST);
        main.bindWrite(false);
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(false);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        com.mojang.blaze3d.systems.RenderSystem.disableCull();
        com.mojang.blaze3d.systems.RenderSystem.setShader(() -> sh);
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, warpCopy.getColorTextureId());
        sh.safeGetUniform("C").set(cx, cy);
        sh.safeGetUniform("Strength").set(str);
        sh.safeGetUniform("Time").set(t / 20F);
        sh.safeGetUniform("Aspect").set(main.width / (float) Math.max(1, main.height));
        com.mojang.blaze3d.vertex.BufferBuilder b = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
        b.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX);
        b.vertex(-1, -1, 0).uv(0, 0).endVertex();
        b.vertex(1, -1, 0).uv(1, 0).endVertex();
        b.vertex(1, 1, 0).uv(1, 1).endVertex();
        b.vertex(-1, 1, 0).uv(0, 1).endVertex();
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(b.end());
        com.mojang.blaze3d.systems.RenderSystem.enableCull();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(true);
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
    }

    // ================================================================== 空・霧の暗さ

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onFogColor(net.minecraftforge.client.event.ViewportEvent.ComputeFogColor event) {
        if (CASTS.isEmpty() || darkPass()) return;
        float d = skyDark(event.getCamera().getPosition(), (float) event.getPartialTick());
        if (d <= 0.01F) return;
        float kk = 1 - 0.85F * d;
        event.setRed(event.getRed() * kk + 0.03F * d);
        event.setGreen(event.getGreen() * kk);
        event.setBlue(event.getBlue() * kk + 0.05F * d);
    }

    // ================================================================== カメラ

    private static Cast camCast;
    /** 画面の演出（収束した後、ふつうの視点へ戻る明けまで続く） */
    private static Cast fxCast;
    private static net.minecraft.world.entity.Marker cam;
    private static float camEye, cYaw, cPitch, cRoll, cFov;
    private static Vec3 smPos, smLook;
    private static int lastShot = -1;
    private static net.minecraft.client.CameraType savedType;
    private static float lastFrame = -1;

    private static void beginCamera(Cast c) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (camCast == null) savedType = mc.options.getCameraType();
        camCast = c;
        fxCast = c;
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
        cRoll = 0F;
        lastShot = -1;
        lastFrame = -1;
        mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        mc.setCameraEntity(cam);
    }

    private static void endCamera() {
        if (camCast == null) return;
        Minecraft mc = Minecraft.getInstance();
        camCast = null;
        cam = null;
        cRoll = 0F;
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (savedType != null) mc.options.setCameraType(savedType);
    }

    private record Shot(int id, Vec3 pos, Vec3 look, float fov, float follow, float roll) {}

    private static Shot shot(Cast c, float t, float partial) {
        Vec3 me = c.caster, f = c.fwd, s = c.side;
        Minecraft mc = Minecraft.getInstance();
        Entity main = mc.level != null && c.targets.length > 0 ? mc.level.getEntity(c.targets[0]) : null;
        Vec3 mainPos = main != null ? main.getPosition(partial).add(0, main.getBbHeight() * 0.5, 0) : c.hangCenter;
        if (t < STAIN + 8) {
            // 正面から（回さない）: ゆっくり刀を天へ掲げ、刀身が黒く染まる
            float push = k(t, 0, STAIN + 8) * 0.6F;
            return new Shot(0, me.add(f.scale(3.6 - push)).add(s.scale(0.7)).add(0, 1.3, 0), me.add(0, 2.0, 0).add(f.scale(0.3)), 60F, 0.3F, 0F);
        }
        if (t < WRAP) {
            // 背中越しに見上げる: 空にシミが広がり、沼から糸が垂れる
            return new Shot(1, me.subtract(f.scale(5)).add(s.scale(2.2)).add(0, 0.8, 0), c.sky.add(0, -4, 0), 82F, 0.08F, 0F);
        }
        if (t < LOWER) {
            // 標的に寄る: 巻かれて、吊り上げられていく
            Vec3 toMe = new Vec3(me.x - c.mainStart.x, 0, me.z - c.mainStart.z);
            toMe = toMe.lengthSqr() > 1e-3 ? toMe.normalize() : f.scale(-1);
            Vec3 sd = new Vec3(-toMe.z, 0, toMe.x);
            // 吊り上げられていく標的を、下から追って高く上がる
            float lf = k(t, LIFT, LIFT_LEN + 8);
            Vec3 anchor = c.mainStart.add(mainPos.subtract(0, main != null ? main.getBbHeight() * 0.5 : 0, 0).subtract(c.mainStart).scale(lf));
            double sc = 1 + 1.5 * lf;
            Vec3 pos = anchor.add(toMe.scale(5.5 * sc)).add(sd.scale(3 * sc)).add(0, 1.2 - 3 * lf, 0);
            return new Shot(2, pos, mainPos, 64F, 0.12F + 0.1F * lf, 0F);
        }
        if (t < SPREAD + 4) {
            // 斜め上から足もとを見下ろす: 自分の影が黒くにじみ、広がっていく
            float u = k(t, LOWER, SPREAD + 4 - LOWER);
            Vec3 pos = me.add(f.scale(3.0 + 3.2 * u)).add(s.scale(1.6 + 2.0 * u)).add(0, 2.4 + 4.0 * u, 0);
            return new Shot(3, pos, me.add(f.scale(-0.5 * u)).add(0, 0.4 - 0.2 * u, 0), 62F, 0.15F, 0F);
        }
        if (t < POOL) {
            // 少し見下ろす高さ: 影が細い流れになって、地を這って後ろへ伸びていく（流れの先を追う）
            float u = k(t, SPREAD, SPREAD_LEN);
            Vec3 head = streamPt(c, u, t);
            Vec3 ahead = c.frame.sf.scale(-1);
            Vec3 pos = head.add(ahead.scale(4.5 + 3 * u)).add(c.frame.sr.scale(2.2 + 2 * u)).add(0, 0.45, 0);
            pos = new Vec3(pos.x, me.y + 1.7 + 1.9 * u, pos.z);
            return new Shot(4, pos, new Vec3(head.x, me.y + 0.1, head.z), 66F, 0.35F, 0F);
        }
        if (t < RISE) {
            // 少し離れた所で影が広がり、大蜘蛛の形になる（低い所から、だんだん高く引いて全体を見せる）
            float up = k(t, POOL, RISE - POOL);
            Vec3 P = c.frame.base;
            Vec3 pos = P.add(c.frame.sf.scale(-6 - 70 * SF * up)).add(c.frame.sr.scale(5 + 55 * SF * up)).add(0, 0.5 + 55 * SF * up * up, 0);
            pos = new Vec3(pos.x, me.y + 3.6 + 55 * SF * up * up, pos.z);
            return new Shot(5, pos, new Vec3(P.x, me.y, P.z), 70F + 14F * up, 0.08F, 0F);
        }
        if (t < EYES) {
            // 大蜘蛛が、影の沼から這い出る（遠く低い所から見上げる）
            Vec3 P = c.frame.base;
            Vec3 pos = P.add(c.frame.sf.scale(95 * SF)).add(c.frame.sr.scale(75 * SF)).add(0, 6 * SF, 0);
            return new Shot(6, pos, P.add(0, (10 + 30 * k(t, RISE, RISE_LEN)) * SF, 0), 84F, 0.05F, 0F);
        }
        if (t < REAR) {
            // 眼のアップ: 八つの眼が一つずつ灯る（ゆっくり寄る。最後の眼で咆哮）
            Pose p = c.frame.pose(t);
            float push = k(t, EYES, EYES_LEN);
            Vec3 pos = c.frame.at(p, new Vec3(0.8, 15.2, 33 - 6 * push));
            Vec3 look = c.frame.at(p, new Vec3(0, 13.9, 14.2));
            return new Shot(10, pos, look, 52F - 6F * push, 0.3F, 0F);
        }
        if (t < CAM_END + 1) {
            // 標的の後ろ（ずっと引いた三人称）: 大蜘蛛の口が迫る → 標的が先に呑まれ → カメラも口の奥へ吸い込まれる
            // 口の向きの先（斜め上）から見下ろす: 手前から カメラ → 標的 → 口 の順に並ぶ（カメラが一番高い）
            Vec3 mouth = mawCenter(c, Math.min(t, SWALLOW));
            Vec3 n = c.mawN;
            // 標的がごく小さく映るよう、標的の大きさに合わせてずっと引く（ヒュドラでも画面の一部）
            double far = camFar(c);
            Vec3 pos = c.hangCenter.add(n.scale(far)).add(c.frame.sr.scale(far * 0.12));
            float pull = k(t, TAKE, SWALLOW - TAKE);
            float R = mawR(Math.min(t, SWALLOW));
            Vec3 throat = mouth.subtract(n.scale(R * 0.36 * 2.0));
            pos = pos.add(throat.subtract(pos).scale(pull * pull));
            // 地面には潜らない
            pos = new Vec3(pos.x, Math.max(pos.y, me.y + 6), pos.z);
            Vec3 look = mouth.add(throat.subtract(mouth).scale(0.4 + 1.6 * pull));
            float roll = 30F * k(t, SUCK, TAKE - SUCK) + 600F * pull * pull;
            return new Shot(7, pos, look, 78F + 40F * pull, 0.35F + 0.5F * pull, roll);
        }
        if (t < BLACK_END + 30) {
            // 明けた後: 大蜘蛛が影へ沈み、溶けていく
            return new Shot(8, me.subtract(c.frame.sf.scale(30)).add(c.frame.sr.scale(24)).add(0, 14, 0), c.frame.base.add(0, 12, 0), 80F, 0.1F, 0F);
        }
        return new Shot(9, me.subtract(c.frame.sf.scale(16)).add(c.frame.sr.scale(10)).add(0, 7, 0), me.add(0, 1.5, 0), 78F, 0.1F, 0F);
    }

    /** 標的の後ろの視点の、標的からの距離 */
    static double camFar(Cast c) {
        Minecraft mc = Minecraft.getInstance();
        double size = 1;
        if (mc.level != null) {
            for (int id : c.targets) {
                Entity e = mc.level.getEntity(id);
                if (e != null) size = Math.max(size, Math.max(e.getBbWidth(), e.getBbHeight()));
            }
        }
        if (c.camFar < 0) c.camFar = 26 * SF + 6 * size;
        return c.camFar;
    }

    /** 見る所（anchor）を中心に、turn 度だけ回りこみ、離れた分の lift 倍だけ上げた位置 */
    private static Vec3 turned(Vec3 anchor, Vec3 want, float turn, float lift) {
        Vec3 d = want.subtract(anchor);
        double a = Math.toRadians(turn), cs = Math.cos(a), sn = Math.sin(a);
        return anchor.add(d.x * cs - d.z * sn, d.y + d.length() * lift, d.x * sn + d.z * cs);
    }

    /** 地形に遮られず、まわりにも余裕のある向きを探す（無ければ、一番遠くまで離れられる向き） */
    private static void findView(Cast c, Vec3 anchor, Vec3 want) {
        Minecraft mc = Minecraft.getInstance();
        double best = -1;
        // 吊り上げられていくにつれてカメラは引くので、その分も見ておく
        Vec3 far = anchor.add(want.subtract(anchor).scale(1.8));
        for (float lift : new float[] {0F, 0.35F, 0.8F}) {
            for (float turn : new float[] {0F, 30F, -30F, 65F, -65F, 100F, -100F, 140F, -140F, 180F}) {
                Vec3 to = turned(anchor, far, turn, lift), got = unclip(anchor, to);
                double open = got.distanceTo(anchor) / Math.max(1e-3, to.distanceTo(anchor));
                net.minecraft.world.phys.AABB room = net.minecraft.world.phys.AABB.ofSize(turned(anchor, want, turn, lift), 1.2, 1.2, 1.2);
                if (!mc.level.noCollision(room)) open *= 0.5;
                if (open > best + 0.02) {
                    best = open;
                    c.turn = turn;
                    c.lift = lift;
                }
                if (best > 0.97) return;
            }
        }
    }

    private static Vec3 unclip(Vec3 anchor, Vec3 want) {
        Minecraft mc = Minecraft.getInstance();
        net.minecraft.world.phys.BlockHitResult hit = mc.level.clip(new net.minecraft.world.level.ClipContext(anchor, want,
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, cam));
        if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) return want;
        Vec3 dir = want.subtract(anchor);
        double len = dir.length();
        return len < 1e-4 ? want : anchor.add(dir.scale(Math.max(0.2, hit.getLocation().distanceTo(anchor) - 0.3) / len));
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || camCast == null || cam == null) return;
        Minecraft mc = Minecraft.getInstance();
        Player p = mc.player;
        if (p == null || mc.level == null || !CASTS.containsValue(camCast)) {
            endCamera();
            return;
        }
        float t = camCast.time(event.renderTickTime);
        if (t >= CAM_END || camCast.end != Long.MAX_VALUE && ClientKatanaState.clientTicks - camCast.end > 16) {
            endCamera();
            return;
        }
        if (mc.getCameraEntity() != cam) mc.setCameraEntity(cam);
        float dt = lastFrame < 0 ? 1F : Mth.clamp(t - lastFrame, 0F, 2F);
        lastFrame = t;
        Shot sh = shot(camCast, t, event.renderTickTime);
        Vec3 anchor = camCast.caster.add(0, 1.5, 0);
        // 4 からは影の世界（地形が無い）ので、どこに置いてもよい
        boolean free = sh.id() >= 4 && MagatsuVoid.on(t);
        Vec3 wantPos;
        if (sh.id() == 2) {
            // 標的に寄る: 場面の始めに、地形に遮られない向きを探し、あとはその向きのまま追う
            if (sh.id() != lastShot) findView(camCast, sh.look(), sh.pos());
            wantPos = unclip(sh.look(), turned(sh.look(), sh.pos(), camCast.turn, camCast.lift));
        } else wantPos = free ? sh.pos() : unclip(anchor, sh.pos());
        Vec3 wantLook = sh.look();
        float wantFov = sh.fov(), follow = sh.follow();
        if (sh.id() != lastShot) {
            lastShot = sh.id();
            smPos = wantPos;
            smLook = wantLook;
            cFov = wantFov;
        }
        float kk = 1F - (float) Math.pow(1F - follow, dt);
        smPos = smPos.add(wantPos.subtract(smPos).scale(kk));
        smLook = smLook.add(wantLook.subtract(smLook).scale(Math.min(1F, kk * 1.5F)));
        cFov = Mth.lerp(Math.min(1F, kk), cFov, wantFov);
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
        float shake = 0F;
        if (t > RISE && t < REAR) shake = 0.5F * (float) Math.sin(Math.PI * (t - RISE) / RISE_LEN);
        float a1 = t - EYE_LAST, a2 = t - LUNGE;
        if (a1 >= 0 && a1 < 14) shake = Math.max(shake, 1.6F * (1 - a1 / 14));
        if (a2 >= 0 && a2 < LUNGE_LEN) shake = Math.max(shake, 0.5F + 1.6F * a2 / LUNGE_LEN);
        else if (t >= LUNGE + LUNGE_LEN && t < SUCK) shake = Math.max(shake, 0.4F);
        else if (t >= SUCK && t < SWALLOW) shake = Math.max(shake, 0.5F + 2.0F * k(t, SUCK, SWALLOW - SUCK));
        if (shake > 0) {
            cYaw += (float) Math.sin(t * 7.3) * shake;
            cPitch += (float) Math.cos(t * 9.1) * shake;
        }
        cam.setYRot(cYaw);
        cam.setXRot(cPitch);
        cam.yRotO = cYaw;
        cam.xRotO = cPitch;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCameraAngles(net.minecraftforge.client.event.ViewportEvent.ComputeCameraAngles event) {
        if (camCast == null) return;
        event.setYaw(cYaw);
        event.setPitch(cPitch);
        event.setRoll(cRoll);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFov(net.minecraftforge.client.event.ViewportEvent.ComputeFov event) {
        if (camCast != null && event.usedConfiguredFov()) event.setFOV(cFov);
    }

    @SubscribeEvent
    public static void onRenderHand(net.minecraftforge.client.event.RenderHandEvent event) {
        if (camCast != null) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onOverlay(net.minecraftforge.client.event.RenderGuiOverlayEvent.Pre event) {
        if (camCast != null) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onNameTag(net.minecraftforge.client.event.RenderNameTagEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (camCast != null && event.getEntity() == mc.player) {
            event.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
            return;
        }
        for (Cast c : CASTS.values()) {
            if (c.time(0) < WRAP + WRAP_LEN * 0.6F) continue;
            for (int id : c.targets) {
                if (id == event.getEntity().getId()) {
                    event.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
                    return;
                }
            }
        }
    }

    /**
     * 画面の演出は、GUI の描画（RenderGuiEvent）に頼らず、毎フレームの最後に自分で描く。
     * F1 で UI を隠していても、HUD を差し替える MOD が入っていても、必ず出るように。
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onFrameEnd(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Cast c = camCast != null ? camCast : fxCast;
        if (c == null) return;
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
            float t = c.time(event.renderTickTime);
            boolean lost = camCast != null && t >= CRT - LOST_PRE;
            if (lost) MagatsuLost.capture(c, t - CRT);
            screenFx(g, w, h, c, t);
            g.flush();
            if (lost) MagatsuLost.draw(c, t - CRT);
        } finally {
            mv.popPose();
            com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
            com.mojang.blaze3d.systems.RenderSystem.restoreProjectionMatrix();
        }
    }

    /**
     * 中心から差す光の重ね絵。光の進み P（0..1）に対し、中心からの距離 ρ の所の色は v = P × 2.2 − ρ
     * （v < 0: 黒、0〜0.6: 黒 → 紫、0.6〜1.2: 紫 → 白、それより上: 白）。濃さは最初は薄く、だんだん強く。
     */
    private static void lightOverlay(net.minecraft.client.gui.GuiGraphics g, int w, int h, float t) {
        float u = Mth.clamp((t - LIGHT) / (float) (SWALLOW + 2 - LIGHT), 0F, 1F);
        float P = (float) Math.pow(u, 1.3);
        float strength = 0.25F + 0.75F * (float) Math.pow(u, 1.5);
        if (t >= SWALLOW + 2) {
            P = 1F;
            strength = 1F;
        }
        float cx = w / 2F, cy = h / 2F, R = Mth.sqrt(cx * cx + cy * cy) * 1.02F;
        fxBegin(g);
        int rings = 28, seg = 48;
        for (int i = 0; i < rings; i++) {
            float r0 = i / (float) rings, r1 = (i + 1) / (float) rings;
            int c0 = lightCol(P * 2.2F - r0, strength), c1 = lightCol(P * 2.2F - r1, strength);
            for (int j = 0; j < seg; j++) {
                float a0 = j * Mth.TWO_PI / seg, a1 = (j + 1) * Mth.TWO_PI / seg;
                float x00 = cx + Mth.cos(a0) * R * r0, y00 = cy + Mth.sin(a0) * R * r0, x01 = cx + Mth.cos(a1) * R * r0, y01 = cy + Mth.sin(a1) * R * r0;
                float x10 = cx + Mth.cos(a0) * R * r1, y10 = cy + Mth.sin(a0) * R * r1, x11 = cx + Mth.cos(a1) * R * r1, y11 = cy + Mth.sin(a1) * R * r1;
                tri2(x00, y00, c0, x10, y10, c1, x11, y11, c1);
                tri2(x00, y00, c0, x11, y11, c1, x01, y01, c0);
            }
        }
        fxEnd(false);
    }

    private static int lightCol(float v, float strength) {
        float r, gr, b, a;
        if (v <= 0F) {
            r = 0F; gr = 0F; b = 0F; a = 0.85F;
        } else if (v < 0.6F) {
            float f = v / 0.6F;
            r = 0.6F * f; gr = 0.22F * f; b = 0.95F * f; a = 0.85F + 0.1F * f;
        } else if (v < 1.2F) {
            float f = (v - 0.6F) / 0.6F;
            r = 0.6F + 0.4F * f; gr = 0.22F + 0.76F * f; b = 0.95F + 0.05F * f; a = 0.95F + 0.05F * f;
        } else {
            r = 1F; gr = 0.98F; b = 1F; a = 1F;
        }
        return (Math.round(Mth.clamp(a * strength, 0F, 1F) * 255) << 24) | (Math.round(r * 255) << 16) | (Math.round(gr * 255) << 8) | Math.round(b * 255);
    }

    // 画面に描く道具（三角形で描く）
    private static com.mojang.blaze3d.vertex.BufferBuilder fx2d;
    private static Matrix4f fxM;

    private static void fxBegin(net.minecraft.client.gui.GuiGraphics g) {
        g.flush();
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.disableCull();
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        fxM = g.pose().last().pose();
        fx2d = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
        fx2d.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
    }

    private static void fxEnd(boolean additive) {
        if (additive) com.mojang.blaze3d.systems.RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.SRC_ALPHA,
                com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE);
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(fx2d.end());
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.enableCull();
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
    }

    private static void tri2(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2) {
        v2(x0, y0, c0);
        v2(x1, y1, c1);
        v2(x2, y2, c2);
    }

    private static void v2(float x, float y, int argb) {
        fx2d.vertex(fxM, x, y, 0).color((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, (argb >>> 24) & 255).endVertex();
    }

    private static int argb(float a, int rgb) {
        return (Math.round(Mth.clamp(a, 0F, 1F) * 255) << 24) | (rgb & 0xFFFFFF);
    }

    /** 黒帯・紫のにじみ・技名・吸い込まれる縁・紫 → 白・明け（壊れるカメラの映像は MagatsuLost） */
    private static void screenFx(net.minecraft.client.gui.GuiGraphics g, int w, int h, Cast c, float t) {
        if (camCast == null) {
            // ふつうの視点へ戻った直後: 暗い画面から、すっと明ける
            float tt = t - CAM_END;
            if (tt > 10 || tt < -2 || !CASTS.containsValue(c)) {
                fxCast = null;
                return;
            }
            float a = 1F - Mth.clamp(tt / 8F, 0F, 1F);
            a = a * a;
            if (a > 0.005F) g.fill(0, 0, w, h, Math.round(255 * a) << 24);
            return;
        }
        // 噛み砕かれた後は、壊れたカメラの映像だけ
        if (t >= CRT) {
            g.fill(0, 0, w, h, 0xFF000000);
            return;
        }
        float bars = Mth.clamp(t / 6F, 0F, 1F);
        int bh = Math.round(h * 0.11F * bars);
        if (bh > 0) {
            g.fill(0, 0, w, bh, 0xFF000000);
            g.fill(0, h - bh, w, h, 0xFF000000);
        }
        float edge = k(t, STAIN, 30) * bars;
        if (edge > 0.01F) {
            int a = Math.round(110 * edge);
            int ew = Math.max(6, w / 9);
            g.fillGradient(0, bh, w, bh + ew, (a << 24) | 0x1A0526, 0x001A0526);
            g.fillGradient(0, h - bh - ew, w, h - bh, 0x001A0526, (a << 24) | 0x1A0526);
        }
        // 無音の間: 心音に合わせて、画面の縁が脈打つ
        if (t >= PAUSE && t < SUCK + 4) {
            float b1 = t - (PAUSE + 1), b2 = t - (PAUSE + 9);
            float pl = Math.max(b1 >= 0 ? (float) Math.exp(-b1 * 0.4F) : 0F, b2 >= 0 ? (float) Math.exp(-b2 * 0.4F) : 0F);
            if (pl > 0.02F) {
                int a = Math.round(170 * pl), ew = Math.round(Math.min(w, h) * (0.12F + 0.1F * pl));
                int col = (a << 24) | 0x1A0526;
                g.fillGradient(0, 0, w, ew, col, 0x001A0526);
                g.fillGradient(0, h - ew, w, h, 0x001A0526, col);
                fillGradientH(g, 0, 0, ew, h, a, 0, 0x1A0526);
                fillGradientH(g, w - ew, 0, w, h, 0, a, 0x1A0526);
            }
        }
        // 技名（神刻断ちと同じ書き下ろし。黒い墨に紫の縁。吸い込まれる前に洗い流されて消える）
        float tt = t - TITLE_T;
        if (tt >= 0 && tt < TITLE_LEN) drawTitle(g, w, h, tt);
        // 吸い込まれる: 画面の縁から紫がかった闇が中心へ迫る
        float suck = k(t, TAKE - 4, SWALLOW - TAKE + 4);
        if (suck > 0.01F && t < SWALLOW + 1) {
            int a = Math.round(230 * Mth.clamp(suck * 1.2F, 0F, 1F));
            int ew = Math.round(Math.min(w, h) * (0.08F + 0.32F * suck * suck));
            int col = (a << 24) | 0x16031F;
            g.fillGradient(0, 0, w, ew, col, 0x0016031F);
            g.fillGradient(0, h - ew, w, h, 0x0016031F, col);
            fillGradientH(g, 0, 0, ew, h, a, 0, 0x16031F);
            fillGradientH(g, w - ew, 0, w, h, 0, a, 0x16031F);
        }
        // 口の奥（画面の中心）から差す光: 最初は薄く、だんだん強く。中心ほど先へ進む（黒 → 紫 → 白）
        if (t >= LIGHT) lightOverlay(g, w, h, t);
    }

    private static final net.minecraft.resources.ResourceLocation TITLE_JA = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/magatsu_title_ja.png");
    private static final net.minecraft.resources.ResourceLocation TITLE_EN = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/magatsu_title_en.png");
    private static final float TITLE_LEN = 42F;
    /** 文字と文字の境目（画像の横 0〜1） */
    private static final float[] SPLIT_JA = {0.14F, 0.26F, 0.38F, 0.5F, 0.62F, 0.74F, 0.86F};
    private static final float[] SPLIT_EN = {0.119F, 0.192F, 0.266F, 0.34F, 0.409F, 0.469F, 0.548F, 0.575F, 0.651F, 0.725F, 0.805F, 0.901F};

    /** 技名: 神刻断ちと同じ動き（左から書き下ろし → 一文字ずつ漂う → 下から上へ洗い流される） */
    private static void drawTitle(net.minecraft.client.gui.GuiGraphics g, int w, int h, float tt) {
        boolean ja = Minecraft.getInstance().getLanguageManager().getSelected().startsWith("ja");
        drawBrushTitle(g, w, h, tt, ja ? TITLE_JA : TITLE_EN, ja ? 2000F : 1768F, ja ? 368F : 230F, ja ? SPLIT_JA : SPLIT_EN, ja ? 0.2F : 0.11F);
    }

    /**
     * 筆の技名（神刻断ちと同じ動き: 左から書き下ろし → 一文字ずつ漂う → 下から上へ洗い流される。tt = 出てからの tick、42 で消える）。
     * tex: 技名の絵（tw × th）、split: 文字の境目（横 0〜1）、hFrac: 画面の高さに対する文字の高さ
     */
    public static void drawBrushTitle(net.minecraft.client.gui.GuiGraphics g, int w, int h, float tt, net.minecraft.resources.ResourceLocation tex,
                                      float tw, float th, float[] split, float hFrac) {
        Minecraft mc = Minecraft.getInstance();
        float dh = h * hFrac, dw = dh * tw / th;
        if (dw > w * 0.86F) { dh *= w * 0.86F / dw; dw = w * 0.86F; }
        float settle = Mth.clamp(tt / 6F, 0F, 1F);
        float sc = 1F + 0.06F * (1F - settle) * (1F - settle);
        dw *= sc; dh *= sc;
        float x0 = w / 2F - dw / 2F, y0 = h * 0.72F - dh / 2F;
        float reveal = Mth.clamp(tt / 5F, 0F, 1F), soft = 0.18F;

        mc.getTextureManager().getTexture(tex).setFilter(true, false);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexColorShader);
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, tex);
        Matrix4f m = g.pose().last().pose();
        com.mojang.blaze3d.vertex.BufferBuilder bb = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
        bb.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
        int cols = 64, rows = 14;
        float cw = dw / cols, ch = dh / rows;
        int nc = split.length + 1;
        float[] fx = new float[nc], fy = new float[nc], fa = new float[nc], ccx = new float[nc];
        float amp = Mth.clamp(tt / 8F, 0F, 1F);
        for (int k = 0; k < nc; k++) {
            float l = k == 0 ? 0F : split[k - 1], r = k == nc - 1 ? 1F : split[k];
            ccx[k] = x0 + (l + r) / 2F * dw;
            fy[k] = Mth.sin(tt * 0.09F + k * 1.3F) * dh * 0.04F * amp;
            fx[k] = Mth.sin(tt * 0.05F + k * 2.7F) * dh * 0.015F * amp;
            fa[k] = Mth.sin(tt * 0.07F + k * 1.9F) * 0.05F * amp;
        }
        float ccy = y0 + dh / 2F;
        for (int j = 0; j < rows; j++) {
            for (int i = 0; i < cols; i++) {
                float u0 = i / (float) cols, u1 = (i + 1) / (float) cols, v0 = j / (float) rows, v1 = (j + 1) / (float) rows;
                float xn = (i + 0.5F) / cols;
                float a = Mth.clamp((reveal * (1F + soft) - xn) / soft, 0F, 1F);
                if (a <= 0.003F) continue;
                float cx0 = x0 + i * cw, cx1 = cx0 + cw, cy0 = y0 + j * ch, cy1 = cy0 + ch;
                float yn = 1F - (j + 0.5F) / rows;
                float rnd = (float) (((i * 73856093L) ^ (j * 19349663L)) & 1023) / 1023F;
                float start = 24F + yn * 7F + rnd * 3F;
                float p = Mth.clamp((tt - start) / 7F, 0F, 1F);
                if (p > 0) {
                    float up = (float) Math.pow(p, 1.5) * dh * 0.9F;
                    float wob = Mth.sin(p * 6F + i * 0.7F) * p * cw * 0.6F;
                    cx0 += wob; cx1 += wob;
                    cy0 -= up + p * ch * 3F;
                    cy1 -= up * 0.7F;
                    a *= (float) Math.pow(1F - p, 1.6);
                    if (a <= 0.003F) continue;
                }
                int k = 0;
                while (k < split.length && xn > split[k]) k++;
                float co = Mth.cos(fa[k]), si = Mth.sin(fa[k]);
                float[][] q = {{cx0, cy1, u0, v1}, {cx1, cy1, u1, v1}, {cx1, cy0, u1, v0}, {cx0, cy0, u0, v0}};
                for (float[] v : q) {
                    float rx = v[0] - ccx[k], ry = v[1] - ccy;
                    float px = ccx[k] + rx * co - ry * si + fx[k], py = ccy + rx * si + ry * co + fy[k];
                    bb.vertex(m, px, py, 0).uv(v[2], v[3]).color(1F, 1F, 1F, a).endVertex();
                }
            }
        }
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(bb.end());
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    /** 横向きの黒いグラデーション（左の濃さ → 右の濃さ。0..255） */
    private static void fillGradientH(net.minecraft.client.gui.GuiGraphics g, int x0, int y0, int x1, int y1, int left, int right, int rgb) {
        int steps = Math.max(1, (x1 - x0) / 2);
        for (int i = 0; i < steps; i++) {
            float u = (i + 0.5F) / steps;
            int a = Math.round(left * (1 - u) + right * u);
            int xa = x0 + (x1 - x0) * i / steps, xb = x0 + (x1 - x0) * (i + 1) / steps;
            g.fill(xa, y0, xb, y1, (a << 24) | rgb);
        }
    }
}
