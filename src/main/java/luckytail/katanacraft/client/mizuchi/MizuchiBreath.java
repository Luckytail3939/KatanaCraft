package luckytail.katanacraft.client.mizuchi;

import java.util.Random;

/**
 * 「鎖蛇・水蛟ノ息吹」で取り込む水: まわりの地面と空気から粒が浮かび、渦を巻きながら主の体へ吸いこまれて消える。
 * どの粒も、時刻だけで位置が決まる。座標は主の足もとから（向きは世界のまま）。
 */
public final class MizuchiBreath {
    private static final int N = 760;
    /** 取り込む長さ（combat/MizuchiBreathManager.INHALE と同じ） */
    static final int INHALE = 26;
    private static final double CELL = 0.105;

    private final float[] from = new float[N], take = new float[N], angle = new float[N], dist = new float[N], y0 = new float[N], y1 = new float[N], r1 = new float[N], r2 = new float[N];

    public MizuchiBreath(long seed) {
        Random r = new Random(seed);
        for (int i = 0; i < N; i++) {
            r1[i] = r.nextFloat();
            r2[i] = r.nextFloat();
            take[i] = 10 + 4 * r.nextFloat();
            from[i] = (INHALE - take[i]) * (float) Math.pow(r.nextFloat(), 0.8);
            angle[i] = r.nextFloat() * 6.283F;
            dist[i] = 2.2F + 2.8F * r.nextFloat();
            y0[i] = i % 3 == 0 ? 0.05F : 0.1F + 2.6F * r.nextFloat();      // 三つに一つは、地面から
            y1[i] = 0.75F + 0.65F * r.nextFloat();
        }
    }

    private static double smooth(double v) {
        v = Math.max(0, Math.min(1, v));
        return v * v * (3 - 2 * v);
    }

    /**
     * @param ox,oy,oz 主の足もと
     * @param eye      一人称の目の高さ（目の前の粒を小さくして、視界をふさがない）。それ以外は負
     */
    public void build(double t, double ox, double oy, double oz, double eye, MizuchiBody.Out out) {
        for (int i = 0; i < N; i++) {
            double q = (t - from[i]) / take[i];
            if (q <= 0 || q >= 1) continue;
            double e = q * q * (1.5 - 0.5 * q), a = angle[i] + e * (2.4 + 1.2 * r1[i]), d = dist[i] * (1 - e) + 0.06 * e;
            double x = Math.cos(a) * d, z = Math.sin(a) * d, y = y0[i] + (y1[i] - y0[i]) * smooth(e) + 0.35 * Math.sin(q * Math.PI) * r2[i];
            double size = (0.45 + 0.5 * r2[i]) * smooth(q * 4) * (1 - 0.75 * smooth((q - 0.75) / 0.25));
            if (eye >= 0) size *= smooth((Math.sqrt(x * x + (y - eye) * (y - eye) + z * z) - 0.55) / 0.9);
            if (size < 0.05) continue;
            float turn = (float) (a + r1[i] * 3);
            MizuchiBody.box(ox + x, oy + y, oz + z, CELL / 2 * size, (float) Math.cos(turn), (float) Math.sin(turn),
                    0.2F + 0.6F * r1[i], 0.2F + 0.6F * r2[i], 0.5F, 0.7F, (float) (0.25 + 0.6 * e), out);
        }
    }
}
