package luckytail.katanacraft.meikai;

/**
 * 冥界第一層の大きさと形の数値（地形・バイオーム・地物・着く場所・空の描画で共通に使う）。
 * 角度 ang は atan2(z, x)。波打ちはサインの重ね合わせなので、どこで計算しても同じになる。
 */
public final class MeikaiLayout {
    private MeikaiLayout() {}

    /** 大穴の半径（平均） */
    public static final double R_HOLE = 3000;
    /** 外壁の斜面が始まる半径（平均）と、ワールドの端 */
    public static final double R_WALL = 5300, R_END = 6000;
    /** 浮かぶ貯水池: 水のたまる所の半径・外の縁の半径・中央の陸地の半径・水面の高さ */
    public static final double RES_BASIN = 200, RES_OUTER = 228, RES_ISLAND = 55;
    public static final int RES_WATER = 64;
    /** 雲海（この高さより下は深い霧。落ちると下へ） */
    public static final int CLOUD_Y = 28;
    /** 月の位置（大穴の中心の上） */
    public static final double MOON_Y = 1000, MOON_R = 600;
    /** ワールドの高さ（0 〜 512） */
    public static final int TOP = 512;
    /**
     * 天井の霧（大穴の上の開いた所）: CEIL_FOG_Y0 から濃くなり、CEIL_FOG_Y1 でまったく見えなくなる。
     * CEIL_LOST_Y より上へ行くと（真っ白で上下もわからない中で）迷い、霧の下へ移され、下へ向かって出てくる（MeikaiTravel）。
     */
    public static final int CEIL_FOG_Y0 = 385, CEIL_FOG_Y1 = 420, CEIL_LOST_Y = 422;
    /** 天井の霧の雲の層の高さ（いつも見えている。切れ間から月がのぞく） */
    public static final int[] CEIL_LAYERS = {392, 401, 412, 426};

    /** 天井の霧の濃さ（0..1）。大穴の上の、天井が開いている所だけ */
    public static double ceilingFog(double x, double y, double z) {
        if (y <= CEIL_FOG_Y0) return 0;
        double r = Math.sqrt(x * x + z * z);
        double open = holeRadius(Math.atan2(z, x)) + 90;
        if (r > open + 60) return 0;
        double edge = Math.min(1, Math.max(0, (open + 60 - r) / 60));
        return Math.min(1, (y - CEIL_FOG_Y0) / (CEIL_FOG_Y1 - CEIL_FOG_Y0)) * edge;
    }

    public static double holeRadius(double ang) {
        return R_HOLE + 120 * Math.sin(3 * ang + 0.7) + 70 * Math.sin(5 * ang + 2.1) + 45 * Math.sin(8 * ang + 4.0)
                + 28 * Math.sin(13 * ang + 1.3) + 14 * Math.sin(29 * ang + 0.4) + 7 * Math.sin(47 * ang + 2.9);
    }

    public static double wallRadius(double ang) {
        return R_WALL + 110 * Math.sin(4 * ang + 1.9) + 60 * Math.sin(7 * ang + 0.2) + 25 * Math.sin(19 * ang + 3.3);
    }

    /** 天井の下面の高さ。大穴の上（と縁から少しの間）は開いている */
    public static double ceilingY(double r, double rh, double ang, double x, double z) {
        double open = rh + 90;
        if (r < open) return 10_000;
        double c = Math.min(1, (r - rh) / (R_END - rh));
        double base = 452 - 210 * Math.pow(c, 1.7);
        // 開いた所の縁: 屋根がだんだん厚くなる
        double rim = Math.min(1, (r - open) / 300);
        base = TOP - (TOP - base) * Math.sqrt(rim);
        // つらら（下へ垂れる岩）
        double s = Math.sin(x * 0.045 + Math.sin(z * 0.031) * 2) * Math.sin(z * 0.05 + Math.sin(x * 0.027) * 2);
        double drip = Math.max(0, s) * Math.max(0, s) * 26 + Math.max(0, Math.sin(x * 0.17) * Math.sin(z * 0.19)) * 6;
        return base - drip * rim;
    }

