package luckytail.katanacraft.client.mizuchi;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * 奥義「鎖蛇・水蛟ノ匣」の体: 10×10×10 = 1000 個の小さな立方体（ピクセル）でできた、半透明の水の立方体。
 * ふだんは隙間なく並んで、宙に浮く一つの完全な立方体に見える。動く時は、ピクセルごとにばらけて流れ、別の形を組み直す。
 *  - 刺突 : 敵に近い面からピクセルがほどけて、槍になって伸びる
 *  - 薙ぎ : 平たい刃になって、弧を描いて薙ぐ
 *  - 護り : 全部のピクセルが流れて、体をすっぽり覆う殻になる
 * 1 tick ごとに計算して、描く時に間をなめらかにつなぐ（描画は MizuchiClient）。
 */
public final class MizuchiBody {
    public static final int N = 10, COUNT = N * N * N;
    /** 立方体の 1 辺と、ピクセル 1 個の大きさ */
    public static final double SIZE = 0.90, CELL = SIZE / N;

    /** 今と、1 tick 前の位置（世界）・大きさ・光り方・ばらけ具合（0 = 立方体の中にぴったり収まっている） */
    public final double[] x = new double[COUNT], y = new double[COUNT], z = new double[COUNT];
    public final double[] ox = new double[COUNT], oy = new double[COUNT], oz = new double[COUNT];
    public final float[] size = new float[COUNT], oSize = new float[COUNT], glow = new float[COUNT], oGlow = new float[COUNT];
    public final float[] loose = new float[COUNT], oLoose = new float[COUNT];

    /** 目標からのずれ（だんだん 0 になる） */
    private final double[] dx = new double[COUNT], dy = new double[COUNT], dz = new double[COUNT];
    /** 死ぬ時（崩れて落ちる）の速さ */
    private final double[] vx = new double[COUNT], vy = new double[COUNT], vz = new double[COUNT];
    private final float[] r1 = new float[COUNT], r2 = new float[COUNT], r3 = new float[COUNT];
    /** 動き出すまでの待ち（tick）と、集まる速さ */
    private final float[] wait = new float[COUNT], rate = new float[COUNT];

    private static final int HOME = 0, STRIKE = 1, SHIELD = 2, FALL = 3;
    private final byte[] task = new byte[COUNT];
    /** STRIKE: どの攻撃の、どこ（u = 根元 0 → 先 1、断面の位置）か。SHIELD: 殻のどのマスか */
    private final Strike[] strike = new Strike[COUNT];
    private final float[] su = new float[COUNT], sa = new float[COUNT], sb = new float[COUNT];
    private final int[] cell = new int[COUNT];

    /** 立方体の中心と向き */
    public double cx, cy, cz, ocx, ocy, ocz;
    public float yaw, oYaw;
    private double lastX, lastY, lastZ;
    public int age;
    private boolean started, shielding, dying;
    public int dyingAge;
    private final List<Strike> strikes = new ArrayList<>();
    private final List<double[]> ripples = new ArrayList<>();

    /** 1 回の攻撃 */
    public static final class Strike {
        /** 槍（1 体） / 薙ぎ払い */
        public final boolean sweep;
        /** 狙う所（毎 tick 更新してよい）。薙ぎは、真ん中の敵 */
        public double tx, ty, tz;
        final double bend, turn;
        int t;
        double ax, ay, az, len;

        public Strike(boolean sweep, double tx, double ty, double tz, double bend, double turn) {
            this.sweep = sweep;
            this.tx = tx;
            this.ty = ty;
            this.tz = tz;
            this.bend = bend;
            this.turn = turn;
        }

        boolean over() {
            return t > END;
        }
    }

    /** 攻撃の時間割: 伸びきる（＝当たる）・留まる・引き戻しきる */
    public static final int REACH = 5, KEEP = 8, END = 16;

    // ------------------------------------------------------------------ 体を覆う殻（足もとの真ん中が原点）

    private static final double[][] SHELL;
    /** 殻のピクセルの大きさ */
    public static final double SHELL_CELL;
    static {
        double step = 0.09;
        List<double[]> best;
        do {
            step += 0.002;
            best = shell(step);
        } while (best.size() > COUNT);
        // 上から順に覆う
        best.sort(Comparator.comparingDouble(c -> -c[1]));
        SHELL = best.toArray(new double[0][]);
        SHELL_CELL = step;
    }

