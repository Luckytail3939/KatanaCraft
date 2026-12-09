package luckytail.katanacraft.combat;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

/**
 * 奥義「神刻断ち」の筋書き（サーバーとクライアントで同じものを作る）。
 *
 *  0〜STOP      時が止まる（世界が白黒に、空に巨大な時計）
 *  CLONE_FIRST〜 分身が次々に現れ、止まった世界を斬り抜けていく。斬った跡は空間に「切れ目」として残る
 *  BURST〜       最後に分身が一斉に、四方から中心を斬り抜ける
 *  RISE〜        本体が刀を天へ掲げ、光の刀身が空を貫いて伸びる
 *  SLASH〜       超規模の刻断ち: 光の刀身が空から大地まで、目の前を斜めに断ち割る
 *  RIFT〜        断ち割った跡が裂け、空間に巨大な亀裂が開く
 *  RESUME        時が動き出す: 止まっていた間の斬撃がすべて一度に届き、すべてが亀裂へ吸い込まれる
 *  COLLAPSE〜    亀裂が閉じながら中心の一点へ縮む
 *  BOOM          一点が爆ぜる（大爆発）
 *  END           終わり（刀は折れる）
 */
public final class ShinkokuPlan {
    public static final int STOP = 30;
    /** 分身は雷のように一瞬で斬り抜ける（DASH tick）。毎 tick 1体ずつ */
    public static final int CLONE_FIRST = 32, CLONES = 24, CLONE_GAP = 1, DASH = 2;
    public static final int BURST = 62, BURST_N = 10;
    public static final int RISE = 76, SLASH = 106, SLASH_LEN = 8, RIFT = 114;
    public static final int RESUME = 128, COLLAPSE = 154, BOOM = 170, END = 236;
    /** 時を止める範囲・分身が斬り抜ける半径・亀裂の半分の長さ・爆発の半径 */
    public static final double RADIUS = 48, CLONE_R = 30, RIFT_HALF = 260, BLAST_R = 56;
    public static final int CUTS_PER = 3;

    public final Vec3 caster, center, fwd, side;
    public final float yaw;
    public final long seed;
    public final Vec3[] from = new Vec3[CLONES + BURST_N], to = new Vec3[CLONES + BURST_N];
    public final int[] startT = new int[CLONES + BURST_N];
    /** 空間に残る切れ目（分身ごとに CUTS_PER 本） */
    public final Vec3[] cutA = new Vec3[(CLONES + BURST_N) * CUTS_PER], cutB = new Vec3[(CLONES + BURST_N) * CUTS_PER];
    public final float[] cutT = new float[(CLONES + BURST_N) * CUTS_PER];
    /** 切れ目が文字（神・刻・断）の一画か */
    public final boolean[] cutKanji = new boolean[(CLONES + BURST_N) * CUTS_PER];

    /**
     * 空中に刻まれる「神」「刻」「断」の画（1文字を 0〜1 の枠で。x 右、y 下）。分身1体が1画を刻む
     */
    public static final float[][][] KANJI = {
            { // 神
                    {0.12F, 0.04F, 0.19F, 0.15F}, {0.02F, 0.25F, 0.32F, 0.25F}, {0.32F, 0.25F, 0.1F, 0.52F}, {0.2F, 0.4F, 0.2F, 0.98F},
                    {0.24F, 0.55F, 0.35F, 0.66F}, {0.45F, 0.22F, 0.45F, 0.76F}, {0.45F, 0.22F, 0.92F, 0.22F}, {0.92F, 0.22F, 0.92F, 0.76F},
                    {0.45F, 0.49F, 0.92F, 0.49F}, {0.45F, 0.76F, 0.92F, 0.76F}, {0.685F, 0.02F, 0.685F, 0.99F}},
            { // 刻
                    {0.32F, 0.02F, 0.37F, 0.12F}, {0.05F, 0.18F, 0.62F, 0.18F}, {0.38F, 0.18F, 0.12F, 0.45F}, {0.12F, 0.45F, 0.52F, 0.41F},
                    {0.52F, 0.33F, 0.08F, 0.95F}, {0.3F, 0.62F, 0.62F, 0.95F}, {0.47F, 0.55F, 0.2F, 0.76F}, {0.73F, 0.2F, 0.73F, 0.7F},
                    {0.91F, 0.04F, 0.91F, 0.95F}, {0.91F, 0.95F, 0.83F, 0.87F}},
            { // 断
                    {0.05F, 0.1F, 0.05F, 0.9F}, {0.05F, 0.9F, 0.48F, 0.9F}, {0.12F, 0.46F, 0.45F, 0.46F}, {0.28F, 0.15F, 0.28F, 0.8F},
                    {0.15F, 0.22F, 0.2F, 0.36F}, {0.42F, 0.22F, 0.36F, 0.36F}, {0.28F, 0.5F, 0.12F, 0.72F}, {0.28F, 0.5F, 0.45F, 0.7F},
                    {0.88F, 0.07F, 0.59F, 0.2F}, {0.59F, 0.2F, 0.57F, 0.6F}, {0.57F, 0.6F, 0.51F, 0.9F}, {0.58F, 0.45F, 0.96F, 0.45F},
                    {0.78F, 0.45F, 0.78F, 0.99F}}};

