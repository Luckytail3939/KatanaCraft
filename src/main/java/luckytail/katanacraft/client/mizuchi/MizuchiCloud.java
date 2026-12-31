package luckytail.katanacraft.client.mizuchi;

/**
 * 「鎖蛇・水蛟ノ慈雨」の雨雲。小さな箱を積んだ、暗い青灰色の雲。下へもこもこと垂れこめ、ゆっくり形を変えながら漂う。
 * 形はゆっくりしか変わらないので、数 tick に 1 回だけ作り直す（MizuchiRainClient）。
 */
public final class MizuchiCloud {
    /** 箱 1 個の大きさ（ブロック）・横と縦の数 */
    static final double CELL = 0.85;
    private static final int N = 38, H = 7;

    /** 描く面を受け取る相手（位置は雲の真ん中から、色は 0〜1） */
    public interface Out {
        void v(double x, double y, double z, float r, float g, float b);
    }

    private final float[] size = new float[N * N * H];
    private final int seed;
    private boolean any;

    public MizuchiCloud(long seed) {
        this.seed = (int) (seed * 31 % 9973);
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static double smooth(double v) {
        v = clamp(v);
        return v * v * (3 - 2 * v);
    }

    private float hash(int x, int y, int z) {
        int h = x * 374761393 + y * 668265263 + z * 1274126177 + seed * 974711;
        h = (h ^ h >>> 13) * 1103515245;
        return ((h ^ h >>> 16) & 0xFFFF) / 65535F;
    }

    private double noise(double x, double y, double z) {
        int i = (int) Math.floor(x), j = (int) Math.floor(y), k = (int) Math.floor(z);
        double a = smooth(x - i), b = smooth(y - j), c = smooth(z - k), v = 0;
        for (int q = 0; q < 8; q++) {
            int dx = q & 1, dy = q >> 1 & 1, dz = q >> 2;
            v += hash(i + dx, j + dy, k + dz) * (dx == 1 ? a : 1 - a) * (dy == 1 ? b : 1 - b) * (dz == 1 ? c : 1 - c);
        }
        return v;
    }

    /** 形を決める。age = 雲ができ始めてからの tick、rest = 残り具合 0〜1 */
    public void shape(double age, double rest) {
        any = false;
        double grow = 1 - Math.pow(1 - clamp(age / 34), 2.4), drift = age * 0.006;
        for (int k = 0; k < N; k++) for (int i = 0; i < N; i++) {
            double x = (i + 0.5 - N / 2.0) * CELL, z = (k + 0.5 - N / 2.0) * CELL, d = Math.sqrt(x * x + z * z) / MizuchiRain.RADIUS;
            // 輪郭は丸くせず、もこもこと出入りさせる
            double edge = d / Math.max(0.05, grow) + 0.55 * (noise(x * 0.16 + 40, drift, z * 0.16) - 0.5);
            double lump = noise(x * 0.24, drift * 1.6 + 9, z * 0.24) * 0.65 + noise(x * 0.55 + 7, drift * 2.2, z * 0.55) * 0.35;
            for (int j = 0; j < H; j++) {
                int n = (k * N + i) * H + j;
                double h = (j - 2.6) / (j < 2.6 ? 2.9 : 3.9);      // 下はふくらんで垂れ、上はなだらかに盛り上がる
                double body = 1.02 - edge * edge - h * h * (1.75 - 1.15 * lump) + (lump - 0.5) * 0.95;
                double v = body - 0.30 - (1 - rest) * 1.7;
                size[n] = age <= 0 ? 0 : (float) smooth(v / 0.16);
                if (size[n] > 0.02F) any = true;
            }
        }
    }

    private float at(int i, int j, int k) {
        if (i < 0 || k < 0 || j < 0 || i >= N || k >= N || j >= H) return 0;
        return size[(k * N + i) * H + j];
    }

    /** light = 空の明るさ 0〜1、flash = 蛇が弾けた瞬間の、内側からの光 0〜1 */
    public void build(float light, float flash, Out out) {
        if (!any) return;
        float lit = 0.30F + 0.70F * light;
        for (int k = 0; k < N; k++) for (int i = 0; i < N; i++) for (int j = 0; j < H; j++) {
            float s = at(i, j, k);
            if (s < 0.02F) continue;
            double x = (i + 0.5 - N / 2.0) * CELL, y = (j - 2.6) * CELL, z = (k + 0.5 - N / 2.0) * CELL, h = CELL / 2 * s;
            float up = j / (float) (H - 1), tint = 0.93F + 0.14F * hash(i, j, k);
            // 下ほど暗い。青みを残した雨雲の色
            float r = (0.235F + 0.36F * up) * tint, g = (0.285F + 0.38F * up) * tint, b = (0.400F + 0.38F * up) * tint;
            float dist = (float) clamp(Math.sqrt(x * x + z * z) / MizuchiRain.RADIUS), glow = flash * (1 - 0.7F * dist);
            for (int q = 0; q < 6; q++) {
                int[] n = MizuchiBody.DIR[q];
                if (s > 0.98F && at(i + n[0], j + n[1], k + n[2]) > 0.98F) continue;
                float face = (n[1] > 0 ? 1F : n[1] < 0 ? 0.74F : n[0] != 0 ? 0.88F : 0.81F) * lit;
                float cr = Math.min(1F, r * face + 0.55F * glow), cg = Math.min(1F, g * face + 0.75F * glow), cb = Math.min(1F, b * face + 0.95F * glow);
                for (int v = 0; v < 4; v++) {
                    int[] e = MizuchiBody.FACE[q][v];
                    out.v(x + e[0] * h, y + e[1] * h, z + e[2] * h, cr, cg, cb);
                }
            }
        }
    }
}
