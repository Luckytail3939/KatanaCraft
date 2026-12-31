package luckytail.katanacraft.client.mizuchi;

import java.util.Random;

/**
 * 「鎖蛇・水蛟ノ牙」の水: まわりの空気から集めた粒が、渦を巻きながら三枚の羽を持つドリルの形になり、回りながら飛ぶ。
 * どの粒も、時刻だけで位置が決まる。長さはブロック、時刻は tick。向きは (前 f・右 s・上 u) の三つの軸で受け取る。
 */
public final class MizuchiFang {
    /** ドリルの長さと、尾の太さ */
    public static final double LENGTH = 2.2, WIDTH = 0.52;
    /** 溜めの長さ（combat/MizuchiFangManager.CHARGE と同じ）・壁に当たって掘り進む長さ・弾けて消えるまで */
    static final int CHARGE = 32, GRIND = 7, BURST = 18;

    private static final int DRILL = 900, TRAIL = 260, ALL = DRILL + TRAIL;
    private static final double CELL = 0.078;

    /** ドリルの中の場所: 前後（0 = 尾、1 = 先）・太さに対する割合・角度 */
    private final float[] az = new float[ALL], ar = new float[ALL], aa = new float[ALL];
    private final float[] r1 = new float[ALL], r2 = new float[ALL], r3 = new float[ALL];
    /** 集まる前の場所（前後・離れ具合）と、動き出す時刻・かかる長さ */
    private final float[] fz = new float[DRILL], fr = new float[DRILL], from = new float[DRILL], take = new float[DRILL];

    public MizuchiFang(long seed) {
        Random r = new Random(seed);
        for (int i = 0; i < ALL; i++) {
            r1[i] = r.nextFloat();
            r2[i] = r.nextFloat();
            r3[i] = r.nextFloat();
            if (i >= DRILL) continue;
            // 尾の方ほど太いので、粒も多く
            float z = 1 - (float) Math.pow(r.nextFloat(), 0.62);
            az[i] = z;
            if (i % 5 == 0) {       // 芯
                ar[i] = 0.34F * r1[i];
                aa[i] = r2[i] * 6.283F;
            } else {                // 三枚の羽。先へ向かってねじれる
                ar[i] = 0.34F + 0.66F * (float) Math.sqrt(r1[i]);
                aa[i] = i % 3 * 2.0944F + z * 7.5F + (r2[i] - 0.5F) * 0.55F - 0.35F * ar[i];
            }
            fz[i] = -1.6F + 5.2F * r.nextFloat();
            fr[i] = 1.9F + 2.8F * r.nextFloat();
            // 先にできるのは尾。先端は最後に尖る
            take[i] = 10 + 5 * r3[i];
            from[i] = Math.max(0, (CHARGE - 5 - take[i]) * (0.15F + 0.65F * z + 0.20F * r.nextFloat()) - 2);
        }
    }

