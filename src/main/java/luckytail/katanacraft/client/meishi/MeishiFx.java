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
        /** 脚の数（ふつう 8、奥義「黄泉還り」の強化中は 12） */
        final int count;
        final Vec3[] strikeAt;
        final float[] strikeTime;
        Legs(long start, int dur, int count) {
            this.start = start;
            this.dur = dur;
            this.count = count;
            this.strikeAt = new Vec3[count];
            this.strikeTime = new float[count];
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
        /** 反撃の間、体を向けておく方向と、その始まり */
        float faceYaw;
        long faceAt = -100;
        boolean second;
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
                boolean emp = p.f1 > 0.5F;
                LEGS.put(p.casterId, new Legs(now, p.a, emp ? luckytail.katanacraft.combat.MeishiTechs.GETSURIN_LEGS_EMPOWERED : 8));
                if (emp) YomigaeriClient.getsurinMovie(p);
                if (level != null && level.getEntity(p.casterId) instanceof Player pl) {
                    luckytail.katanacraft.client.ClientDrawState.forceDraw(pl, 0, p.a + 2);
                    luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl, "getsurin_cast", emp ? "getsurin_cast" : "raikyo_flurry", 2);
                }
            }
            case S2CMeishiPacket.MOTION -> {
                if (level != null && level.getEntity(p.casterId) instanceof Player pl)
                    luckytail.katanacraft.client.KatanaAnimationHooks.playThirdPerson(pl, p.a == S2CMeishiPacket.MOTION_YOMIYAIBA ? "yomiyaiba" : "yomigumo_cast", 2);
            }
            case S2CMeishiPacket.GETSURIN_SLASH -> {
                float t = now + (mc.getFrameTime());
                // 刃の手を振り抜く瞬間に、月の輪が現れる
                MOONS.add(new Moon(new Vec3(p.x, p.y, p.z), p.f1, p.f2, t + 1.8F, (long) (p.x * 131 + p.z * 71 + p.y * 17 + now)));
                Legs l = LEGS.get(p.casterId);
                if (l != null && p.a >= 0 && p.a < l.count) {
                    l.strikeAt[p.a] = new Vec3(p.x, p.y, p.z);
                    l.strikeTime[p.a] = t;
                }
            }
            case S2CMeishiPacket.KUMOJIN_OPEN -> {
                WEBS.put(p.casterId, new Web(now, now + p.a));
                // 左手を地に突いて巣を張る
                if (level != null && level.getEntity(p.casterId) instanceof Player pl)
                    luckytail.katanacraft.client.KatanaAnimationHooks.playThirdPerson(pl, "kumojin_cast", 2);
            }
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
            luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl, p.a == 1 ? "kumojin_cut" : w != null && w.second ? "kumojin_counter_b" : "kumojin_counter",
                    p.a == 1 ? "light_1" : "raikyo_flurry", 1);
            if (w != null) {
                w.lastMotion = t;
                if (p.a != 1) w.second = !w.second; // 2種類の連撃を交互に
            }
        }
        Vec3 flat = new Vec3(at.x - pl.getX(), 0, at.z - pl.getZ());
        if (flat.lengthSqr() > 1e-4) {
            float yaw = (float) (Mth.atan2(-flat.x, flat.z) * Mth.RAD_TO_DEG);
            pl.yBodyRot = yaw;
            pl.yBodyRotO = yaw;
            if (w != null) {
                w.faceYaw = yaw;
                w.faceAt = ClientKatanaState.clientTicks;
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        LEGS.clear();
        MOONS.clear();
        WEBS.clear();
        THREADS.clear();
    }

    /** 反撃の太刀を振り終わるまで、体を相手へ向けておき、そこから顔の向きへ戻す（そのままだと、すぐ正面へ引き戻されてしまう） */
    private static final int FACE_HOLD = 12, FACE_BACK = 6;

    private static void holdFacing(Player pl, Web w, long now) {
        long t = now - w.faceAt;
        if (t < 0 || t > FACE_HOLD + FACE_BACK) return;
        float back = Mth.clamp((t - FACE_HOLD) / (float) FACE_BACK, 0F, 1F);
        float prev = Mth.clamp((t - 1 - FACE_HOLD) / (float) FACE_BACK, 0F, 1F);
        pl.yBodyRotO = Mth.rotLerp(prev, w.faceYaw, pl.yHeadRotO);
        pl.yBodyRot = pl.yBodyRotO + Mth.wrapDegrees(Mth.rotLerp(back, w.faceYaw, pl.yHeadRot) - pl.yBodyRotO);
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
            Entity c = mc.level.getEntity(e.getKey());
            if (c instanceof Player pl) holdFacing(pl, e.getValue(), now);
            if (now > e.getValue().end || e.getValue().hiddenAt >= 0) continue;
            if (c == null) continue;
            if (now % 6 == 0) {       // 魂の粒は、ときどき一つだけ
                double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * MeishiTechs.KUMOJIN_R;
                mc.level.addParticle(ParticleTypes.SOUL, c.getX() + Math.cos(a) * d, c.getY() + 0.1,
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

        if (!WEBS.isEmpty()) {
            VertexConsumer floor = buf.getBuffer(FxTypes.GROUND);
            for (Map.Entry<Integer, Web> e : WEBS.entrySet()) {
                Entity c = mc.level.getEntity(e.getKey());
                if (c != null) webFloor(ps, floor, cam, c.getPosition(partial), e.getValue(), now);
            }
            buf.endBatch(FxTypes.GROUND);
        }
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
        int half = l.count / 2;
        int side = i < half ? -1 : 1;
        int k = i % half;
        float step = 4F / half;   // 8本の時 1
        // 背中の肩甲骨のあたりから、左右に半分ずつ
        Vec3 back = new Vec3(side * (0.12 + k * 0.03 * step), 1.45 - k * 0.12 * step, -0.22);
        if (p instanceof net.minecraft.client.player.AbstractClientPlayer pl) back = luckytail.katanacraft.client.ClipPose.upper(pl, back); // 体の傾き・ひねりについていく
        Vec3 root = pos.add(0, back.y, 0).add(fwd.scale(back.z)).add(right.scale(back.x));
        // 構え: 上と外へ大きく開き、刃は天を向いて少し前へ反る
        float ang = (20F + k * 38F * step) * Mth.DEG_TO_RAD;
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
        for (int i = 0; i < l.count; i++) {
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

    /** 巣の開き具合 0〜1（張る・消える・身を隠している間は閉じる） */
    private static float opened(Web w, float now) {
        float open = ease((now - w.start) / 8F) * Mth.clamp((w.end + 8 - now) / 8F, 0F, 1F);
        if (w.hiddenAt >= 0) open *= 1F - ease((now - w.hiddenAt) / 6F);
        else if (w.shownAt >= 0) open *= ease((now - w.shownAt) / 8F);
        return open;
    }

    /** SilkWeb の受け取り口。at = 巣の真ん中（カメラから） */
    public static SilkWeb.Out silk(PoseStack ps, VertexConsumer vc, Vec3 at) {
        Matrix4f m = ps.last().pose();
        return (x, y, z, r, g, b, a) -> vc.vertex(m, (float) (at.x + x), (float) (at.y + y), (float) (at.z + z)).color(r, g, b, a).endVertex();
    }

    /** 足もとの巣: 薄い紫の糸と、透ける膜。1 秒ごとに淡い波が外へ伝わり、反撃した瞬間だけ震えて明るくなる */
    private static void webFloor(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 center, Web w, float now) {
        float open = opened(w, now);
        if (open <= 0.01F) return;
        float quake = 0F;
        for (float[] k : w.counters) {
            float u = now - k[3];
            if (u >= 0 && u < 6) quake = Math.max(quake, 1F - u / 6F);
        }
        float R = (float) MeishiTechs.KUMOJIN_R * open, t = now - w.start;
        SilkWeb.Out out = silk(ps, vc, center.add(0, 0.06, 0).subtract(cam));
        SilkWeb.draw(R, now * 0.003, 16, 8, 11, (now % 24F) / 24F * 1.2F, 0.45, quake, now, open, false, out);
        if (quake > 0) SilkWeb.ripple(R * (1.1 - 0.9 * quake), 0.9, 0.38 * quake * open, out);
        if (t < 12) SilkWeb.ripple(R * 1.15 * ease(t / 12F), 1.2, 0.45 * (1 - t / 12F), out);
    }

    private static void web(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 center, Web w, float now, boolean dark) {
        float open = opened(w, now);
        if (open <= 0.01F) return;
        float R = (float) MeishiTechs.KUMOJIN_R * open;
        Vec3 c = center.add(0, 0.06, 0);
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