    /** 浮かぶ貯水池（お椀の形の浮き岩・縁の壁・中央の陸地） */
    public static double reservoir(double r, double y, double ang, double x, double z) {
        double wob = 6 * Math.sin(5 * ang + 1.1) + 4 * Math.sin(9 * ang + 0.3);
        double outer = RES_OUTER + wob;
        if (r > outer) return floatingRocks(x, y, z, r, holeRadius(ang));
        // 下面（逆さのお椀）
        double u = Math.min(1, r / outer);
        double under = 58 - 28 * Math.sqrt(Math.max(0, 1 - u * u)) + 3 * Math.sin(x * 0.11) * Math.sin(z * 0.13);
        // 上面: 縁の壁は高く、中は水のたまるくぼみ、中央に陸地
        double basin = RES_BASIN + wob * 0.8;
        double top;
        if (r > basin) {
            top = 70 + 2 * Math.sin(ang * 23);
        } else {
            double k = r / basin;
            top = 48 + 10 * k * k;                       // 水の底
            if (r < RES_ISLAND + 12) {
                double i = Math.max(0, 1 - r / (RES_ISLAND + 12));
                top = Math.max(top, 58 + 10 * Math.sqrt(i) + 1.5 * Math.sin(x * 0.2) * Math.cos(z * 0.17));
            }
        }
        double rock = floatingRocks(x, y, z, r, R_HOLE);
        if (y < under || y > top) return rock;
        return Math.max(rock, Math.min(y - under, top - y) * 0.2 + 0.05);
    }