    private static List<double[]> shell(double s) {
        List<double[]> out = new ArrayList<>();
        int r = (int) Math.ceil(1.4 / s);
        for (int i = -r; i <= r; i++) for (int j = -r; j <= r; j++) for (int k = -r; k <= r; k++) {
            if (!in(i, j, k, s)) continue;
            if (in(i + 1, j, k, s) && in(i - 1, j, k, s) && in(i, j + 1, k, s) && in(i, j - 1, k, s) && in(i, j, k + 1, s) && in(i, j, k - 1, s)) continue;
            out.add(new double[] {i * s, 1.0 + j * s, k * s});
        }
        return out;
    }

    /** 角の丸い、縦長の箱のような形 */
    private static boolean in(int i, int j, int k, double s) {
        double a = Math.abs(i * s) / 0.84, b = Math.abs(j * s) / 1.16, c = Math.abs(k * s) / 0.84;
        return Math.pow(a, 2.6) + Math.pow(b, 2.6) + Math.pow(c, 2.6) <= 1;
    }

    // ------------------------------------------------------------------

    public MizuchiBody(long seed) {
        java.util.Random r = new java.util.Random(seed);
        for (int i = 0; i < COUNT; i++) {
            r1[i] = r.nextFloat();
            r2[i] = r.nextFloat();
            r3[i] = r.nextFloat();
        }
    }

    public static int ix(int i) {
        return i % N;
    }

    public static int iy(int i) {
        return i / N % N;
    }

    public static int iz(int i) {
        return i / (N * N);
    }

    /** 顕現: (sx, sy, sz) から湧き出して、立方体に組み上がる */
    public void begin(double sx, double sy, double sz, double ax, double ay, double az, float yaw) {
        cx = ocx = lastX = ax;
        cy = ocy = lastY = ay;
        cz = ocz = lastZ = az;
        this.yaw = oYaw = yaw;
        for (int i = 0; i < COUNT; i++) {
            x[i] = ox[i] = sx + (r1[i] - 0.5) * 0.12;
            y[i] = oy[i] = sy + (r2[i] - 0.5) * 0.12;
            z[i] = oz[i] = sz + (r3[i] - 0.5) * 0.12;
            size[i] = oSize[i] = 0;
            loose[i] = oLoose[i] = 1;
            // 下の段から積み上がる
            wait[i] = iy(i) * 1.3F + r1[i] * 5F;
            rate[i] = 0.70F + 0.10F * r2[i];
            task[i] = HOME;
            glow[i] = oGlow[i] = 1F;
        }
        retarget();
        started = true;
    }

    /** 顕現のムービー: 地面から集まる水（MizuchiSpring）が、そのまま立方体になる */
    private MizuchiSpring spring;

    public void begin(MizuchiSpring s) {
        spring = s;
        cx = ocx = lastX = s.cx;
        cy = ocy = lastY = s.cy;
        cz = ocz = lastZ = s.cz;
        yaw = oYaw = s.yawAt(0);
        for (int i = 0; i < COUNT; i++) {
            rate[i] = 0.55F + 0.15F * r2[i];
            task[i] = HOME;
            loose[i] = oLoose[i] = 1;
        }
        gather(0);
        System.arraycopy(x, 0, ox, 0, COUNT);
        System.arraycopy(y, 0, oy, 0, COUNT);
        System.arraycopy(z, 0, oz, 0, COUNT);
        started = true;
    }

    /** ムービーの水が、まだ立方体に集まっている途中か */
    private boolean gathering() {
        return spring != null && age < MizuchiSpring.FORM + 4;
    }

    private void gather(int t) {
        double[] o = new double[6];
        for (int i = 0; i < COUNT; i++) {
            spring.at(i, t, o);
            x[i] = o[0];
            y[i] = o[1];
            z[i] = o[2];
            size[i] = (float) o[3];
            loose[i] = (float) o[4];
            glow[i] = (float) o[5];
        }
    }

