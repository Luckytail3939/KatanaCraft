package luckytail.katanacraft.client.meishi;

/**
 * 「冥糸・魂喰」の見た目。左手から伸びた魂の糸が敵に刺さり、脈に合わせて、ふくらんだ魂の塊が糸を伝って戻ってくる。
 * 最後は糸がぴんと張り、敵の体から魂が引き抜かれる。黒い芯（dark）と、紫の光（加算）を重ねて描く。
 * 座標は世界の向きのまま、長さはブロック、時刻は tick。
 */
public final class SoulDrain {
    /** 糸を放つ・刺さる・引き抜く・魂が届くまで（combat/TamaguiManager と同じ） */
    static final double SHOOT = 5, STAB = 13, RIP = 68, FLOW = 6;
    /** 1 体あたりの糸の数 */
    private static final int STRANDS = 3;

    /** 描く相手 */
    public interface Out {
        /** 太さのある線 */
        void line(double ax, double ay, double az, double bx, double by, double bz, double w, float r, float g, float b, float a);

        /** 十字に光る点（dark の時は呼ばれない） */
        void spark(double x, double y, double z, double r, float a);
    }

    /** 1 体の敵に刺した糸 */
    public static final class Line {
        /** 刺さっている所（敵の体の真ん中）と、敵の大きさ */
        public double x, y, z, size = 1;
        /** 吸った時刻と、その重さ（1 = ひと脈、3 = 引き抜き） */
        public final double[] beat = new double[12], load = new double[12];
        public int beats;
        /** 糸が切れた時刻（まだなら負） */
        public double cut = -1;
        final int seed;

        public Line(int seed) {
            this.seed = seed;
        }

        public void beat(double t, double weight) {
            int i = beats++ % beat.length;
            beat[i] = t;
            load[i] = weight;
        }
    }

    private SoulDrain() {}

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static double smooth(double v) {
        v = clamp(v);
        return v * v * (3 - 2 * v);
    }

    private static double hash(int n) {
        double v = Math.sin(n * 127.1 + 11.7) * 43758.5453;
        return v - Math.floor(v);
    }

    /** 左の手のひら {右, 上, 前}（体の動き tamagui に合わせる） */
    public static double[] hand(double t) {
        double[][] k = {{3, .10, 1.06, .34}, {6, -.12, 1.34, .74}, {19, -.12, 1.34, .72}, {66, -.12, 1.32, .76}, {69, -.50, 1.22, -.02}, {72, -.50, 1.20, -.04}, {76, -.02, 1.26, .34}, {99, -.03, 1.25, .34}};
        int i = 0;
        while (i < k.length - 2 && t > k[i + 1][0]) i++;
        double u = smooth((t - k[i][0]) / (k[i + 1][0] - k[i][0])), pull = 0;
        if (t > 19 && t < 65) {
            double c = (t - 19) % 8;
            pull = c < 2 ? smooth(c / 2) : 1 - smooth((c - 2) / 4);
        }
        return new double[] {k[i][1] + (k[i + 1][1] - k[i][1]) * u - 0.05 * pull, k[i][2] + (k[i + 1][2] - k[i][2]) * u - 0.03 * pull, k[i][3] + (k[i + 1][3] - k[i][3]) * u - 0.18 * pull};
    }

