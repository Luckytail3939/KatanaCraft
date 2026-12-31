package luckytail.katanacraft.client.mizuchi;

import java.util.Random;

/**
 * 奥義「鎖蛇・水蛟ノ匣」の顕現（ムービー）: 地に手を突くと波紋が走り、まわりの地面から水の粒が染み出す。
 * 粒は地を這って九つに集まり、九匹の水の蛇になって主のまわりを昇り、屈んだ主の頭上で、一粒ずつ立方体に積み上がる。
 *  0〜999 は立方体になるピクセル（MizuchiBody へ引き継ぐ）、それより後は、途中で溶けこむ細かい水。
 * どの粒も、時刻だけで位置が決まる（ばねや速度を持たない）。時刻は tools/player_anim/ougi_meishi.py の mizuchi_cast と合わせる。
 */
public final class MizuchiSpring {
    /** 手が地に着く・立方体が完成する・主の横へ動き出す・ムービーの終わり（tick） */
    public static final int TOUCH = 22, FORM = 102, RELEASE = 112, MOVIE = 142;

    private static final int BODY = MizuchiBody.COUNT, EXTRA = 1500, ALL = BODY + EXTRA;
    /** 水が染み出す広さ */
    private static final double SPREAD = 9;
    private static final int SNAKES = 9;
    /** 蛇になって昇る長さ（tick） */
    private static final double RIDE = 25;

    /** 地面の高さ（無ければ NaN） */
    public interface Ground {
        double y(double x, double z);
    }

    /** 主の足もと・向き（前 = f、右 = s） */
    private final double px, py, pz, fx, fz, sx, sz;
    /** 立方体ができる所 */
    public final double cx, cy, cz;
    private final float yaw;
    private final Ground ground;
    private final double[] ox = new double[ALL], oy = new double[ALL], oz = new double[ALL];
    private final float[] emerge = new float[ALL], leave = new float[ALL], join = new float[ALL], r1 = new float[ALL], r2 = new float[ALL], r3 = new float[ALL];
    private final byte[] snake = new byte[ALL];
    private final double[] by = new double[SNAKES], ba = new double[SNAKES];

    /**
     * @param px,py,pz 主の足もと
     * @param yaw      主の向き（ラジアン）
     * @param top      立方体の中心の高さ（足もとから。天井が低ければ低くする）
     */
    public MizuchiSpring(long seed, double px, double py, double pz, float yaw, double top, Ground ground) {
        this.px = px;
        this.py = py;
        this.pz = pz;
        this.yaw = yaw;
        this.ground = ground;
        fx = -Math.sin(yaw);
        fz = Math.cos(yaw);
        sx = -fz;
        sz = fx;
        cx = px + fx * 0.75;
        cy = py + top;
        cz = pz + fz * 0.75;
        Random r = new Random(seed);
        for (int k = 0; k < SNAKES; k++) {
            ba[k] = yaw + (k + 0.5) * Math.PI * 2 / SNAKES;
            double g = ground.y(px + Math.cos(ba[k]) * BASE, pz + Math.sin(ba[k]) * BASE);
            by[k] = Double.isNaN(g) ? py : g;
        }
        for (int i = 0; i < ALL; i++) {
            r1[i] = r.nextFloat();
            r2[i] = r.nextFloat();
            r3[i] = r.nextFloat();
            int k = i % SNAKES;
            snake[i] = (byte) k;
            double g = Double.NaN, d = 0;
            for (int n = 0; n < 6 && Double.isNaN(g); n++) {
                double a = ba[k] + (r.nextDouble() - 0.5) * Math.PI * 2 / SNAKES;
                d = 0.9 + (SPREAD - 0.9) * Math.pow(r.nextDouble(), 0.72) * (n == 0 ? 1 : 0.6);
                ox[i] = px + Math.cos(a) * d;
                oz[i] = pz + Math.sin(a) * d;
                // 最初の場面のカメラのすぐ前には出さない（画面をふさぐ）
                if (Math.hypot(ox[i] - px - fx * 2.3 + sx * 1.6, oz[i] - pz - fz * 2.3 + sz * 1.6) > 1.25) g = ground.y(ox[i], oz[i]);
            }
            oy[i] = Double.isNaN(g) ? py : g;
            emerge[i] = (float) (TOUCH + 0.5 + d * 1.25 + r1[i] * r1[i] * 5);
            // 立方体の下の段から積み上がる
            float done = i < BODY ? 71 + MizuchiBody.iy(i) * 2.65F + r2[i] * 6F : 64 + r2[i] * 35F;
            join[i] = done - (float) RIDE;
            double far = Math.hypot(ox[i] - (px + Math.cos(ba[k]) * BASE), oz[i] - (pz + Math.sin(ba[k]) * BASE));
            leave[i] = Math.max(emerge[i] + 5, join[i] - (float) (7 + far * 2.2));
            join[i] = Math.max(join[i], leave[i] + 4);
        }
    }

    public double ground(double x, double z) {
        return ground.y(x, z);
    }