    /** 今の位置から、新しい目標へのずれを測り直す */
    private void retarget() {
        double[] t = new double[3];
        for (int i = 0; i < COUNT; i++) {
            if (task[i] == FALL) continue;
            target(i, t);
            dx[i] = x[i] - t[0];
            dy[i] = y[i] - t[1];
            dz[i] = z[i] - t[2];
        }
    }

    public boolean shielding() {
        return shielding;
    }

    /** 消える: 形が崩れて、しずくになって落ちる */
    public void end() {
        if (dying) return;
        dying = true;
        spring = null;
        strikes.clear();
        for (int i = 0; i < COUNT; i++) {
            task[i] = FALL;
            wait[i] = (N - 1 - iy(i)) * 0.8F + r1[i] * 4F;
            vx[i] = (r1[i] - 0.5) * 0.10;
            vy[i] = 0.02 + r2[i] * 0.06;
            vz[i] = (r3[i] - 0.5) * 0.10;
        }
    }

    public boolean finished() {
        return dying && dyingAge > 44;
    }

    /** 攻撃する: 敵に近い面のピクセルから使う。出せなければ false */
    public boolean strike(Strike s) {
        if (dying || shielding || gathering()) return false;
        double ex = s.tx - cx, ey = s.ty - cy, ez = s.tz - cz, d = Math.max(0.3, Math.sqrt(ex * ex + ey * ey + ez * ez));
        ex /= d;
        ey /= d;
        ez /= d;
        s.len = d;
        s.ax = cx;
        s.ay = cy;
        s.az = cz;
        List<Integer> free = new ArrayList<>();
        double[] key = new double[COUNT], t = new double[3];
        for (int i = 0; i < COUNT; i++) {
            if (task[i] != HOME) continue;
            home(i, t);
            key[i] = -((t[0] - cx) * ex + (t[1] - cy) * ey + (t[2] - cz) * ez) + (r1[i] - 0.5) * 0.12;
            free.add(i);
        }
        free.sort(Comparator.comparingDouble(i -> key[i]));
        int want = Math.min((int) (free.size() * 0.78), (int) (s.sweep ? 260 + d * 60 : 220 + d * 70));
        if (want < 24) return false;
        // 根元は太く、先は細く: 長さに沿って 1 マスずつ区切り、断面にピクセルを並べる
        int slices = Math.max(4, (int) (d / (CELL * 0.92)));
        double sum = 0;
        for (int k = 0; k < slices; k++) sum += taper(k / (double) slices, s.sweep);
        int n = 0;
        double carry = 0;
        for (int k = 0; k < slices && n < want; k++) {
            carry += want * taper(k / (double) slices, s.sweep) / sum;
            int c = Math.max(1, (int) carry);
            carry -= c;
            for (int q = 0; q < c && n < want; q++, n++) {
                int i = free.get(n);
                task[i] = STRIKE;
                strike[i] = s;
                su[i] = (k + 0.5F) / slices;
                int[] o = s.sweep ? BLADE[Math.min(q, BLADE.length - 1)] : ROUND[Math.min(q, ROUND.length - 1)];
                sa[i] = o[0];
                sb[i] = o[1];
                wait[i] = r2[i] * 0.8F;
                rate[i] = 0.30F + 0.22F * r3[i];
            }
        }
        strikes.add(s);
        retarget();
        return true;
    }

    private static double taper(double u, boolean sweep) {
        return sweep ? 0.55 + 0.75 * Math.sin(Math.PI * Math.pow(u, 0.8)) : 1.7 - 1.45 * u;
    }