    /** 糸 1 体分。h = 手、t = 始めてからの tick */
    public static void thread(Line l, double t, double hx, double hy, double hz, boolean dark, Out o) {
        double dx = l.x - hx, dy = l.y - hy, dz = l.z - hz, len = Math.sqrt(dx * dx + dy * dy + dz * dz), flat = Math.max(1e-3, Math.sqrt(dx * dx + dz * dz));
        double sx = -dz / flat, sz = dx / flat;       // 横の向き
        // 吸う瞬間と、引き抜く前は、糸が張る
        double pull = smooth((t - RIP + 5) / 4), throb = 0;
        for (int i = 0; i < Math.min(l.beats, l.beat.length); i++) if (t >= l.beat[i]) throb = Math.max(throb, Math.exp(-(t - l.beat[i]) / 2.2));
        double slack = (1 - 0.75 * throb) * (1 - 0.95 * pull), rip = t < RIP ? 0 : smooth((t - RIP) / FLOW), off = l.cut < 0 ? 0 : clamp((t - l.cut) / 9);
        if (off >= 1 || t >= RIP + FLOW) {
            return;
        }
        int n = (int) Math.max(18, Math.min(60, 14 + len * 4));
        for (int j = 0; j < STRANDS; j++) {
            double tip = clamp((t - SHOOT - 0.7 * j) / (STAB - SHOOT - 1.4)), far = (1 - (1 - tip) * (1 - tip)) * (1 - rip);
            if (far <= 0.01) continue;
            double a0 = hash(l.seed * 7 + j) * 6.283, bow = (0.25 + 0.075 * len) * slack, side = (j - 1) * (0.30 + 0.05 * len) * slack + (hash(l.seed + 40) - 0.5) * 0.5 * slack;
            double px = hx, py = hy, pz = hz;
            for (int i = 1; i <= n; i++) {
                double u = far * i / n, arch = Math.sin(Math.PI * u), wig = 0.09 * slack + 0.02, w1 = Math.sin(u * len * 1.9 - t * 0.55 + a0), w2 = Math.cos(u * len * 1.4 + t * 0.41 + a0 * 2);
                double q = arch * (side + wig * w1), v = arch * (bow * (j == 1 ? 1.15 : 0.7) + wig * w2) - off * off * 1.4 * Math.sin(Math.PI * u);
                double x = hx + dx * u + sx * q, y = hy + dy * u + v, z = hz + dz * u + sz * q;
                // 魂の塊が通る所は、ふくらむ
                double swell = 0;
                for (int b = 0; b < Math.min(l.beats, l.beat.length); b++) {
                    double e = (t - l.beat[b] - 0.6 * Math.abs(j - 1)) / FLOW;
                    if (e > 0 && e < 1) swell += (0.6 + 0.4 * l.load[b]) * Math.exp(-Math.pow((u - (1 - e * e * (1.4 - 0.4 * e))) * len / 0.34, 2));
                }
                float al = (float) ((1 - off) * (0.55 + 0.45 * Math.min(1, 4 * (1 - u) + 0.3)));
                double thin = (j == 1 ? 1 : 0.65) * (0.45 + 0.55 * smooth(u * len / 1.6));      // 手もとでは細くまとまる
                if (dark) o.line(px, py, pz, x, y, z, (0.028 + 0.135 * swell) * thin, 0.05F, 0F, 0.08F, 0.88F * al);
                else {
                    o.line(px, py, pz, x, y, z, (0.042 + 0.17 * swell) * thin, 0.48F, 0.18F, 0.95F, (float) (0.30 + 0.25 * throb) * al);
                    o.line(px, py, pz, x, y, z, (0.009 + 0.070 * swell) * thin, 0.93F, 0.84F, 1F, 0.90F * al);
                }
                px = x;
                py = y;
                pz = z;
            }
            if (!dark) o.spark(px, py, pz, t < STAB ? 0.16 : t < RIP ? 0.10 : 0.02 + 0.08 * smooth(far * len / 6), (float) (0.9 * (1 - off)));
            // 引き抜かれた魂: 糸の先に付いて、尾を引きながら戻る
            if (j == 1 && t >= RIP) ghost(l, t, 0.10 + 0.90 * smooth(far * len / 4.5), px, py, pz, dx / len, dy / len, dz / len, dark, o);
        }
        if (t >= STAB - 1 && rip <= 0) wound(l, t, throb, 1 - off, dx / len, dy / len, dz / len, dark, o);
        if (t >= RIP && t < RIP + 6) wound(l, t, 1.6, 1 - (t - RIP) / 6, dx / len, dy / len, dz / len, dark, o);
    }

    /** 刺さった所に開く、小さな巣。脈ごとに広がり、敵の体じゅうから、筋になった魂が集まってくる */
    private static void wound(Line l, double t, double throb, double k, double dx, double dy, double dz, boolean dark, Out o) {
        double open = smooth((t - STAB + 1) / 3) * k, r = (0.26 + 0.14 * l.size) * (1 + 0.35 * throb) * open;
        if (r < 0.02) return;
        double f = Math.max(1e-3, Math.sqrt(dx * dx + dz * dz)), sx = -dz / f, sz = dx / f, ux = -dx * dy / f, uy = f, uz = -dz * dy / f;
        double cx = l.x - dx * 0.28 * l.size, cy = l.y - dy * 0.28 * l.size, cz = l.z - dz * 0.28 * l.size;
        int spokes = 8;
        for (int i = 0; i < spokes; i++) {
            double a = i * 6.2832 / spokes + l.seed + t * 0.02, b = a + 6.2832 / spokes, ca = Math.cos(a), sa = Math.sin(a), cb = Math.cos(b), sb = Math.sin(b), rr = r * (0.8 + 0.4 * hash(l.seed + i));
            float al = (float) (dark ? 0.85 * k : (0.55 + 0.4 * Math.min(1, throb)) * k);
            float cr = dark ? 0.05F : 0.78F, cg = dark ? 0F : 0.50F, cb2 = dark ? 0.08F : 1F;
            double w = dark ? 0.020 : 0.009;
            o.line(cx, cy, cz, cx + (sx * ca + ux * sa) * rr, cy + uy * sa * rr, cz + (sz * ca + uz * sa) * rr, w, cr, cg, cb2, al);
            for (double q : new double[] {0.42, 0.78}) o.line(cx + (sx * ca + ux * sa) * r * q, cy + uy * sa * r * q, cz + (sz * ca + uz * sa) * r * q,
                    cx + (sx * cb + ux * sb) * r * q, cy + uy * sb * r * q, cz + (sz * cb + uz * sb) * r * q, w * 0.8, cr, cg, cb2, al * 0.8F);
        }
        if (dark) return;
        o.spark(cx, cy, cz, 0.09 + 0.07 * throb * open, (float) k);
        for (int i = 0; i < 9; i++) {
            double c = (hash(l.seed * 3 + i) + t * 0.055) % 1, a = hash(l.seed + i * 5) * 6.283 + c * 2.2, h = (hash(l.seed + i * 9) - 0.5) * 1.9 * l.size, d = 0.75 * l.size * (1 - c * c);
            double x0 = l.x + Math.cos(a) * d, y0 = l.y + h * (1 - c * c), z0 = l.z + Math.sin(a) * d, x1 = x0 + (cx - x0) * 0.30, y1 = y0 + (cy - y0) * 0.30, z1 = z0 + (cz - z0) * 0.30;
            o.line(x0, y0, z0, x1, y1, z1, 0.012, 0.72F, 0.42F, 1F, (float) (0.8 * k * Math.sin(Math.PI * c)));
        }
    }

