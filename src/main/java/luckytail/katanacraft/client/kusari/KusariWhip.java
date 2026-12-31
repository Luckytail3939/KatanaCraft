package luckytail.katanacraft.client.kusari;

import luckytail.katanacraft.combat.KusariPlan;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * 鎖蛇の刃 9 枚と鎖の形。
 * 座標は「プレイヤーの足もとが原点・向きは世界のまま」（ブロック）。手の行列 hand は、刀モデルの座標（px/16）→ この座標。
 * path は、振りの時間割（KusariPlan）の通りの形: 縮んでいる時は刀そのまま、伸びると遅れてついてくる鞭。
 * 垂れたり引きずられたりする動きと、その混ぜ合わせは KusariBody。
 * 寸法の表は tools/kusari/convert.py が出す。
 */
public final class KusariWhip {
    public static final int SEGS = 9, SUB = 8;

    /** 刃ごとの {始まり y,z, 終わり y,z, 毒の溝（鋼と刃の境）の始まり y,z, 終わり y,z}（px） */
    static final float[][] SEG = {
            {11.079F, 8.402F, 12.325F, 8.340F, 11.385F, 8.223F, 12.314F, 8.201F},
            {12.325F, 8.340F, 14.501F, 8.270F, 12.544F, 8.112F, 14.489F, 8.118F},
            {14.501F, 8.270F, 16.681F, 8.255F, 14.720F, 8.036F, 16.670F, 8.105F},
            {16.681F, 8.255F, 18.865F, 8.303F, 16.901F, 8.031F, 18.855F, 8.163F},
            {18.865F, 8.303F, 21.055F, 8.423F, 19.087F, 8.097F, 21.045F, 8.292F},
            {21.055F, 8.423F, 23.250F, 8.622F, 21.277F, 8.234F, 23.240F, 8.492F},
            {23.250F, 8.622F, 25.451F, 8.908F, 23.473F, 8.442F, 25.440F, 8.763F},
            {25.451F, 8.908F, 27.659F, 9.291F, 25.674F, 8.720F, 27.645F, 9.104F},
            {27.659F, 9.291F, 29.736F, 9.744F, 27.874F, 8.988F, 29.070F, 9.323F}};
    /** 掛け金の軸 {y, z}（px）。i 番目は刃 i の切っ先側に付き、牙が刃 i+1 をつかむ */
    static final float[][] LATCH = {{12.391F, 8.996F}, {14.563F, 8.915F}, {16.740F, 8.903F}, {18.923F, 8.962F},
            {21.112F, 9.092F}, {23.306F, 9.293F}, {25.506F, 9.564F}, {27.709F, 9.915F}};
    static final float CX = 8.25F;

    /** その場所の床の高さ（めり込んでいなければ NaN）。座標は上と同じ */
    public interface Floor {
        float at(float x, float y, float z);
    }

    /** 刃の始まりと終わり・峰の向き */
    public final Vector3f[] start = vecs(SEGS), end = vecs(SEGS), spine = vecs(SEGS);
    /** 刃 i の手前の鎖（[i][0] = 前の刃の終わり、[i][SUB] = 刃 i の始まり） */
    public final Vector3f[][] chain = new Vector3f[SEGS][];
    /** 手の行列の拡大率 */
    public float scale = 1F;
    /** 伸びると刃が大きくなる（5m に伸びても、刃がはっきり見えるように） */
    public static final float GROW = 1.0F;
    /** 刃ごとの大きさ */
    public final float[] grow = new float[SEGS];

    /** 伸び具合 g（KusariPlan.gap）の刃の大きさ */
    static float grow(float g) {
        return 1 + GROW * smooth(g);
    }

    public KusariWhip() {
        for (int i = 0; i < SEGS; i++) chain[i] = vecs(SUB + 1);
    }

    private static Vector3f[] vecs(int n) {
        Vector3f[] v = new Vector3f[n];
        for (int i = 0; i < n; i++) v[i] = new Vector3f();
        return v;
    }

    private static float smooth(float x) {
        x = Math.max(0F, Math.min(1F, x));
        return x * x * (3 - 2 * x);
    }

    private static Vector3f rest(Matrix4f hand, float y, float z) {
        return hand.transformPosition(new Vector3f(CX / 16F, y / 16F, z / 16F));
    }

