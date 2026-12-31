package luckytail.katanacraft.client.meishi;

/**
 * 冥糸の技で、地面に張る蜘蛛の巣（蜘蛛陣・絡新婦・魂喰で共通）。
 * 薄い紫の細い糸と、糸の間に張った、ごく薄い紫の膜。黒い縁や強い光は使わず、地面が透けて見えるようにする。外へ行くほど消えていく。
 * 色と濃さは、下の値を変えれば、すべての技でそろって変わる。
 */
public final class SilkWeb {
    private SilkWeb() {}

    /** 糸の色・膜の色 */
    static final float[] SILK = {0.80F, 0.58F, 1.00F}, FILM = {0.56F, 0.24F, 1.00F};
    /** 絡新婦の巣の、糸の色・膜の色（赤みのある紫） */
    static final float[] SILK_RED = {0.91F, 0.58F, 0.94F}, FILM_RED = {0.74F, 0.24F, 0.80F};
    /** 糸の濃さ・膜の濃さ（0〜1） */
    static final float SILK_A = 0.44F, FILM_A = 0.17F;

    /** 描く相手（四角形の頂点を 4 つずつ渡す。位置は巣の真ん中から） */
    public interface Out {
        void v(double x, double y, double z, float r, float g, float b, float a);
    }

    /** 色だけを、絡新婦の赤みのある紫に置きかえる */
    public static Out red(Out o) {
        return (x, y, z, r, g, b, a) -> {
            float[] c = g == SILK[1] ? SILK_RED : FILM_RED;
            o.v(x, y, z, c[0], c[1], c[2], a);
        };
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static double hash(int n) {
        double v = Math.sin(n * 91.7 + 3.1) * 43758.5453;
        return v - Math.floor(v);
    }

    /**
     * @param radius 巣の半径（この外へも、糸の端が少しだけ伸びて消える）
     * @param rot    向き（ラジアン）
     * @param wave   光の波がいる所（0 = 中心、1 = 縁。負なら無し）、glow = その強さ 0〜1
     * @param shake  震え 0〜1（反撃した瞬間など）、now = 時刻（tick）
     * @param alpha  全体の濃さ 0〜1
     * @param rough  遠い時など、細かい所を省く
     */
    public static void draw(double radius, double rot, int spokes, int rings, int seed, double wave, double glow, double shake, double now, double alpha, boolean rough, Out o) {
        if (alpha < 0.01 || radius < 0.05) return;
        double[] ang = new double[spokes + 1], reach = new double[spokes + 1];
        for (int s = 0; s < spokes; s++) {
            ang[s] = rot + (s + 0.34 * (hash(seed + s) - 0.5)) * 6.283185 / spokes;        // 間隔を少し不ぞろいに
            reach[s] = 1.10 + 0.16 * hash(seed + s + 50);
        }
        ang[spokes] = ang[0] + 6.283185;
        reach[spokes] = reach[0];
        double[] at = new double[rings + 1];
        for (int k = 1; k <= rings; k++) at[k] = Math.pow(k / (double) rings, 1.12);        // 内側ほど、輪の間がせまい
        int cut = rough ? 2 : 4;
        double thin = 0.0085 + 0.0018 * radius;
        for (int s = 0; s < spokes; s++) {
            double a0 = ang[s], a1 = ang[s + 1];
            for (int k = 1; k <= rings; k++) {
                double in = at[k - 1], out = at[k], tone = 0.45 + 0.75 * hash(seed + s * 13 + k * 7);
                for (int i = 0; i < cut; i++) {
                    double u0 = i / (double) cut, u1 = (i + 1) / (double) cut, b0 = a0 + (a1 - a0) * u0, b1 = a0 + (a1 - a0) * u1;
                    double i0 = in * sag(u0), i1 = in * sag(u1), e0 = out * sag(u0), e1 = out * sag(u1);
                    // 膜: 一目ごとに濃さがちがう。中ほどが濃く、縁で消える
                    double fi = film(in) * tone + light(in, wave, glow) * 0.10, fe = film(out) * tone + light(out, wave, glow) * 0.10;
                    v(b0, i0 * radius, 0, FILM, fi * alpha, o);
                    v(b1, i1 * radius, 0, FILM, fi * alpha, o);
                    v(b1, e1 * radius, 0, FILM, fe * alpha, o);
                    v(b0, e0 * radius, 0, FILM, fe * alpha, o);
                    // 横糸: 中心へ少したるむ
                    double y0 = 0.05 * shake * Math.sin(now * 2 + k + s + u0 * 3), y1 = 0.05 * shake * Math.sin(now * 2 + k + s + u1 * 3);
                    double al = (fade(out) * (0.72 + 0.4 * hash(seed + s * 5 + k * 3)) * SILK_A + light(out, wave, glow) * 0.38 + 0.25 * shake) * alpha;
                    thread(b0, e0 * radius, y0, b1, e1 * radius, y1, thin * 0.75, al, al, o);
                }
            }
            // 縦糸: 縁の外で細く消える
            int n = rough ? 2 : 6;
            for (int i = 0; i < n; i++) {
                double q0 = reach[s] * i / n, q1 = reach[s] * (i + 1) / n;
                thread(a0, q0 * radius, 0, a0, q1 * radius, 0, thin * (1.15 - 0.55 * q0), line(q0, reach[s], wave, glow, shake) * alpha, line(q1, reach[s], wave, glow, shake) * alpha, o);
            }
        }
    }

    /** 空の門から垂れる糸（少し揺れる）。f = 垂れた割合 0〜1。地面に近いほど細く、淡くなる */
    public static void hang(double ax, double ay, double az, double bx, double by, double bz, double f, double now, int seed, double wide, double alpha, Out o) {
        int n = 8;
        double px = ax, py = ay, pz = az;
        for (int j = 1; j <= n; j++) {
            double u = j / (double) n * f, sway = Math.sin(now * 0.08 + seed + u * 3) * 0.25 * Math.sin(u * Math.PI);
            double x = ax + (bx - ax) * u + sway, y = ay + (by - ay) * u, z = az + (bz - az) * u + sway * 0.6;
            link(px, py, pz, x, y, z, wide * (1 - 0.35 * u), alpha * (1 - 0.25 * u), o);
            px = x;
            py = y;
            pz = z;
        }
    }

    /** 2 点を結ぶ巣の糸（絡新婦の、巣と巣の間）。細い芯と、淡いにじみ。位置は同じ原点から */
    public static void link(double ax, double ay, double az, double bx, double by, double bz, double wide, double alpha, Out o) {
        for (int pass = 0; pass < 2; pass++) {
            double w = pass == 0 ? wide * 4 : wide;
            float[] c = pass == 0 ? FILM : SILK;
            float a = (float) (alpha * (pass == 0 ? 0.11 : SILK_A * 0.8));
            double dx = bx - ax, dz = bz - az, l = Math.max(1e-6, Math.sqrt(dx * dx + dz * dz)), sx = -dz / l * w, sz = dx / l * w;
            // 上から見える面と、横から見える面
            o.v(ax - sx, ay, az - sz, c[0], c[1], c[2], a);
            o.v(bx - sx, by, bz - sz, c[0], c[1], c[2], a);
            o.v(bx + sx, by, bz + sz, c[0], c[1], c[2], a);
            o.v(ax + sx, ay, az + sz, c[0], c[1], c[2], a);
            o.v(ax, ay - w, az, c[0], c[1], c[2], a);
            o.v(bx, by - w, bz, c[0], c[1], c[2], a);
            o.v(bx, by + w, bz, c[0], c[1], c[2], a);
            o.v(ax, ay + w, az, c[0], c[1], c[2], a);
        }
    }

    /** 淡い輪（張った時・反撃した時に広がる波）。内側へなだらかに消える */
    public static void ripple(double radius, double wide, double alpha, Out o) {
        if (alpha < 0.01 || radius < 0.05) return;
        int n = 56;
        for (int i = 0; i < n; i++) {
            double a0 = i * 6.283185 / n, a1 = (i + 1) * 6.283185 / n, in = Math.max(0, radius - wide);
            v(a0, in, 0.004, FILM, 0, o);
            v(a1, in, 0.004, FILM, 0, o);
            v(a1, radius, 0.004, SILK, alpha, o);
            v(a0, radius, 0.004, SILK, alpha, o);
        }
    }

    private static double sag(double u) {
        return 1 - 0.115 * Math.sin(Math.PI * u);
    }

    /** 膜の濃さ */
    private static double film(double q) {
        return FILM_A * (0.75 + 0.35 * Math.sin(Math.PI * clamp(q))) * (1 - Math.pow(clamp(q), 2.6));
    }

    /** 糸の濃さ（外へ行くほど薄い） */
    private static double fade(double q) {
        return 1 - 0.62 * clamp(q) * clamp(q);
    }

    private static double line(double q, double end, double wave, double glow, double shake) {
        return (fade(q) * SILK_A * 1.1 + light(q, wave, glow) * 0.34 + 0.25 * shake) * clamp((end - q) / 0.22);
    }

    private static double light(double q, double wave, double glow) {
        if (wave < 0) return 0;
        double d = (q - wave) / 0.17;
        return glow * Math.exp(-d * d);
    }

    private static void v(double a, double r, double y, float[] c, double al, Out o) {
        o.v(Math.cos(a) * r, y, Math.sin(a) * r, c[0], c[1], c[2], (float) clamp(al));
    }

    /** 地面に寝かせた細い糸 */
    private static void thread(double a0, double r0, double y0, double a1, double r1, double y1, double w, double al0, double al1, Out o) {
        double x0 = Math.cos(a0) * r0, z0 = Math.sin(a0) * r0, x1 = Math.cos(a1) * r1, z1 = Math.sin(a1) * r1, dx = x1 - x0, dz = z1 - z0, l = Math.sqrt(dx * dx + dz * dz);
        if (l < 1e-6) return;
        double sx = -dz / l * w, sz = dx / l * w;
        float p = (float) clamp(al0), q = (float) clamp(al1);
        o.v(x0 - sx, y0 + 0.006, z0 - sz, SILK[0], SILK[1], SILK[2], p);
        o.v(x1 - sx, y1 + 0.006, z1 - sz, SILK[0], SILK[1], SILK[2], q);
        o.v(x1 + sx, y1 + 0.006, z1 + sz, SILK[0], SILK[1], SILK[2], q);
        o.v(x0 + sx, y0 + 0.006, z0 + sz, SILK[0], SILK[1], SILK[2], p);
    }
}