    /** 引き抜かれた魂の塊。k = 大きさ（手に近づくほど、小さくまとまる） */
    private static void ghost(Line l, double t, double k, double x, double y, double z, double dx, double dy, double dz, boolean dark, Out o) {
        double f = Math.max(1e-3, Math.sqrt(dx * dx + dz * dz)), sx = -dz / f, sz = dx / f;
        for (int i = 0; i < 14; i++) {
            double a = i * 0.4488 + t * 0.5, r = 0.21 * (0.6 + 0.4 * l.size) * (i % 2 == 0 ? 1 : 0.55) * k, qx = sx * Math.cos(a) * r, qy = Math.sin(a) * r, qz = sz * Math.cos(a) * r, tail = (0.6 + 0.8 * hash(l.seed + i)) * k;
            o.line(x + qx, y + qy, z + qz, x + dx * tail + qx * 0.2, y + dy * tail + qy * 0.2 + 0.05, z + dz * tail + qz * 0.2, (dark ? 0.062 : 0.026) * k, dark ? 0.05F : 0.70F, dark ? 0F : 0.42F, dark ? 0.08F : 1F, dark ? 0.7F : 0.65F);
        }
        if (!dark) o.spark(x, y, z, 0.20 * k * k, 1F);
    }

    /** 主の足もとの巣（薄い紫の、透ける巣）。光の波が、外から中へ流れこむ。end = 消え始める時刻。位置は足もとから */
    public static void web(double t, double end, SilkWeb.Out o) {
        double open = smooth(t / 8) * (1 - smooth((t - end) / 10));
        SilkWeb.draw(2.5 * (0.4 + 0.6 * open), t * 0.004, 13, 6, 5, 1.2 * (1 - (t * 0.05) % 1), 0.7, 0, t, open, false, o);
    }

    /**
     * 主のまわり: 届いた魂が胸へ吸い込まれる光。fed = 魂が届いた時刻（無ければ負）、load = その重さ、
     * inside = 自分の一人称（視界をふさぐ光を出さない）
     */
    public static void self(double t, double x, double y, double z, double cx, double cy, double cz, double fed, double load, boolean inside, boolean dark, Out o) {
        double since = t - fed;
        if (inside || fed < 0 || since < 0 || since > 9) return;
        double k = 1 - since / 9, big = 0.7 + 0.3 * load;
        // 胸へ吸い込まれる筋と、体を包んで立ちのぼる光
        for (int i = 0; i < 16; i++) {
            double a = i * 0.3927 + hash(i) * 0.3, h = (hash(i * 3) - 0.5) * 1.5, d = 0.95 * big * Math.pow(k, 1.5) + 0.08, e = d * 0.55;
            o.line(cx + Math.cos(a) * d, cy + h * d, cz + Math.sin(a) * d, cx + Math.cos(a + 0.35) * e, cy + h * e, cz + Math.sin(a + 0.35) * e, dark ? 0.024 * big : 0.012 * big,
                    dark ? 0.05F : 0.80F, dark ? 0F : 0.55F, dark ? 0.08F : 1F, (float) ((dark ? 0.7 : 0.9) * k));
        }
        if (dark) return;
        o.spark(cx, cy, cz, 0.24 * big * k, (float) k);
        for (int i = 0; i < 12; i++) {
            double a = i * 0.5236 + 0.4, r = 0.42 + 0.12 * hash(i + 60), up = since * (0.10 + 0.08 * hash(i + 20)) * big;
            o.line(x + Math.cos(a) * r, y + 0.1 + up, z + Math.sin(a) * r, x + Math.cos(a) * r, y + 0.5 + up * 1.6 + 0.4 * hash(i), z + Math.sin(a) * r, 0.014, 0.66F, 0.36F, 1F, (float) (0.75 * k));
        }
    }
}
