package luckytail.katanacraft.client.kusari;

import luckytail.katanacraft.combat.KusariPlan;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * 1 人分の鞭の動き。
 * 縮んでいる時は、手の中の刀そのまま。振って伸びている間は KusariPlan の軌道に乗り、
 * 振り終わると、勢いのまま流れながら（1 tick ごとの物理計算）、鍔元の刃から 1 枚ずつ引き寄せられて噛み合う。
 * 噛み合った刃は、手の中の刀の一部として固まり、残りはまだ鞭のまま揺れている。
 * 座標は「プレイヤーの足もとが原点・向きは世界のまま」。
 */
public final class KusariBody {
    /** 点: 0 = 鍔元、刃 i ごとに {鎖の中ほど, 刃の始まり, 刃の終わり} */
    private static final int N = 1 + KusariWhip.SEGS * 3;
    private static final float GRAVITY = 0.040F, DRAG = 0.90F, GROUND = 0.45F;
    /** プレイヤーの体の大きさ（PlayerRenderer の拡大率） */
    static final float SCALE = 0.9375F;

    /** 前の tick・今の tick の位置（それぞれ、その時の足もとから） */
    private Vector3f[] a = vecs(), b = vecs();
    private final Vector3f lastDelta = new Vector3f();
    private final boolean[] ground = new boolean[N];
    private boolean live;

    /** 今の形（描く時に使う） */
    public final KusariWhip shape = new KusariWhip();
    private final KusariWhip script = new KusariWhip(), locked = new KusariWhip();
    private final Vector3f[] spine = new Vector3f[KusariWhip.SEGS], old = new Vector3f[KusariWhip.SEGS];
    private float lastTime = -1;

    private static Vector3f[] vecs() {
        Vector3f[] v = new Vector3f[N];
        for (int i = 0; i < N; i++) v[i] = new Vector3f();
        return v;
    }

    /** 刃 i の長さ（縮んでいる時）と、伸びきった時の刃と刃の間 */
    private static final float[] BLADE = new float[KusariWhip.SEGS];
    private static final float GAP;
    static {
        float rest = 0;
        for (int i = 0; i < BLADE.length; i++) {
            float dy = KusariWhip.SEG[i][2] - KusariWhip.SEG[i][0], dz = KusariWhip.SEG[i][3] - KusariWhip.SEG[i][1];
            BLADE[i] = (float) Math.sqrt(dy * dy + dz * dz) / 16F * SCALE;
            rest += BLADE[i] * (1 + KusariWhip.GROW);
        }
        GAP = (KusariPlan.REACH - rest) / BLADE.length;
    }

    /** 点 i と i-1 の間の、今の長さ */
    private final float[] len = new float[N];

    private void lengths(float[] g) {
        for (int i = 0; i < BLADE.length; i++) {
            len[3 * i + 1] = len[3 * i + 2] = Math.max(0.002F, GAP * g[i] / 2);
            len[3 * i + 3] = BLADE[i] * KusariWhip.grow(g[i]);
        }
    }

    /** 軌道の通りにする割合 */
    private static float follow(@Nullable KusariPlan.Clip clip, float t) {
        return clip == null ? 0F : clip.weight(t);
    }

    /** 噛み合う手前から、刀の中での向き・位置へ引き込む割合 */
    private static float hold(float g) {
        return 1 - smooth(g / 0.45F);
    }

    private static void nodes(KusariWhip w, int i, Vector3f out) {
        if (i == 0) out.set(w.chain[0][0]);
        else {
            int s = (i - 1) / 3;
            switch ((i - 1) % 3) {
                case 0 -> out.set(w.chain[s][KusariWhip.SUB / 2]);
                case 1 -> out.set(w.start[s]);
                default -> out.set(w.end[s]);
            }
        }
    }

    private static Vector3f port(Matrix4f hand) {
        return hand.transformPosition(new Vector3f(KusariWhip.CX / 16F, KusariWhip.SEG[0][0] / 16F, KusariWhip.SEG[0][1] / 16F));
    }

    private static final float[] NONE = new float[KusariWhip.SEGS];

    /** 縮んだ刀の形（手の行列のまま） */
    static void rest(KusariWhip w, Matrix4f hand) {
        w.path(null, 0F, NONE, hand, 0F, null);
        Vector3f back = hand.transformDirection(new Vector3f(0, 0, 1)).normalize();
        for (int i = 0; i < KusariWhip.SEGS; i++) {
            Vector3f y = new Vector3f(w.end[i]).sub(w.start[i]).normalize();
            w.spine[i].set(perp(back, y));
        }
    }

    private static float smooth(float x) {
        x = Math.max(0F, Math.min(1F, x));
        return x * x * (3 - 2 * x);
    }

