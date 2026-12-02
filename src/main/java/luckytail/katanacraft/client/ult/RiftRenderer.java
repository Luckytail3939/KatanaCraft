package luckytail.katanacraft.client.ult;

import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.combat.UltimateManager;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 空間の裂け目（高さ約50m）。
 *  - 本体: 上から下へ、斬った向きに沿って裂けていく。縁はギザギザで、ゆっくり呼吸するように揺れる
 *  - 中: 底の見えない闇。縁の内側から紫の光が漏れ、奥に星のような光がまたたく
 *  - 縁から枝分かれして広がるひび（ガラスが割れるように）
 *  - 裂け目の中を走る稲妻
 *  - 周りに浮かぶ、割れた空間の破片
 *  - 全体を包む紫の光のにじみ
 * 時が動き出すと、ひびが白く光って破片が飛び散り、裂け目が閉じる。
 *
 * 裂け目はいつもカメラの方を向く（縦軸だけ回る）。座標は「横 x・上 y・手前 z」の平面で作ってから世界に置く。
 */
public final class RiftRenderer {
    private RiftRenderer() {}

    public static final float HEIGHT = 50F;
    /** 敵の中心から見た、裂け目の下端（地面に少し埋まる） */
    private static final float BOTTOM = -6F;
    private static final float MAX_HALF = 3.8F;
    private static final int N = 128;

    private static final int PURPLE = 0x9B4DFF, VIOLET = 0xC9A2FF, WHITE = 0xFFFFFF, VOID = 0x04000A, PINK = 0xF0A0FF;

    // ------------------------------------------------------------------ 形（奥義ごとに一度だけ作る）

    private record Crack(int anchor, int side, List<float[]> pts, float delay, float width) {}
    private record Shard(float x, float y, float z, float vx, float vy, float size, float rot, float spin) {}

    private static final class Shape {
        final float[] cx = new float[N + 1];      // 中心線の横ずれ
        final float[] half = new float[N + 1];    // 半分の幅（開き切った時）
        final float[] jagL = new float[N + 1], jagR = new float[N + 1];
        final List<Crack> cracks = new ArrayList<>();
        final List<Shard> shards = new ArrayList<>();
        float[][] stars = new float[0][];
    }

    private static final Map<Long, Shape> SHAPES = new HashMap<>();

    private static long key(UltClient.ClientDomain d) {
        return d.start * 31 + d.casterId;
    }

    private static Shape shape(UltClient.ClientDomain d) {
        return SHAPES.computeIfAbsent(key(d), k -> build(new Random(k)));
    }

    public static void forget(UltClient.ClientDomain d) {
        SHAPES.remove(key(d));
    }