    /**
     * 時間割の通りの形を求める（刃の始まりと終わり・鎖）。峰の向きは KusariBody が決める。
     * @param g 刃ごとの、手前の鎖の伸び具合（0 = 噛み合っている、1 = 伸びきっている）
     */
    public void path(@Nullable KusariPlan.Clip c, float t, float[] g, Matrix4f hand, float yaw, @Nullable Floor floor) {
        scale = hand.transformDirection(new Vector3f(0, 1, 0)).length();
        float full = 0;
        Vector3f[] a = new Vector3f[SEGS], b = new Vector3f[SEGS];
        for (int i = 0; i < SEGS; i++) {
            a[i] = rest(hand, SEG[i][0], SEG[i][1]);
            b[i] = rest(hand, SEG[i][2], SEG[i][3]);
            full += a[i].distance(b[i]) * (1 + GROW);
        }
        float gap = Math.max(0F, KusariPlan.REACH - full) / SEGS;
        Vector3f p = new Vector3f(a[0]), d = new Vector3f(), r = new Vector3f();
        float s = 0;
        for (int i = 0; i < SEGS; i++) {
            float e = g[i], len = a[i].distance(b[i]) * (grow[i] = grow(e));
            r.set(b[i]).sub(a[i]).normalize();
            chain[i][0].set(p);
            for (int k = 1; k <= SUB; k++) {
                float ds = gap * e / SUB;
                if (ds > 0) {
                    heading(c, t, s + ds / 2, e, yaw, r, d);
                    p.fma(ds, d);
                    s += ds;
                    lift(p, floor, e);
                }
                chain[i][k].set(p);
            }
            heading(c, t, s + len / 2, e, yaw, r, d);
            start[i].set(p);
            p.fma(len, d);
            s += len;
            lift(p, floor, e);
            end[i].set(p);
        }
    }

    private static void lift(Vector3f p, Floor floor, float e) {
        if (floor == null || e < 0.3F) return;
        float y = floor.at(p.x, p.y, p.z);
        if (y == y && y > p.y) p.y = y;
    }

    /** 鍔元から s ブロック先の向き。手元は刀の向き、先は鞭（遅れてついてくる・蛇のようにうねる） */
    private static void heading(@Nullable KusariPlan.Clip c, float t, float s, float e, float yaw, Vector3f rest, Vector3f out) {
        if (c == null || e <= 0) {
            out.set(rest);
            return;
        }
        float w = smooth(e / 0.6F) * smooth(s / 0.55F);
        float u = s / KusariPlan.REACH;
        float wave = 0.13F * u * e * (float) Math.sin(s * 2.3 - t * 0.85);
        KusariPlan.dir(c, t - c.lag * u * smooth(e * 1.5F), s, yaw + wave, out);
        out.mul(w).add(rest.x * (1 - w), rest.y * (1 - w), rest.z * (1 - w));
        if (out.lengthSquared() < 1.0E-5F) out.set(rest);
        out.normalize();
    }

    /** 刃 i の行列: 刀モデルの座標（px/16）→ 足もとの座標 */
    public Matrix4f seg(int i) {
        Vector3f y = new Vector3f(end[i]).sub(start[i]).normalize(), z = spine[i], x = new Vector3f(y).cross(z);
        float ay = SEG[i][0] / 16F, az = SEG[i][1] / 16F, dy = SEG[i][2] / 16F - ay, dz = SEG[i][3] / 16F - az;
        float n = (float) Math.sqrt(dy * dy + dz * dz);
        dy /= n;
        dz /= n;
        Matrix4f to = new Matrix4f(x.x, x.y, x.z, 0, y.x, y.y, y.z, 0, z.x, z.y, z.z, 0, start[i].x, start[i].y, start[i].z, 1);
        // 刀の中での刃の向き（列 = x・刃の向き・峰）の転置
        Matrix4f from = new Matrix4f(1, 0, 0, 0, 0, dy, -dz, 0, 0, dz, dy, 0, 0, 0, 0, 1);
        return to.scale(scale * grow[i]).mul(from).translate(-CX / 16F, -ay, -az);
    }

    /** 掛け金 i の行列（open: 0 = 閉じている、1 = 跳ね上がっている） */
    public Matrix4f latch(int i, Matrix4f seg, float open) {
        float y = LATCH[i][0] / 16F, z = LATCH[i][1] / 16F;
        return new Matrix4f(seg).translate(0, y, z).rotateX(open * 1.75F).translate(0, -y, -z);
    }
}