    /**
     * 1 tick 進める。
     * @param clip  今の振り（無ければ null）
     * @param t     振りの時刻
     * @param g     刃ごとの伸び具合（KusariPlan.gap）
     * @param hand  手の行列（刀モデルの座標 → 足もとの座標）
     * @param delta 足もとがこの tick に動いた量
     */
    public void tick(@Nullable KusariPlan.Clip clip, float t, float[] g, Matrix4f hand, float yaw, Vector3f delta, KusariWhip.Floor floor) {
        Vector3f base = port(hand);
        lengths(g);
        script.path(clip, t, g, hand, yaw, floor);
        if (!live || delta.lengthSquared() > 36F) {
            for (int i = 0; i < N; i++) {
                nodes(script, i, b[i]);
                a[i].set(b[i]);
            }
            lastDelta.zero();
            live = true;
        }
        Vector3f[] n = a;   // 使い回す
        Vector3f v = new Vector3f();
        for (int i = 0; i < N; i++) {
            float ox = a[i].x, oy = a[i].y, oz = a[i].z;
            v.set(b[i].x - ox, b[i].y - oy, b[i].z - oz).add(lastDelta);
            float drag = DRAG * (ground[i] ? GROUND : 1F);
            v.mul(drag, DRAG, drag);
            if (v.lengthSquared() > 6.25F) v.normalize(2.5F);
            if (ground[i] && v.y > 0) v.y = 0;      // 地面に押し上げられた分は、はね返らない
            v.y -= GRAVITY;
            n[i] = new Vector3f(b[i]).sub(delta).add(v);
        }
        float w = follow(clip, t);
        if (w < 1F) solve(n, base, g, hand, floor);
        mix(n, script, w);
        a = b;
        b = n;
        lastDelta.set(delta);
    }

    private static void mix(Vector3f[] n, KusariWhip w, float k) {
        Vector3f q = new Vector3f();
        for (int i = 0; i < N; i++) {
            nodes(w, i, q);
            n[i].lerp(q, k);
        }
    }

    /** 長さを保ち、地面にめり込ませない */
    private void solve(Vector3f[] n, Vector3f base, float[] g, Matrix4f hand, KusariWhip.Floor floor) {
        Vector3f d = new Vector3f();
        java.util.Arrays.fill(ground, false);
        for (int it = 0; it < 10; it++) {
            n[0].set(base);
            for (int i = 1; i < N; i++) {
                d.set(n[i]).sub(n[i - 1]);
                float l = d.length();
                if (l < 1.0E-5F) {
                    d.set(0.01F, -1F, 0);
                    l = 1F;
                }
                float k = (l - len[i]) / l;
                if (i == 1) n[i].fma(-k, d);
                else {
                    n[i - 1].fma(0.5F * k, d);
                    n[i].fma(-0.5F * k, d);
                }
            }
            // 鎖は急には折れ曲がらない（折りたたまれて、ぎざぎざにならないように）
            for (int gap = 2; gap <= 4; gap++) {
                for (int i = gap; i < N; i++) {
                    float want = 0;
                    for (int k = 0; k < gap; k++) want += len[i - k];
                    want *= 1F - 0.045F * gap;
                    d.set(n[i]).sub(n[i - gap]);
                    float l = d.length();
                    if (l >= want || l < 1.0E-4F) continue;
                    float k = 0.5F * (want - l) / l;
                    if (i > gap) n[i - gap].fma(-k, d);
                    n[i].fma(i > gap ? k : 2 * k, d);
                }
            }
            if (it % 3 == 0 || it == 9) lift(n, floor);
        }
        // 縮むほど、鎖が強く張って、刀の延長の方へまっすぐ引かれていく
        float tight = 1F;
        for (float q : g) tight -= q / g.length;
        tight = 0.03F + 0.34F * tight;
        // 最後に、手元から順に長さをぴったり合わせる
        n[0].set(base);
        Vector3f before = new Vector3f(), rest = new Vector3f();
        for (int i = 1; i < N; i++) {
            d.set(n[i]).sub(n[i - 1]);
            if (d.lengthSquared() < 1.0E-8F) d.set(0, -1, 0);
            d.normalize();
            if (i > 1) {
                float cos = d.dot(before);
                if (cos < 0.6F) d.fma(0.6F - cos + 0.2F, before).normalize();     // 曲がりすぎを戻す
            }
            int seg = (i - 1) / 3;
            float h = Math.max(tight, hold(g[seg]));
            // 噛み合った刃は、刀の中での向きのまま
            float[] q = KusariWhip.SEG[seg];
            hand.transformDirection(rest.set(0, q[2] - q[0], q[3] - q[1])).normalize();
            d.lerp(rest, h);
            if (d.lengthSquared() < 1.0E-4F) d.set(rest);
            d.normalize();
            before.set(d);
            n[i].set(n[i - 1]).fma(len[i], d);
        }
        lift(n, floor);
    }

    private void lift(Vector3f[] n, KusariWhip.Floor floor) {
        for (int i = 1; i < N; i++) {
            float y = floor.at(n[i].x, n[i].y, n[i].z);
            if (y == y && y > n[i].y) {
                n[i].y = y;
                ground[i] = true;
            }
        }
    }

