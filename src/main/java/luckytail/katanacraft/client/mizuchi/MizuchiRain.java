package luckytail.katanacraft.client.mizuchi;

import java.util.Random;
import java.util.function.DoubleBinaryOperator;

/**
 * 「鎖蛇・水蛟ノ慈雨」の水。掲げた手の上に水が集まり（0〜CALL）、細い蛇になって螺旋を描きながら空へ昇り、
 * 高い所で弾けて雨雲（MizuchiCloud）を呼ぶ。雲からは雨が降りつづける。
 * どの粒も、時刻だけで位置が決まる。座標は世界の向きのまま、長さはブロック、時刻は tick。
 */
public final class MizuchiRain {
    /** 水を集める長さ（combat/MizuchiRainManager.CALL と同じ）・蛇の頭が雲の高さに着くまで */
    static final int CALL = 22, CLIMB = 15;
    /** 手の上に集まる水の高さ・雲の高さ（どちらも主の足もとから）・雲と雨の広さ（半径） */
    public static final double HAND = 2.75, HIGH = 17, RADIUS = 15;

    private static final int SNAKE = 760, SPLASH = 260, RING = 150, DROPS = 2000;
    /** 蛇の長さ（昇る tick のずれ） */
    private static final double BODY = 9;

    private final float[] r1 = new float[DROPS], r2 = new float[DROPS], r3 = new float[DROPS], r4 = new float[DROPS];

