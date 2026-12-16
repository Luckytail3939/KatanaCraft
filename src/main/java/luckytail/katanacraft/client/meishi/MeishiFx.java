package luckytail.katanacraft.client.meishi;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.client.raiju.RaijuFx;
import luckytail.katanacraft.client.ult.FxTypes;
import luckytail.katanacraft.combat.MeishiTechs;
import luckytail.katanacraft.network.S2CMeishiPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 冥糸の技の見た目（クライアント）。
 *  - 月輪八脚: 背から生える冥蜘蛛の八本脚と、月の輪の斬撃（大小の三日月）
 *  - 蜘蛛陣  : 足もとの蜘蛛の巣の魔法陣と、振動の主へ伸びる脚
 * 黒は加算では描けないので、黒い部分は半透明（FxTypes.DARK）、縁の紫の光は加算（FxTypes.GLOW）で重ねる。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class MeishiFx {
    private MeishiFx() {}

    private static final class Legs {
        final long start;
        final int dur;
        final Vec3[] strikeAt = new Vec3[8];
        final float[] strikeTime = new float[8];
        Legs(long start, int dur) {
            this.start = start;
            this.dur = dur;
            java.util.Arrays.fill(strikeTime, -100F);
        }
    }

    private record Moon(Vec3 c, float roll, float size, float born, long seed) {}

    private static final class Web {
        final long start;
        long end;
        final List<float[]> counters = new ArrayList<>(); // {x,y,z,time,projectile}
        /** 引っ込めた時刻・戻した時刻（-1 = 無し） */
        float hiddenAt = -1, shownAt = -1;
        float lastMotion = -100;
        Web(long start, long end) {
            this.start = start;
            this.end = end;
        }
    }

    private static final Map<Integer, Legs> LEGS = new HashMap<>();
    private static final List<Moon> MOONS = new ArrayList<>();
    private static final Map<Integer, Web> WEBS = new HashMap<>();

    /** 魂縫いの糸（固有技）: 先端の位置と状態 */
    private static final class Thread {
        Vec3 head, prev;
        int state;
        long updated;
        float attachedAt = -1;
    }

    private static final Map<Integer, Thread> THREADS = new HashMap<>();

    public static void handle(S2CMeishiPacket p) {
        long now = ClientKatanaState.clientTicks;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        switch (p.kind) {
            case S2CMeishiPacket.GETSURIN_START -> {
                LEGS.put(p.casterId, new Legs(now, p.a));
                if (level != null && level.getEntity(p.casterId) instanceof Player pl) {
                    luckytail.katanacraft.client.ClientDrawState.forceDraw(pl, 0, p.a + 2);
                    luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl, "raikyo_flurry", 2);
                }
            }
            case S2CMeishiPacket.GETSURIN_SLASH -> {
                float t = now + (mc.getFrameTime());
                // 刃の手を振り抜く瞬間に、月の輪が現れる
                MOONS.add(new Moon(new Vec3(p.x, p.y, p.z), p.f1, p.f2, t + 1.8F, (long) (p.x * 131 + p.z * 71 + p.y * 17 + now)));
                Legs l = LEGS.get(p.casterId);
                if (l != null && p.a >= 0 && p.a < 8) {
                    l.strikeAt[p.a] = new Vec3(p.x, p.y, p.z);
                    l.strikeTime[p.a] = t;
                }
            }
            case S2CMeishiPacket.KUMOJIN_OPEN -> WEBS.put(p.casterId, new Web(now, now + p.a));
            case S2CMeishiPacket.THREAD -> {
                if (p.a == 2) {
                    THREADS.remove(p.casterId);
                    return;
                }
                Thread th = THREADS.computeIfAbsent(p.casterId, k -> new Thread());
                Vec3 h = new Vec3(p.x, p.y, p.z);
                th.prev = th.head == null ? h : th.head;
                th.head = h;
                if (p.a == 1 && th.state != 1) th.attachedAt = now;
                th.state = p.a;
                th.updated = now;
            }
            case S2CMeishiPacket.KUMOJIN_CLOSE -> {
                Web w = WEBS.get(p.casterId);
                if (w != null) w.end = Math.min(w.end, now);
            }
            case S2CMeishiPacket.KUMOJIN_COUNTER -> {
                Web w = WEBS.get(p.casterId);
                float t = now + mc.getFrameTime();
                if (w != null) w.counters.add(new float[] {p.x, p.y, p.z, t, p.a});
                counterMotion(level, p, w, t);
            }
            case S2CMeishiPacket.KUMOJIN_HIDE -> {
                Web w = WEBS.get(p.casterId);
                if (w != null) {
                    float t = now + mc.getFrameTime();
                    if (p.a == 1) {
                        w.hiddenAt = t;
                    } else {
                        w.hiddenAt = -1;
                        w.shownAt = t;
                    }
                }
            }
            default -> {
            }
        }
    }

    /** 蜘蛛陣の反撃: 相手へ向き直って刀で連撃（三日月の斬撃が相手に重なる） */
    private static void counterMotion(@javax.annotation.Nullable ClientLevel level, S2CMeishiPacket p, @javax.annotation.Nullable Web w, float t) {
        Vec3 at = new Vec3(p.x, p.y, p.z);
        RandomSource r = RandomSource.create((long) (p.x * 97 + p.z * 53 + t * 7));
        if (p.a == 1) {
            // 飛び道具を斬り落とす: 小さな一太刀
            MOONS.add(new Moon(at, r.nextFloat() * 360F, 0.7F, t + 0.5F, r.nextLong()));
        } else {
            for (int i = 0; i < 4; i++) {
                float size = i == 3 ? 1.4F : 0.8F + r.nextFloat() * 0.4F;
                MOONS.add(new Moon(at.add((r.nextDouble() - 0.5) * 0.4, (r.nextDouble() - 0.5) * 0.5, (r.nextDouble() - 0.5) * 0.4),
                        r.nextFloat() * 360F, size, t + i * 2F + 0.5F, r.nextLong()));
            }
        }
        if (level == null || !(level.getEntity(p.casterId) instanceof Player pl)) return;
        luckytail.katanacraft.client.ClientDrawState.forceDraw(pl, 0, 22);
        if (w == null || t - w.lastMotion > 9) {
            luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl, p.a == 1 ? "light_1" : "raikyo_flurry", 1);
            if (w != null) w.lastMotion = t;
        }
        Vec3 flat = new Vec3(at.x - pl.getX(), 0, at.z - pl.getZ());
        if (flat.lengthSqr() > 1e-4) {
            float yaw = (float) (Mth.atan2(-flat.x, flat.z) * Mth.RAD_TO_DEG);
            pl.yBodyRot = yaw;
            pl.yBodyRotO = yaw;
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        LEGS.clear();
        MOONS.clear();
        WEBS.clear();
        THREADS.clear();
    }

    /** 蜘蛛陣の上に、魂の粒が立ちのぼる */
    @SubscribeEvent
    public static void onClientTick(net.minecraftforge.event.TickEvent.ClientTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END || WEBS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        RandomSource r = mc.level.random;
        long now = ClientKatanaState.clientTicks;
        for (Map.Entry<Integer, Web> e : WEBS.entrySet()) {
            if (now > e.getValue().end || e.getValue().hiddenAt >= 0) continue;
            Entity c = mc.level.getEntity(e.getKey());
            if (c == null) continue;
            for (int i = 0; i < 3; i++) {
                double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * MeishiTechs.KUMOJIN_R;
                mc.level.addParticle(i == 0 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.SOUL, c.getX() + Math.cos(a) * d, c.getY() + 0.1,
                        c.getZ() + Math.sin(a) * d, 0, 0.03 + r.nextDouble() * 0.03, 0);
            }
            for (float[] k : e.getValue().counters) {
                if (now - k[3] < 1.5F) {
                    for (int i = 0; i < 8; i++) mc.level.addParticle(ParticleTypes.REVERSE_PORTAL, k[0], k[1], k[2],
                            (r.nextDouble() - 0.5) * 0.4, (r.nextDouble() - 0.5) * 0.4, (r.nextDouble() - 0.5) * 0.4);
                }
            }
        }
    }

    // ------------------------------------------------------------------ 描画

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (LEGS.isEmpty() && MOONS.isEmpty() && WEBS.isEmpty() && THREADS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick();
        float now = ClientKatanaState.clientTicks + partial;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();

        LEGS.values().removeIf(l -> now - l.start > l.dur + 8);
        MOONS.removeIf(m -> now - m.born > 10);
        WEBS.values().removeIf(w -> now - w.end > 10);
        for (Web w : WEBS.values()) w.counters.removeIf(c -> now - c[3] > 10);
        THREADS.values().removeIf(th -> now - th.updated > 4);

        for (int pass = 0; pass < 2; pass++) {
            boolean dark = pass == 0;
            VertexConsumer vc = buf.getBuffer(dark ? FxTypes.DARK : FxTypes.GLOW);
            for (Map.Entry<Integer, Web> e : WEBS.entrySet()) {
                Entity c = mc.level.getEntity(e.getKey());
                if (c != null) web(ps, vc, cam, c.getPosition(partial), e.getValue(), now, dark);
            }
            for (Map.Entry<Integer, Legs> e : LEGS.entrySet()) {
                Entity c = mc.level.getEntity(e.getKey());
                if (c != null) legs(ps, vc, cam, c, partial, e.getValue(), now, dark);
            }
            for (Moon m : MOONS) moon(ps, vc, cam, m, now, dark);
            for (Map.Entry<Integer, Thread> e : THREADS.entrySet()) {
                Entity c = mc.level.getEntity(e.getKey());
                if (c != null) soulThread(ps, vc, cam, c, partial, e.getValue(), now, dark);
            }
            buf.endBatch(dark ? FxTypes.DARK : FxTypes.GLOW);
        }
    }

    private static float ease(float x) {
        x = Mth.clamp(x, 0F, 1F);
        return 1F - (1F - x) * (1F - x);
    }

    /** 太さのある線（十字の板） */
    private static void line(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, float w, float r, float g, float bl, float al) {
        if (al <= 0.01F || a.distanceToSqr(b) < 1e-6) return;
        RaijuFx.bolt(ps.last(), vc, a.subtract(cam), b.subtract(cam), 0, w, 1, 0F, r, g, bl, al);
    }

    // ---------------------------------------------------------- 月輪八脚の腕と刃の手

    /** 腕の付け根（背中）・ひじ・手首と、刃の向き */
    private record ArmPose(Vec3 root, Vec3 elbow, Vec3 wrist, Vec3 blade, Vec3 bend) {}

    private static ArmPose armPose(Entity p, float partial, Legs l, int i, float now, float grow) {
        Vec3 pos = p.getPosition(partial);
        float yaw = Mth.lerp(partial, p.yRotO, p.getYRot()) * Mth.DEG_TO_RAD;
        Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        Vec3 up = new Vec3(0, 1, 0);
        int side = i < 4 ? -1 : 1;
        int k = i % 4;
        // 背中の肩甲骨のあたりから、左右に4本ずつ
        Vec3 root = pos.add(0, 1.45 - k * 0.12, 0).subtract(fwd.scale(0.22)).add(right.scale(side * (0.12 + k * 0.03)));
        // 構え: 上と外へ大きく開き、刃は天を向いて少し前へ反る
        float ang = (20F + k * 38F) * Mth.DEG_TO_RAD;
        Vec3 out = fwd.scale(Mth.cos(ang)).add(right.scale(side * Mth.sin(ang))).normalize();
        float breathe = Mth.sin(now * 0.3F + i * 1.3F) * 0.12F;
        Vec3 elbow = root.add(out.scale(1.25 * grow)).add(0, (0.9 + breathe) * grow, 0);
        Vec3 wrist = elbow.add(out.scale(0.6 * grow)).add(0, (1.0 + breathe) * grow, 0);
        Vec3 blade = up.scale(0.75).add(out.scale(0.65)).normalize();
        Vec3 bend = fwd.scale(0.6).add(out.scale(0.4)).normalize();
        // 振る: 振りかぶって（上・後ろ）→ 斬撃の所を通って振り抜く
        float st = now - l.strikeTime[i];
        if (st >= -0.5F && st < 7F && l.strikeAt[i] != null) {
            Vec3 target = l.strikeAt[i];
            Vec3 to = target.subtract(root);
            double dist = Math.min(to.length(), 4.2);
            Vec3 dir = to.normalize();
            Vec3 high = root.add(dir.scale(0.6)).add(0, 2.4, 0).subtract(fwd.scale(0.4));
            Vec3 low = root.add(dir.scale(dist)).add(0, -0.9, 0);
            float u;
            if (st < 1.2F) u = -ease((st + 0.5F) / 1.7F) * 0.25F;        // 振りかぶる
            else if (st < 3F) u = ease((st - 1.2F) / 1.8F);               // 振り抜く
            else u = 1F - ease((st - 3F) / 4F);                             // 構えに戻る
            float uu = Mth.clamp(u, 0F, 1F);
            Vec3 swingWrist = high.lerp(low, uu).add(dir.scale(Math.sin(uu * Math.PI) * 1.2));
            float w = st < 3F ? 1F : 1F - ease((st - 3F) / 4F);
            if (u < 0) swingWrist = high.add(0, -u * 0.8, 0);
            wrist = wrist.lerp(swingWrist, w);
            elbow = elbow.lerp(root.lerp(wrist, 0.5).add(0, 0.9, 0), w);
            Vec3 tang = low.subtract(high).normalize();
            blade = blade.lerp(u < 0 ? new Vec3(0, 1, 0).subtract(dir.scale(0.5)).normalize() : tang, w).normalize();
            bend = bend.lerp(dir.cross(up).normalize().scale(side), w * 0.5).normalize();
        }
        return new ArmPose(root, elbow, wrist, blade, bend);
    }

    private static void legs(PoseStack ps, VertexConsumer vc, Vec3 cam, Entity p, float partial, Legs l, float now, boolean dark) {
        float t = now - l.start;
        float grow = ease(t / 6F) * Mth.clamp((l.dur + 6 - t) / 6F, 0F, 1F);
        if (grow <= 0.01F) return;
        for (int i = 0; i < 8; i++) {
            ArmPose a = armPose(p, partial, l, i, now, grow);
            if (dark) {
                line(ps, vc, cam, a.root, a.elbow, 0.09F, 0.03F, 0.0F, 0.05F, 0.93F * grow);
                line(ps, vc, cam, a.elbow, a.wrist, 0.07F, 0.03F, 0.0F, 0.05F, 0.93F * grow);
                // ひじの節
                line(ps, vc, cam, a.elbow.add(0, -0.07, 0), a.elbow.add(0, 0.07, 0), 0.12F, 0.02F, 0F, 0.04F, 0.9F * grow);
            } else {
                line(ps, vc, cam, a.root, a.elbow, 0.022F, 0.55F, 0.2F, 0.85F, 0.35F * grow);
                line(ps, vc, cam, a.elbow, a.wrist, 0.018F, 0.6F, 0.25F, 0.9F, 0.4F * grow);
            }
            bladeHand(ps, vc, cam, a.wrist, a.blade, a.bend, 1.9F * grow, grow, dark, 1F);
            // 振っている刃の残像
            float st = now - l.strikeTime[i];
            if (st >= 1.2F && st < 3.4F && l.strikeAt[i] != null) {
                for (int g = 1; g <= 3; g++) {
                    ArmPose b = armPose(p, partial, l, i, now - g * 0.35F, grow);
                    bladeHand(ps, vc, cam, b.wrist, b.blade, b.bend, 1.9F * grow, grow, dark, 0.45F / g);
                }
            }
        }
    }

    /**
     * 刃の手: 手首から伸びる、鎌のように反った長い刃。根もとが太く、切っ先へ細くなる。
     * 刃は blade の向きへ伸び、bend の向きへ反る。
     */
    private static void bladeHand(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 wrist, Vec3 blade, Vec3 bend, float len, float grow,
                                  boolean dark, float alMul) {
        if (len < 0.05F) return;
        Matrix4f mat = ps.last().pose();
        Vec3 flat = blade.cross(bend);
        if (flat.lengthSqr() < 1e-4) flat = new Vec3(1, 0, 0);
        bend = flat.cross(blade).normalize();
        int n = 7;
        Vec3 prevC = wrist, prevE = wrist;
        float[] col = dark ? new float[] {0.025F, 0.0F, 0.04F} : new float[] {0.78F, 0.45F, 1F};
        for (int k = 1; k <= n; k++) {
            float u = k / (float) n;
            Vec3 c = wrist.add(blade.scale(len * u)).add(bend.scale(len * 0.28 * u * u));
            float w = (0.24F * (1F - u) + 0.015F) * (dark ? 1F : 0.35F);
            // 刃の幅は反りの内側へ（峰が外、刃が内）
            Vec3 e = c.subtract(bend.scale(w));
            float a = (dark ? 0.95F : 0.75F) * grow * alMul;
            quad(mat, vc, prevC.subtract(cam), c.subtract(cam), e.subtract(cam), prevE.subtract(cam), col, a);
            quad(mat, vc, prevE.subtract(cam), e.subtract(cam), c.subtract(cam), prevC.subtract(cam), col, a);
            prevC = c;
            prevE = e;
        }
        if (dark) {
            // 手首の爪（3本）
            for (int k = -1; k <= 1; k++) {
                Vec3 tip = wrist.add(blade.scale(-0.05)).add(flat.normalize().scale(k * 0.18)).subtract(bend.scale(0.22));
                line(ps, vc, cam, wrist, tip, 0.03F, 0.03F, 0F, 0.05F, 0.9F * grow * alMul);
            }
        } else {
            // 刃先の光
            RaijuFx.spark(ps.last(), vc, prevC.subtract(cam), 0.07F, 0.8F * grow * alMul);
        }
    }

    // ---------------------------------------------------------- 魂縫いの糸

    private static void soulThread(PoseStack ps, VertexConsumer vc, Vec3 cam, Entity p, float partial, Thread th, float now, boolean dark) {
        if (th.head == null) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 eye = p.getEyePosition(partial);
        Vec3 look = p.getViewVector(partial);
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
        // 刀の切っ先（一人称は画面の少し右下、三人称は突き出した刀の先）
        boolean fp = p == mc.player && mc.options.getCameraType().isFirstPerson();
        Vec3 tip = fp ? eye.add(look.scale(2.4)).add(right.scale(0.12)).add(0, -0.12, 0)
                : eye.add(look.scale(2.4)).add(right.scale(0.2)).add(0, -0.3, 0);
        Vec3 head = th.prev.lerp(th.head, Mth.clamp(partial, 0F, 1F));
        boolean flying = th.state == 0;
        int segs = flying ? 6 : 3;
        float jag = flying ? 0.12F : 0.03F;
        long seed = (long) (now * 0.5F);
        if (dark) {
            RaijuFx.bolt(ps.last(), vc, tip.subtract(cam), head.subtract(cam), seed, 0.018F, segs, jag, 0.05F, 0.0F, 0.08F, 0.85F);
        } else {
            RaijuFx.bolt(ps.last(), vc, tip.subtract(cam), head.subtract(cam), seed, 0.06F, segs, jag, 0.6F, 0.3F, 1F, 0.35F);
            RaijuFx.bolt(ps.last(), vc, tip.subtract(cam), head.subtract(cam), seed, 0.012F, segs, jag, 0.95F, 0.9F, 1F, 0.95F);
            RaijuFx.spark(ps.last(), vc, head.subtract(cam), flying ? 0.22F : 0.3F, 0.9F);
            RaijuFx.spark(ps.last(), vc, tip.subtract(cam), 0.12F, 0.8F);
            if (th.attachedAt >= 0 && now - th.attachedAt < 6) {
                float u = (now - th.attachedAt) / 6F;
                // 縫い止めた瞬間: 糸の小さな巣が開く
                for (int s = 0; s < 8; s++) {
                    float a = s * Mth.TWO_PI / 8;
                    Vec3 o = right.scale(Mth.cos(a)).add(0, Mth.sin(a), 0).scale(0.9F * ease(u));
                    RaijuFx.bolt(ps.last(), vc, head.subtract(cam), head.add(o).subtract(cam), 0, 0.012F, 1, 0F, 0.95F, 0.85F, 1F, 1F - u);
                }
            }
        }
    }

    // ---------------------------------------------------------- 蜘蛛陣の派手な飾り

    private static void webExtras(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 c, Web w, float R, float now, float open, float quake,
                                  Vec3[][] pts, boolean dark) {
        float t = now - w.start;
        int spokes = pts[0].length, rings = pts.length - 1;
        ps.pushPose();
        ps.translate(c.x - cam.x, c.y - cam.y, c.z - cam.z);
        if (dark) {
            // 巣の下に広がる黄泉の闇（光が映えるように）
            for (int k = 0; k < 4; k++) {
                float rr = R * (0.3F + k * 0.25F);
                RaijuFx.ring(ps.last(), vc, rr, R * 0.25F, -0.01F, 0.02F, 0F, 0.04F, 0.16F * open, 24);
            }
            ps.popPose();
            // 糸の一本一本から立ちのぼる黒いオーラ
            Matrix4f m = ps.last().pose();
            for (int sp = 0; sp < spokes; sp++) {
                for (int r = 0; r < rings; r++) aura(m, vc, cam, pts[r][sp], pts[r + 1][sp], now, sp * 31 + r, open, quake);
            }
            for (int r = 1; r <= rings; r++) {
                for (int sp = 0; sp < spokes; sp++) {
                    Vec3 a = pts[r][sp], b = pts[r][(sp + 1) % spokes];
                    Vec3 mid = c.add(a.add(b).scale(0.5).subtract(c).scale(0.9));
                    aura(m, vc, cam, a, mid, now, 500 + r * 17 + sp, open, quake);
                    aura(m, vc, cam, mid, b, now, 900 + r * 13 + sp, open, quake);
                }
            }
            return;
        }
        // 外の刻印の輪: 二重の輪が逆に回り、その間に字が並ぶ
        float rot = now * 0.01F;
        RaijuFx.ring(ps.last(), vc, R * 1.28F, 0.05F, 0F, 0.7F, 0.3F, 1F, 0.6F * open, 48);
        RaijuFx.ring(ps.last(), vc, R * 1.42F, 0.025F, 0F, 0.85F, 0.6F, 1F, 0.5F * open, 48);
        ps.popPose();
        for (int k = 0; k < 18; k++) {
            float a = rot + k * Mth.TWO_PI / 18;
            float rc = R * 1.35F;
            Vec3 m0 = c.add(Mth.cos(a) * rc, 0, Mth.sin(a) * rc);
            Vec3 tu = new Vec3(-Mth.sin(a), 0, Mth.cos(a)).scale(0.12);
            Vec3 tv = new Vec3(Mth.cos(a), 0, Mth.sin(a)).scale(0.06);
            int g = (k * 5 + 2) % 4;
            float al = 0.75F * open;
            switch (g) {
                case 0 -> { line(ps, vc, cam, m0.subtract(tu), m0.add(tu), 0.012F, 0.95F, 0.8F, 1F, al); line(ps, vc, cam, m0.subtract(tv), m0.add(tv), 0.012F, 0.95F, 0.8F, 1F, al); }
                case 1 -> { line(ps, vc, cam, m0.subtract(tu).subtract(tv), m0.add(tu).add(tv), 0.012F, 0.95F, 0.8F, 1F, al); line(ps, vc, cam, m0.add(tu).subtract(tv), m0.subtract(tu).add(tv), 0.012F, 0.95F, 0.8F, 1F, al); }
                case 2 -> { line(ps, vc, cam, m0.subtract(tu), m0.add(tv), 0.012F, 0.95F, 0.8F, 1F, al); line(ps, vc, cam, m0.add(tv), m0.add(tu), 0.012F, 0.95F, 0.8F, 1F, al); }
                default -> line(ps, vc, cam, m0.subtract(tv), m0.add(tv), 0.02F, 0.95F, 0.8F, 1F, al);
            }
        }
        // 光の粒が、中心から放射の糸を伝って外へ走る
        for (int s = 0; s < spokes; s++) {
            for (int b = 0; b < 2; b++) {
                float u = ((now * 0.045F + s * 0.137F + b * 0.5F) % 1F);
                Vec3 q = c.lerp(pts[rings][s], u);
                RaijuFx.spark(ps.last(), vc, q.subtract(cam), 0.07F + 0.05F * quake, (1F - u * 0.6F) * open);
            }
        }
        // 糸の交点がまたたく
        for (int r = 2; r <= rings; r += 2) {
            for (int s = 0; s < spokes; s++) {
                float tw = 0.5F + 0.5F * Mth.sin(now * 0.4F + r * 1.7F + s * 0.9F);
                if (tw > 0.75F) RaijuFx.spark(ps.last(), vc, pts[r][s].add(0, 0.02, 0).subtract(cam), 0.05F, tw * open * 0.8F);
            }
        }
        // 巣の外縁から立ちのぼる魂の糸
        for (int s = 0; s < spokes; s++) {
            Vec3 b0 = pts[rings][s];
            float h = (1.4F + 0.9F * Mth.sin(now * 0.15F + s * 1.1F) + quake * 1.5F) * open;
            float al = (0.35F + 0.25F * Mth.sin(now * 0.3F + s)) * open;
            RaijuFx.bolt(ps.last(), vc, b0.subtract(cam), b0.add(0, h, 0).subtract(cam), (long) s * 7 + (long) (now * 0.2F), 0.015F, 4, 0.06F, 0.8F, 0.55F, 1F, al);
            RaijuFx.spark(ps.last(), vc, b0.add(0, h, 0).subtract(cam), 0.05F, al);
        }
        // 中心の紋: 回る六芒星と光
        ps.pushPose();
        ps.translate(c.x - cam.x, c.y + 0.01 - cam.y, c.z - cam.z);
        ps.mulPose(com.mojang.math.Axis.YP.rotation(-now * 0.03F));
        float rs = R * 0.3F;
        Vec3[] hx = new Vec3[6];
        for (int k = 0; k < 6; k++) hx[k] = new Vec3(Mth.cos(k * Mth.TWO_PI / 6) * rs, 0, Mth.sin(k * Mth.TWO_PI / 6) * rs);
        for (int k = 0; k < 6; k++) {
            RaijuFx.bolt(ps.last(), vc, hx[k], hx[(k + 2) % 6], 0, 0.02F, 1, 0F, 0.9F, 0.6F, 1F, 0.7F * open);
        }
        RaijuFx.ring(ps.last(), vc, rs * 1.05F, 0.03F, 0F, 0.9F, 0.6F, 1F, 0.7F * open, 32);
        RaijuFx.spark(ps.last(), vc, new Vec3(0, 0.1, 0), 0.25F + 0.1F * Mth.sin(now * 0.2F) + quake * 0.3F, 0.9F * open);
        ps.popPose();
        // 脈打つ波（1秒ごと）と、反撃した時の大きな波
        ps.pushPose();
        ps.translate(c.x - cam.x, c.y + 0.02 - cam.y, c.z - cam.z);
        float pu = (now % 20F) / 20F;
        RaijuFx.ring(ps.last(), vc, R * pu, 0.12F * (1F - pu), 0F, 0.6F, 0.3F, 1F, 0.5F * (1F - pu) * open, 40);
        if (quake > 0) RaijuFx.ring(ps.last(), vc, R * (1.3F - quake), 0.25F * quake, 0F, 0.85F, 0.5F, 1F, quake * open, 40);
        // 張った瞬間の衝撃
        if (t < 10) {
            float u = t / 10F;
            RaijuFx.ring(ps.last(), vc, R * 0.2F + (float) MeishiTechs.KUMOJIN_R * 1.6F * ease(u), 0.4F * (1F - u), 0F, 0.85F, 0.55F, 1F, 1F - u, 48);
            RaijuFx.spark(ps.last(), vc, new Vec3(0, 0.5, 0), 1.2F * (1F - u), 1F - u);
        }
        ps.popPose();
    }

    /**
     * 糸 a〜b から立ちのぼる黒いオーラ: 糸に沿って、上へ薄れる黒い炎の帯。
     * 2つに分けて高さをゆらし、炎のように揺らめかせる。
     */
    private static void aura(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, float now, int seed, float open, float quake) {
        int n = 2;
        for (int k = 0; k < n; k++) {
            Vec3 p0 = a.lerp(b, k / (float) n), p1 = a.lerp(b, (k + 1) / (float) n);
            float h0 = auraH(now, seed * 3 + k, quake), h1 = auraH(now, seed * 3 + k + 1, quake);
            float base = 0.5F * open;
            // 外側の薄い大きな揺らぎ
            grad(m, vc, cam, p0, p1, h0 * 1.6F, h1 * 1.6F, 0.02F, 0.0F, 0.04F, base * 0.45F);
            // 芯の濃い揺らぎ
            grad(m, vc, cam, p0, p1, h0, h1, 0.01F, 0.0F, 0.02F, base);
        }
    }

    private static float auraH(float now, int seed, float quake) {
        float a = Mth.sin(now * 0.21F + seed * 1.37F) * 0.5F + 0.5F;
        float b = Mth.sin(now * 0.47F + seed * 0.71F) * 0.5F + 0.5F;
        return 0.1F + 0.18F * a * b + 0.12F * a + quake * 0.22F;
    }

    /** 下が濃く、上へ透けていく帯（両面） */
    private static void grad(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 p0, Vec3 p1, float h0, float h1,
                             float r, float g, float b, float al) {
        float x0 = (float) (p0.x - cam.x), y0 = (float) (p0.y - cam.y), z0 = (float) (p0.z - cam.z);
        float x1 = (float) (p1.x - cam.x), y1 = (float) (p1.y - cam.y), z1 = (float) (p1.z - cam.z);
        vc.vertex(m, x0, y0, z0).color(r, g, b, al).endVertex();
        vc.vertex(m, x1, y1, z1).color(r, g, b, al).endVertex();
        vc.vertex(m, x1, y1 + h1, z1).color(r, g, b, 0F).endVertex();
        vc.vertex(m, x0, y0 + h0, z0).color(r, g, b, 0F).endVertex();
        vc.vertex(m, x0, y0 + h0, z0).color(r, g, b, 0F).endVertex();
        vc.vertex(m, x1, y1 + h1, z1).color(r, g, b, 0F).endVertex();
        vc.vertex(m, x1, y1, z1).color(r, g, b, al).endVertex();
        vc.vertex(m, x0, y0, z0).color(r, g, b, al).endVertex();
    }

    // ---------------------------------------------------------- 月の輪の斬撃

    private static void moon(PoseStack ps, VertexConsumer vc, Vec3 cam, Moon m, float now, boolean dark) {
        float u = now - m.born;
        if (u < 0) return;
        float sweep = ease(u / 1.6F);
        float fade = u < 2 ? 1F : 1F - (u - 2F) / 8F;
        if (fade <= 0.01F) return;
        crescent(ps, vc, cam, m.c, m.roll, m.size * (1F + u * 0.03F), sweep, fade, dark, 1F);
        // 斬撃のまわりに散る小さな月
        RandomSource r = RandomSource.create(m.seed);
        int n = 2 + r.nextInt(3);
        for (int i = 0; i < n; i++) {
            Vec3 off = new Vec3(r.nextFloat() - 0.5F, r.nextFloat() - 0.5F, r.nextFloat() - 0.5F).scale(m.size * 1.6);
            float s = m.size * (0.15F + r.nextFloat() * 0.2F);
            float delay = 0.5F + r.nextFloat() * 1.5F;
            float uu = u - delay;
            if (uu < 0) continue;
            crescent(ps, vc, cam, m.c.add(off), r.nextFloat() * 360F, s, ease(uu / 1.2F), Math.min(fade, 1F - uu / 7F), dark, 0.8F);
        }
    }

    /**
     * 三日月形の斬撃。roll で面の向き（水平の軸の向き）を、そこから決まる傾きで面を立てる。
     * 中ほどが太く、両端が細い。
     */
    private static void crescent(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 c, float roll, float size, float sweep, float al,
                                 boolean dark, float widthMul) {
        if (al <= 0.01F || sweep <= 0.01F) return;
        float rr = roll * Mth.DEG_TO_RAD;
        float tilt = Mth.sin(rr * 3.1F) * 1.2F;
        Vec3 ax1 = new Vec3(Mth.cos(rr), 0, Mth.sin(rr));
        Vec3 n0 = new Vec3(-ax1.z, 0, ax1.x);
        Vec3 ax2 = new Vec3(0, Mth.cos(tilt), 0).add(n0.scale(Mth.sin(tilt)));
        Matrix4f mat = ps.last().pose();
        int segs = 18;
        float span = 200F * Mth.DEG_TO_RAD;
        float a0 = -span / 2;
        float maxW = size * 0.24F * widthMul;
        float[] col = dark ? new float[] {0.02F, 0.0F, 0.035F} : new float[] {0.62F, 0.22F, 0.95F};
        float alpha = dark ? 0.9F * al : 0.55F * al;
        int shown = Math.max(1, Mth.ceil(segs * sweep));
        for (int i = 0; i < shown; i++) {
            float t0 = i / (float) segs, t1 = (i + 1) / (float) segs;
            float b0 = a0 + span * t0, b1 = a0 + span * t1;
            float w0 = maxW * Mth.sin(Mth.PI * t0), w1 = maxW * Mth.sin(Mth.PI * t1);
            float ro0 = size, ro1 = size;
            float ri0 = size - w0, ri1 = size - w1;
            if (!dark) {
                // 光は外側の縁だけに細く
                ri0 = size - w0 * 0.25F;
                ri1 = size - w1 * 0.25F;
                ro0 = size + w0 * 0.12F;
                ro1 = size + w1 * 0.12F;
            }
            Vec3 d0 = ax1.scale(Mth.cos(b0)).add(ax2.scale(Mth.sin(b0)));
            Vec3 d1 = ax1.scale(Mth.cos(b1)).add(ax2.scale(Mth.sin(b1)));
            Vec3 p0o = c.add(d0.scale(ro0)).subtract(cam), p0i = c.add(d0.scale(ri0)).subtract(cam);
            Vec3 p1o = c.add(d1.scale(ro1)).subtract(cam), p1i = c.add(d1.scale(ri1)).subtract(cam);
            // 先端（いま斬っている所）ほど明るい
            float head = 1F - (shown - 1 - i) / (float) segs * 0.4F;
            float a = alpha * head;
            quad(mat, vc, p0i, p1i, p1o, p0o, col, a);
        }
    }

    private static void quad(Matrix4f m, VertexConsumer vc, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float[] col, float al) {
        vc.vertex(m, (float) a.x, (float) a.y, (float) a.z).color(col[0], col[1], col[2], al).endVertex();
        vc.vertex(m, (float) b.x, (float) b.y, (float) b.z).color(col[0], col[1], col[2], al).endVertex();
        vc.vertex(m, (float) c.x, (float) c.y, (float) c.z).color(col[0], col[1], col[2], al).endVertex();
        vc.vertex(m, (float) d.x, (float) d.y, (float) d.z).color(col[0], col[1], col[2], al).endVertex();
    }

    // ---------------------------------------------------------- 蜘蛛陣

    private static void web(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 center, Web w, float now, boolean dark) {
        float t = now - w.start;
        float open = ease(t / 8F) * Mth.clamp((w.end + 8 - now) / 8F, 0F, 1F);
        if (w.hiddenAt >= 0) open *= 1F - ease((now - w.hiddenAt) / 6F);
        else if (w.shownAt >= 0) open *= ease((now - w.shownAt) / 8F);
        if (open <= 0.01F) return;
        float R = (float) MeishiTechs.KUMOJIN_R * open;
        Vec3 c = center.add(0, 0.06, 0);
        int spokes = 12, rings = 6;
        float rot = now * 0.004F;
        // 振動（反撃した瞬間）の波
        float quake = 0F;
        for (float[] k : w.counters) {
            float u = now - k[3];
            if (u >= 0 && u < 6) quake = Math.max(quake, 1F - u / 6F);
        }
        float[] col = dark ? new float[] {0.03F, 0.0F, 0.05F} : new float[] {0.6F, 0.25F, 0.95F};
        float al = (dark ? 0.85F : 0.4F + 0.35F * quake) * open;
        float wd = dark ? 0.03F : 0.012F;
        Vec3[][] pts = new Vec3[rings + 1][spokes];
        for (int s = 0; s < spokes; s++) {
            float a = rot + s * Mth.TWO_PI / spokes;
            for (int r = 0; r <= rings; r++) {
                float rad = R * r / rings;
                pts[r][s] = c.add(Mth.cos(a) * rad, 0, Mth.sin(a) * rad);
            }
            line(ps, vc, cam, c, pts[rings][s], wd, col[0], col[1], col[2], al);
        }
        // 輪の糸は、放射の糸の間で少したるむ
        for (int r = 1; r <= rings; r++) {
            for (int s = 0; s < spokes; s++) {
                Vec3 a = pts[r][s], b = pts[r][(s + 1) % spokes];
                Vec3 mid = a.add(b).scale(0.5);
                mid = c.add(mid.subtract(c).scale(0.9));
                float wobble = quake * 0.06F * Mth.sin(now * 2F + r + s);
                mid = mid.add(0, wobble, 0);
                line(ps, vc, cam, a, mid, wd * 0.8F, col[0], col[1], col[2], al);
                line(ps, vc, cam, mid, b, wd * 0.8F, col[0], col[1], col[2], al);
            }
        }
        // 外の二重の輪と、ゆっくり回る刻み
        ps.pushPose();
        ps.translate(c.x - cam.x, c.y - cam.y, c.z - cam.z);
        RaijuFx.ring(ps.last(), vc, R * 1.04F, dark ? 0.06F : 0.03F, 0F, col[0], col[1], col[2], al);
        RaijuFx.ring(ps.last(), vc, R * 1.12F, dark ? 0.025F : 0.015F, 0F, col[0], col[1], col[2], al * 0.8F);
        if (quake > 0 && !dark) RaijuFx.ring(ps.last(), vc, R * (1.05F - quake * 0.9F), 0.08F * quake, 0F, 0.7F, 0.3F, 1F, quake * 0.7F);
        ps.popPose();
        for (int k = 0; k < 24; k++) {
            float a = -rot * 2 + k * Mth.TWO_PI / 24;
            float l = k % 3 == 0 ? 0.18F : 0.08F;
            Vec3 p0 = c.add(Mth.cos(a) * R * 1.04, 0, Mth.sin(a) * R * 1.04);
            Vec3 p1 = c.add(Mth.cos(a) * (R * 1.12 + l), 0, Mth.sin(a) * (R * 1.12 + l));
            line(ps, vc, cam, p0, p1, wd * 0.7F, col[0], col[1], col[2], al);
        }
        webExtras(ps, vc, cam, c, w, R, now, open, quake, pts, dark);
        // 振動の主へ、巣から冥蜘蛛の脚が伸びて貫く
        for (float[] k : w.counters) {
            float u = now - k[3];
            if (u < 0 || u > 8 || k[4] < 0.5F) continue;
            Vec3 target = new Vec3(k[0], k[1], k[2]);
            Vec3 flat = new Vec3(target.x - c.x, 0, target.z - c.z);
            if (flat.lengthSqr() < 1e-4) flat = new Vec3(1, 0, 0);
            Vec3 root = c.add(flat.normalize().scale(Math.min(R, flat.length() + 1.0)));
            float reach = ease(u / 1.5F);
            float fade = u < 3 ? 1F : 1F - (u - 3F) / 5F;
            Vec3 knee = root.lerp(target, 0.5).add(0, 1.0, 0);
            Vec3 tip = knee.lerp(target, reach);
            Vec3 k1 = root.lerp(knee, Math.min(1F, reach * 2F));
            if (dark) {
                line(ps, vc, cam, root, k1, 0.07F, 0.03F, 0F, 0.05F, 0.92F * fade * open);
                if (reach > 0.5F) line(ps, vc, cam, knee, tip, 0.05F, 0.03F, 0F, 0.05F, 0.92F * fade * open);
            } else {
                line(ps, vc, cam, root, k1, 0.018F, 0.7F, 0.3F, 1F, 0.6F * fade * open);
                if (reach > 0.5F) line(ps, vc, cam, knee, tip, 0.014F, 0.8F, 0.45F, 1F, 0.7F * fade * open);
                if (k[4] > 0.5F && u < 4) {
                    // 斬り落とした飛び道具: 糸がからむ小さな巣
                    for (int s = 0; s < 6; s++) {
                        float a = s * Mth.TWO_PI / 6;
                        line(ps, vc, cam, target, target.add(Mth.cos(a) * 0.4, Mth.sin(a) * 0.4, 0), 0.01F, 0.9F, 0.8F, 1F, 0.8F * fade);
                    }
                }
            }
        }
    }
}