    /** 断面: 中心から近い順 */
    private static final int[][] ROUND, BLADE;
    static {
        List<int[]> a = new ArrayList<>();
        for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) a.add(new int[] {i, j});
        List<int[]> b = new ArrayList<>(a);
        a.sort(Comparator.comparingDouble(o -> o[0] * o[0] + o[1] * o[1] + (o[0] + 0.3 * o[1]) * 0.05));
        ROUND = a.toArray(new int[0][]);
        b.sort(Comparator.comparingDouble(o -> Math.abs(o[0]) + 4.2 * Math.abs(o[1]) + (o[0] > 0 ? 0.1 : 0)));
        BLADE = b.toArray(new int[0][]);
    }

    /** 護りの殻が攻撃を受けた: 受けた所が波打って光る */
    public void ripple(double px, double py, double pz) {
        ripples.add(new double[] {px, py, pz, 0});
    }

    /** ピクセル i の、立方体の中での位置 */
    private void home(int i, double[] o) {
        cell(i, cx, cy, cz, yaw, o);
    }

    /** 中心 (cx,cy,cz)・向き yaw の立方体の中での、ピクセル i の位置 */
    static void cell(int i, double cx, double cy, double cz, float yaw, double[] o) {
        double hx = (ix(i) - (N - 1) / 2.0) * CELL, hy = (iy(i) - (N - 1) / 2.0) * CELL, hz = (iz(i) - (N - 1) / 2.0) * CELL;
        double c = Math.cos(yaw), s = Math.sin(yaw);
        o[0] = cx + hx * c - hz * s;
        o[1] = cy + hy;
        o[2] = cz + hx * s + hz * c;
    }

    private double px, py, pz;

    private void target(int i, double[] o) {
        switch (task[i]) {
            case STRIKE -> strikeAt(i, o);
            case SHIELD -> {
                double[] c = SHELL[cell[i] % SHELL.length];
                double k = cell[i] >= SHELL.length ? 0.93 : 1;      // 余ったピクセルは、内側にもう一枚
                o[0] = px + c[0] * k;
                o[1] = py + 1.0 + (c[1] - 1.0) * k;
                o[2] = pz + c[2] * k;
            }
            default -> home(i, o);
        }
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static double smooth(double v) {
        v = clamp(v);
        return v * v * (3 - 2 * v);
    }

    /** 攻撃の形: 槍はしなりながら伸び、薙ぎは先が遅れてついてくる */
    private void strikeAt(int i, double[] o) {
        Strike s = strike[i];
        double t = s.t;
        double g = t <= REACH ? 1 - Math.pow(1 - clamp(t / REACH), 2.2) : 1 - smooth((t - KEEP) / (END - KEEP));
        double u = Math.min(su[i], g);
        double ex = s.tx - s.ax, ey = s.ty - s.ay, ez = s.tz - s.az;
        double len = Math.max(0.2, Math.sqrt(ex * ex + ey * ey + ez * ez));
        ex /= len;
        ey /= len;
        ez /= len;
        // 横と上
        double hx = -ez, hz = ex, h = Math.sqrt(hx * hx + hz * hz);
        if (h < 1.0E-3) {
            hx = 1;
            hz = 0;
            h = 1;
        }
        hx /= h;
        hz /= h;
        double qx, qy, qz;
        if (s.sweep) {
            double a = s.turn * (0.5 - smooth((t - 1.2 - 1.8 * u) / 6.0)) * 2.0;
            double ca = Math.cos(a), sa_ = Math.sin(a), l = len * 1.12 * u;
            double fx = ex * ca + hx * sa_, fz = ez * ca + hz * sa_;
            qx = s.ax + fx * l;
            qy = s.ay + ey * l;
            qz = s.az + fz * l;
            // 刃: 平たく（横に広く、薄い）
            double nx = -fz, nz = fx;
            qx += nx * sa[i] * CELL;
            qz += nz * sa[i] * CELL;
            qy += sb[i] * CELL;
        } else {
            double l = len * u, b = s.bend * Math.sin(Math.PI * u) * len * 0.16 * (t < REACH ? 1.0 : 1.0 - 0.7 * smooth((t - REACH) / 3.0));
            double wob = 0.05 * Math.sin(u * 9 - t * 1.4) * Math.sin(Math.PI * u) * len * 0.3;
            // 上向き（槍に垂直）
            double vx = -ey * ex, vy = 1 - ey * ey, vz = -ey * ez, v = Math.max(1.0E-3, Math.sqrt(vx * vx + vy * vy + vz * vz));
            vx /= v;
            vy /= v;
            vz /= v;
            double oa = b + sa[i] * CELL, ob = Math.abs(b) * 0.55 + wob + sb[i] * CELL;
            qx = s.ax + ex * l + hx * oa + vx * ob;
            qy = s.ay + ey * l + vy * ob;
            qz = s.az + ez * l + hz * oa + vz * ob;
        }
        // 立方体と同じ目の格子にそろえる（ピクセルで描いた形になる）
        double c = Math.cos(yaw), sn = Math.sin(yaw), rx = qx - cx, rz = qz - cz;
        double lx = rx * c + rz * sn, lz = -rx * sn + rz * c, ly = qy - cy;
        lx = Math.rint(lx / CELL + 0.5) * CELL - CELL / 2;
        ly = Math.rint(ly / CELL + 0.5) * CELL - CELL / 2;
        lz = Math.rint(lz / CELL + 0.5) * CELL - CELL / 2;
        o[0] = cx + lx * c - lz * sn;
        o[1] = cy + ly;
        o[2] = cz + lx * sn + lz * c;
    }

    /**
     * 1 tick 進める。
     * @param ax,ay,az 立方体が浮く所
     * @param px,py,pz 主（覆う相手）の足もと
     * @param guard    体を覆うか
     * @param ground   主の足もとの高さ（崩れた時に落ちる所）
     */
    public void tick(double ax, double ay, double az, float yawTo, double px, double py, double pz, boolean guard, double ground) {
        if (!started) return;
        age++;
        this.px = px;
        this.py = py;
        this.pz = pz;
        System.arraycopy(x, 0, ox, 0, COUNT);
        System.arraycopy(y, 0, oy, 0, COUNT);
        System.arraycopy(z, 0, oz, 0, COUNT);
        System.arraycopy(size, 0, oSize, 0, COUNT);
        System.arraycopy(glow, 0, oGlow, 0, COUNT);
        System.arraycopy(loose, 0, oLoose, 0, COUNT);
        ocx = cx;
        ocy = cy;
        ocz = cz;
        oYaw = yaw;
        if (dying) {
            fall(ground);
            return;
        }
        if (gathering()) {
            yaw = spring.yawAt(age);
            gather(age);
            return;
        }
        // 立方体は、少し遅れて主についていく
        double far = Math.abs(ax - cx) + Math.abs(ay - cy) + Math.abs(az - cz);
        double k = far > 12 ? 1 : 0.24;
        cx += (ax - cx) * k;
        cy += (ay - cy) * k;
        cz += (az - cz) * k;
        yaw += (yawTo - yaw) * 0.12F;
        double mx = cx - lastX, my = cy - lastY, mz = cz - lastZ;
        if (far > 12) mx = my = mz = 0;
        lastX = cx;
        lastY = cy;
        lastZ = cz;

        for (Strike s : strikes) s.t++;
        boolean change = false;
        for (int i = 0; i < COUNT; i++) {
            if (task[i] == STRIKE && strike[i].over()) {
                go(i, HOME, r1[i] * 2.5F, 0.55F + 0.15F * r2[i]);
                strike[i] = null;
                change = true;
            }
        }
        strikes.removeIf(Strike::over);
        if (guard != shielding) {
            shielding = guard;
            change = true;
            if (guard) {
                strikes.clear();
                cover();
            } else for (int i = 0; i < COUNT; i++) go(i, HOME, r1[i] * 4F, 0.62F + 0.12F * r2[i]);
        }
        if (change) retarget();

        for (double[] r : ripples) r[3]++;
        ripples.removeIf(r -> r[3] > 9);

        double[] t = new double[3];
        for (int i = 0; i < COUNT; i++) {
            target(i, t);
            if (wait[i] > 0) {
                // まだ動かない: 目標が動いても、その場に留まる（少しだけ引きずられる）
                wait[i]--;
                dx[i] = x[i] - t[0];
                dy[i] = y[i] - t[1];
                dz[i] = z[i] - t[2];
                if (size[i] <= 0) {     // 顕現の前
                    glow[i] = 1;
                    continue;
                }
            } else {
                size[i] += (goal(i) - size[i]) * 0.35F;
            }
            double r = wait[i] > 0 ? 1 : rate[i];
            dx[i] *= r;
            dy[i] *= r;
            dz[i] *= r;
            double d = Math.sqrt(dx[i] * dx[i] + dy[i] * dy[i] + dz[i] * dz[i]);
            if (task[i] == HOME && wait[i] <= 0) {
                // 速く動くと、しっぽのようにピクセルが遅れる
                double lag = r1[i] * r1[i] * r1[i] * 0.85;
                dx[i] -= mx * lag;
                dy[i] -= my * lag;
                dz[i] -= mz * lag;
                if (d < 0.014 && Math.abs(mx) + Math.abs(my) + Math.abs(mz) < 0.02) dx[i] = dy[i] = dz[i] = 0;
            }
            // 流れる間は、水のように渦を巻く
            double w = Math.min(0.45, d * 0.30), a = age * 0.45 + r2[i] * 6.283 + d * 1.6;
            x[i] = t[0] + dx[i] + Math.cos(a) * w * (0.4 + r3[i]);
            y[i] = t[1] + dy[i] + Math.sin(a * 0.8 + r1[i] * 5) * w * 0.7;
            z[i] = t[2] + dz[i] + Math.sin(a) * w * (0.4 + r3[i]);
            float l = (float) Math.min(1, Math.max(0, d - 0.008) * 9);
            if (task[i] == STRIKE) l = Math.max(l, 0.55F);
            if (task[i] == SHIELD) l = Math.max(l, 0.30F);
            loose[i] = l;
            glow[i] = Math.max(glow[i] * 0.86F, task[i] == STRIKE ? 0.45F + 0.50F * su[i] : 0F);
            if (task[i] == SHIELD) for (double[] q : ripples) {
                double ex = x[i] - q[0], ey = y[i] - q[1], ez = z[i] - q[2], e = Math.sqrt(ex * ex + ey * ey + ez * ez);
                double f = Math.exp(-Math.pow((e - q[3] * 0.26) / 0.20, 2)) * (1 - q[3] / 10);
                if (f < 0.02) continue;
                glow[i] = (float) Math.min(1, glow[i] + f);
                double nx = x[i] - px, nz = z[i] - pz, n = Math.max(0.2, Math.sqrt(nx * nx + nz * nz));
                x[i] += nx / n * f * 0.14;
                z[i] += nz / n * f * 0.14;
            }
        }
    }

    private float goal(int i) {
        return task[i] == SHIELD ? (float) (SHELL_CELL / CELL) : 1F;
    }

    private void go(int i, int to, float w, float r) {
        task[i] = (byte) to;
        wait[i] = w;
        rate[i] = r;
    }

    /** 立方体のピクセルを、上から順に殻のマスへ割り当てる */
    private void cover() {
        Integer[] order = new Integer[COUNT];
        for (int i = 0; i < COUNT; i++) order[i] = i;
        Arrays.sort(order, Comparator.comparingDouble(i -> -y[i] + r1[i] * 0.1));
        // 同じ高さの帯の中では、近い向きのマスへ
        int band = 50;
        for (int b = 0; b < COUNT; b += band) {
            int e = Math.min(COUNT, b + band);
            Integer[] part = Arrays.copyOfRange(order, b, e);
            Arrays.sort(part, Comparator.comparingDouble(i -> Math.atan2(z[i] - pz, x[i] - px)));
            Integer[] cells = new Integer[e - b];
            for (int j = 0; j < cells.length; j++) cells[j] = b + j;
            Arrays.sort(cells, Comparator.comparingDouble(j -> Math.atan2(SHELL[j % SHELL.length][2], SHELL[j % SHELL.length][0])));
            for (int j = 0; j < part.length; j++) {
                int i = part[j];
                cell[i] = cells[j];
                strike[i] = null;
                go(i, SHIELD, (b / (float) COUNT) * 2.6F + r2[i] * 0.8F, 0.40F + 0.14F * r3[i]);
            }
        }
    }

    private void fall(double ground) {
        dyingAge++;
        for (int i = 0; i < COUNT; i++) {
            loose[i] = Math.min(1, loose[i] + 0.12F);
            glow[i] *= 0.9F;
            if (wait[i] > 0) {
                wait[i]--;
                continue;
            }
            vy[i] -= 0.045;
            x[i] += vx[i];
            y[i] += vy[i];
            z[i] += vz[i];
            if (y[i] < ground + 0.04) {
                y[i] = ground + 0.04;
                if (vy[i] < -0.12) {
                    vy[i] *= -0.25;
                    vx[i] += (r1[i] - 0.5) * 0.14;
                    vz[i] += (r3[i] - 0.5) * 0.14;
                } else vy[i] = 0;
                vx[i] *= 0.72;
                vz[i] *= 0.72;
                size[i] *= 0.80F;
            } else size[i] *= 0.985F;
        }
    }

    // ------------------------------------------------------------------ 描く形

    /** 頂点を受け取る。4 つで 1 枚。(lx,ly,lz) = 立方体の中での場所 0〜1、u,v = 面の中の場所 0〜1 */
    public interface Out {
        void v(double x, double y, double z, float nx, float ny, float nz, float lx, float ly, float lz, float u, float v, float loose, float glow);
    }

    static final int[][] DIR = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    /** 面ごとの 4 頂点（-1 / 1） */
    static final int[][][] FACE = {
            {{1, -1, -1}, {1, 1, -1}, {1, 1, 1}, {1, -1, 1}}, {{-1, -1, 1}, {-1, 1, 1}, {-1, 1, -1}, {-1, -1, -1}},
            {{-1, 1, -1}, {-1, 1, 1}, {1, 1, 1}, {1, 1, -1}}, {{-1, -1, 1}, {-1, -1, -1}, {1, -1, -1}, {1, -1, 1}},
            {{1, -1, 1}, {1, 1, 1}, {-1, 1, 1}, {-1, -1, 1}}, {{-1, -1, -1}, {-1, 1, -1}, {1, 1, -1}, {1, -1, -1}}};
    static final float[][] UV = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};

    /** 立方体 1 個（隠れる面を省かない） */
    static void box(double wx, double wy, double wz, double h, float ca, float sa, float lx, float ly, float lz, float loose, float glow, Out out) {
        for (int f = 0; f < 6; f++) {
            int[] n = DIR[f];
            float nx = n[0] * ca - n[2] * sa, nz = n[0] * sa + n[2] * ca;
            for (int q = 0; q < 4; q++) {
                int[] e = FACE[f][q];
                double qx = e[0] * h, qz = e[2] * h;
                out.v(wx + qx * ca - qz * sa, wy + e[1] * h, wz + qx * sa + qz * ca, nx, n[1], nz, lx, ly, lz, UV[q][0], UV[q][1], loose, glow);
            }
        }
    }

    public void build(float p, Out out) {
        if (spring != null) spring.buildExtra(age - 1 + p, out);
        float yw = oYaw + (yaw - oYaw) * p, c = (float) Math.cos(yw), s = (float) Math.sin(yw);
        // 殻は、世界の向きにそろっている（主が振り向いても回らない）
        for (int i = 0; i < COUNT; i++) {
            float sz = oSize[i] + (size[i] - oSize[i]) * p;
            if (sz < 0.03F) continue;
            float l = oLoose[i] + (loose[i] - oLoose[i]) * p, g = oGlow[i] + (glow[i] - oGlow[i]) * p;
            double wx = ox[i] + (x[i] - ox[i]) * p, wy = oy[i] + (y[i] - oy[i]) * p, wz = oz[i] + (z[i] - oz[i]) * p;
            boolean shell = task[i] == SHIELD;
            float ca = shell ? 1 : c, sa_ = shell ? 0 : s;
            double h = CELL / 2 * sz * (1 - 0.10 * Math.min(1, l));
            int a = ix(i), b = iy(i), d = iz(i);
            boolean solid = l < 0.05F;
            for (int f = 0; f < 6; f++) {
                int[] n = DIR[f];
                if (solid) {
                    int na = a + n[0], nb = b + n[1], nd = d + n[2];
                    if (na >= 0 && nb >= 0 && nd >= 0 && na < N && nb < N && nd < N) {
                        int j = na + N * (nb + N * nd);
                        if (loose[j] < 0.05F && oLoose[j] < 0.05F && size[j] > 0.9F) continue;    // となりとくっついている面
                    }
                }
                float nx = n[0] * ca - n[2] * sa_, nz = n[0] * sa_ + n[2] * ca;
                for (int q = 0; q < 4; q++) {
                    int[] e = FACE[f][q];
                    double qx = e[0] * h, qz = e[2] * h;
                    out.v(wx + qx * ca - qz * sa_, wy + e[1] * h, wz + qx * sa_ + qz * ca, nx, n[1], nz,
                            (a + 0.5F + 0.5F * e[0]) / N, (b + 0.5F + 0.5F * e[1]) / N, (d + 0.5F + 0.5F * e[2]) / N, UV[q][0], UV[q][1], l, g);
                }
            }
        }
    }
}