    /** 空中に文字を刻むか（今は刻まない） */
    public static final boolean KANJI_ON = false;

    /** 文字の大きさ・文字の間隔（ブロック） */
    public static final float KANJI_SIZE = 16F, KANJI_GAP = 4F;

    /** 文字 ci の (x, y) の空中の位置（本体から見て左から右へ、敵の上に立つ面） */
    public Vec3 kanjiPoint(int ci, float x, float y) {
        float total = 3 * KANJI_SIZE + 2 * KANJI_GAP;
        double sx = -total / 2 + ci * (KANJI_SIZE + KANJI_GAP) + x * KANJI_SIZE;
        double sy = 21 - y * KANJI_SIZE;
        return center.add(side.scale(sx)).add(0, sy, 0);
    }

    /** 文字 ci の中心 */
    public Vec3 kanjiCenter(int ci) {
        return kanjiPoint(ci, 0.5F, 0.5F);
    }
    /** 亀裂（目の前を斜めに断ち割る線。中心を通り、向きに垂直な面の中） */
    public final Vec3 riftA, riftB;

    public ShinkokuPlan(Vec3 caster, float yaw, Vec3 center, long seed) {
        this.caster = caster;
        this.yaw = yaw;
        this.center = center;
        this.seed = seed;
        float r = yaw * Mth.DEG_TO_RAD;
        fwd = new Vec3(-Mth.sin(r), 0, Mth.cos(r));
        side = new Vec3(-fwd.z, 0, fwd.x);
        Random rnd = new Random(seed);
        Vec3 c = center.add(0, 1.2, 0);
        for (int i = 0; i < CLONES + BURST_N; i++) {
            Vec3 d;
            if (i < CLONES) {
                double a = rnd.nextDouble() * Math.PI * 2, y = rnd.nextDouble() * 0.12;
                d = new Vec3(Math.cos(a), y, Math.sin(a)).normalize();
                startT[i] = CLONE_FIRST + i * CLONE_GAP;
            } else {
                double a = (i - CLONES) / (double) BURST_N * Math.PI * 2 + 0.2;
                d = new Vec3(Math.cos(a), 0.06, Math.sin(a)).normalize();
                startT[i] = BURST + (i - CLONES) % 2;
            }
            // 広い範囲をまんべんなく斬り抜ける（中心からずらした線）。一斉攻撃は中心を通る
            Vec3 off = i < CLONES ? new Vec3(rnd.nextGaussian() * 9, rnd.nextDouble() * 0.6, rnd.nextGaussian() * 9) : new Vec3(0, 0.3, 0);
            from[i] = c.add(d.scale(CLONE_R)).add(off);
            to[i] = c.subtract(d.scale(CLONE_R)).add(off);
            for (int k = 0; k < CUTS_PER; k++) {
                if (k == 0 && strokeOf(i) != null) {
                    // 1本目は文字の一画
                    int[] sk = strokeOf(i);
                    float[] st = KANJI[sk[0]][sk[1]];
                    int j = i * CUTS_PER;
                    cutA[j] = kanjiPoint(sk[0], st[0], st[1]);
                    cutB[j] = kanjiPoint(sk[0], st[2], st[3]);
                    cutT[j] = startT[i] + DASH * 0.5F;
                    cutKanji[j] = true;
                    rnd.nextDouble(); rnd.nextGaussian(); rnd.nextGaussian(); rnd.nextGaussian(); rnd.nextDouble();
                    continue;
                }
                double u = 0.3 + 0.2 * k + rnd.nextDouble() * 0.05;
                Vec3 mid = from[i].add(to[i].subtract(from[i]).scale(u));
                Vec3 dir = new Vec3(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()).normalize();
                double len = 3 + rnd.nextDouble() * 4;
                int j = i * CUTS_PER + k;
                cutA[j] = mid.add(dir.scale(len));
                cutB[j] = mid.subtract(dir.scale(len));
                cutT[j] = startT[i] + (float) (DASH * u);
            }
        }
        Vec3 up = new Vec3(0, 1, 0);
        riftA = center.add(side.scale(-RIFT_HALF)).add(up.scale(210));
        riftB = center.add(side.scale(RIFT_HALF)).add(up.scale(-14));
    }