    /** 溜めている間の回り（ラジアン）。だんだん速くなる */
    private static double spin(double t) {
        double c = Math.min(t, CHARGE);
        return 0.12 * c + 0.016 * c * c + Math.max(0, t - CHARGE) * 1.15;
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static double smooth(double v) {
        v = clamp(v);
        return v * v * (3 - 2 * v);
    }

    /** ドリルの太さ（z: 0 = 尾、1 = 先） */
    private static double width(double z) {
        return WIDTH * (0.05 + 0.95 * Math.pow(1 - z, 0.95)) * Math.min(1, 0.45 + z * 5);
    }

    /** 大きさ（1 = ふつう。慈雨の中で溜めると大きくなる） */
    private double scale = 1;
    private double ox, oy, oz, fx, fy, fz_, sx, sy, sz, ux, uy, uz;
    private MizuchiBody.Out out;

    /** 尾の位置と、前・右・上の向き（長さ 1） */
    private void frame(double[] tail, double[] f, double[] s, double[] u, MizuchiBody.Out out) {
        ox = tail[0];
        oy = tail[1];
        oz = tail[2];
        fx = f[0];
        fy = f[1];
        fz_ = f[2];
        sx = s[0];
        sy = s[1];
        sz = s[2];
        ux = u[0];
        uy = u[1];
        uz = u[2];
        this.out = out;
    }

    /** 溜めている時（t = 0〜CHARGE）。size = 溜め終わった時の大きさ。雨を吸って、だんだん大きくなる */
    public void charge(double t, double size, double[] tail, double[] f, double[] s, double[] u, MizuchiBody.Out o) {
        frame(tail, f, s, u, o);
        scale = 1 + (size - 1) * smooth(t / (CHARGE - 4));
        double rot = spin(t), k = clamp(t / CHARGE), grow = 0.55 + 0.45 * smooth(k * 1.15), shake = 0.012 + 0.030 * k;
        double jx = Math.sin(t * 2.9) * shake, jy = Math.sin(t * 2.5 + 1) * shake;
        for (int i = 0; i < DRILL; i++) {
            double q = (t - from[i]) / take[i];
            if (q <= 0) continue;
            double e = smooth(Math.pow(clamp(q), 1.3)), z = az[i] * LENGTH * grow, r = width(az[i]) * ar[i] * (0.75 + 0.25 * grow);
            z = fz[i] + (z - fz[i]) * e;
            r = fr[i] * (1 - e) + r * e;
            double a = aa[i] + rot + (1 - e) * (2.2 + 1.6 * r3[i]);
            float glow = (float) (q < 1 ? 0.25 + 0.35 * e : Math.max(ridge(i) * (0.35 + 0.65 * k), 0.9 * (1 - (q - 1) * take[i] / 5)));
            put(i, z + jy * 0.5, a, r, jx, jy, size(i) * Math.min(1, q * 5) * (0.75 + 0.25 * e), glow);
        }
    }

    /** 光り方: 羽の縁と、尖った先が明るい（ねじれた筋が見える） */
    private double ridge(int i) {
        double e = clamp((ar[i] - 0.80) / 0.14), p = clamp((az[i] - 0.70) / 0.25);
        return i % 5 == 0 ? 0.10 + 0.6 * p : 0.12 + 0.78 * Math.max(e * (0.6 + 0.4 * az[i]), 0.85 * p);
    }

    private double size(int i) {
        return i % 5 == 0 ? 1.1 : 1.05 - 0.50 * az[i];
    }

    /** 飛んでいる時。t = 放ってからの tick、far = 飛んだ長さ、size = 大きさ */
    public void fly(double t, double far, double size, double[] tail, double[] f, double[] s, double[] u, MizuchiBody.Out o) {
        frame(tail, f, s, u, o);
        scale = size;
        double gone = far / size;
        double rot = spin(CHARGE + t);
        for (int i = 0; i < DRILL; i++)
            put(i, az[i] * LENGTH * 1.12, aa[i] + rot, width(az[i]) * ar[i], 0, 0, size(i), (float) ridge(i));
        // 尾を引く水: 螺旋を描いて、細くほどけていく
        for (int i = DRILL; i < ALL; i++) {
            double b = Math.pow(r1[i], 0.8) * 5.5;
            if (b > gone) continue;
            double w = 1 - b / 5.5;
            put(i, -b, i % 3 * 2.0944 - b * 1.9 + rot + (r2[i] - 0.5) * 0.7, (0.30 + 0.10 * b) * (0.7 + 0.3 * r3[i]), 0, -0.02 * b * b, 0.85 * w + 0.1, (float) (0.35 * w));
        }
        // 放った瞬間の、水の輪（撃った所に残る）
        if (t < 9) for (int i = DRILL; i < DRILL + 110; i++) {
            double d = 0.25 + 1.5 * (1 - Math.pow(0.78, t)) * (0.8 + 0.2 * r3[i]);
            put(i, -gone + 0.4 + 0.05 * t, r2[i] * 6.283, d, 0, 0, 0.8 * (1 - t / 9), (float) (0.8 * (1 - t / 9)));
        }
    }

    /**
     * 終わり。wall: 壁に当たった（少し掘り進んでから弾ける）、そうでなければ勢いを失ってほどける。
     * tail = 当たった瞬間の尾の位置
     */
    public void end(double t, boolean wall, double size, double[] tail, double[] f, double[] s, double[] u, MizuchiBody.Out o) {
        frame(tail, f, s, u, o);
        scale = size;
        double g = wall ? GRIND : 0, rot = spin(CHARGE + 60 + Math.min(t, g)), push = wall ? 0.55 * (1 - Math.pow(0.7, Math.min(t, g))) : 0;
        if (t < g) {
            for (int i = 0; i < DRILL; i++)
                put(i, az[i] * LENGTH * 1.12 + push, aa[i] + rot, width(az[i]) * ar[i] * (1 + 0.05 * t), Math.sin(t * 5) * 0.02, Math.sin(t * 6 + 1) * 0.02, size(i), (float) Math.min(1, ridge(i) + 0.05 * t));
            // 掘った所から、水が輪になって噴き出す
            for (int i = DRILL; i < ALL; i++) {
                double q = (t + r1[i] * 6) % 6;
                put(i, LENGTH * 1.0 + push - q * 0.16, r2[i] * 6.283 + rot * 0.3, 0.12 + q * 0.26, 0, -0.02 * q * q, 0.8 * (1 - q / 6), (float) (0.7 * (1 - q / 6)));
            }
            return;
        }
        double w = t - g;
        if (w > BURST) return;
        double slow = (1 - Math.pow(0.84, w)) / 0.16;
        for (int i = 0; i < DRILL; i++) {
            double r = width(az[i]) * ar[i] + slow * (0.06 + 0.24 * r1[i]), z = az[i] * LENGTH * 1.12 + push + slow * (wall ? -0.02 - 0.22 * r2[i] : 0.10 + 0.22 * r2[i]);
            put(i, z, aa[i] + rot + 0.5 * (1 - Math.exp(-w * 0.4)), r, 0, -0.020 * w * w, size(i) * (1 - smooth((w - 5 - 5 * r3[i]) / 8)), (float) (0.9 * Math.exp(-w * 0.35)));
        }
    }

    /** 立方体 1 個: 軸に沿った場所 z・角度 a・軸からの離れ r。向きは回りにそろえる */
    private void put(int i, double z, double a, double r, double dx, double dy, double size, float glow) {
        if (size < 0.05) return;
        double c = Math.cos(a), n = Math.sin(a), h = CELL / 2 * size * scale;
        z *= scale;
        r *= scale;
        dx *= scale;
        dy *= scale;
        // 外向き・回る向き
        double rx = sx * c + ux * n, ry = sy * c + uy * n, rz = sz * c + uz * n;
        double tx = -sx * n + ux * c, ty = -sy * n + uy * c, tz = -sz * n + uz * c;
        double x = ox + fx * z + rx * r + sx * dx, y = oy + fy * z + ry * r + sy * dx + dy, w = oz + fz_ * z + rz * r + sz * dx;
        float lx = 0.2F + 0.6F * r1[i], ly = 0.2F + 0.6F * r2[i], lz = 0.2F + 0.6F * r3[i], loose = i < DRILL ? 0.06F : 0.5F;       // ドリルは濃い水、尾は薄い水
        for (int q = 0; q < 6; q++) {
            int[] d = MizuchiBody.DIR[q];
            float nx = (float) (fx * d[0] + rx * d[1] + tx * d[2]), ny = (float) (fy * d[0] + ry * d[1] + ty * d[2]), nz = (float) (fz_ * d[0] + rz * d[1] + tz * d[2]);
            for (int v = 0; v < 4; v++) {
                int[] e = MizuchiBody.FACE[q][v];
                double p0 = e[0] * h * 1.5, p1 = e[1] * h, p2 = e[2] * h;       // 前後に少し長い粒
                out.v(x + fx * p0 + rx * p1 + tx * p2, y + fy * p0 + ry * p1 + ty * p2, w + fz_ * p0 + rz * p1 + tz * p2, nx, ny, nz,
                        lx, ly, lz, MizuchiBody.UV[v][0], MizuchiBody.UV[v][1], loose, Math.min(1, glow));
            }
        }
    }
}
