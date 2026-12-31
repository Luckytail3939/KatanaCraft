package luckytail.katanacraft.client.mizuchi;

import java.util.Random;

/**
 * 「鎖蛇・水蛟ノ揺籃」の水の玉。地面から渦を巻いて昇った水が主を包み、ゆっくり回りながら、下から上へ癒やしの光が巡る。
 * 攻撃を受けると波打ち、減った分の粒がこぼれ落ちる。終わる時は花のように開き、割られた時は砕けて飛び散る。
 * どの粒も、時刻と残りの水だけで位置が決まる。座標は世界の向きのまま、長さはブロック、時刻は tick。
 */
public final class MizuchiCradle {
    /** 玉になるまで（combat/MizuchiCradleManager.FORM と同じ）・消えるまで */
    static final int FORM = 10, FADE = 22;
    /** 玉の真ん中の高さ（足もとから）・半径 */
    public static final double MID = 1.22, RADIUS = 1.24;
    private static final int SHELL = 760, BUBBLES = 70;

    private final float[] r1 = new float[SHELL], r2 = new float[SHELL], r3 = new float[SHELL], r4 = new float[SHELL];

    public MizuchiCradle(long seed) {
        Random r = new Random(seed);
        for (int i = 0; i < SHELL; i++) {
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

    /**
     * @param t      包まれ始めてからの tick
     * @param water  残りの水 0〜1（なめらかに動かした値）
     * @param hit    攻撃を受けた震え 0〜1
     * @param over   玉が消え始めてからの tick（まだなら負）、broken = 割られた
     * @param x,y,z  主の足もと
     * @param inside 自分の一人称（中から見ている。外が見えるように、粒を小さく・まばらにする）
     */
    public void build(double t, double water, double hit, double over, boolean broken, double x, double y, double z, boolean inside, MizuchiBody.Out o) {
        double cy = y + MID + 0.05 * Math.sin(t * 0.13), gone = over < 0 ? 0 : clamp(over / FADE);
        for (int i = 0; i < SHELL; i++) {
            if (inside && i % 3 != 0) continue;
            double h = 1 - 2 * (i + 0.5) / SHELL, w = Math.sqrt(1 - h * h), a = i * 2.39996 + t * 0.045 + 0.35 * Math.sin(t * 0.06 + h * 4);
            double wave = 0.030 * Math.sin(h * 7 + t * 0.24) + 0.024 * Math.sin(a * 3 - t * 0.31) + 0.10 * hit * Math.sin(h * 11 - t * 1.7);
            double rad = RADIUS * (1 + wave), px = Math.cos(a) * w * rad, py = h * rad * 0.98, pz = Math.sin(a) * w * rad;
            // 癒やしの光が、下から上へ巡る
            double up = (t - FORM) / 20 - Math.floor((t - FORM) / 20), band = Math.exp(-Math.pow((h + 1.25 - 2.5 * up) / 0.20, 2));
            double size = 0.056 * (0.72 + 0.55 * r1[i]), glow = 0.12 + 0.16 * r2[i] + 0.62 * band + 0.5 * hit, loose = 0.12;
            float turn = (float) (a + r3[i] * 0.6);
            if (t < FORM + 2) {
                // 足もとの輪から、渦を巻いて昇る（下の方ほど早い）
                double q = clamp((t - 3.2 * (h + 1) / 2 - 1.2 * r4[i]) / 6.5), e = smooth(q), b = a - (1 - e) * 3.2, d = (1.7 + 1.5 * r3[i]) * (1 - e) + w * rad * e;
                if (q <= 0) continue;
                px = Math.cos(b) * d;
                pz = Math.sin(b) * d;
                py = (-MID + 0.08) * (1 - e) + py * e;
                size *= smooth(q * 3);
                glow += 0.5 * (1 - e);
                loose = 0.12 + 0.5 * (1 - e);
            }
            // 減った水: こぼれて落ちる
            double lost = clamp((r4[i] * 0.86 + 0.14 - water) / 0.10);
            if (lost > 0) {
                px *= 1 + 0.5 * lost;
                pz *= 1 + 0.5 * lost;
                py -= 1.5 * lost * lost;
                size *= 1 - smooth(lost);
                loose = 0.6;
            }
            if (over >= 0) {
                double v = broken ? 0.30 + 0.34 * r3[i] : 0.13 + 0.10 * r3[i], fly = v * 11 * (1 - Math.pow(0.90, over)), g = broken ? 0.020 : 0.011;
                double lift = broken ? 0.05 : 0.10 * (1 - 0.6 * Math.abs(h));
                px += Math.cos(a) * w * fly * (broken ? 1 : 1.25);
                pz += Math.sin(a) * w * fly * (broken ? 1 : 1.25);
                py += h * fly * (broken ? 0.9 : 0.4) + lift * over - g * over * over;
                size *= 1 - smooth((gone - 0.25 * r2[i]) / 0.75);
                glow += (broken ? 0.3 : 0.75) * (1 - gone);
                loose = 0.12 + 0.6 * clamp(over / 5);
                if (cy + py < y + 0.03) continue;
            }
            if (inside) size *= 0.62;
            box(x + px, cy + py, z + pz, size, turn, i, (float) loose, (float) glow, o);
        }
        // 中を昇る泡
        if (over < 0 && t > FORM - 3) for (int i = 0; i < BUBBLES; i++) {
            double c = (r1[i] + t * (0.014 + 0.012 * r2[i])) % 1, a = r3[i] * 6.283 + c * 3.5, h = 2 * c - 1, d = (0.35 + 0.6 * r4[i]) * Math.sqrt(1 - h * h) * RADIUS * 0.9;
            if (inside && d < 0.7) continue;
            box(x + Math.cos(a) * d, cy + h * RADIUS * 0.92, z + Math.sin(a) * d, (0.014 + 0.022 * r2[i]) * smooth(c * 6) * smooth((1 - c) * 6) * smooth((t - FORM + 3) / 6), (float) a, i, 0.3F, 0.75F, o);
        }
    }

    private void box(double x, double y, double z, double h, float turn, int i, float loose, float glow, MizuchiBody.Out o) {
        if (h < 0.004) return;
        MizuchiBody.box(x, y, z, h, (float) Math.cos(turn), (float) Math.sin(turn), 0.2F + 0.6F * r1[i], 0.2F + 0.6F * r2[i], 0.2F + 0.6F * r3[i], loose, Math.min(1F, glow), o);
    }
}