    /** 分身 i が刻む画 {文字, 画}（無ければ null） */
    public static int[] strokeOf(int i) {
        if (!KANJI_ON) return null;
        int n = 0;
        for (int c = 0; c < KANJI.length; c++) {
            if (i < n + KANJI[c].length) return new int[] {c, i - n};
            n += KANJI[c].length;
        }
        return null;
    }

    public static int count() {
        return CLONES + BURST_N;
    }

    /** 分身 i の位置（いない時は null） */
    public Vec3 clonePos(int i, float t) {
        float s = startT[i];
        if (t < s - 1 || t > s + DASH + 3) return null;
        float u = Mth.clamp((t - s) / DASH, 0F, 1F);
        u = u * u * (3 - 2 * u);
        return from[i].add(to[i].subtract(from[i]).scale(u)).subtract(0, 1.2, 0);
    }

    public float cloneYaw(int i) {
        Vec3 d = to[i].subtract(from[i]);
        return (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
    }

    /** 亀裂の開き具合（片側の幅、ブロック） */
    public static float riftWidth(float t) {
        if (t < RIFT) return 0F;
        if (t < RESUME) { float u = (t - RIFT) / (RESUME - RIFT); return 46F * (1 - (1 - u) * (1 - u)); }
        if (t < COLLAPSE) return 46F + 6F * Mth.sin((t - RESUME) * 0.4F);
        if (t < BOOM) { float u = (t - COLLAPSE) / (BOOM - COLLAPSE); return 50F * (1 - u * u); }
        return 0F;
    }

    /** 亀裂の長さの割合（閉じる時に中心へ縮む） */
    public static float riftSpan(float t) {
        if (t < COLLAPSE) return 1F;
        float u = Mth.clamp((t - COLLAPSE) / (BOOM - 2 - COLLAPSE), 0F, 1F);
        return 1F - u * u;
    }

    /** 亀裂の中心（線の中点） */
    public Vec3 riftMid() {
        return riftA.add(riftB).scale(0.5);
    }

    /** 亀裂の線上の点（u = 0〜1）。閉じる時は中心へ寄る */
    public Vec3 riftPoint(double u, float t) {
        Vec3 mid = riftMid();
        Vec3 p = riftA.add(riftB.subtract(riftA).scale(u));
        return mid.add(p.subtract(mid).scale(riftSpan(t)));
    }

    /** 点から亀裂の線までのいちばん近い点 */
    public Vec3 nearestOnRift(Vec3 q, float t) {
        Vec3 a = riftPoint(0, t), b = riftPoint(1, t);
        Vec3 ab = b.subtract(a);
        double u = ab.lengthSqr() < 1e-6 ? 0 : Mth.clamp(q.subtract(a).dot(ab) / ab.lengthSqr(), 0, 1);
        return a.add(ab.scale(u));
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeDouble(caster.x); buf.writeDouble(caster.y); buf.writeDouble(caster.z);
        buf.writeFloat(yaw);
        buf.writeDouble(center.x); buf.writeDouble(center.y); buf.writeDouble(center.z);
        buf.writeLong(seed);
    }

    public static ShinkokuPlan read(FriendlyByteBuf buf) {
        Vec3 c = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        float y = buf.readFloat();
        Vec3 ce = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        return new ShinkokuPlan(c, y, ce, buf.readLong());
    }
}