    /** 大穴の上に浮かぶ岩（貯水池のまわりに、滝を落とす浮き岩がいくつか） */
    public static double floatingRocks(double x, double y, double z, double r, double rh) {
        double best = -1;
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3 + 0.4;
            double rr = 150 + (i % 2) * 40;
            double cx = Math.cos(a) * rr, cz = Math.sin(a) * rr, cy = 104 + (i % 3) * 14;
            double dx = (x - cx) / 13, dz = (z - cz) / 13, dy = (y - cy) / (y > cy ? 6 : 16);
            double d = 1 - Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d > best) best = d;
        }
        return best > 0 ? best * 2 : -1;
    }

    /** 雲海の上の、その (x,z) は大穴の中か */
    public static boolean inHole(double x, double z) {
        double r = Math.sqrt(x * x + z * z);
        return r < holeRadius(Math.atan2(z, x));
    }
    // ------------------------------------------------------------------ 大穴の壁の巣穴

    /** 巣穴を並べる升目: 縁にそった長さ NEST_ARC ごと、高さ NEST_BAND ごと（下から NEST_Y0） */
    public static final double NEST_ARC = 44;
    public static final int NEST_Y0 = 50, NEST_BAND = 26, NEST_BANDS = 4;
    public static final int NEST_COUNT = (int) Math.floor(2 * Math.PI * R_HOLE / NEST_ARC);
    /** 巣穴の奥行き（壁の面から中心まで）と、奥へのひろがり */
    public static final double NEST_DEPTH = 7, NEST_REACH = 13;

    /** 巣穴（大穴の壁に掘られた横穴）。cx,cy,cz は中心、ang は角度、w は横の半径、h は上の半径 */
    public record Nest(int i, int j, double ang, double cx, double cy, double cz, double w, double h) {}

    private static double hash(int i, int j, int salt) {
        long h = i * 0x9E3779B97F4A7C15L + j * 0xC2B2AE3D27D4EB4FL + salt * 0x165667B19E3779F9L;
        h ^= h >>> 31; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 29; h *= 0x94D049BB133111EBL; h ^= h >>> 32;
        return (h >>> 11) * 0x1.0p-53;
    }

    /** 升目 (i,j) の巣穴。無ければ null */
    public static Nest nest(int i, int j) {
        if (j < 0 || j >= NEST_BANDS) return null;
        i = Math.floorMod(i, NEST_COUNT);
        if (hash(i, j, 1) > 0.45) return null;
        double ang = (i + 0.2 + 0.6 * hash(i, j, 2)) * 2 * Math.PI / NEST_COUNT;
        if (ang > Math.PI) ang -= 2 * Math.PI;
        double y = NEST_Y0 + j * NEST_BAND + 4 + hash(i, j, 3) * 12;
        double rc = holeRadius(ang) + NEST_DEPTH;
        return new Nest(i, j, ang, Math.cos(ang) * rc, y, Math.sin(ang) * rc, 9 + 5 * hash(i, j, 4), 8 + 3 * hash(i, j, 5));
    }

    /** 升目の番号（角度から） */
    public static int nestCell(double ang) {
        double a = ang < 0 ? ang + 2 * Math.PI : ang;
        return (int) Math.floor(a / (2 * Math.PI) * NEST_COUNT);
    }

    /**
     * 巣穴の中なら正（中心ほど大きい）、外なら負。床は平たい（下の半径が小さい）。
     * q は壁の面から奥への距離。
     */
    public static double nestCarve(double x, double y, double z, double r, double ang, double q) {
        if (q < -2 || q > NEST_DEPTH + NEST_REACH + 2 || y < NEST_Y0 - 6 || y > NEST_Y0 + NEST_BAND * NEST_BANDS + 18) return -1;
        int ci = nestCell(ang);
        int cj = (int) Math.floor((y - NEST_Y0) / NEST_BAND);
        double best = -1;
        for (int di = -1; di <= 1; di++) {
            for (int dj = -1; dj <= 1; dj++) {
                Nest n = nest(ci + di, cj + dj);
                if (n == null) continue;
                double da = ang - n.ang;
                if (da > Math.PI) da -= 2 * Math.PI;
                if (da < -Math.PI) da += 2 * Math.PI;
                double t = da * r / n.w;
                double dq = (q - NEST_DEPTH) / NEST_REACH;
                double dy = y - n.cy;
                double v = dy > 0 ? dy / n.h : dy / 3.2;
                // 奥へ行くほど少しせまく
                double narrow = 1 + Math.max(0, q - NEST_DEPTH) * 0.03;
                double d = 1 - Math.sqrt(t * t * narrow + dq * dq + v * v);
                if (d > best) best = d;
            }
        }
        return best;
    }

    /** (x,z) のまわり（半径 range）の巣穴 */
    public static java.util.List<Nest> nestsNear(double x, double z, double range) {
        java.util.List<Nest> out = new java.util.ArrayList<>();
        double ang = Math.atan2(z, x);
        int ci = nestCell(ang);
        int span = (int) Math.ceil(range / NEST_ARC) + 1;
        for (int di = -span; di <= span; di++) {
            for (int j = 0; j < NEST_BANDS; j++) {
                Nest n = nest(ci + di, j);
                if (n == null) continue;
                double dx = n.cx - x, dz = n.cz - z;
                if (dx * dx + dz * dz <= range * range) out.add(n);
            }
        }
        return out;
    }

    /** 巣穴の入口の外（大穴の側。飛んで出入りする所） */
    public static net.minecraft.world.phys.Vec3 nestMouth(Nest n, double out) {
        double rr = holeRadius(n.ang) - out;
        return new net.minecraft.world.phys.Vec3(Math.cos(n.ang) * rr, n.cy, Math.sin(n.ang) * rr);
    }
    // ------------------------------------------------------------------ 大穴の壁の止まり木（フレースヴェルグが骨で組んだ）

    /** 止まり木を並べる升目（縁にそった長さ） */
    public static final double PERCH_ARC = 80;
    public static final int PERCH_COUNT = (int) Math.floor(2 * Math.PI * R_HOLE / PERCH_ARC);
    /** これより低い縁には作らない（巣穴と重ならないように） */
    public static final int PERCH_MIN_Y = 162;

    /** 止まり木。壁の上の面から drop だけ下に、穴の側へ len だけ突き出す */
    public record Perch(int i, double ang, int drop, int len) {
        /** 壁に埋めこむ根もとの、縁からの距離 */
        public double rootR() {
            return holeRadius(ang) + 3;
        }

        /** 先の台の中心（x, z） */
        public double tipX() {
            return Math.cos(ang) * (holeRadius(ang) + 1 - len);
        }

        public double tipZ() {
            return Math.sin(ang) * (holeRadius(ang) + 1 - len);
        }
    }

    public static Perch perch(int i) {
        i = Math.floorMod(i, PERCH_COUNT);
        if (hash(i, 7, 11) > 0.6) return null;
        double ang = (i + 0.2 + 0.6 * hash(i, 7, 12)) * 2 * Math.PI / PERCH_COUNT;
        if (ang > Math.PI) ang -= 2 * Math.PI;
        return new Perch(i, ang, 3 + (int) (14 * hash(i, 7, 13)), 5 + (int) (3 * hash(i, 7, 14)));
    }

    public static java.util.List<Perch> perchesNear(double x, double z, double range) {
        java.util.List<Perch> out = new java.util.ArrayList<>();
        double a = Math.atan2(z, x);
        double aa = a < 0 ? a + 2 * Math.PI : a;
        int ci = (int) Math.floor(aa / (2 * Math.PI) * PERCH_COUNT);
        int span = (int) Math.ceil(range / PERCH_ARC) + 1;
        for (int di = -span; di <= span; di++) {
            Perch p = perch(ci + di);
            if (p == null) continue;
            double dx = p.tipX() - x, dz = p.tipZ() - z;
            if (dx * dx + dz * dz <= range * range) out.add(p);
        }
        return out;
    }

    /** 雲海の形に使う、0..1 のなめらかなノイズ */
    public static double vnoiseClouds(double x, double z, int s) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double fx = x - ix, fz = z - iz;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = cHash(ix, iz, s), b = cHash(ix + 1, iz, s), c = cHash(ix, iz + 1, s), d = cHash(ix + 1, iz + 1, s);
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fz;
    }

    private static double cHash(int x, int z, int s) {
        long h = x * 374761393L + z * 668265263L + s * 2147483647L;
        h = (h ^ (h >>> 13)) * 1274126177L;
        h ^= h >>> 16;
        return (h & 0xffffff) / (double) 0xffffff;
    }
}
