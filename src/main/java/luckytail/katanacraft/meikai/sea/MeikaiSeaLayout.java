package luckytail.katanacraft.meikai.sea;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 冥界第二層「冥海（めいかい）」の形。第一層の大穴・大断層から落ちた水が、すべてここにたまっている。
 * <pre>
 *                      ／￣＼  ← 4段目（小さな葉）
 *                ╲＿＿＿＿＿＿／ ← 3段目        茎
 *        ╲＿＿＿＿＿＿＿｜＿＿＿＿＿＿／ ← 2段目
 *  ╲＿＿＿＿＿＿＿＿＿＿＿｜＿＿＿＿＿＿＿＿＿＿／ ← 1段目（大きな葉）。縁からぐるりと滝
 *   ┊滝                ┃                滝┊
 *  ～～～～～～～～～～～～根元の島～～～～～～～～～～～～～～  冥海
 * </pre>
 * <ul>
 *   <li>皿（葉）: 岩のようになった、太古の巨大な植物の化石の葉。おわん形で、水がたまり、縁からあふれて滝になる。
 *       下は空いていて、滝をくぐって葉の下へ入れる。1段目の葉の下には茎の根元の島がある（将来の漁村の場所）。</li>
 *   <li>上の段ほど小さな葉。上の葉は下の葉の上に立つ茎の先にあって、その滝は下の葉の水へ落ちる。4段。</li>
 *   <li>大皿: 中心から半径およそ 4000 の海。水面は {@link #SEA_Y} の1つ下まで。外は山並み、北に門の谷。</li>
 *   <li>カロンの船着き場: 中央の葉の南、海に浮かぶ岩の小島の岩屋。</li>
 * </ul>
 */
public final class MeikaiSeaLayout {
    private MeikaiSeaLayout() {}

    public static final int MIN_Y = 0, HEIGHT = 384;
    /** ノイズ設定の sea_level。海の水はこの1つ下（63）まで */
    public static final int SEA_Y = 64;
    public static final double R_DISH = 4000, R_END = 4800;
    /** 門の谷の向き（北 = -z） */
    public static final double GATE_ANG = -Math.PI / 2;
    /** 門の広場（谷の奥）までの、山のふもとからの距離 */
    public static final double GATE_DEPTH = 480;

    // ================================================================== 葉（皿）

    /**
     * 1枚の葉（おわん形の皿）。
     * top = 水面, depth = 中心の水の深さ, thick = 中心の厚み, stemR = 茎の太さ（半径）,
     * parent = 茎が立っている下の葉（-1 なら海の底から）, layer = 段（1〜4）
     */
    public record Leaf(double cx, double cz, double r, int top, double depth, double thick, double stemR, int parent, int layer, int seed) {}

    public static final Leaf[] LEAVES;
    /** 中央の葉（カロンの船着き場のそば） */
    public static final int CENTER = 0;

    static {
        List<Leaf> out = new ArrayList<>();
        Random rnd = new Random(0x5EA1EAFL);
        // 1段目: 大きな葉。中央の葉は固定、ほかは海に散らばる
        out.add(leaf(0, 60, 500, 160, -1, 1, 11));
        double[] dock = dockMouth(out.get(0));
        int tries = 0;
        while (out.size() < 8 && tries++ < 4000) {
            double a = rnd.nextDouble() * Math.PI * 2, d = 900 + rnd.nextDouble() * 2300;
            double r = 360 + rnd.nextDouble() * 170;
            double x = Math.cos(a) * d, z = Math.sin(a) * d;
            if (d + r > shoreRadius(a) - 350) continue;
            boolean ok = Math.hypot(x - dock[0], z - dock[1]) > r + 260;
            if (Math.abs(wrap(a - GATE_ANG)) < 0.25) ok = false;  // 門の谷の正面は空ける
            for (Leaf o : out) {
                if (o.layer == 1 && Math.hypot(o.cx - x, o.cz - z) < o.r + r + 260) ok = false;
            }
            if (ok) out.add(leaf(x, z, r, 150 + rnd.nextInt(16), -1, 1, rnd.nextInt(1000)));
        }
        // 2〜4段目: 下の葉の上に、茎の先の小さな葉
        for (int layer = 2; layer <= 4; layer++) {
            int n = out.size();
            for (int pi = 0; pi < n; pi++) {
                Leaf p = out.get(pi);
                if (p.layer != layer - 1) continue;
                int want = layer == 2 ? (p.r > 450 ? 2 : 1 + rnd.nextInt(2)) : (rnd.nextDouble() < (layer == 3 ? 0.85 : 0.65) ? 1 : 0);
                if (pi == CENTER) want = 2;
                if (layer > 2 && p.parent >= 0 && isCenterLine(out, pi)) want = 1; // 中央は4段そろえる
                int placed = 0;
                for (int t = 0; t < 400 && placed < want; t++) {
                    double r = p.r * (want >= 2 ? 0.27 + rnd.nextDouble() * 0.07 : 0.38 + rnd.nextDouble() * 0.14);
                    double room = p.r * 0.86 - r * 1.12 - 6;
                    if (room <= 0) continue;
                    double a = rnd.nextDouble() * Math.PI * 2, d = rnd.nextDouble() * room;
                    double x = p.cx + Math.cos(a) * d, z = p.cz + Math.sin(a) * d;
                    boolean ok = true;
                    for (Leaf o : out) {
                        if (o.parent == pi && Math.hypot(o.cx - x, o.cz - z) < o.r * 1.12 + r * 1.12 + 20) ok = false;
                    }
                    if (!ok) continue;
                    out.add(leaf(x, z, r, p.top + 42 + rnd.nextInt(10), pi, layer, rnd.nextInt(1000)));
                    placed++;
                }
            }
        }
        LEAVES = out.toArray(new Leaf[0]);
    }

    /** 中央の葉から続く、最初の子の並び（4段までそろえる） */
    private static boolean isCenterLine(List<Leaf> out, int idx) {
        while (idx >= 0) {
            if (idx == CENTER) return true;
            int p = out.get(idx).parent;
            // 親の最初の子だけ
            for (int i = 0; i < out.size(); i++) {
                if (out.get(i).parent == p) {
                    if (i != idx) return false;
                    break;
                }
            }
            idx = p;
        }
        return false;
    }

    private static Leaf leaf(double x, double z, double r, int top, int parent, int layer, int seed) {
        return new Leaf(x, z, r, top, 6 + 0.07 * r, 3 + 0.012 * r, 3 + 0.045 * r, parent, layer, seed);
    }

    /** 葉の縁の半径（ゆるい切れこみのある、葉の形） */
    public static double leafRadius(Leaf l, double ang) {
        double s = l.seed;
        return l.r * (1 + 0.05 * Math.sin(3 * ang + s) + 0.03 * Math.sin(5 * ang + 2 * s) + 0.015 * Math.sin(11 * ang + 0.5 * s)
                + 0.006 * Math.sin(29 * ang + s * 1.3));
    }

    /** 葉の中の、水の底（上の面）の高さ。q = 中心からの距離 / 縁の半径 */
    private static double leafFloor(Leaf l, double q, double x, double z) {
        double bowl = Math.pow(Math.max(0, 1 - q * q), 0.9);
        double n = (vnoise(x / 30.0, z / 30.0, l.seed) - 0.5) * Math.min(3, l.depth * 0.2) * bowl;
        return l.top - 1 - l.depth * bowl + n;
    }

    /** 葉の裏（下の面）の高さ。葉脈が筋になって下へ張り出す */
    private static double leafUnder(Leaf l, double q, double ang, double floor) {
        double bowl = Math.max(0, 1 - q * q);
        double th = l.thick * (0.4 + 0.6 * bowl);
        double vein = q > 0.08 ? Math.pow(Math.abs(Math.cos(ang * 4.5 + l.seed)), 24) * Math.min(4, l.thick * 0.5) * Math.min(1, (1 - q) * 6) : 0;
        return floor - th - vein;
    }

    /** 葉の中心の裏の高さ（茎がつながる所） */
    public static double underCenter(Leaf l) {
        return l.top - 1 - l.depth - l.thick;
    }

    // ================================================================== カロンの船着き場

    /** 船着き場の岩屋の入口（中央の葉の南、縁から少し離れた海）。x,z */
    public static double[] dockMouth() {
        return dockMouth(LEAVES[CENTER]);
    }

    private static double[] dockMouth(Leaf c) {
        return new double[]{Math.round(c.cx), Math.floor(c.cz + leafRadius(c, Math.PI / 2) + 95)};
    }

    /** 船着き場の岩の小島の高さ（岩屋が岩にうずまるように。入口の前は海）。島でなければ -1 */
    private static double dockIslet(double x, double z) {
        double[] m = dockMouth();
        double dx = (x - m[0]) / 70.0, dz = (z - (m[1] - 44)) / 40.0;
        double rho = dx * dx + dz * dz;
        if (rho >= 1) return -1;
        return SEA_Y - 4 + 62 * Math.sqrt(1 - rho) + (vnoise(x / 9.0, z / 9.0, 77) - 0.5) * 6;
    }

    // ================================================================== 列ごとの形

    /** ある列 (x,z) の形。岩は「地面」と、その上に浮かぶいくつかの区間（葉・茎） */
    public static final class Column {
        public static final int MAX = 16;
        /** 地面の一番上（海の底・島・山） */
        public double ground;
        /** 浮かんでいる岩の区間 [lo, hi] */
        public final double[] lo = new double[MAX], hi = new double[MAX];
        public int n;
        /** 葉にたまる水 [from, to]（ブロックの高さ） */
        public final int[] wLo = new int[MAX], wHi = new int[MAX];
        public int wn;
        /** 縁から落ちる滝 [下の端, 上の端] */
        public final int[] fLo = new int[MAX], fHi = new int[MAX];
        public int fn;
        /** 0 = 海, 1 = 葉の下・上, 2 = 山, 3 = 門の谷 */
        public int region;

        public boolean solid(int y) {
            if (y <= Math.floor(ground + 0.5)) return true;
            for (int i = 0; i < n; i++) {
                if (y >= Math.floor(lo[i] + 0.5) && y <= Math.floor(hi[i] + 0.5)) return true;
            }
            return false;
        }

        void add(double a, double b) {
            if (n < MAX && b >= a) {
                lo[n] = a;
                hi[n] = b;
                n++;
            }
        }
    }

    private static final ThreadLocal<Column> CACHE = ThreadLocal.withInitial(Column::new);
    private static final ThreadLocal<long[]> CACHE_KEY = ThreadLocal.withInitial(() -> new long[]{Long.MIN_VALUE});

    /** 同じ列を何度も聞かれるので、スレッドごとに直前の1列を覚えておく */
    public static Column column(int x, int z) {
        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        long[] k = CACHE_KEY.get();
        Column c = CACHE.get();
        if (k[0] != key) {
            compute(x + 0.5, z + 0.5, c);
            k[0] = key;
        }
        return c;
    }

    public static void compute(double x, double z, Column c) {
        c.n = 0;
        c.wn = 0;
        c.fn = 0;
        double r = Math.sqrt(x * x + z * z);
        double ang = Math.atan2(z, x);
        c.region = 0;
        c.ground = seabed(x, z, r, ang, c);
        double isl = dockIslet(x, z);
        if (isl > c.ground) c.ground = isl;

        int falls = 0;
        int[] fallTop = new int[6];
        for (Leaf l : LEAVES) {
            double dx = x - l.cx, dz = z - l.cz;
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d > l.r * 1.12 + 6) continue;
            double a = Math.atan2(dz, dx);
            double ra = leafRadius(l, a);
            // 茎（根元から葉の裏まで。上と下は広がって、なめらかにつながる）
            double sr = l.stemR + Math.sin(a * 7 + l.seed) * 0.6;
            if (d < sr * 2.6) {
                double base;
                if (l.parent < 0) base = c.ground;
                else {
                    Leaf p = LEAVES[l.parent];
                    double pd = Math.hypot(x - p.cx, z - p.cz);
                    base = leafFloor(p, pd / leafRadius(p, Math.atan2(z - p.cz, x - p.cx)), x, z);
                }
                double top = underCenter(l) + 1;
                if (d < sr) {
                    c.add(base - 2, top);
                } else {
                    double k = (sr * 2.6 - d) / (sr * 1.6);
                    c.add(top - k * k * l.stemR * 2.2, top);           // 葉の裏へ広がる
                    c.add(base - 2, base + k * k * l.stemR * 1.6);     // 根元の広がり
                }
            }
            if (d < ra) {
                double q = d / ra;
                double f = leafFloor(l, q, x, z);
                double u = leafUnder(l, q, a, f);
                c.add(u, f);
                int fl = (int) Math.floor(f + 0.5);
                if (fl < l.top && c.wn < Column.MAX) {
                    c.wLo[c.wn] = fl + 1;
                    c.wHi[c.wn] = l.top;
                    c.wn++;
                }
                c.region = 1;
            } else if (d < ra + 1.6) {
                // 縁のすぐ外は滝
                if (falls < fallTop.length) fallTop[falls++] = l.top;
                c.region = 1;
            } else if (l.layer == 1 && d < ra + 40 && c.region == 0) {
                c.region = 1;
            }
        }
        // 滝の下の端: その下にある一番上の岩か水
        for (int k = 0; k < falls; k++) {
            int ft = fallTop[k];
            double below = Math.max(c.ground, SEA_Y - 1);
            for (int i = 0; i < c.n; i++) if (c.hi[i] < ft - 0.5) below = Math.max(below, c.hi[i]);
            for (int i = 0; i < c.wn; i++) if (c.wHi[i] < ft) below = Math.max(below, c.wHi[i]);
            if (c.fn < Column.MAX) {
                c.fHi[c.fn] = ft;
                c.fLo[c.fn] = (int) Math.floor(below + 0.5) + 1;
                c.fn++;
            }
        }
        // 世界の外の縁
        if (r > R_END) c.ground = Math.max(c.ground, HEIGHT - 1);
    }

    /** 1段目の葉の中心からの近さ（距離 / 半径。いちばん近い葉） */
    private static double underBigLeaf(double x, double z) {
        double best = 9;
        for (Leaf l : LEAVES) {
            if (l.layer != 1) continue;
            double d = Math.hypot(x - l.cx, z - l.cz) / l.r;
            if (d < best) best = d;
        }
        return best;
    }

    /** 海の底と外周の山・門の谷・葉の根元の島 */
    private static double seabed(double x, double z, double r, double ang, Column c) {
        double rd = shoreRadius(ang);
        // 海の深さ: 岸の近くは浅く、沖は深い
        double off = Math.min(1, Math.max(0, (rd - r) / 700.0));
        double depth = 4 + 30 * smooth(off) + (vnoise(x / 120.0, z / 120.0, 3) - 0.5) * 12 + (vnoise(x / 30.0, z / 30.0, 4) - 0.5) * 4;
        double top = SEA_Y - Math.max(2, depth);
        double ul = underBigLeaf(x, z);
        // 1段目の葉の下: 茎の根元の島（漁村を作れるくらいの平らな陸と浅瀬）
        if (ul < 0.62) {
            double k = smooth(Math.min(1, (0.62 - ul) / 0.22));
            double land = SEA_Y + 1 + (vnoise(x / 40.0, z / 40.0, 14) - 0.3) * 4;
            top = top + (land - top) * k;
        }
        // 海の岩（ところどころ海から突き出る。葉の下と船着き場の前は空ける）
        double[] dm = dockMouth();
        if (r < rd - 250 && ul > 1.25 && Math.hypot(x - dm[0], z - dm[1]) > 260) {
            double n = vnoise(x / 150.0, z / 150.0, 9) * 0.8 + vnoise(x / 37.0, z / 37.0, 19) * 0.2;
            if (n > 0.84) {
                double k = Math.min(1, (n - 0.84) / 0.1);
                top = Math.max(top, SEA_Y - 6 + k * k * 70 + (vnoise(x / 9.0, z / 9.0, 10) - 0.5) * 10);
            }
        }
        // 山並み
        double m = r - (rd - 40);
        if (m > 0) {
            c.region = 2;
            double ridge = 1 - Math.abs(vnoise(x / 160.0, z / 160.0, 7) * 2 - 1);
            double rough = vnoise(x / 45.0, z / 45.0, 8) - 0.5;
            double mtn = SEA_Y - 8 + 280 * (1 - Math.exp(-m / 210.0)) + ridge * 50 * Math.min(1, m / 160.0) + rough * 22 * Math.min(1, m / 60.0);
            // 門の谷
            double arc = Math.abs(wrap(ang - GATE_ANG)) * r;
            double into = r - rd;
            if (into < GATE_DEPTH + 60 && arc < 220) {
                double halfW = into < GATE_DEPTH - 60 ? 90 - 25 * Math.max(0, into) / GATE_DEPTH : 75;
                double floor;
                if (into < 120) floor = SEA_Y - 5 + Math.max(0, into + 40) * 0.05;   // 海が谷の入口まで入りこむ
                else floor = SEA_Y + 3 + Math.min(into - 120, GATE_DEPTH - 160) * 0.08; // 奥へゆるく上る
                floor += (vnoise(x / 25.0, z / 25.0, 12) - 0.5) * 2;
                double edge = smooth(Math.min(1, Math.max(0, (arc - halfW) / 45.0)));
                double wall = smooth(Math.min(1, Math.max(0, (into - GATE_DEPTH) / 30.0)));
                double v = floor + (mtn - floor) * Math.max(edge, wall);
                if (v < mtn) {
                    mtn = v;
                    if (edge < 0.5 && wall < 0.5) c.region = 3;
                }
            }
            top = Math.max(top, mtn);
        }
        return Math.min(top, HEIGHT - 4);
    }

    public static double shoreRadius(double ang) {
        return R_DISH + 140 * Math.sin(5 * ang + 1) + 80 * Math.sin(11 * ang + 0.3) + 30 * Math.sin(23 * ang + 2);
    }

    /** 門の広場の中心（地面の上の高さは y） */
    public static double[] gatePlaza() {
        double r = shoreRadius(GATE_ANG) + GATE_DEPTH - 60;
        return new double[]{Math.cos(GATE_ANG) * r, SEA_Y + 3 + (GATE_DEPTH - 160) * 0.08, Math.sin(GATE_ANG) * r};
    }

    // ================================================================== 道具

    static double wrap(double a) {
        while (a > Math.PI) a -= Math.PI * 2;
        while (a < -Math.PI) a += Math.PI * 2;
        return a;
    }

    static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double hash(int x, int z, int s) {
        long h = x * 374761393L + z * 668265263L + s * 2147483647L;
        h = (h ^ (h >>> 13)) * 1274126177L;
        h ^= h >>> 16;
        return (h & 0xffffff) / (double) 0xffffff;
    }

    /** 0..1 のなめらかなノイズ */
    public static double vnoise(double x, double z, int s) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double fx = x - ix, fz = z - iz;
        fx = smooth(fx);
        fz = smooth(fz);
        double a = hash(ix, iz, s), b = hash(ix + 1, iz, s), c = hash(ix, iz + 1, s), d = hash(ix + 1, iz + 1, s);
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fz;
    }
}