    public MizuchiRain(long seed) {
        Random r = new Random(seed);
        for (int i = 0; i < DROPS; i++) {
            r1[i] = r.nextFloat();
            r2[i] = r.nextFloat();
            r3[i] = r.nextFloat();
            r4[i] = r.nextFloat();
        }
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static double smooth(double v) {
        v = clamp(v);
        return v * v * (3 - 2 * v);
    }

    private static double wrap(double v, double n) {
        return v - Math.floor(v / n) * n;
    }

    /** 集まる水と、昇る蛇。x,y,z = 主の足もと（昇り始めた後は、その時の場所）、top = 雲の高さ、ex,ey,ez = 目（目の前の粒は小さくして、視界をふさがない）、t = 始めてからの tick */
    public void call(double t, double x, double y, double z, double top, double ex, double ey, double ez, MizuchiBody.Out o) {
        double climb = top - y - HAND;
        for (int i = 0; i < SNAKE; i++) {
            double s = (i + 0.5) / SNAKE;       // 体の中の場所（0 = 頭、1 = 尾）
            double u = t - CALL - s * BODY;
            float spin = (float) (r3[i] * 6.283 + t * 0.25);
            if (u < 0) {
                // 手の上の玉へ、渦を巻いて集まる
                double from = 11 * r4[i], q = clamp((t - from) / 9);
                if (q <= 0) continue;
                double e = smooth(q), a = r1[i] * 6.283 + t * 0.32 + (1 - e) * 2.4, h = 2 * r2[i] - 1, w = Math.sqrt(1 - h * h), ball = 0.42 * Math.cbrt(r3[i]) * (1 + 0.05 * Math.sin(t * 1.9 + i));
                double d = (2.4 + 2.2 * r3[i]) * (1 - e) + ball * w * e, py = (0.1 + 1.6 * r2[i]) * (1 - e) + (HAND + ball * h) * e;
                double px = x + Math.cos(a) * d, pz = z + Math.sin(a) * d, eye = Math.sqrt((px - ex) * (px - ex) + (y + py - ey) * (y + py - ey) + (pz - ez) * (pz - ez));
                box(px, y + py, pz, 0.058 * (0.7 + 0.6 * r1[i]) * smooth(q * 4) * smooth((eye - 0.5) / 1.1), spin, i, 0.35F, (float) (0.25 + 0.45 * e), o);
                continue;
            }
            double q = u / CLIMB;
            if (q >= 1) continue;
            // 昇る蛇: 頭は太く、尾は細い。うねりながら、大きな螺旋を描く
            double e = q * q * (1.6 - 0.6 * q), turn = e * 11 - 1.0, wide = 1.35 * smooth(q * 3) * (1 - 0.35 * q);
            double thick = (s < 0.10 ? 0.24 + 2.7 * s : 0.54 * Math.pow(1 - s, 0.6)) + 0.03, a = r1[i] * 6.283, h = Math.sqrt(r2[i]) * thick;
            double cx = Math.cos(turn) * wide, cz = Math.sin(turn) * wide;
            box(x + cx + Math.cos(a) * h, y + HAND + climb * e + (r3[i] - 0.5) * 0.5, z + cz + Math.sin(a) * h, 0.100 * (0.7 + 0.6 * r4[i]), spin, i, 0.10F,
                    (float) (s < 0.10 ? 0.85 : 0.25 + 0.5 * h / thick), o);
        }
    }

    /** 蛇が空で弾けたしぶき。age = 頭が着いてからの tick、x,y,z = 雲の真ん中（雲そのものは MizuchiCloud） */
    public void burst(double age, double x, double y, double z, MizuchiBody.Out o) {
        if (age < 0 || age > 22) return;
        double fly = 1 - Math.pow(0.86, age), k = 1 - smooth((age - 7) / 15);
        for (int i = 0; i < SPLASH; i++) {
            double h = 2 * r2[i] - 1, w = Math.sqrt(1 - h * h), a = r1[i] * 6.283, d = fly * (2 + 9 * r3[i]);
            box(x + Math.cos(a) * w * d, y + h * d * 0.42 - 0.012 * age * age, z + Math.sin(a) * w * d, (0.07 + 0.13 * r4[i]) * k, (float) (a + age * 0.1), i, 0.3F, (float) (0.35 + 0.6 * k), o);
        }
        // 水の輪
        for (int i = 0; i < RING; i++) {
            double a = (i + r1[i]) / RING * 6.283, d = RADIUS * 1.2 * (1 - Math.pow(0.84, age)) * (0.94 + 0.12 * r2[i]);
            box(x + Math.cos(a) * d, y - 0.6 + (r3[i] - 0.5) * 0.6, z + Math.sin(a) * d, 0.17 * (1 - age / 22), (float) a, i, 0.3F, (float) (0.95 * (1 - age / 22)), o);
        }
    }

    /**
     * 降る雨。粒は世界に固定された場所を落ちる（主や雲が動いても、つられて動かない）。
     * k = 強さ 0〜1、x,y,z = 雲の真ん中、ex,ey,ez = 目、tall = 雨の柱の長さ、ground = その柱で雨が当たる高さ（雨の落ちない所は大きな値）
     */
    public void rain(double time, double k, double x, double y, double z, double ex, double ey, double ez, double tall, DoubleBinaryOperator ground, MizuchiBody.Out o) {
        double L = RADIUS * 2, H = tall;
        for (int i = 0; i < DROPS * k; i++) {
            double px = wrap(r1[i] * 977 - x + RADIUS, L) + x - RADIUS, pz = wrap(r2[i] * 977 - z + RADIUS, L) + z - RADIUS;
            double dx = px - x, dz = pz - z, d = Math.sqrt(dx * dx + dz * dz) / RADIUS;
            if (d > 0.97) continue;
            // 目の前すぎる粒は、太い棒に見えるので省く
            double near = (px - ex) * (px - ex) + (pz - ez) * (pz - ez);
            if (near < 2.2) continue;
            double py = wrap(r3[i] * 977 - time * (0.95 + 0.30 * r4[i]) - (y - H), H) + y - H, g = ground.applyAsDouble(px, pz), h = 0.20 + 0.22 * r4[i];
            if (py - h < g || py + h > y - 0.4) continue;
            double w = 0.012 + 0.006 * smooth((near - 9) / 90);
            stick(px, py, pz, w, h, i, 0.25F + 0.45F * r2[i], o);
        }
    }

    private void box(double x, double y, double z, double h, float turn, int i, float loose, float glow, MizuchiBody.Out o) {
        if (h < 0.004) return;
        MizuchiBody.box(x, y, z, h, (float) Math.cos(turn), (float) Math.sin(turn), 0.2F + 0.6F * r1[i], 0.2F + 0.6F * r2[i], 0.2F + 0.6F * r3[i], loose, Math.min(1F, glow), o);
    }

    /** 縦に長い雨粒（上下の面は見えないので省く） */
    private void stick(double x, double y, double z, double w, double h, int i, float glow, MizuchiBody.Out o) {
        for (int q = 0; q < 6; q++) {
            int[] n = MizuchiBody.DIR[q];
            if (n[1] != 0) continue;
            for (int v = 0; v < 4; v++) {
                int[] e = MizuchiBody.FACE[q][v];
                o.v(x + e[0] * w, y + e[1] * h, z + e[2] * w, n[0], n[1], n[2], 0.5F, 0.5F, 0.5F, MizuchiBody.UV[v][0], MizuchiBody.UV[v][1], 0.55F, glow);
            }
        }
    }
}
