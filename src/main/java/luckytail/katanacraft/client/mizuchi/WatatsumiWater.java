package luckytail.katanacraft.client.mizuchi;

import luckytail.katanacraft.combat.KusariPlan;
import org.joml.Vector3f;

import java.util.Random;

import static luckytail.katanacraft.combat.WatatsumiPlan.*;

/**
 * 神格「鎖蛇・海神穿ち」の水。すべて小さな立方体（水のピクセル）でできていて、どの粒も時刻だけで位置が決まる。
 *  HELIX  天へ伸びた鎖に巻きつく二重螺旋（DNA のように、二本の帯と、それをつなぐ横木）
 *  ARM    右腕に巻きつく螺旋
 *  CROWN  回転が上がると、鎖の先から空へ広がる渦
 *  STORM  放った渦。六本の帯がねじれながら回り、水が前へ流れる。輪が何重にも走る
 *  SNAKE  絡みあって先を行く、水の蛇の首 3 つ
 *  LIFTED 溜めの間、まわりの地面から空へ昇っていく水滴（逆さの雨）
 *  BOLT   渦の芯を走る稲妻
 *  BURST  果てで弾ける水
 *  SHARD  最後に砕けて、ゆっくり舞う刀の破片と、一緒に落ちる水滴
 *  RAIN   爆発の後に降る雨
 * 計算は、撃った者の足もとを原点とした (右 r, 上 u, 前 f)。頂点を出す時に世界の座標に直す。
 */
public final class WatatsumiWater {
    private static final double TAU = Math.PI * 2;
    /** 伸びた鎖の、水が巻きつく長さと、螺旋 1 回転の長さ */
    private static final double CHAIN = 5.0, PITCH = 1.55;
    private static final int HELIX = 1240, RUNG = 160, CROWN = 1700, ARMS = 330, STORM = 5600, SPRAY = 1500, RINGS = 11, RING = 104, BURST = 1700, PILLAR = 2900, JETS = 1400, TIDE = 1600, LIFTED = 1500, BOLTS = 7, SHARD = 34, DRIP = 120, RAIN = 1300;
    private static final int ALL = STORM + SPRAY;

    private final double ox, oy, oz, sn, cs, up;
    private final KusariPlan.Clip clip;
    private final float[] r1 = new float[ALL], r2 = new float[ALL], r3 = new float[ALL], r4 = new float[ALL];

    /** @param yaw 向き（ラジアン。マイクラの yRot） @param up 狙う向きの上下（ラジアン、上が正） */
    public WatatsumiWater(long seed, double x, double y, double z, float yaw, float up) {
        ox = x;
        oy = y;
        oz = z;
        sn = Math.sin(yaw);
        cs = Math.cos(yaw);
        this.up = up;
        clip = KusariPlan.divine((float) Math.toDegrees(up));
        Random r = new Random(seed);
        for (int i = 0; i < ALL; i++) {
            r1[i] = r.nextFloat();
            r2[i] = r.nextFloat();
            r3[i] = r.nextFloat();
            r4[i] = r.nextFloat();
        }
    }

    public KusariPlan.Clip clip() {
        return clip;
    }

    // ------------------------------------------------------------------ 時刻

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static double smooth(double v) {
        v = clamp(v);
        return v * v * (3 - 2 * v);
    }

    /** 螺旋の回る速さ（ラジアン / tick）の、最高速に対する割合 */
    public static double power(double t) {
        return Math.pow(smooth((t - SPIN + 6) / (MAX - SPIN + 6)), 1.4) * (1 - smooth((t - FADE) / 20));
    }

    /** 螺旋の角度（速さを足し合わせた表） */
    private static final double[] ROT = new double[(END + 40) * 4];
    static {
        for (int i = 1; i < ROT.length; i++) ROT[i] = ROT[i - 1] + 0.25 * (0.07 + 0.98 * power(i * 0.25));
    }

    private static double rot(double t) {
        double x = Math.max(0, Math.min(ROT.length - 1.001, t * 4));
        int i = (int) x;
        return ROT[i] + (ROT[i + 1] - ROT[i]) * (x - i);
    }

    // ------------------------------------------------------------------ 腕と鎖の形（この時刻の分を、描く前に 1 回だけ作る）

    private static final int LINKS = 24;
    /** 右肩・右肘・手首・鍔もと・刀身の向き */
    private final double[] arm = new double[15];
    /** 鎖の点と、その向き・横の軸 2 つ */
    private final double[][] link = new double[LINKS + 1][3], ld = new double[LINKS + 1][3], le = new double[LINKS + 1][3], lg = new double[LINKS + 1][3];
    private double long_;

    private void pose(double t) {
        float[] T = WatatsumiShape.TIME;
        int k = 0;
        while (k < T.length - 2 && t > T[k + 1]) k++;
        double x = clamp((t - T[k]) / (T[k + 1] - T[k]));
        for (int i = 0; i < 15; i++) arm[i] = WatatsumiShape.ARM[k][i] * (1 - x) + WatatsumiShape.ARM[k + 1][i] * x;
        double ext = 0;
        for (int i = 0; i < KusariPlan.PARTS; i++) ext += KusariPlan.gap(clip, i, (float) t) / KusariPlan.PARTS;
        long_ = 1.55 + (CHAIN - 1.55) * ext;
        Vector3f d = new Vector3f();
        double px = arm[9], py = arm[10], pz = arm[11], ds = long_ / LINKS;
        for (int i = 0; i <= LINKS; i++) {
            double s = i * ds, w = smooth(ext / 0.6) * smooth(s / 0.55);
            KusariPlan.dir(clip, (float) (t - clip.lag * s / KusariPlan.REACH), (float) s, 0F, d);
            double a = -d.x * w + arm[12] * (1 - w), b = d.y * w + arm[13] * (1 - w), c = d.z * w + arm[14] * (1 - w), n = 1 / Math.sqrt(a * a + b * b + c * c);
            set(ld[i], a * n, b * n, c * n);
            set(link[i], px, py, pz);
            px += ld[i][0] * ds;
            py += ld[i][1] * ds;
            pz += ld[i][2] * ds;
            // 横の軸: 右の向きから作る（振り下ろしは前後の面の中なので、ねじれない）
            double q = ld[i][0], ex = 1 - q * q, ey = -q * ld[i][1], ez = -q * ld[i][2], m = 1 / Math.sqrt(ex * ex + ey * ey + ez * ez);
            set(le[i], ex * m, ey * m, ez * m);
            cross(ld[i], le[i], lg[i]);
        }
    }

    private static void set(double[] o, double a, double b, double c) {
        o[0] = a;
        o[1] = b;
        o[2] = c;
    }