    /** 蛇の根元の、主からの距離 */
    private static final double BASE = 3.3;

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static double smooth(double v) {
        v = clamp(v);
        return v * v * (3 - 2 * v);
    }

    /** 立方体の向き。完成した時には、いつもの速さ（MizuchiBody.tick）で回っている */
    public float yawAt(double t) {
        double u = 1 - clamp(t / FORM);
        return (float) (yaw + 0.018 * (t - FORM) - 2.6 * u * u);
    }

    /** 蛇 k の通り道: 主のまわりを巻きながら昇り、立方体へ飛びこむ */
    private void path(int k, double q, double t, double[] o) {
        double in = smooth(q), a = ba[k] + 2.5 * q, r = BASE * (1 - in) + 0.30 * in + 0.35 * Math.sin(q * Math.PI);
        // 中心は、主から立方体の真下へ少し寄る
        double mx = px + (cx - px) * in, mz = pz + (cz - pz) * in;
        double sway = (1 - q) * Math.min(1, q * 5);
        a += 0.10 * Math.sin(q * 9 - t * 0.35 + k * 2.1) * sway;
        o[0] = mx + Math.cos(a) * r;
        o[1] = by[k] + 0.10 + (cy - by[k] - 0.10) * Math.pow(q, 1.25) + 0.22 * Math.sin(q * 10 - t * 0.42 + k * 1.7) * sway;
        o[2] = mz + Math.sin(a) * r;
    }

    /** 粒 i の時刻 t の様子: {x, y, z, 大きさ, ばらけ具合, 光り方}。大きさ 0 = 見えない */
    void at(int i, double t, double[] o) {
        o[3] = 0;
        o[4] = 1;
        o[5] = 0;
        boolean part = i < BODY;
        double full = part ? 0.78 : 0.30 + 0.34 * r3[i], end = join[i] + RIDE;
        if (t < emerge[i]) {
            o[0] = ox[i];
            o[1] = oy[i] - 0.05;
            o[2] = oz[i];
            return;
        }
        if (!part && t >= end) {
            burst(i, t, o);
            return;
        }
        double born = clamp((t - emerge[i]) / 5), size = full * 1.55 * smooth(born);
        // 波紋に弾かれて跳ねる
        double hop = t - emerge[i], bounce = hop < 9 ? Math.sin(hop / 9 * Math.PI) * (0.20 + 0.55 * r3[i]) : 0;
        double gx = ox[i], gy = oy[i] + 0.05 + bounce + 0.02 * Math.sin(t * 0.6 + r1[i] * 9), gz = oz[i];
        // 波紋の先が明るく光り、その後も、手から出る脈に合わせてほのかに光る
        double far = Math.hypot(gx - px, gz - pz), pulse = Math.sin((t - TOUCH) * 0.42 - far * 1.1);
        o[5] = Math.max(1.0 * Math.max(0, 1 - hop / 11), 0.26 + 0.30 * Math.max(0, pulse));
        if (t < leave[i]) {
            o[0] = gx;
            o[1] = gy;
            o[2] = gz;
            o[3] = size;
            return;
        }
        double q = clamp((t - join[i]) / RIDE), e = Math.pow(q, 1.25);
        path(snake[i], e, t, o);
        // 蛇の太さ: 頭と尾は細い。昇りながら捻れる
        double fat = 0.15 * Math.sqrt(r1[i]) * (0.45 + 0.9 * Math.sin(Math.PI * Math.min(1, e * 1.1))) * (part ? 1 : 1.35), w = r2[i] * 6.283 + t * 0.35;
        double ox_ = Math.cos(w) * fat, oy_ = Math.sin(w) * fat, oz_ = Math.sin(w * 1.3 + 2) * fat;
        o[0] += ox_;
        o[1] += Math.max(0.05 - (e < 0.1 ? 0.05 : 1), oy_);
        o[2] += oz_;
        if (t < join[i]) {
            // 地を這って、蛇の根元へ集まる
            double u = clamp((t - leave[i]) / Math.max(1, join[i] - leave[i])), s = u * u * (1.6 - 0.6 * u);
            double skip = Math.abs(Math.sin(u * (4 + 5 * r3[i]))) * 0.10 * (1 - u);
            o[0] = gx + (o[0] - gx) * s;
            o[1] = gy + (o[1] - gy) * s + skip;
            o[2] = gz + (o[2] - gz) * s;
            o[3] = size * (1 - 0.16 * s);
            return;
        }
        size *= 0.84;
        o[5] = Math.max(o[5] * (1 - 4 * e), 0.16 + 0.34 * Math.max(0, Math.sin(e * 14 - t * 0.55 + snake[i])));
        o[3] = size;
        if (part) {
            double[] h = new double[3];
            MizuchiBody.cell(i, cx, cy, cz, yawAt(t), h);
            double s = smooth((q - 0.62) / 0.38);
            o[0] += (h[0] - o[0]) * s;
            o[1] += (h[1] - o[1]) * s;
            o[2] += (h[2] - o[2]) * s;
            o[3] = size + (1 - size) * s;
            o[4] = 1 - smooth((q - 0.94) / 0.06);
            // はまった瞬間に光る。全部そろった時に、もう一度まとめて光る
            if (t >= end) o[5] = Math.max(0, 0.85 * (1 - (t - end) / 6));
            if (t >= FORM) o[5] = Math.max(o[5], 1 - (t - FORM) / 12);
        } else o[3] = size * (1 - smooth((q - 0.86) / 0.14));
    }