    private static Shape build(Random r) {
        Shape s = new Shape();
        // 中心線: 中点変位で稲妻のようにギザギザに
        displace(s.cx, 0, N, 3.2F, r);
        for (int i = 0; i <= N; i++) {
            float f = i / (float) N;
            float env = (float) Math.pow(Math.sin(Math.PI * f), 0.55);
            s.half[i] = MAX_HALF * env * (0.55F + 0.45F * r.nextFloat());
            s.jagL[i] = (r.nextFloat() - 0.5F) * 0.7F;
            s.jagR[i] = (r.nextFloat() - 0.5F) * 0.7F;
        }
        // 幅をならして、ところどころ大きく開く
        for (int k = 0; k < 2; k++)
            for (int i = 1; i < N; i++) s.half[i] = (s.half[i - 1] + s.half[i] * 2 + s.half[i + 1]) / 4F;

        // ひび
        for (int c = 0; c < 44; c++) {
            int anchor = 4 + r.nextInt(N - 8);
            int side = r.nextBoolean() ? 1 : -1;
            float ang = (float) Math.toRadians((r.nextFloat() - 0.5F) * 130F);
            List<float[]> pts = new ArrayList<>();
            float x = 0, y = 0;
            pts.add(new float[] {x, y});
            int segs = 4 + r.nextInt(5);
            for (int k = 0; k < segs; k++) {
                ang += (float) Math.toRadians((r.nextFloat() - 0.5F) * 70F);
                float len = 1.0F + r.nextFloat() * 2.6F;
                x += Math.cos(ang) * len;
                y += Math.sin(ang) * len;
                pts.add(new float[] {x, y});
            }
            s.cracks.add(new Crack(anchor, side, pts, r.nextFloat() * 8F, 0.04F + r.nextFloat() * 0.04F));
            // 枝
            if (r.nextFloat() < 0.5F && pts.size() > 3) {
                float[] from = pts.get(1 + r.nextInt(pts.size() - 2));
                List<float[]> br = new ArrayList<>();
                float bx = from[0], by = from[1];
                br.add(new float[] {bx, by});
                float bang = ang + (float) Math.toRadians((r.nextBoolean() ? 1 : -1) * (35 + r.nextFloat() * 40));
                for (int k = 0; k < 3; k++) {
                    bang += (float) Math.toRadians((r.nextFloat() - 0.5F) * 60F);
                    float len = 0.8F + r.nextFloat() * 1.8F;
                    bx += Math.cos(bang) * len;
                    by += Math.sin(bang) * len;
                    br.add(new float[] {bx, by});
                }
                s.cracks.add(new Crack(anchor, side, br, 3F + r.nextFloat() * 8F, 0.03F));
            }
        }
        // 破片
        for (int i = 0; i < 48; i++) {
            float side = r.nextBoolean() ? 1 : -1;
            float x = side * (1.5F + r.nextFloat() * 10F);
            float y = BOTTOM + 2 + r.nextFloat() * (HEIGHT - 4);
            float z = 0.3F + r.nextFloat() * 5F;
            s.shards.add(new Shard(x, y, z, side * (0.2F + r.nextFloat() * 0.5F), (r.nextFloat() - 0.3F) * 0.4F,
                    0.5F + r.nextFloat() * 1.8F, r.nextFloat() * 6.28F, (r.nextFloat() - 0.5F) * 0.08F));
        }
        // 闇の奥の星
        float[][] stars = new float[90][];
        for (int i = 0; i < stars.length; i++) stars[i] = new float[] {r.nextFloat(), (r.nextFloat() - 0.5F) * 1.4F, r.nextFloat() * 6.28F};
        s.stars = stars;
        return s;
    }

    private static void displace(float[] a, int lo, int hi, float amp, Random r) {
        if (hi - lo < 2) return;
        int mid = (lo + hi) / 2;
        a[mid] = (a[lo] + a[hi]) / 2F + (r.nextFloat() - 0.5F) * amp;
        displace(a, lo, mid, amp * 0.55F, r);
        displace(a, mid, hi, amp * 0.55F, r);
    }

    // ------------------------------------------------------------------ 時間

    private static float seg(float t, float a, float b) {
        return Mth.clamp((t - a) / (b - a), 0F, 1F);
    }

    private static float easeOut(float f) {
        return 1F - (1F - f) * (1F - f);
    }

    /** 点 i の開き具合（上から順に裂ける。時が動き出すと閉じる） */
    private static float openAt(UltClient.ClientDomain d, int i, float partial) {
        float t = d.time(partial), sr = d.sinceResume(partial);
        float fromTop = 1F - i / (float) N;
        float o = easeOut(seg(t - UltimateManager.HIT - fromTop * 8F, 0F, 6F));
        if (sr >= 0) o *= 1F - seg(sr, 1F, 6F);
        return o;
    }

    public static boolean active(UltClient.ClientDomain d, float partial) {
        float t = d.time(partial), sr = d.sinceResume(partial);
        return t >= UltimateManager.HIT && (sr < 0 || sr < 20);
    }

    // ------------------------------------------------------------------ 平面 → 世界

    private static Vec3 base, ax, ay, az;

    private static void frame(UltClient.ClientDomain d, Vec3 cam) {
        base = d.targetPos;
        Vec3 toCam = cam.subtract(base);
        Vec3 h = new Vec3(toCam.x, 0, toCam.z);
        az = h.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : h.normalize();
        ax = new Vec3(-az.z, 0, az.x);
        ay = new Vec3(0, 1, 0);
    }

    private static Vec3 w(float x, float y, float z) {
        return base.add(ax.scale(x)).add(ay.scale(y)).add(az.scale(z));
    }