    private static void cross(double[] a, double[] b, double[] o) {
        set(o, a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]);
    }

    private static void unit(double[] v) {
        double n = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (n < 1e-9) set(v, 0, 1, 0);
        else set(v, v[0] / n, v[1] / n, v[2] / n);
    }

    // ------------------------------------------------------------------ 立方体 1 個

    private MizuchiBody.Out out;
    private double eyeR, eyeU, eyeF;
    private final double[] c0 = new double[3], c1 = new double[3], c2 = new double[3], c3 = new double[3];

    /**
     * c0 = 真ん中、c1・c2・c3 = 立方体の三つの向き（長さ 1）、h1〜h3 = 半分の大きさ。
     * foam: 0 = 澄んだ水、1 = 白いしぶき。glow: 0〜1 = 光り方、2 = 眼
     */
    private void cube(int id, double h1, double h2, double h3, double foam, double glow) {
        if (h2 < 0.004) return;
        float lx = 0.15F + 0.7F * r1[id % ALL], ly = 0.15F + 0.7F * r2[id % ALL], lz = 0.15F + 0.7F * r3[id % ALL];
        for (int q = 0; q < 6; q++) {
            int[] d = MizuchiBody.DIR[q];
            double na = c1[0] * d[0] + c2[0] * d[1] + c3[0] * d[2], nb = c1[1] * d[0] + c2[1] * d[1] + c3[1] * d[2], nc = c1[2] * d[0] + c2[2] * d[1] + c3[2] * d[2];
            double h = d[0] != 0 ? h1 : d[1] != 0 ? h2 : h3;
            // こちらを向いていない面は省く
            if (na * (c0[0] + na * h - eyeR) + nb * (c0[1] + nb * h - eyeU) + nc * (c0[2] + nc * h - eyeF) >= 0) continue;
            float nx = (float) (-cs * na - sn * nc), nz = (float) (-sn * na + cs * nc);
            for (int v = 0; v < 4; v++) {
                int[] e = MizuchiBody.FACE[q][v];
                double p0 = e[0] * h1, p1 = e[1] * h2, p2 = e[2] * h3;
                double a = c0[0] + c1[0] * p0 + c2[0] * p1 + c3[0] * p2, b = c0[1] + c1[1] * p0 + c2[1] * p1 + c3[1] * p2, c = c0[2] + c1[2] * p0 + c2[2] * p1 + c3[2] * p2;
                out.v(ox - cs * a - sn * c, oy + b, oz - sn * a + cs * c, nx, (float) nb, nz, lx, ly, lz, MizuchiBody.UV[v][0], MizuchiBody.UV[v][1], (float) clamp(foam), (float) glow);
            }
        }
    }

    /** 足もとからの場所 → 世界の座標 */
    public double[] world(double r, double u, double f) {
        return new double[] {ox - cs * r - sn * f, oy + u, oz - sn * r + cs * f};
    }

    /** 渦の芯の、世界の座標（ぶれも含む） */
    public double[] axisAt(double s, double t) {
        double[] a = new double[3];
        axis(s, up, t, a);
        return world(a[0], a[1], a[2]);
    }

    /** 鎖の先の、世界の座標 */
    public double[] tip(double t) {
        pose(t);
        return world(link[LINKS][0], link[LINKS][1], link[LINKS][2]);
    }

    /** この時刻の水を、すべて出す。(ex, ey, ez) = カメラ（世界） */
    public void build(double t, double ex, double ey, double ez, MizuchiBody.Out o) {
        out = o;
        double dx = ex - ox, dz = ez - oz;
        eyeR = -cs * dx - sn * dz;
        eyeU = ey - oy;
        eyeF = -sn * dx + cs * dz;
        if (t < GATHER - 2 || t > END + 16) return;
        now = t;
        if (t >= BREAK) shards(t);
        if (t > END) return;
        pose(t);
        helix(t);
        arms(t);
        if (t > SPIN && t < FIRE + 6) crown(t);
        if (t < FIRE + 9) lifted(t);
        if (t > 109 && t < FIRE) gather(t);
        if (t >= FIRE) {
            storm(t);
            rings(t);
            bolts(t);
            for (int k = 0; k < SNAKES; k++) snake(t, k);
        }
        if (t >= ARRIVE - 1) burst(t);
    }

    // ------------------------------------------------------------------ 鎖の二重螺旋

    /** 鎖に沿った場所 h（ブロック）・角度 a・離れ r → c0。c1 = 鎖の向き、c2 = 外向き、c3 = 回る向き */
    private void onChain(double h, double a, double r) {
        double x = h / long_ * LINKS, over = 0;
        if (x > LINKS) {
            over = h - long_;
            x = LINKS;
        }
        if (x < 0) {
            over = h;
            x = 0;
        }
        int i = Math.min(LINKS - 1, (int) x);
        double q = x - i, c = Math.cos(a), n = Math.sin(a);
        for (int k = 0; k < 3; k++) {
            double d = ld[i][k] + (ld[i + 1][k] - ld[i][k]) * q, e = le[i][k] + (le[i + 1][k] - le[i][k]) * q, g = lg[i][k] + (lg[i + 1][k] - lg[i][k]) * q;
            c1[k] = d;
            c2[k] = e * c + g * n;
            c3[k] = -e * n + g * c;
            c0[k] = link[i][k] + (link[i + 1][k] - link[i][k]) * q + d * over + c2[k] * r;
        }
    }

    /** 粒の長い向きを、回る向き（c3）から鎖の向き（c1）へ k だけ傾ける */
    private void slant(double k) {
        double n = 1 / Math.sqrt(1 + k * k);
        for (int i = 0; i < 3; i++) {
            double a = c3[i], b = c1[i];
            c3[i] = (a + b * k) * n;
            c1[i] = (b - a * k) * n;
        }
    }

    private void helix(double t) {
        double p = power(t), rot = rot(t), gone = smooth((t - FADE - 2) / 16), turn = TAU / PITCH;
        for (int i = 0; i < HELIX + RUNG; i++) {
            boolean rung = i >= HELIX;
            double u = rung ? ((i - HELIX) / 8 + 0.5) / (RUNG / 8.0) : (i / 2 + r1[i]) / (HELIX / 2.0), h = 0.10 + u * (long_ - 0.05);
            double r = 0.36 + 0.10 * u + p * (0.10 + 0.34 * u * u), a = h * turn + rot + i % 2 * Math.PI;
            // 下から上へ、順に巻きついていく
            double take = 11 + 6 * r3[i], from = GATHER + (rung ? 9 : 0) + u * 22 + 7 * r2[i] - 4, q = (t - from) / take;
            if (q <= 0) continue;
            double size = 1, foam = 0.18 * r4[i] + 0.35 * p * r4[i], glow;
            if (rung) {     // 二本の帯をつなぐ横木
                int k = (i - HELIX) % 8;
                a = h * turn + rot + (k < 4 ? 0 : Math.PI);
                r *= (k % 4 + 0.5) / 4;
                size = 0.62 * (1 - p);
                glow = 0.55;
            } else {
                int lane = i / 2 % 5;       // 帯の幅
                h += (lane - 2) * 0.052;
                r += (r4[i] - 0.5) * (0.05 + 0.22 * p * p);
                a += (r2[i] - 0.5) * 0.12;
                glow = lane == 2 ? 0.62 + 0.38 * p : 0.10 + 0.22 * p;
            }
            if (q < 1) {    // 集まる途中: まわりの地面や空気から、渦を巻いて
                double e = smooth(Math.pow(q, 1.25)), fh = -1.7 + 5.5 * r4[i] * r4[i], fr = 2.6 + 4.2 * r1[i];
                h = fh + (h - fh) * e;
                r = fr * (1 - e) + r * e;
                a += (1 - e) * (2.6 + 1.6 * r3[i]);
                size *= Math.min(1, q * 6) * (0.8 + 0.2 * e);
                glow = 0.25 + 0.5 * e;
                foam = 0.5;
            } else if ((q - 1) * take < 5) glow = Math.max(glow, 1 - (q - 1) * take / 5);
            if (t > MAX && t < FIRE + 8) {      // 光が、手もとから鎖の先へ駆け上がる
                double run = 1 - Math.abs(u - (t - MAX - 1) / (LIGHT - MAX - 1.5)) * 5;
                if (run > 0) {
                    glow = Math.max(glow, Math.min(1, 0.4 + run));
                    foam = Math.max(foam, run * 0.8);
                }
            }
            if (gone > 0) {     // ほどけて落ちる
                r += gone * (0.5 + 1.2 * r3[i]);
                size *= 1 - gone;
            }
            onChain(h, a, r);
            c0[1] -= gone * gone * 1.5;
            slant(0.60 / Math.max(0.4, r * turn));
            cube(i, 0.036 * size, 0.034 * size, (0.050 + 0.10 * p) * size, foam, glow);
        }
    }

    /** 右腕の螺旋: 手から肩へ巻き上がる */
    private void arms(double t) {
        double p = power(t), rot = rot(t) * 0.7, gone = smooth((t - FADE + 2) / 14);
        if (t < ARM || gone >= 1) return;
        double[] seg = new double[3];
        double full = 0;
        for (int k = 0; k < 3; k++) {
            int a = 9 - 3 * k, b = 6 - 3 * k;       // 鍔もと → 手首 → 肘 → 肩
            seg[k] = Math.sqrt(sq(arm[a] - arm[b]) + sq(arm[a + 1] - arm[b + 1]) + sq(arm[a + 2] - arm[b + 2]));
            full += seg[k];
        }
        for (int i = 0; i < ARMS; i++) {
            double u = (i / 2 + r1[i]) / (ARMS / 2.0), q = (t - ARM - u * 18 - 3 * r2[i]) / (8 + 4 * r3[i]);
            if (q <= 0) continue;
            double s = u * full, g = s;
            int k = 0;
            while (k < 2 && g > seg[k]) g -= seg[k++];
            int a = 9 - 3 * k, b = 6 - 3 * k;
            double x = g / seg[k];
            for (int j = 0; j < 3; j++) {
                c0[j] = arm[a + j] + (arm[b + j] - arm[a + j]) * x;
                c1[j] = arm[b + j] - arm[a + j];
            }
            unit(c1);
            set(c2, 1 - c1[0] * c1[0] + 1e-4, -c1[0] * c1[1], -c1[0] * c1[2]);
            unit(c2);
            cross(c1, c2, c3);
            double e = q < 1 ? smooth(q) : 1, r = 0.205 + 0.035 * p + 0.02 * (r4[i] - 0.5) + (1 - e) * (0.7 + 1.3 * r4[i]) + gone * 0.5;
            double an = i % 2 * Math.PI + s * TAU / 0.42 - rot + (1 - e) * 2.4, c = Math.cos(an), n = Math.sin(an);
            for (int j = 0; j < 3; j++) {
                double v = c2[j] * c + c3[j] * n, w = -c2[j] * n + c3[j] * c;
                c2[j] = v;
                c3[j] = w;
                c0[j] += v * r + c1[j] * (i / 2 % 3 - 1) * 0.034;
            }
            c0[1] -= gone * gone * 0.8;
            double size = Math.min(1, q * 5) * (1 - gone);
            cube(i, 0.022 * size, 0.020 * size, (0.034 + 0.035 * p) * size, 0.15 + 0.25 * r2[i], i / 2 % 3 == 1 ? 0.75 : 0.18 + 0.2 * p);
        }
    }

    private static double sq(double v) {
        return v * v;
    }

    /** 回転が上がると、鎖の先から空へ広がる渦（四本の帯）。振り下ろすと、鎖に引かれて前へ飛ぶ */
    private void crown(double t) {
        double p = power(t), show = smooth((t - SPIN - 4) / 24) * (1 - smooth((t - FIRE + 1) / 7)), rot = rot(t);
        if (show <= 0.01) return;
        for (int i = 0; i < CROWN; i++) {
            double u = (r1[i] + t * 0.020) % 1, in = 1 - 0.90 * smooth((t - MAX + 1) / 6.5);     // 前へ倒す間に、大渦が鎖の先へ縮んでいく
            double h = long_ * (0.30 + 0.70 * u) + 24 * u * u * p * in, r = 0.30 + 0.25 * in + 0.35 * u * in + 12.5 * u * u * p * in, big = 1 + 6.5 * u * u * p * (0.25 + 0.75 * in);
            double a = i % 4 * Math.PI / 2 + u * 11 + rot * (0.62 - 0.22 * u) + (r2[i] - 0.5) * 0.95;
            onChain(h, a, r + (r3[i] - 0.5) * 0.25 * big);
            slant(0.25);
            double size = show * Math.min(1, 7 * Math.min(u, 1 - u)) * (0.6 + 0.6 * r4[i]) * big;
            cube(i + 700, 0.045 * size, 0.040 * size, (0.10 + 0.16 * p) * size, 0.45 + 0.4 * r2[i], 0.20 + 0.45 * (1 - u) * r3[i]);
        }
    }

    /** 逆さの雨: まわりの地面から水滴が浮き上がり、昇りながら空の渦へ吸われる。放つと吹き飛ぶ */
    private void lifted(double t) {
        double x = t, show = smooth((x - GATHER - 4) / 34), blow = t < FIRE - 1 ? 0 : t - FIRE + 1;
        if (show <= 0.01) return;
        for (int i = 0; i < LIFTED; i++) {
            if (r3[i + 900] > show) continue;
            double life = 46 - 22 * show * r4[i], u = (r1[i] + x / life) % 1, rise = Math.pow(u, 1.7);
            double R0 = 3.2 + 40 * Math.sqrt(r2[i]), R = R0 * (1 - 0.72 * rise * rise), a = r3[i] * TAU + 2.2 * rise * rise + 0.25 * u;
            double y = 0.05 + 34 * rise;
            if (blow > 0) {
                R += blow * (1.6 + 2.2 * r4[i]);
                y -= 0.03 * blow * blow;
            }
            crest(a, R, 0, y, 0, 0);
            double size = Math.min(1, 10 * u) * Math.min(1, 6 * (1 - u)) * (0.7 + 0.8 * r4[i]) * (1 + R0 * 0.018) * (1 - smooth(blow / 9));
            // 昇るほど速くなり、細長く伸びる
            cube(i, 0.030 * size, (0.045 + 0.20 * u) * size, 0.030 * size, 0.30 + 0.4 * r2[i], 0.25 + 0.55 * r1[i] * (0.4 + 0.6 * u));
        }
    }

    /** 鎖の先の光の強さ（0〜1）: 前へ倒す間に灯り、倒し終わった瞬間にピカッと弾けて、渦を放つ */
    public static double flash(double t) {
        double glow = 0.34 * Math.pow(clamp((t - MAX - 1) / (LIGHT - MAX - 1)), 2.0);
        if (t < LIGHT - 0.5) return glow;
        double pop = smooth((t - LIGHT + 0.5) / 0.9), fade = t < FIRE + 0.5 ? 1 : Math.exp(-(t - FIRE - 0.5) / 5.5);
        return Math.max(glow * fade, pop * fade);
    }

    /** 鎖の先へ、まわりから吸いこまれていく光の筋 */
    private void gather(double t) {
        double x = link[LINKS][0], y = link[LINKS][1], z = link[LINKS][2];
        for (int i = 0; i < 110; i++) {
            double q = (t - 109 - 6.5 * r1[i]) / 3.4;
            if (q <= 0 || q >= 1) continue;
            double h = 2 * r2[i] - 1, a = r3[i] * TAU, w = Math.sqrt(1 - h * h), d = (1.2 + 4.2 * r4[i]) * (1 - q * q);
            set(c2, w * Math.cos(a), h, w * Math.sin(a));
            set(c0, x + c2[0] * d, y + c2[1] * d, z + c2[2] * d);
            splashAxes();
            double e = Math.min(1, q * 4) * (0.5 + 0.5 * r1[i + 200]);
            cube(i, 0.018 * e, (0.10 + 0.32 * q) * e, 0.018 * e, 1, 2);
        }
    }

    // ------------------------------------------------------------------ 放った渦

    /** 今描いている時刻 */
    private double now;
    private final double[] at = new double[3], ahead = new double[3], fw = new double[3], ea = new double[3], eb = new double[3];

    /** 渦の芯の長さ s での、位置 at・向き fw・横の軸 ea（右寄り）・eb（上寄り） */
    private void core(double s) {
        axis(s, up, now, at);
        axis(s + 0.4, up, now, ahead);
        set(fw, ahead[0] - at[0], ahead[1] - at[1], ahead[2] - at[2]);
        unit(fw);
        set(ea, 1 - fw[0] * fw[0], -fw[0] * fw[1], -fw[0] * fw[2]);
        unit(ea);
        cross(ea, fw, eb);
        // eb は上向き
        if (eb[1] < 0) set(eb, -eb[0], -eb[1], -eb[2]);
    }

    /** 芯のまわり、角度 a・離れ r → c0。c1 = 前、c2 = 外、c3 = 回る向き */
    private void around(double a, double r) {
        double c = Math.cos(a), n = Math.sin(a);
        for (int k = 0; k < 3; k++) {
            c1[k] = fw[k];
            c2[k] = ea[k] * c + eb[k] * n;
            c3[k] = -ea[k] * n + eb[k] * c;
            c0[k] = at[k] + c2[k] * r;
        }
    }

    /** 渦の回る角度（1 tick に 0.40 ラジアン。目で追える速さ） */
    private static double whirl(double t) {
        double u = t - FIRE, f = Math.max(0, t - FADE);
        return 0.40 * (u - f) + 0.40 * 16 * (1 - Math.exp(-f / 16));
    }

    private static final int BANDS = 5;
    /** 首は、渦の先のこれだけ前を行く */
    private static final double LEAD = 19;
    private static final double TWIST = 0.115;

    /** 渦の先の長さ（首の少し後ろ） */
    private static double tail(double t) {
        double f = front(t);
        return f - LEAD * smooth(f / 42);
    }

    private void storm(double t) {
        double head = Math.min(LENGTH, tail(t)), rot = whirl(t), flow = (t - FIRE) * 0.0125, fade = t - FADE;
        for (int i = 0; i < ALL; i++) {
            boolean spray = i >= STORM;
            double u = (r1[i] + flow * (0.8 + 0.4 * r4[i])) % 1, s = u * head;
            // ほどける: 手もとの方から順に
            double g = fade > 0 ? clamp((fade - s * 0.038 - 4 * r2[i]) / 16) : 0;
            if (g >= 1) continue;
            core(s);
            double R = radius(s), near = clamp((s - head + 28) / 28), a, r;
            if (spray) {
                a = i % 3 * TAU / 3 + (r2[i] - 0.5) * 1.3 - s * 0.075 + rot * 0.55;       // 外へなびく、薄い三本の腕
                r = R * (1.12 + 0.95 * r3[i] * r3[i]);
            } else {
                boolean loose = i % 10 >= 8;
                a = (loose ? r2[i] * TAU : i % BANDS * TAU / BANDS + (r2[i] - 0.5) * 0.50) - s * TWIST + rot * (loose ? 0.8 : 1);
                r = R * (loose ? 0.72 + 0.42 * r3[i] : 0.90 + 0.20 * r3[i]) * (1 + 0.22 * near);
            }
            r += g * (2 + 9 * r4[i]);
            around(a + g * 0.8, r);
            c0[1] -= 9 * g * g;
            slant(spray ? 0.2 : 0.30);
            double size = (0.05 + 0.38 * smooth(s / 46)) * (0.50 + 0.85 * r4[i] * r4[i]) * (spray ? 0.55 : 1) * Math.min(1, 14 * Math.min(u, 1 - u)) * (1 - g);
            double edge = i % 10 >= 8 || spray ? 0 : 1 - Math.abs(r2[i] - 0.5) * 2;       // 帯の真ん中ほど明るい
            cube(i, size, size * 0.8, size * (2.2 + 1.3 * r3[i]), spray ? 0.9 : 0.25 + 0.55 * r3[i] * r3[i], spray ? 0.12 : 0.10 + 0.62 * edge * edge);
        }
    }

    /** 渦を走る光る輪（前へ流れる。逆向きに回る） */
    private void rings(double t) {
        double head = Math.min(LENGTH, tail(t)), k = smooth((t - FIRE) / 6) * (1 - smooth((t - FADE) / 12));
        if (k <= 0.01) return;
        for (int m = 0; m < RINGS; m++) {
            double u = ((double) m / RINGS + (t - FIRE) * 0.021) % 1, s = u * head, R = radius(s) * 1.16, e = k * Math.min(1, 8 * Math.min(u, 1 - u));
            core(s);
            for (int i = 0; i < RING; i++) {
                double a = i * TAU / RING - (t - FIRE) * 0.22, w = 0.5 + 0.5 * Math.sin(a * 5 + m);
                around(a, R * (1 + 0.03 * w));
                double h = R * TAU / RING * 0.36 * e;
                cube(i + m * RING, h * (0.35 + 0.5 * w), h * 0.5, h, 0.25, 0.75 + 0.25 * w);
            }
        }
        // 放った瞬間、手もとから広がる輪と、足もとから地面を走る波
        double b = t - FIRE;
        if (b < 22) for (int m = 0; m < 4; m++) {
            double q = b - m * 2.5, e = 1 - q / 14;
            if (q <= 0 || e <= 0) continue;
            core(0.4 + m * 2.2 + q * 0.25);
            double R = 0.4 + (4 + 4.5 * m) * (1 - Math.pow(0.80, q));
            for (int i = 0; i < RING; i++) {
                around(i * TAU / RING + m, R * (0.95 + 0.1 * r1[i]));
                double h = e * (0.10 + 0.05 * m);
                cube(i, h * 0.6, h, h * 1.4 * (0.6 + 0.8 * r2[i]), 0.8, 0.8 * e);
            }
        }
        if (b < 20) for (int i = 0; i < 420; i++) {
            double q = b - 3 * r1[i], e = 1 - q / 17;
            if (q <= 0 || e <= 0) continue;
            double a = r2[i] * TAU, R = 0.8 + WAVE * (1 - Math.pow(0.84, q)) * (1 - 0.18 * r1[i]);
            crest(a, R, 0, 0.15 + (0.3 + 1.7 * r3[i]) * Math.sin(Math.PI * Math.min(1, q / 17)), 0, 0);
            double h = e * (0.10 + 0.16 * r4[i]);
            cube(i, h, h, h * 1.8, 0.3 + 0.7 * r3[i], 0.7 * e * (1 - r3[i]));
        }
    }

    /** 水平に広がる波の上の点: 角度 a・離れ R・高さ y（真ん中は右 cr・上 cu・前 cf） */
    private void crest(double a, double R, double cr, double y, double cu, double cf) {
        double c = Math.cos(a), n = Math.sin(a);
        set(c0, cr + c * R, cu + y, cf + n * R);
        set(c1, c, 0, n);
        set(c2, 0, 1, 0);
        set(c3, -n, 0, c);
    }

    /** 番号から決まる乱数 0〜1 */
    private static double hash(int a, int b, int c) {
        int h = a * 374761393 + b * 668265263 + c * 2147483629;
        h = (h ^ h >>> 13) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    /** 渦の芯を走る稲妻: 折れ線が数 tick だけ光り、枝が渦の外まで飛び出す */
    private void bolts(double t) {
        double head = Math.min(LENGTH, tail(t));
        if (head < 22 || t > FADE + 8) return;
        for (int n = 0; n < BOLTS; n++) {
            double x = t / 5.0 + n * 0.37;
            int id = (int) Math.floor(x);
            double age = (x - id) * 5;
            if (hash(id, n, 1) < 0.30 || age > 3.6 || hash(id, n, 40 + (int) (age * 1.6)) < 0.22) continue;
            double s = 6 + (head - 16) * hash(id, n, 2), power = 1 - age / 4.5;
            int seg = 9 + (int) (9 * hash(id, n, 3));
            double[] p = new double[3], q = new double[3];
            for (int k = 0; k <= seg && s < head; k++, s += 3.1) {
                bolt(s, 0.52 * hash(id, n, 60 + 2 * k), hash(id, n, 61 + 2 * k) * TAU, q);
                if (k > 0) spark(p, q, (0.20 + 0.24 * hash(id, n, 4)) * power, id + k);
                if (k % 5 == 3) {       // 枝
                    double[] b = q.clone(), e = new double[3];
                    double a = hash(id, n, 90 + k) * TAU;
                    for (int j = 1; j <= 5; j++) {
                        bolt(s + j * 1.9, 0.52 + 0.17 * j, a + (hash(id, n, 100 + k * 7 + j) - 0.5) * 0.75, e);
                        spark(b, e, 0.21 * power * (1 - j * 0.13), id + j);
                        set(b, e[0], e[1], e[2]);
                    }
                }
                set(p, q[0], q[1], q[2]);
            }
        }
    }

    /** 稲妻の折れ目: 芯の長さ s・渦の半径に対する離れ r・角度 a */
    private void bolt(double s, double r, double a, double[] o) {
        core(s);
        around(a, radius(s) * r);
        set(o, c0[0], c0[1], c0[2]);
    }

    private void spark(double[] a, double[] b, double h, int id) {
        set(c3, b[0] - a[0], b[1] - a[1], b[2] - a[2]);
        double d = Math.sqrt(sq(c3[0]) + sq(c3[1]) + sq(c3[2]));
        if (d < 1e-4) return;
        unit(c3);
        set(c1, c3[2], 0, -c3[0]);
        if (sq(c1[0]) + sq(c1[2]) < 1e-6) set(c1, 1, 0, 0);
        unit(c1);
        cross(c3, c1, c2);
        set(c0, (a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2);
        cube(Math.abs(id) * 13, h, h, d / 2 + h * 0.6, 1, 2);
    }

    // ------------------------------------------------------------------ 水の蛇の首

    private static final int[][] HEAD = decode(WatatsumiShape.HEAD), JAW = decode(WatatsumiShape.JAW);

    /** 右半分の表から、左右そろえて {x, y, z}（半ピクセル単位） */
    private static int[][] decode(String s) {
        int n = s.length() / 3;
        int[][] v = new int[n * 2][];
        for (int i = 0; i < n; i++) {
            int x = 2 * (s.charAt(3 * i) - '0') + 1, y = 2 * (s.charAt(3 * i + 1) - 'P') + 1, z = 2 * (s.charAt(3 * i + 2) - 'P') + 1;
            v[2 * i] = new int[] {x, y, z};
            v[2 * i + 1] = new int[] {-x, y, z};
        }
        return v;
    }

    /** 体の長さ・輪の間・輪 1 つの粒の数・絡みあう螺旋の半径と、1 ブロックあたりのねじれ */
    private static final double BODY = 92, STEP = 0.92, COIL = 11.2, WIND = 0.056, BIG = 3.7;
    private static final int AROUND = 19, SNAKES = 3;
    private final double[] path = new double[3], next = new double[3], dir = new double[3], top = new double[3], side = new double[3];

    /** 首 k の通り道。三つは、いつも同じだけ離れて、渦の芯のまわりで絡みあう */
    private void trail(double s, int k, double t, double[] o) {
        core(Math.max(0, s));
        double a = s * WIND + k * TAU / SNAKES + (t - FIRE) * 0.040 + 2.0, r = COIL * smooth((s + 1) / 40) * (1 + 0.10 * Math.sin(s * 0.22 + k * 2));
        for (int i = 0; i < 3; i++) o[i] = at[i] + (ea[i] * Math.cos(a) + eb[i] * Math.sin(a)) * r + (s < 0 ? fw[i] * s : 0);
    }

    /** 場所 path・向き dir・背中の向き top・右の向き side */
    private void spineAt(double s, int k, double t) {
        trail(s, k, t, path);
        trail(s + 1.2, k, t, next);
        set(dir, next[0] - path[0], next[1] - path[1], next[2] - path[2]);
        unit(dir);
        core(Math.max(0, s));
        // 背は、世界の上と、渦の外の間
        for (int i = 0; i < 3; i++) top[i] = path[i] - at[i];
        unit(top);
        for (int i = 0; i < 3; i++) top[i] = top[i] * 0.55;
        top[1] += 1;
        double q = top[0] * dir[0] + top[1] * dir[1] + top[2] * dir[2];
        for (int i = 0; i < 3; i++) top[i] -= dir[i] * q;
        unit(top);
        cross(top, dir, side);
    }

    private static double grow(double s) {
        return BIG * (0.09 + 0.91 * smooth(s / 36));
    }

    private void snake(double t, int k) {
        double head = front(t), g = grow(head);
        // 体: 輪を並べた筒。頭の後ろが太く、尾へ細くほどけていく。果てに届いた所から、弾けて消える
        int n = (int) (BODY / STEP);
        for (int j = 0; j < n; j++) {
            double b = 0.25 * g + j * STEP * (0.40 + 0.60 * g / BIG), s = head - b;
            if (s < -0.5 || s > LENGTH) continue;
            double u = b / BODY, r = (0.74 + 0.10 * Math.sin(Math.min(1, b / 16) * Math.PI)) * grow(Math.max(s, head * 0.6)) * (1 - 0.80 * Math.pow(u, 1.5));
            spineAt(s, k, t);
            double[] p = {path[0], path[1], path[2]};
            double loose = smooth((u - 0.45) / 0.55);
            for (int i = 0; i < AROUND; i++) {
                int id = (j * AROUND + i) * SNAKES + k;
                if (r3[id % ALL] < loose * 0.75) continue;
                double a = (i + (j & 1) * 0.5) * TAU / AROUND, c = Math.cos(a), v = Math.sin(a), w = r * (1 + loose * 0.5 * r4[id % ALL]);
                for (int q = 0; q < 3; q++) {
                    c1[q] = dir[q];
                    c2[q] = side[q] * c + top[q] * v;
                    c3[q] = -side[q] * v + top[q] * c;
                    c0[q] = p[q] + c2[q] * w;
                }
                // 体の向こう側は、手前の水に隠れるので省く
                if (loose < 0.05 && c2[0] * (c0[0] - eyeR) + c2[1] * (c0[1] - eyeU) + c2[2] * (c0[2] - eyeF) > 0.35 * Math.sqrt(sq(c0[0] - eyeR) + sq(c0[1] - eyeU) + sq(c0[2] - eyeF))) continue;
                double h = r * TAU / AROUND * 0.47 * (1 - 0.35 * loose);
                boolean back = v > 0.96;        // 背すじ
                cube(id, STEP * 0.60 * (0.40 + 0.60 * g / BIG), h * 0.6, h, 0.10 + 0.5 * loose, back ? 0.62 : v < -0.5 ? 0.42 : (j + i) % 3 == 0 ? 0.30 : 0.08);
                if (back && j % 4 < 2) {       // 背びれ
                    double up = j % 4 == 0 ? 2.4 : 1.3;
                    for (int q = 0; q < 3; q++) c0[q] += c2[q] * h * (0.6 + up);
                    cube(id, h * 1.1, h * up, h * 0.5, 0.2, 0.58);
                }
            }
        }
        if (head < LENGTH) head(t, k, head, g);
    }

    /** 頭とあご。口を開けて吼えながら進む */
    private void head(double t, int k, double s, double g) {
        spineAt(s, k, t);
        double cell = WatatsumiShape.CELL * g * 0.98, half = cell / 2, open = Math.toRadians(17 + 9 * Math.sin(t * 0.42 + k * 1.9) + 5 * smooth((t - FIRE) / 5));
        double tilt = Math.toRadians(-7), ct = Math.cos(tilt), st = Math.sin(tilt), co = Math.cos(open), so = Math.sin(open);
        // あごの付け根（モデルの -7.75, -9.3 px）
        double jy = -7.75 / 16 * g * 0.98, jz = -9.3 / 16 * g * 0.98;
        for (int m = 0; m < HEAD.length + JAW.length; m++) {
            boolean jaw = m >= HEAD.length;
            int[] v = jaw ? JAW[m - HEAD.length] : HEAD[m];
            double x = v[0] * half, y = v[1] * half, z = v[2] * half;       // 前は -z
            double fy = 1, fz = 0;      // この粒の「上」の向き（上・後ろ）
            if (jaw) {
                double a = y - jy, b = z - jz;
                y = jy + a * co + b * so;
                z = jz + b * co - a * so;
                fy = co;
                fz = -so;
            } else {
                double a = y, b = z;
                y = a * ct - b * st;
                z = a * st + b * ct;
                fy = ct;
                fz = st;
            }
            // 顔の水が、少しだけ波打つ
            double w = 1 + 0.018 * Math.sin(t * 0.9 + v[2] * 0.35 + v[1] * 0.5);
            for (int q = 0; q < 3; q++) {
                c0[q] = path[q] + side[q] * x * w + top[q] * y * w - dir[q] * z;
                c1[q] = side[q];
                c2[q] = top[q] * fy - dir[q] * fz;
                c3[q] = top[q] * fz + dir[q] * fy;
            }
            // 眼: 眉の下（モデルの x ±13〜16, y 5〜9, z -26〜-20 px のあたり）
            double unit = WatatsumiShape.CELL * 8, px = Math.abs(v[0]) * unit, py = v[1] * unit, pz = v[2] * unit;
            boolean eye = !jaw && px > 12 && py > 3 && py < 10.5 && pz > -28.5 && pz < -21, brow = !jaw && py > 10.5 && pz < -8, horn = !jaw && (pz > 2 || px > 17), teeth = jaw ? py > -9 : py < -7.8 && pz < -23;
            double h = half * (eye ? 1.12 : 0.97);
            cube(m * SNAKES + k, h, h, h, teeth ? 0.9 : horn ? 0.35 : 0.08, eye ? 2 : horn ? 0.62 : brow ? 0.55 : teeth ? 0.65 : (v[0] + v[1] + v[2] & 7) == 1 ? 0.32 : 0.06);
        }
    }

    /** 果てで弾ける水: 天を突く水柱と、その頂で開く水の傘、放物線を描いて飛ぶ噴流、昇っていく輪、雨、地を走る大波 */
    private void burst(double t) {
        double w = t - ARRIVE;
        if (w < 0) return;
        axis(LENGTH, up, at);
        double cr = at[0], cu = at[1], cf = at[2], ground = cu - LIFT_DOWN;
        // 球に広がって、雨になる
        for (int i = 0; i < BURST; i++) {
            double q = w - 8 * r4[i], life = q / 44;
            if (q <= 0 || life >= 1) continue;
            double z = 2 * r1[i] - 1, a = r2[i] * TAU, h = Math.sqrt(1 - z * z), d = (16 + 56 * Math.sqrt(r3[i])) * (1 - Math.pow(0.90, q));
            set(c2, h * Math.cos(a), Math.abs(z) * 1.25 + 0.05, h * Math.sin(a));
            set(c0, cr + c2[0] * d, cu + c2[1] * d - 0.034 * q * q, cf + c2[2] * d);
            splashAxes();
            double size = (0.35 + 0.90 * r4[i]) * (1 - life * life);
            cube(i, size, size * (1 + 2.2 * Math.exp(-q * 0.15)), size, 0.3 + 0.6 * r1[i], Math.exp(-q * 0.10));
        }
        // 水柱: 回りながら一気に天へ噴き上がり、頂で傘のように開いて、崩れ落ちる
        double tall = TOWER * (1 - Math.pow(0.895, w)) + 6, fall = smooth((w - 34) / 28), open = smooth((w - 7) / 22);
        if (fall < 1) for (int i = 0; i < PILLAR; i++) {
            boolean core = i % 5 == 0;      // 芯: 白く光る、細くて速い流れ
            double u = (r1[i] + w * (core ? 0.034 : 0.016)) % 1, y = u * tall, cap = smooth((u - 0.70) / 0.30);
            double R = core ? 3.5 + 3 * u : (17 - 6.5 * Math.sin(Math.PI * Math.min(1, u * 1.25)) + 2.4 * Math.sin(u * 9 - w * 0.35)) * (0.84 + 0.32 * r3[i]);
            R += open * cap * cap * 60 * (0.35 + 0.65 * r3[i]) + 26 * fall * r4[i];
            y -= open * cap * cap * 26 * r3[i] + 70 * fall * fall * (0.25 + u);
            crest(i % 6 * TAU / 6 + (r2[i] - 0.5) * 0.72 - y * 0.040 + w * (core ? 0.7 : 0.40), R, cr, Math.max(0.3, y), ground, cf);
            slant(0);
            double size = (0.42 + 0.80 * r4[i]) * (0.8 + 0.5 * u + 0.5 * cap) * Math.min(1, 12 * Math.min(u + 0.03, 1 - u)) * (1 - fall) * Math.min(1, w / 2.5), band = sq(1 - Math.abs(r2[i] - 0.5) * 2);
            cube(i + 900, size * 0.8, size * (core ? 3.2 : 1.7), size * (core ? 0.8 : 1.9), core ? 0.55 : 0.25 + 0.65 * Math.max(r3[i] * r3[i], cap * r1[i]), core ? 0.95 : 0.15 + 0.65 * band);
        }
        // 噴流: 十四本の太い水が、放物線を描いて四方の空へ飛ぶ
        for (int i = 0; i < JETS; i++) {
            int k = i % 14;
            double q = w - 2 - 1.2 * (k % 4) - 13 * r1[i];
            if (q <= 0) continue;
            double a = k * TAU / 14 + 0.5 * r2[k], out = 0.9 + 1.0 * r3[k], rise = 5.6 + 2.6 * r4[k], thick = 1.0 + 0.075 * q;
            double R = 6 + out * q, y = rise * q - 0.115 * q * q;
            if (y < 0) continue;
            double e = r2[i] * TAU;
            set(c0, cr + Math.cos(a) * R + Math.cos(e) * thick * r3[i], ground + y, cf + Math.sin(a) * R + Math.sin(e) * thick * r3[i]);
            set(c2, Math.cos(a) * out, rise - 0.23 * q, Math.sin(a) * out);
            splashAxes();
            double size = (0.40 + 0.60 * r4[i]) * Math.min(1, q / 3) * (1 - smooth((w - 40) / 20));
            cube(i + 2300, size * 0.8, size * 2.4, size * 0.8, 0.3 + 0.6 * r3[i], 0.25 + 0.7 * Math.exp(-q * 0.07) * (1 - r3[i]));
        }
        // 輪: 水柱を締めつけるように、次々と空へ昇って広がる
        for (int m = 0; m < 6; m++) {
            double q = w - 3 - m * 4.5, e = 1 - q / 26;
            if (q <= 0 || e <= 0) continue;
            double y = TOWER * 0.92 * (1 - Math.pow(0.93, q)), R = 15 + 1.25 * q + 0.018 * q * q;
            for (int i = 0; i < RING; i++) {
                double a = i * TAU / RING + q * 0.05 * (m % 2 == 0 ? 1 : -1);
                crest(a, R * (1 + 0.03 * Math.sin(a * 6 + m)), cr, y + 1.5 * Math.sin(a * 4 + q * 0.4), ground, cf);
                double h = R * TAU / RING * 0.42;
                cube(i + m * RING, h * 0.7 * e, h * 0.45 * e, h, 0.3, 0.55 + 0.45 * e);
            }
        }
        // 大波: 壁になって、地を走る
        double go = 1 - Math.pow(0.915, Math.max(0, w - 1)), low = smooth((w - 20) / 18);
        if (w > 1 && low < 1) for (int i = 0; i < TIDE; i++) {
            double back = r1[i] * r1[i], R = 4 + (BLAST - 4) * go * (1 - 0.22 * back), top = 9.5 * Math.sin(Math.PI * Math.min(1, 0.25 + go * 0.75)) * (1 - back) + 0.8, y = r3[i] * top;
            crest(r2[i] * TAU, R + 1.6 * y / top, cr, y * (1 - low) + 0.3, ground, cf);
            double size = (0.35 + 0.60 * r4[i]) * (1 - low) * Math.min(1, w / 5), tip = clamp((y / top - 0.7) / 0.3);
            cube(i + 1700, size * 0.7, size, size * 1.9, 0.15 + 0.85 * tip, 0.10 + 0.55 * (1 - back) * tip + 0.3 * Math.exp(-w * 0.1));
        }
    }

    /** 砕けた刀: 破片が、水の中のようにゆっくり回りながら舞い、水滴と一緒に落ちる */
    private void shards(double t) {
        double q = t - BREAK, gone = 1 - smooth((t - END) / 15);
        pose(BREAK - 1);
        double len = 1.42;
        for (int i = 0; i < SHARD + DRIP; i++) {
            boolean drip = i >= SHARD;
            double s = (drip ? r1[i] : (i + 0.6 * r1[i]) / SHARD) * len, a = r2[i] * TAU, out = (drip ? 0.030 : 0.017) * (0.4 + r3[i]) * 14 * (1 - Math.exp(-q / 14));
            double vy = drip ? 0.020 + 0.070 * r4[i] : 0.016 + 0.040 * r4[i], g = drip ? 0.0110 : 0.0030;
            c0[0] = arm[9] + arm[12] * s + Math.cos(a) * out;
            c0[1] = arm[10] + arm[13] * s + vy * q - g * q * q / 2;
            c0[2] = arm[11] + arm[14] * s + Math.sin(a) * out;
            boolean down = c0[1] < 0.02;
            if (drip) {
                if (down) continue;
                set(c1, 1, 0, 0);
                set(c2, 0, 1, 0);
                set(c3, 0, 0, 1);
                double h = (0.005 + 0.009 * r3[i]) * Math.min(1, q / 1.5) * gone;
                cube(i, h, h * (1 + Math.max(0, g * q - vy) * 14), h, 0.35 + 0.4 * r2[i], 0.35 + 0.4 * r1[i]);
                continue;
            }
            if (down) c0[1] = 0.02;
            // 三つの軸のまわりに、ばらばらの速さで回る。はじめは刀身の向きにそろっている
            double y = q * (0.05 + 0.09 * r1[i]) * (i % 2 == 0 ? 1 : -1), p = q * (0.04 + 0.08 * r2[i]), cy = Math.cos(y), sy = Math.sin(y), cp = Math.cos(p), sp = Math.sin(p);
            set(c3, arm[12], arm[13], arm[14]);
            set(c1, arm[14], 0, -arm[12]);
            unit(c1);
            cross(c3, c1, c2);
            for (int k = 0; k < 3; k++) {
                double u = c1[k] * cy + c2[k] * sy, v = -c1[k] * sy + c2[k] * cy, w = c3[k];
                c1[k] = u;
                c2[k] = v * cp + w * sp;
                c3[k] = -v * sp + w * cp;
            }
            cube(i, 0.009 * gone, (0.030 + 0.035 * r3[i]) * gone, (0.026 + 0.060 * r4[i]) * gone, 0, 1.2);
        }
    }

    // ------------------------------------------------------------------ 余韻の雨

    /** 雨の強さ（0〜1）: 爆発の水が降り始め、ムービーが終わってからも、しばらく続く */
    public static double rain(double t) {
        return smooth((t - ARRIVE - 24) / 24) * (1 - smooth((t - END - 120) / 75));
    }

    /** カメラのまわりに降る雨。ground: その場所の、雨の当たる高さ（屋根の下には降らない） */
    public void rain(double t, double ex, double ey, double ez, java.util.function.DoubleBinaryOperator ground, MizuchiBody.Out o) {
        out = o;
        double dx = ex - ox, dz = ez - oz, k = rain(t), L = 60, H = 34;
        eyeR = -cs * dx - sn * dz;
        eyeU = ey - oy;
        eyeF = -sn * dx + cs * dz;
        set(c1, 1, 0, 0);
        set(c2, 0, 1, 0);
        set(c3, 0, 0, 1);
        for (int i = 0; i < RAIN * k; i++) {
            double x = wrap(r1[i] * 977 - ex + L / 2, L) + ex - L / 2, z = wrap(r2[i] * 977 - ez + L / 2, L) + ez - L / 2, y = wrap(r3[i] * 977 - t * (1.05 + 0.35 * r4[i]) - ey + 13, H) + ey - 13;
            // 目の前すぎる粒は、太い棒に見えるので省く
            if ((x - ex) * (x - ex) + (z - ez) * (z - ez) < 9 || y < ground.applyAsDouble(x, z)) continue;
            double a = x - ox, b = z - oz;
            set(c0, -cs * a - sn * b, y - oy, -sn * a + cs * b);
            cube(i, 0.013, 0.24 + 0.22 * r4[i], 0.013, 0.55, 0.12 + 0.20 * r2[i]);
        }
    }

    private static double wrap(double v, double n) {
        return v - Math.floor(v / n) * n;
    }

    // ------------------------------------------------------------------ 空（shaders/core/watatsumi_sky が使う値）

    /** 渦を巻く黒雲の濃さ・雲に開いた穴の半径（ブロック）・穴から差す光・虹の濃さ */
    public static double cloud(double t) {
        return smooth((t - GATHER) / 46) * (1 - smooth((t - ARRIVE - 58) / 44));
    }

    public static double hole(double t) {
        double w = t - ARRIVE - 8;
        return w <= 0 ? 0 : 66 * (1 - Math.pow(0.84, w)) + 430 * Math.pow(smooth((w - 38) / 52), 2);
    }

    public static double shaft(double t) {
        double w = t - ARRIVE - 8;
        return smooth(w / 12) * (1 - smooth((w - 56) / 46));
    }

    public static double rainbow(double t) {
        return smooth((t - END + 16) / 55) * (1 - smooth((t - END - 150) / 60));
    }

    /** 雲の高さ（渦の下の地面から） */
    private static final double CLOUD = 140;

    /** 雲の渦の真ん中（放つまでは撃った者の真上、放ってからは果ての真上）。y = 雲の高さ */
    public double[] cloudAt(double t) {
        double[] a = new double[3];
        if (t < FIRE + 4) return world(0, CLOUD, 0);
        axis(LENGTH, up, a);
        return world(a[0], a[1] - LIFT_DOWN + CLOUD, a[2]);
    }

    /** 虹は、果ての場所に立つ大きな輪（世界に固定。歩いても、ついてこない）。真ん中の世界の座標（地面より少し下） */
    public double[] rainbowAt() {
        double[] a = new double[3];
        axis(LENGTH, up, a);
        return world(a[0], -22, a[2]);      // 上へ撃っても、地面から立つ
    }

    /** 虹の輪の、正面の向き（撃った向き。水平の x, z） */
    public double[] rainbowFace() {
        return new double[] {-sn, cs};
    }

    /** c2（飛ぶ向き）から、残りの二つの軸を作る */
    private void splashAxes() {
        unit(c2);
        set(c1, c2[1], -c2[0], 0);
        if (sq(c1[0]) + sq(c1[1]) < 1e-6) set(c1, 1, 0, 0);
        unit(c1);
        cross(c1, c2, c3);
    }

    /** 渦の芯から地面まで（向きが水平の時） */
    private static final double LIFT_DOWN = 16.2;

    // ------------------------------------------------------------------ 渦の芯（削り取られた空間）

    private static final int TUBE = 90, SIDES = 36;

    /** 空間の裂け目の筒。u = 角度 0〜1、v = 付け根からの長さ（ブロック）、glow = 濃さ */
    public void rift(double t, MizuchiBody.Out o) {
        if (t < FIRE || t > END - 4) return;
        now = t;
        double head = Math.min(LENGTH, tail(t)) - 3.0, open = smooth((t - FIRE) / 5) * (1 - smooth((t - FADE - 4) / 16));
        if (head < 0.5 || open <= 0.01) return;
        double[][] p = new double[(TUBE + 1) * (SIDES + 1)][3], n = new double[p.length][3];
        for (int j = 0; j <= TUBE; j++) {
            double s = head * j / TUBE;
            core(s);
            double r = radius(s) * 0.68 * open * smooth((head - s) / 20);
            for (int i = 0; i <= SIDES; i++) {
                around(i * TAU / SIDES, r);
                int q = j * (SIDES + 1) + i;
                p[q] = world(c0[0], c0[1], c0[2]);
                n[q][0] = -cs * c2[0] - sn * c2[2];
                n[q][1] = c2[1];
                n[q][2] = -sn * c2[0] + cs * c2[2];
            }
        }
        for (int j = 0; j < TUBE; j++) for (int i = 0; i < SIDES; i++) for (int v = 0; v < 4; v++) {
            int a = j + (v == 1 || v == 2 ? 1 : 0), b = i + (v >= 2 ? 1 : 0), q = a * (SIDES + 1) + b;
            double s = head * a / TUBE;
            o.v(p[q][0], p[q][1], p[q][2], (float) n[q][0], (float) n[q][1], (float) n[q][2], (float) clamp(s / 6), (float) clamp((head - s) / 26), 0F, (float) b / SIDES, (float) (s / 2.95), 0F, (float) open);
        }
    }

    // ------------------------------------------------------------------ まわりの空間のゆがみ

    /** ゆがみの強さ（0〜1） */
    public static double warp(double t) {
        return smooth((t - FIRE + 1) / 8) * (1 - smooth((t - FADE - 2) / 18));
    }

    /** ゆがみの芯の折れ線の点の数（shaders/core/watatsumi_warp と同じ） */
    public static final int LINE = 10;

    /** ゆがみの芯の折れ線: 点の {世界の x, y, z, 届く半径}。渦の太さの 3 倍ほどまで、空間が引きずられる */
    public double[][] warpLine(double t) {
        double head = Math.min(LENGTH, front(t)) + 6;
        double[][] o = new double[LINE][];
        for (int i = 0; i < LINE; i++) {
            double s = head * i / (LINE - 1.0);
            double[] w = axisAt(s, t);
            o[i] = new double[] {w[0], w[1], w[2], 1.5 + radius(s) * 2.9};
        }
        return o;
    }

    // ------------------------------------------------------------------ カメラ

    /** ムービーのカメラ {場面, 位置 xyz, 見る所 xyz, 画角, 追いかける速さ, 揺れ} */
    public double[] camera(double t) {
        double p = power(t);
        if (t < 32) {       // 斜め前の低い所から、掲げた刀と伸びる鎖を見上げる
            double k = smooth(t / 32);
            return shot(1, 1.9 + 0.5 * k, 0.45, 3.1 + 0.7 * k, 0.15, 1.7 + 1.5 * smooth((t - 10) / 16), 0, 66, 0.35, 0);
        }
        if (t < 70) {       // まわりから水が集まる: ゆっくり回りこむ
            double a = Math.toRadians(38 + 1.7 * (t - 32)), d = 6.4 - 0.9 * smooth((t - 32) / 38);
            return shot(2, d * Math.sin(a), 1.5 + 0.03 * (t - 32), d * Math.cos(a), 0.1, 3.7, 0, 66, 0.30, 0);
        }
        if (t < 87) {       // 右腕に巻きつく螺旋に寄る
            double k = (t - 70) / 17;
            return shot(3, 1.95 - 0.2 * k, 1.15 + 0.30 * k, 1.35 - 0.5 * k, 0.24, 1.72 + 0.30 * k, 0.02, 58, 0.35, 0);
        }
        if (t < 98) {       // 足もとから見上げる: 渦が空へ広がり始める
            double k = (t - 87) / 11;
            return shot(4, -1.6 - 0.5 * k, 0.35, 3.9 + 0.8 * k, 0.1, 3.5 + 1.2 * k, 0, 74, 0.35, 0.25 + 1.0 * p);
        }
        if (t < 111) {      // 引いて: 天をおおう大渦と、その下に立つ小さな人影
            double k = (t - 98) / 13;
            return shot(-2, -13 - 3 * k, 1.2, 14 + 3 * k, 0, 11.5, 0, 82, 0.35, 0.3 + 0.5 * p);
        }
        if (t < 126) {      // 横から: 反らせて、前へ倒す → 鎖の先がピカッと光って、放つ
            double k = smooth((t - FIRE) / 6), shake = t < FIRE ? 0.9 : 2.6 * Math.exp(-(t - FIRE) * 0.15) + 0.4;
            return shot(5, 5.4 + 5 * k, 1.9 + 1.2 * k, 1.6, 0, 2.5 - 0.6 * smooth((t - MAX) / 6) + 0.8 * k, 0.6 + 2.9 * smooth((t - MAX) / 6) + 3 * k, 70, 0.35, shake);
        }
        if (t < 149) {      // 肩ごしに見送り、後を追って飛ぶ: 三つの首が絡みあって進んでいく
            double k = smooth((t - 126) / 23), s = front(t);
            axis(Math.max(0, s - 48) * k, up, at);
            double a = at[0] + 4.5 + 40 * k, b = at[1] + 2.2 + 17 * k, c = at[2] - 7.0 - 12 * k;
            look(s + 2, t, 0.6);
            return shot(6, a, b, c, at[0] - 1.5 * k, at[1], at[2], 76, 0.6, 0.9);
        }
        if (t < ARRIVE) {   // 首の斜め前を、並んで飛ぶ。後ろに、うねる渦がのびている
            double s = front(t);
            axis(s + 36, up, at);
            double a = at[0] - 47, b = at[1] + 6, c = at[2];
            look(s - 26, t, 0.45);
            return shot(7, a, b, c, at[0], at[1] + 0.2, at[2], 74, 0.9, 1.0);
        }
        if (t > BREAK - 10) {       // 撃った者に戻る: 刀が砕け、破片がゆっくり舞う
            double k = smooth((t - BREAK + 10) / 49);
            return shot(0, 1.35 - 0.5 * k, 1.25 + 0.25 * k, 2.55 - 0.45 * k, 0.10, 1.35 - 0.05 * k, 0.45, 54, 0.35, 0);
        }
        axis(LENGTH, up, at);
        if (t < ARRIVE + 24) {      // 果ての近くの低い所から見上げる: 水柱が天を突く
            double k = (t - ARRIVE) / 24;
            return shot(9, at[0] - 84 - 8 * k, at[1] - 9 + 3 * k, at[2] + 40 + 6 * k, at[0], at[1] + 8 + 64 * smooth(k * 1.3), at[2], 86, 0.30, 3.2 * Math.exp(-(t - ARRIVE) * 0.08));
        }
        // 引いて、水柱と傘、ほどけていく渦の全体を見る
        double k = smooth((t - ARRIVE - 24) / 34);
        axis(150, up, at);
        return shot(8, -150 - 10 * k, at[1] + 38 + 8 * k, at[2] - 40 - 12 * k, at[0], at[1] + 48 - 10 * k, at[2], 84, 0.30, 0.3);
    }

    /** 見る所: ぶれた芯と、まっすぐな芯の間（k = 1 で、ぶれをそのまま追う）→ at */
    private void look(double s, double t, double k) {
        axis(s, up, t, ahead);
        axis(s, up, at);
        for (int i = 0; i < 3; i++) at[i] += (ahead[i] - at[i]) * k;
    }

    private double[] shot(int id, double r, double u, double f, double lr, double lu, double lf, double fov, double follow, double shake) {
        double[] a = world(r, u, f), b = world(lr, lu, lf);
        return new double[] {id, a[0], a[1], a[2], b[0], b[1], b[2], fov, follow, shake};
    }
}