    /** 完成した瞬間、余った水が輪になって弾け飛ぶ */
    private void burst(int i, double t, double[] o) {
        double u = t - FORM;
        if (u < 0 || u > 18 || i % 4 != 0) return;
        double a = r1[i] * Math.PI * 2, v = 0.42 + 0.30 * r3[i], d = 0.5 + v * (1 - Math.pow(0.86, u)) / 0.14, up = (r2[i] - 0.35) * 0.30;
        o[0] = cx + Math.cos(a) * d;
        o[1] = cy + up * u - 0.012 * u * u;
        o[2] = cz + Math.sin(a) * d;
        o[3] = (0.28 + 0.28 * r3[i]) * (1 - smooth((u - 8) / 10));
        o[5] = 0.8 * (1 - u / 18);
    }

    /** 立方体にならない、細かい水を描く */
    public void buildExtra(double t, MizuchiBody.Out out) {
        if (t > FORM + 18) return;
        float yw = yawAt(t), c = (float) Math.cos(yw), s = (float) Math.sin(yw);
        double[] o = new double[6];
        for (int i = BODY; i < ALL; i++) {
            at(i, t, o);
            if (o[3] < 0.04) continue;
            float lx = MizuchiBody.ix(i % BODY) / 9F, ly = MizuchiBody.iy(i % BODY) / 9F, lz = MizuchiBody.iz(i % BODY) / 9F;
            MizuchiBody.box(o[0], o[1], o[2], MizuchiBody.CELL / 2 * o[3], c, s, lx, ly, lz, 1F, (float) o[5], out);
        }
    }

    // ------------------------------------------------------------------ カメラ

    /** カメラ: {場面の番号, 位置 xyz, 見る所 xyz, 画角, ついていく速さ, 揺れ} */
    public double[] camera(double t) {
        if (t < 17) {
            // 左前から胸もとへ寄る: 印を結ぶ
            double u = smooth(t / 17);
            return shot(0, 1.95 - 0.35 * u, -0.95 + 0.15 * u, 1.30, 0.15, -0.05, 1.32, 52, 0.3, 0);
        }
        if (t < 35) {
            // 左前の地面すれすれ: 屈んで突いた手と、走る波紋
            double u = smooth((t - 17) / 15);
            return shot(1, 2.45 - 0.25 * u, -1.65 + 0.15 * u, 0.40 + 0.08 * u, 0.3, -0.05, 0.95 - 0.40 * u, 56, 0.4, t >= TOUCH && t < TOUCH + 7 ? 1.5 * (1 - (t - TOUCH) / 7) : 0);
        }
        if (t < 59) {
            // 後ろの高い所から: 一面の地から水が染み出し、九つに集まる
            double u = smooth((t - 35) / 24);
            return shot(2, -3.9 - 1.0 * u, 2.7 - 1.1 * u, 2.5 + 1.3 * u, 1.0, -0.2, 0.55, 74, 0.3, 0);
        }
        if (t < 85) {
            // 正面の低い所から回りこむ: 水の蛇が巻き昇る
            double u = smooth((t - 59) / 26), a = Math.toRadians(-38 + 62 * u);
            return shot(3, 4.7 * Math.cos(a), 4.7 * Math.sin(a), 0.55, 0.2, 0, 1.55 + 0.35 * u, 70, 0.3, 0.10);
        }
        if (t < 109) {
            // 寄り: 一粒ずつ積み上がる
            double u = smooth((t - 85) / 17), a = Math.toRadians(52 - 34 * u), d = 2.7 - 0.55 * u + 0.5 * smooth((t - FORM) / 4);
            double h = cy - py;
            return shot(4, 0.75 + d * Math.cos(a), d * Math.sin(a), h + 0.75 - 0.35 * u, 0.75, 0, h - 0.05, 50, 0.35, t >= FORM && t < FORM + 7 ? 1.8 * (1 - (t - FORM) / 7) : 0);
        }
        // 引き: 主と、その脇に浮く匣
        double u = smooth((t - 109) / 30);
        return shot(5, 4.3 + 0.9 * u, -1.0, 0.75 + 0.15 * u, 0.7, 0.55, 1.75, 64, 0.2, 0);
    }

    /** 位置は、主から見た（前・右・上） */
    private double[] shot(int id, double f, double r, double u, double lf, double lr, double lu, double fov, double follow, double shake) {
        return new double[] {id, px + fx * f + sx * r, py + u, pz + fz * f + sz * r, px + fx * lf + sx * lr, py + lu, pz + fz * lf + sz * lr, fov, follow, shake};
    }
}