    private static float yAt(int i) {
        return BOTTOM + HEIGHT * i / (float) N;
    }

    private static float breathe(int i, float t) {
        return 1F + 0.07F * Mth.sin(t * 0.35F + i * 0.31F);
    }

    private static float leftX(Shape s, int i, float open, float t) {
        return s.cx[i] - (s.half[i] * breathe(i, t) + s.jagL[i] * 0.4F) * open;
    }

    private static float rightX(Shape s, int i, float open, float t) {
        return s.cx[i] + (s.half[i] * breathe(i, t) + s.jagR[i] * 0.4F) * open;
    }

    private static void v(VertexConsumer vc, Matrix4f m, Vec3 p, int rgb, float a) {
        vc.vertex(m, (float) p.x, (float) p.y, (float) p.z)
                .color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, Mth.clamp((int) (a * 255), 0, 255)).endVertex();
    }

    // ------------------------------------------------------------------ 闇（普通の重ね方）

    public static void drawDark(VertexConsumer vc, Matrix4f m, UltClient.ClientDomain d, Vec3 cam, float partial) {
        if (!active(d, partial)) return;
        Shape s = shape(d);
        frame(d, cam);
        float t = d.time(partial);
        for (int i = 0; i < N; i++) {
            float o0 = openAt(d, i, partial), o1 = openAt(d, i + 1, partial);
            if (o0 < 0.01F && o1 < 0.01F) continue;
            float y0 = yAt(i), y1 = yAt(i + 1);
            v(vc, m, w(leftX(s, i, o0, t), y0, 0), VOID, 0.97F);
            v(vc, m, w(rightX(s, i, o0, t), y0, 0), VOID, 0.97F);
            v(vc, m, w(rightX(s, i + 1, o1, t), y1, 0), VOID, 0.97F);
            v(vc, m, w(leftX(s, i + 1, o1, t), y1, 0), VOID, 0.97F);
        }
        // 割れた空間の破片（中は闇）
        float sr = d.sinceResume(partial);
        for (Shard sh : s.shards) {
            float[] p = shardPos(d, sh, t, sr);
            if (p == null) continue;
            float a = p[4];
            Vec3[] tri = shardTri(sh, p, t, 1F);
            v(vc, m, tri[0], VOID, 0.92F * a); v(vc, m, tri[1], VOID, 0.92F * a);
            v(vc, m, tri[2], VOID, 0.92F * a); v(vc, m, tri[2], VOID, 0.92F * a);
        }
    }

    // ------------------------------------------------------------------ 光（加算）

    public static void drawGlow(VertexConsumer vc, Matrix4f m, UltClient.ClientDomain d, Vec3 cam, float partial) {
        if (!active(d, partial)) return;
        Shape s = shape(d);
        frame(d, cam);
        float t = d.time(partial), sr = d.sinceResume(partial);
        float since = t - UltimateManager.HIT;
        float flash = sr >= 0 ? Math.max(0F, 1F - sr / 8F) : 0F;              // 時が動き出す瞬間のひびの白光
        float opening = Math.max(0F, 1F - since / 8F);                          // 裂ける瞬間の強い光

        // 全体を包む光のにじみ
        float haloA = (0.10F + 0.05F * Mth.sin(t * 0.25F) + opening * 0.2F + flash * 0.3F) * openAt(d, N / 2, partial);
        float hy0 = BOTTOM - 1, hy1 = BOTTOM + HEIGHT + 1, hw = 18F, hym = (hy0 + hy1) / 2;
        Vec3 cTop = w(0, hy1, -0.05F), cMid = w(0, hym, -0.05F), cBot = w(0, hy0, -0.05F);
        for (int sideSign = -1; sideSign <= 1; sideSign += 2) {
            Vec3 oTop = w(sideSign * hw * 0.5F, hy1, -0.05F), oMid = w(sideSign * hw, hym, -0.05F), oBot = w(sideSign * hw * 0.5F, hy0, -0.05F);
            v(vc, m, cTop, PURPLE, 0F); v(vc, m, cMid, PURPLE, haloA); v(vc, m, oMid, PURPLE, 0F); v(vc, m, oTop, PURPLE, 0F);
            v(vc, m, cMid, PURPLE, haloA); v(vc, m, cBot, PURPLE, 0F); v(vc, m, oBot, PURPLE, 0F); v(vc, m, oMid, PURPLE, 0F);
        }

        // 縁: 外へにじむ光（3層）と、内側へ漏れる光
        for (int i = 0; i < N; i++) {
            float o0 = openAt(d, i, partial), o1 = openAt(d, i + 1, partial);
            if (o0 < 0.01F && o1 < 0.01F) continue;
            float y0 = yAt(i), y1 = yAt(i + 1);
            float a0 = Math.min(1F, o0 * 3F), a1 = Math.min(1F, o1 * 3F);
            float hot = 1F + opening * 1.5F + flash;
            for (int side = -1; side <= 1; side += 2) {
                float e0 = side < 0 ? leftX(s, i, o0, t) : rightX(s, i, o0, t);
                float e1 = side < 0 ? leftX(s, i + 1, o1, t) : rightX(s, i + 1, o1, t);
                float z = 0.02F;
                // 芯（白）
                edge(vc, m, e0, e1, y0, y1, z, side * 0.13F, WHITE, 0.95F * a0 * hot, 0.95F * a1 * hot, true);
                // にじみ（外側）
                edge(vc, m, e0, e1, y0, y1, z, side * 0.9F, VIOLET, 0.45F * a0 * hot, 0.45F * a1 * hot, false);
                edge(vc, m, e0, e1, y0, y1, z, side * 2.8F, PURPLE, 0.18F * a0 * hot, 0.18F * a1 * hot, false);
                // 内側へ漏れる光
                float in0 = (s.half[i] * o0) * 0.6F, in1 = (s.half[i + 1] * o1) * 0.6F;
                Vec3 p0 = w(e0, y0, z), p1 = w(e1, y1, z);
                Vec3 q0 = w(e0 - side * in0, y0, z), q1 = w(e1 - side * in1, y1, z);
                v(vc, m, p0, PINK, 0.45F * a0); v(vc, m, p1, PINK, 0.45F * a1); v(vc, m, q1, PURPLE, 0F); v(vc, m, q0, PURPLE, 0F);
            }
        }

        // すべてを吸い込む: 四方から裂け目へ流れ込む光の筋
        if (sr < 0 && since > 2) {
            Random r = new Random(key(d) * 7);
            float pull = Math.min(1F, (since - 2F) / 10F);
            for (int k = 0; k < 110; k++) {
                float y = BOTTOM + 1 + r.nextFloat() * (HEIGHT - 2);
                float phi = (r.nextFloat() - 0.5F) * 2.6F;          // 手前〜奥のどこから来るか
                float speed = 0.05F + r.nextFloat() * 0.06F;
                float ph = (t * speed + r.nextFloat()) % 1F;
                float dist = 32F * (1F - ph * ph);                 // 遠くからだんだん速く
                float len = 1.2F + ph * 7F;
                int sideSign = r.nextBoolean() ? 1 : -1;
                int i = Mth.clamp((int) ((y - BOTTOM) / HEIGHT * N), 0, N);
                float ex = sideSign < 0 ? leftX(s, i, openAt(d, i, partial), t) : rightX(s, i, openAt(d, i, partial), t);
                float dx = sideSign * Mth.cos(phi), dz = Mth.sin(phi);
                float bend = (r.nextFloat() - 0.5F) * 2F;
                Vec3 p0 = w(ex + dx * dist, y + bend * dist * 0.15F, dz * dist);
                Vec3 p1 = w(ex + dx * Math.max(0, dist - len), y + bend * Math.max(0, dist - len) * 0.15F, dz * Math.max(0, dist - len));
                float a = pull * ph * (0.5F + 0.5F * r.nextFloat());
                worldLine(vc, m, p0, p1, 0.08F + ph * 0.1F, r.nextInt(3) == 0 ? WHITE : VIOLET, a);
                worldLine(vc, m, p0, p1, 0.6F, PURPLE, a * 0.25F);
            }
        }

        // 闇の奥の星
        for (int k = 0; k < s.stars.length; k++) {
            float[] st = s.stars[k];
            int i = Math.min(N - 1, (int) (st[0] * N));
            float o = openAt(d, i, partial);
            if (o < 0.3F) continue;
            float x = s.cx[i] + st[1] * s.half[i] * o * 0.5F;
            float y = yAt(i);
            float tw = 0.5F + 0.5F * Mth.sin(t * 0.4F + st[2] * 3F);
            float r = 0.1F + 0.08F * tw;
            Vec3 c = w(x, y, 0.01F);
            v(vc, m, c.add(ay.scale(r)), WHITE, tw); v(vc, m, c.add(ax.scale(r)), WHITE, tw);
            v(vc, m, c.subtract(ay.scale(r)), WHITE, tw); v(vc, m, c.subtract(ax.scale(r)), WHITE, tw);
        }

        // ひび
        for (int k = 0; k < s.cracks.size(); k++) {
            Crack c = s.cracks.get(k);
            float grow = seg(since, 2F + c.delay(), 6F + c.delay());
            if (grow <= 0) continue;
            float o = openAt(d, c.anchor(), partial);
            if (o < 0.05F && flash <= 0) continue;
            float ex = c.side() < 0 ? leftX(s, c.anchor(), o, t) : rightX(s, c.anchor(), o, t);
            float ey = yAt(c.anchor());
            float flick = 0.75F + 0.25F * Mth.sin(t * 1.3F + k * 1.7F);
            float a = flick * (sr >= 0 ? (flash > 0 ? 1F + flash : Math.max(0F, 1F - sr / 10F)) : 1F);
            int segs = c.pts().size() - 1;
            float drawn = grow * segs;
            for (int j = 0; j < segs; j++) {
                if (j >= drawn) break;
                float part = Math.min(1F, drawn - j);
                float[] p0 = c.pts().get(j), p1 = c.pts().get(j + 1);
                float x0 = ex + c.side() * p0[0], y0 = ey + p0[1];
                float x1 = ex + c.side() * (p0[0] + (p1[0] - p0[0]) * part), y1 = ey + p0[1] + (p1[1] - p0[1]) * part;
                float taper = 1F - j / (float) segs * 0.7F;
                line(vc, m, x0, y0, x1, y1, 0.03F, c.width() * taper, flash > 0 ? WHITE : PINK, 0.9F * a);
                line(vc, m, x0, y0, x1, y1, 0.03F, c.width() * 5F * taper, PURPLE, 0.3F * a);
            }
        }

        // 裂け目の中を走る稲妻（2tickごとに形が変わる）
        if (sr < 0 && since > 4) {
            Random r = new Random(key(d) * 13 + (long) (t / 2));
            for (int k = 0; k < 8; k++) {
                int i = 6 + r.nextInt(N - 12);
                int j = Mth.clamp(i + r.nextInt(13) - 6, 1, N - 1);
                float oi = openAt(d, i, partial), oj = openAt(d, j, partial);
                float x0 = leftX(s, i, oi, t), y0 = yAt(i);
                float x1 = rightX(s, j, oj, t), y1 = yAt(j);
                float px = x0, py = y0;
                for (int q = 1; q <= 6; q++) {
                    float f = q / 6F;
                    float nx = x0 + (x1 - x0) * f + (q < 6 ? (r.nextFloat() - 0.5F) * 1.2F : 0);
                    float ny = y0 + (y1 - y0) * f + (q < 6 ? (r.nextFloat() - 0.5F) * 1.4F : 0);
                    line(vc, m, px, py, nx, ny, 0.015F, 0.07F, WHITE, 0.85F);
                    line(vc, m, px, py, nx, ny, 0.015F, 0.45F, VIOLET, 0.3F);
                    px = nx;
                    py = ny;
                }
            }
        }

        // 破片の縁
        for (Shard sh : s.shards) {
            float[] p = shardPos(d, sh, t, sr);
            if (p == null) continue;
            Vec3[] tri = shardTri(sh, p, t, 1F);
            float a = p[4] * (0.6F + flash);
            for (int e = 0; e < 3; e++) {
                Vec3 a0 = tri[e], a1 = tri[(e + 1) % 3];
                worldLine(vc, m, a0, a1, 0.07F, VIOLET, a);
            }
        }
    }

    /** 破片の今の位置 {x, y, z, 回転, 濃さ}。消えていれば null */
    private static float[] shardPos(UltClient.ClientDomain d, Shard sh, float t, float sr) {
        float since = t - UltimateManager.HIT;
        float appear = seg(since, 3F, 10F);
        if (appear <= 0) return null;
        float drift = since * 0.01F;
        float x = sh.x() + sh.vx() * drift, y = sh.y() + sh.vy() * drift, z = sh.z();
        float a = appear;
        if (sr >= 0) {
            // 時が動き出すと、一気に飛び散る
            float fly = sr * sr * 0.08F + sr * 0.4F;
            x += Math.signum(sh.x()) * fly;
            y += sh.vy() * fly;
            z += fly * 0.3F;
            a *= Math.max(0F, 1F - sr / 14F);
            if (a <= 0) return null;
        }
        return new float[] {x, y, z, sh.rot() + sh.spin() * since * (sr >= 0 ? 4 : 1), a};
    }

    private static Vec3[] shardTri(Shard sh, float[] p, float t, float scale) {
        float s = sh.size() * scale, r = p[3];
        Vec3[] out = new Vec3[3];
        float[] angs = {0F, 2.3F, 4.1F};
        float[] lens = {1F, 0.75F, 0.55F};
        for (int i = 0; i < 3; i++) {
            float a = r + angs[i];
            out[i] = w(p[0] + Mth.cos(a) * s * lens[i], p[1] + Mth.sin(a) * s * lens[i], p[2] + Mth.sin(a + 1.3F) * s * 0.3F);
        }
        return out;
    }

    /** 縁の帯（内側の点は濃く、外側の点は透明に） */
    private static void edge(VertexConsumer vc, Matrix4f m, float e0, float e1, float y0, float y1, float z, float off,
                             int rgb, float a0, float a1, boolean solid) {
        Vec3 p0 = w(e0, y0, z), p1 = w(e1, y1, z);
        Vec3 q0 = w(e0 + off, y0, z), q1 = w(e1 + off, y1, z);
        v(vc, m, p0, rgb, a0); v(vc, m, p1, rgb, a1);
        v(vc, m, q1, rgb, solid ? a1 : 0F); v(vc, m, q0, rgb, solid ? a0 : 0F);
    }

    /** 平面の上の線 */
    private static void line(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, float z, float width, int rgb, float a) {
        float dx = x1 - x0, dy = y1 - y0;
        float len = Mth.sqrt(dx * dx + dy * dy);
        if (len < 1e-4F) return;
        float nx = -dy / len * width / 2, ny = dx / len * width / 2;
        v(vc, m, w(x0 + nx, y0 + ny, z), rgb, a);
        v(vc, m, w(x1 + nx, y1 + ny, z), rgb, a);
        v(vc, m, w(x1 - nx, y1 - ny, z), rgb, a);
        v(vc, m, w(x0 - nx, y0 - ny, z), rgb, a);
    }

    /** 世界の中の線（カメラの方を向く） */
    private static void worldLine(VertexConsumer vc, Matrix4f m, Vec3 a, Vec3 b, float width, int rgb, float alpha) {
        Vec3 d = b.subtract(a);
        Vec3 n = d.cross(az);
        if (n.lengthSqr() < 1e-8) return;
        n = n.normalize().scale(width / 2);
        v(vc, m, a.add(n), rgb, alpha); v(vc, m, b.add(n), rgb, alpha);
        v(vc, m, b.subtract(n), rgb, alpha); v(vc, m, a.subtract(n), rgb, alpha);
    }

    /** 裂け目の縁の点（粒子を出す用）。i = 0〜N */
    public static Vec3 edgePoint(UltClient.ClientDomain d, Vec3 cam, int i, int side) {
        Shape s = shape(d);
        frame(d, cam);
        float t = ClientKatanaState.clientTicks - d.start;
        float o = openAt(d, i, 0F);
        return w(side < 0 ? leftX(s, i, o, t) : rightX(s, i, o, t), yAt(i), 0.05F);
    }

    public static int points() {
        return N;
    }

    public static float bottom() {
        return BOTTOM;
    }
}