    /** 描く時の形を shape に作る（partial: tick の間の割合、now: 通しの時刻） */
    public void pose(@Nullable KusariPlan.Clip clip, float t, float[] g, Matrix4f hand, float yaw, float partial, float now, KusariWhip.Floor floor) {
        Vector3f base = port(hand);
        script.path(clip, t, g, hand, yaw, floor);
        Vector3f[] n = new Vector3f[N];
        Vector3f fix = null;
        float s = 0;
        for (int i = 0; i < N; i++) {
            n[i] = live ? new Vector3f(a[i]).lerp(b[i], partial) : new Vector3f(base);
            if (i == 0) fix = new Vector3f(base).sub(n[0]);
            s += len[i];
            n[i].fma(Math.max(0F, 1F - s / 1.6F), fix);     // 手元は、今の手の位置にぴったり
        }
        mix(n, script, live ? follow(clip, t) : 1F);
        // 噛み合った刃は、今の手の中の刀とぴったり同じ位置に。引き寄せられている刃は、そこへ吸いこまれる
        rest(locked, hand);
        Vector3f q = new Vector3f();
        for (int i = 0; i < N; i++) {
            float h = i == 0 ? 1F : hold(g[(i - 1) / 3]);
            if (h <= 0) continue;
            nodes(locked, i, q);
            n[i].lerp(q, h);
        }
        shape.scale = script.scale;
        System.arraycopy(script.grow, 0, shape.grow, 0, KusariWhip.SEGS);
        for (int i = 0; i < KusariWhip.SEGS; i++) {
            Vector3f p0 = n[3 * i], m = n[3 * i + 1], p1 = n[3 * i + 2];
            shape.start[i].set(p1);
            shape.end[i].set(n[3 * i + 3]);
            // 鎖: 3 点を通るなめらかな曲線
            Vector3f c = new Vector3f(m).mul(2F).fma(-0.5F, p0).fma(-0.5F, p1);
            for (int k = 0; k <= KusariWhip.SUB; k++) {
                float u = k / (float) KusariWhip.SUB, v = 1 - u;
                shape.chain[i][k].set(p0).mul(v * v).fma(2 * u * v, c).fma(u * u, p1);
            }
        }
        spines(hand, g, now);
    }

    /** 峰の向き: 動いている刃は、刃先を進む方へ。止まっている刃は、手前の刃からねじれずに続く */
    private void spines(Matrix4f hand, float[] g, float now) {
        float dt = lastTime < 0 ? 1F : Math.max(0F, Math.min(3F, now - lastTime));
        boolean first = lastTime < 0;
        lastTime = now;
        Vector3f back = hand.transformDirection(new Vector3f(0, 0, 1)).normalize();
        Vector3f carry = new Vector3f(back);
        for (int i = 0; i < KusariWhip.SEGS; i++) {
            float e = g[i];
            Vector3f y = new Vector3f(shape.end[i]).sub(shape.start[i]);
            if (y.lengthSquared() < 1.0E-8F) y.set(0, 1, 0);
            y.normalize();
            Vector3f u = perp(carry, y);
            Vector3f mid = new Vector3f(shape.start[i]).add(shape.end[i]).mul(0.5F);
            if (old[i] == null) old[i] = new Vector3f(mid);
            Vector3f v = new Vector3f(mid).sub(old[i]);
            if (dt > 0.02F) {
                v.div(dt);
                old[i].lerp(mid, Math.min(1F, dt * 2.2F));   // 少し前の位置
                v.mul(1.4F);
            }
            v.fma(-v.dot(y), y);
            Vector3f x = new Vector3f(y).cross(u);
            float k = smooth(e * 1.5F) * smooth((v.length() - 0.05F) / 0.35F), ang = (float) Math.atan2(-v.dot(x), -v.dot(u)) * k;
            Vector3f want = new Vector3f(u).mul((float) Math.cos(ang)).fma((float) Math.sin(ang), x);
            if (spine[i] == null || first || e < 0.02F) spine[i] = new Vector3f(want);
            else {
                // 急にひるがえらないように、少しずつ
                Vector3f p = perp(spine[i], y), px = new Vector3f(y).cross(p);
                float a2 = (float) Math.atan2(want.dot(px), want.dot(p)) * (1 - (float) Math.exp(-dt * (0.5F + 1.4F * k + 3F * (1 - smooth(e / 0.3F)))));
                spine[i] = p.mul((float) Math.cos(a2)).fma((float) Math.sin(a2), px).normalize();
            }
            shape.spine[i].set(spine[i]);
            carry.set(spine[i]);
        }
    }

    private static Vector3f perp(Vector3f v, Vector3f y) {
        Vector3f u = new Vector3f(v).fma(-v.dot(y), y);
        if (u.lengthSquared() < 1.0E-4F) {
            u.set(Math.abs(y.y) < 0.9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0));
            u.fma(-u.dot(y), y);
        }
        return u.normalize();
    }
}
