package luckytail.katanacraft.entity.hydra;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * ヒュドラの首の形（サーバー: 首の当たり判定・口の位置、クライアント: HydraModel の骨）。
 * 単位はブロック。「ローカル」は描画される空間（x 右・y 上・-Z が前、原点はヒュドラの足もと＝エンティティの位置）。
 * tools/hydra/rig.py と同じ式。
 */
public final class HydraRig {
    private HydraRig() {}

    public static final int SLOTS = 18, SEGS = 10, TAIL = 14;
    /** 水面（エンティティの位置からの高さ） */
    public static final double WATER_REL = 1.4;
    private static final double BODY_PIVOT_Y = 1.3;
    /** 頭の長さ（首のつなぎ目から口の先まで） */
    public static final double HEAD_LEN = 3.0;

    // ---------------------------------------------------------------- 座標

    /** ローカル → ワールド（体の向き yaw は度） */
    public static Vec3 toWorld(Vec3 l, Vec3 pos, float yawDeg) {
        double th = (180.0 - yawDeg) * Mth.DEG_TO_RAD;
        double c = Math.cos(th), s = Math.sin(th);
        return new Vec3(pos.x + l.x * c + l.z * s, pos.y + l.y, pos.z - l.x * s + l.z * c);
    }

    public static Vec3 toLocal(Vec3 w, Vec3 pos, float yawDeg) {
        double th = -(180.0 - yawDeg) * Mth.DEG_TO_RAD;
        double x = w.x - pos.x, z = w.z - pos.z;
        double c = Math.cos(th), s = Math.sin(th);
        return new Vec3(x * c + z * s, w.y - pos.y, -x * s + z * c);
    }

    /** ローカルの向き → ワールドの向き */
    public static Vec3 dirToWorld(Vec3 d, float yawDeg) {
        return toWorld(d, Vec3.ZERO, yawDeg);
    }

    // ---------------------------------------------------------------- 首の根もと・休む位置

    /** {角度, 列}。前の9本が1列目、あとから生える9本が2列目 */
    private static double phi(int k) {
        int row = k / 9, j = k % 9;
        return (j / 8.0 * 2 - 1) * 1.25 + (row == 1 ? 0.14 : 0);
    }

    public static Vec3 neckBase(int k, float pitch) {
        double phi = phi(k);
        int row = k / 9;
        Vec3 b = new Vec3(Math.sin(phi) * 3.6, 3.4 + row * 0.6, -5.4 + Math.abs(Math.sin(phi)) * 1.6 + row * 1.6);
        return rotX(b.subtract(0, BODY_PIVOT_Y, 0), pitch).add(0, BODY_PIVOT_Y, 0);
    }

    /** ゆったり揺れながら、扇のように並んで構える位置 */
    public static Vec3 restHead(int k, double t, float pitch) {
        double phi = phi(k);
        int row = k / 9;
        double R = 10.5 + row * 3.0;
        Vec3 p = new Vec3(Math.sin(phi) * R, 11.0 + row * 3.0 + Math.cos(phi * 1.6) * 3.0, -7.0 - Math.cos(phi) * 4.0 + row * 2.0);
        p = p.add(Math.sin(t * 0.05 + k * 1.7) * 0.8, Math.sin(t * 0.07 + k) * 0.6, Math.cos(t * 0.045 + k * 2.1) * 0.7);
        return rotX(p.subtract(0, BODY_PIVOT_Y, 0), pitch * 0.6F).add(0, BODY_PIVOT_Y, 0);
    }

    /** 伏せた（ダウンした）首の頭の位置: 体の前の地面に扇のように広がる */
    public static Vec3 downPoint(int k, double t) {
        double phi = phi(k);
        int row = k / 9;
        double R = 8.5 + row * 2.5;
        return new Vec3(Math.sin(phi) * R, 1.0 + Math.sin(t * 0.12 + k) * 0.08, -7.0 - Math.cos(phi) * 5.5 - row * 1.5);
    }

    /** 水を汲む時に頭を下ろす所（体の横の水面） */
    public static Vec3 drinkPoint(int k, double t) {
        double phi = phi(k);
        return new Vec3(Math.sin(phi) * 9.5 + Math.signum(Math.sin(phi) + 1e-3) * 2.0, WATER_REL + 1.7 + Math.sin(t * 0.3 + k) * 0.15,
                -3.5 - Math.cos(phi) * 6.5);
    }

    static Vec3 rotX(Vec3 v, double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new Vec3(v.x, v.y * c - v.z * s, v.y * s + v.z * c);
    }

    // ---------------------------------------------------------------- 首の曲線

    public static Vec3 norm(Vec3 v) {
        double l = v.length();
        return l < 1e-6 ? new Vec3(0, 0, -1) : v.scale(1 / l);
    }

    private static Vec3 bez(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, double t) {
        double u = 1 - t;
        return p0.scale(u * u * u).add(p1.scale(3 * u * u * t)).add(p2.scale(3 * u * t * t)).add(p3.scale(t * t * t));
    }

    /** 根もとから頭まで、SEGS+1 個の点 */
    public static Vec3[] neckPoints(Vec3 base, Vec3 head, Vec3 dir) {
        double L = head.subtract(base).length();
        Vec3 p1 = base.add(norm(new Vec3(0, 1, -0.3)).scale(L * 0.45));
        Vec3 p2 = head.subtract(dir.scale(L * 0.35));
        Vec3[] out = new Vec3[SEGS + 1];
        for (int i = 0; i <= SEGS; i++) out[i] = bez(base, p1, p2, head, (double) i / SEGS);
        return out;
    }

    /** -Z をこの向きに向ける回転 {rx, ry}（R = Ry·Rx） */
    public static float[] orient(Vec3 d) {
        d = norm(d);
        return new float[] {(float) Math.asin(Mth.clamp(d.y, -1, 1)), (float) Math.atan2(-d.x, -d.z)};
    }

    // ---------------------------------------------------------------- 頭の位置

    public static final class Pose {
        public Vec3 base, pos, dir;
        public float jaw, grow = 1F;
        public boolean head = true, neck = true, stump;
        /** 見えている首の節の数（落ちていく首は先から減る） */
        public int segVisible = SEGS;
        /** 頭の傾き（首をかしげる） */
        public float roll;
        /** 首のしなり（首の中ほどを、このぶんずらす。ローカル） */
        public Vec3 bend = Vec3.ZERO;

        /** 口の先 */
        public Vec3 mouth() {
            return pos.add(dir.scale(HEAD_LEN));
        }

        /** 頭の真ん中（当たり判定） */
        public Vec3 center() {
            return pos.add(dir.scale(HEAD_LEN * 0.5));
        }
    }

    private static double ease(double x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static Vec3 lerp(Vec3 a, Vec3 b, double t) {
        return a.add(b.subtract(a).scale(t));
    }

    /**
     * 首 k の今の姿。
     * @param time   ゲーム時刻（クライアントは部分 tick を足す）
     * @param pos    ヒュドラの位置、yaw は体の向き（度）、pitch は体の前上がりの角度（ラジアン）
     * @param look   見る相手（ワールド。null なら前）
     */
    /** 頭上の水球の中心（ローカル） */
    public static final Vec3 ORB_LOCAL = new Vec3(0, 25, -3);

    public static Pose head(int k, HydraHead h, double time, Vec3 pos, float yaw, float pitch, Vec3 look) {
        return head(k, h, time, pos, yaw, pitch, look, 0F);
    }

    /** @param tuck 跳ねる時に首をすくめる度合い（0..1） */
    public static Pose head(int k, HydraHead h, double time, Vec3 pos, float yaw, float pitch, Vec3 look, float tuck) {
        Pose p = new Pose();
        p.base = neckBase(k, pitch);
        Vec3 rest = restHead(k, time, pitch);
        if (tuck > 0) {
            // 首を体へ引き寄せて、後ろへ流す
            Vec3 tucked = p.base.add(rest.subtract(p.base).multiply(0.75, 0.55, 0.4)).add(0, 0, 3.0);
            rest = lerp(rest, tucked, tuck);
        }
        Vec3 fwd = norm(new Vec3(0, -0.25, -1));
        Vec3 lookL = look != null ? toLocal(look, pos, yaw) : null;
        Vec3 idleDir = lookL != null ? norm(lerp(fwd, norm(lookL.subtract(rest)), 0.8)) : fwd;
        Vec3 T = toLocal(h.target(), pos, yaw);
        double e = time - h.t0;
        p.pos = rest;
        p.dir = idleDir;
        p.jaw = (float) (0.08 + 0.06 * Math.sin(time * 0.1 + k));
        // ときどき威嚇してあごを鳴らす・首をかしげる
        double hiss = Math.sin(time * 0.031 + k * 2.7);
        if (hiss > 0.93) p.jaw = (float) (0.2 + (hiss - 0.93) * 10);
        p.roll = (float) (Math.sin(time * 0.043 + k * 1.3) * 0.18);
        switch (h.mode) {
            case HydraHead.NONE -> {
                p.head = false;
                p.neck = false;
            }
            case HydraHead.SLAM -> {
                // 首をしならせて叩きつける: 後ろへ大きく振りかぶり、首を遅らせて鞭のように振り下ろす
                Vec3 toward = norm(new Vec3(T.x - p.base.x, 0, T.z - p.base.z));
                Vec3 high = p.base.add(T.subtract(p.base).scale(0.2)).add(0, 13, 0).subtract(toward.scale(3.0));
                // 溜めきった構え（さらに後ろへ引き絞る）
                Vec3 coiled = high.subtract(toward.scale(2.8)).add(0, 1.8, 0);
                if (e < HydraHead.SLAM_RISE) {
                    double s = ease(e / HydraHead.SLAM_RISE);
                    p.pos = lerp(rest, high, s);
                    p.dir = norm(lerp(idleDir, norm(T.subtract(p.pos)), s));
                    p.jaw = (float) (0.7 * s);
                    p.bend = toward.scale(2.0 * Math.sin(s * Math.PI)).add(0, -1.0 * s, 0);
                } else if (e < HydraHead.SLAM_SWING) {
                    // 構えて狙う（ゆらゆら）→ 止まったら、引き絞って震える
                    double c = Mth.clamp((e - HydraHead.SLAM_LOCK) / (double) (HydraHead.SLAM_SWING - HydraHead.SLAM_LOCK), 0, 1);
                    c = ease(c);
                    double sway = (1 - c) * 0.5;
                    Vec3 base = lerp(high, coiled, c);
                    p.pos = base.add(Math.sin(time * 0.21 + k) * sway, Math.sin(time * 0.17 + k) * sway, 0)
                            .add(Math.sin(time * 3.1 + k) * 0.18 * c, Math.cos(time * 2.7) * 0.12 * c, 0);
                    p.dir = norm(T.subtract(p.pos));
                    p.jaw = (float) (0.7 + 0.25 * c);
                    p.bend = toward.scale(-1.0 - 1.6 * c).add(0, -1.0 - 0.8 * c, 0);
                } else if (e < HydraHead.SLAM_STRIKE) {
                    double u = (e - HydraHead.SLAM_SWING) / (HydraHead.SLAM_STRIKE - HydraHead.SLAM_SWING);
                    p.pos = lerp(coiled, T, u * u);
                    p.dir = norm(T.subtract(coiled));
                    p.jaw = (float) (0.95 * (1 - u));
                    p.bend = toward.scale(-3.0 * Math.sin(u * Math.PI)).add(0, 2.0 * u, 0);
                } else if (e < HydraHead.SLAM_REST) {
                    // 地面に叩きつけたまま（斬るなら今）
                    p.pos = T.add(0, Math.sin(time * 0.4) * 0.05, 0);
                    Vec3 flat = T.subtract(p.base);
                    p.dir = norm(new Vec3(flat.x, -0.3 * flat.horizontalDistance(), flat.z));
                    p.jaw = (float) (0.15 + 0.1 * Math.sin(time * 0.5));
                    double after = (e - HydraHead.SLAM_STRIKE) / 10.0;
                    p.bend = after < 1 ? toward.scale(1.2 * Math.sin(after * Math.PI)) : Vec3.ZERO;   // 叩いた反動の揺れ
                } else {
                    double s = ease((e - HydraHead.SLAM_REST) / (HydraHead.SLAM_END - HydraHead.SLAM_REST));
                    p.pos = lerp(T, rest, s);
                    p.dir = norm(lerp(norm(T.subtract(p.base)), idleDir, s));
                }
            }
            case HydraHead.DRINK -> {
                // 湖に顔をつけて水を汲む
                Vec3 w = drinkPoint(k, time);
                double s = ease(e / 15.0);
                p.pos = lerp(rest, w, s);
                p.dir = norm(lerp(idleDir, norm(new Vec3(0, -0.85, -0.45)), s));
                p.jaw = (float) (0.35 + 0.2 * Math.sin(time * 0.4 + k));
            }
            case HydraHead.BEAM -> {
                Vec3 toward = norm(T.subtract(rest));
                Vec3 aimPos = rest.add(toward.scale(1.5)).add(0, 1.0, 0);
                if (e < HydraHead.BEAM_CHARGE) {
                    double s = ease(e / HydraHead.BEAM_CHARGE);
                    // 首をそらして溜める
                    p.pos = lerp(rest, aimPos.subtract(toward.scale(2.0 * Math.sin(s * Math.PI))), s);
                    p.jaw = (float) s;
                } else if (e < HydraHead.BEAM_END) {
                    p.pos = aimPos.subtract(toward.scale(0.25 + 0.15 * Math.sin(time * 1.7)));
                    p.jaw = 1F;
                } else {
                    double s = ease((e - HydraHead.BEAM_END) / 16.0);
                    p.pos = lerp(aimPos, rest, s);
                    p.jaw = (float) (1 - s);
                }
                p.dir = norm(T.subtract(p.pos));
            }
            case HydraHead.SPIT -> {
                Vec3 toward = norm(T.subtract(rest));
                Vec3 back = rest.subtract(toward.scale(1.6)).add(0, 1.0, 0);
                Vec3 lunge = rest.add(toward.scale(2.5));
                if (e < 12) {
                    p.pos = lerp(rest, back, ease(e / 12));
                    p.jaw = 0.3F;
                } else if (e < 18) {
                    p.pos = lerp(back, lunge, (e - 12) / 6);
                    p.jaw = 1F;
                } else {
                    p.pos = lerp(lunge, rest, ease((e - 18) / 12));
                    p.jaw = (float) Math.max(0, 1 - (e - 18) / 8);
                }
                p.dir = norm(T.subtract(p.pos));
            }
            case HydraHead.BITE -> {
                // 首を低くして、蛇のようにくねらせながら這い寄り、噛みつく
                Vec3 toward = norm(T.subtract(p.base));
                Vec3 side = norm(toward.cross(new Vec3(0, 1, 0)));
                Vec3 low = lerp(p.base, T, 0.45).add(0, 0, 0);
                low = new Vec3(low.x, Math.max(T.y + 1.6, 1.5), low.z);
                Vec3 at = T.subtract(norm(T.subtract(low)).scale(HEAD_LEN * 0.8));
                double wig = Math.sin(time * 0.55 + k);
                if (e < 14) {
                    double s = ease(e / 14);
                    p.pos = lerp(rest, low, s).add(side.scale(wig * 1.4 * s));
                    p.jaw = (float) (0.3 * s);
                    p.bend = side.scale(-wig * 2.2 * s).add(0, -1.5 * s, 0);
                } else if (e < HydraHead.BITE_AT) {
                    double u = (e - 14) / (HydraHead.BITE_AT - 14.0);
                    p.pos = lerp(low, at, u * u);
                    p.jaw = 1F;
                    p.bend = side.scale(-wig * 1.2 * (1 - u)).add(0, -1.0, 0);
                } else if (e < 26) {
                    p.pos = at;
                    p.jaw = 0F;
                    p.bend = new Vec3(0, -0.8, 0);
                } else {
                    double s = ease((e - 26) / 20);
                    p.pos = lerp(at, rest, s);
                    p.jaw = 0F;
                }
                p.dir = norm(T.subtract(p.pos));
            }
            case HydraHead.DOWN -> {
                // ダウン: 首がすべて地面にだらりと伸びる
                Vec3 d = downPoint(k, time);
                double s = ease(e / 20.0);
                p.pos = lerp(rest, d, s);
                Vec3 out = norm(new Vec3(d.x - p.base.x, 0, d.z - p.base.z));
                p.dir = norm(lerp(idleDir, out.add(0, -0.25, 0), s));
                p.jaw = (float) (0.3 + 0.1 * Math.sin(time * 0.2 + k));
                p.roll = (float) (0.5 * s * Math.signum(d.x + 1e-3));
                p.bend = new Vec3(0, -2.5 * s, 0);
            }
            case HydraHead.RISE -> {
                // ダウンから起き上がる: 一度もがいて持ち上げかけ、震えながら首を起こし、最後に吼える
                Vec3 d = downPoint(k, time);
                double s = ease(Mth.clamp((e - 8) / (HydraHead.RISE_TIME - 8.0), 0, 1));
                double struggle = e < 14 ? Math.sin(e / 14.0 * Math.PI) : 0;
                double shake = Math.sin(s * Math.PI) * 0.7;
                Vec3 out = norm(new Vec3(d.x - p.base.x, 0, d.z - p.base.z));
                p.pos = lerp(d, rest, s).add(Math.sin(time * 1.3 + k * 1.7) * shake, 1.6 * struggle * (1 - s), Math.cos(time * 1.1 + k) * shake * 0.5);
                p.dir = norm(lerp(out.add(0, -0.25 + 0.4 * struggle, 0), norm(new Vec3(0, 0.5, -1)), s));
                p.jaw = (float) (s > 0.65 ? Math.min(1, (s - 0.65) / 0.25) : 0.3 * struggle);
                p.roll = (float) (0.5 * (1 - s) * Math.signum(d.x + 1e-3) + Math.sin(time * 1.7 + k) * 0.2 * shake);
                p.bend = new Vec3(0, -2.5 * (1 - s) + 1.2 * struggle + 0.8 * Math.sin(s * Math.PI), 0);
            }
            case HydraHead.DEAD -> {
                Vec3 sd = norm(rest.subtract(p.base));
                p.pos = p.base.add(sd.scale(1.6));
                p.dir = sd;
                p.head = false;
                p.stump = true;
                p.grow = 0F;
            }
            case HydraHead.DYING -> {
                // 斬り落とされた: 垂れ下がりながら、頭→首の先から順に爆ぜて消える
                double sag = Math.min(e, 30) * 0.06;
                p.pos = T.add(0, -sag, 0);
                p.dir = norm(new Vec3(0, -0.6, -0.8));
                p.head = e < HydraHead.DYING_HEAD;
                int gone = e < HydraHead.DYING_HEAD ? 0 : (int) ((e - HydraHead.DYING_HEAD) / HydraHead.DYING_STEP) + 1;
                p.segVisible = Math.max(2, SEGS - gone);
                p.jaw = 0.8F;
                p.roll = 0.4F;
            }
            case HydraHead.ROAR -> {
                // 首を反らせて吼える
                double s = Math.sin(Math.min(1, e / (double) HydraHead.ROAR_TIME) * Math.PI);
                p.pos = rest.add(new Vec3(0, 2.6, 2.2).scale(s)).add(Math.sin(time * 2.1 + k) * 0.12 * s, 0, 0);
                p.dir = norm(lerp(idleDir, norm(new Vec3(0, 0.7, -1)), s));
                p.jaw = (float) Math.min(1, s * 1.6);
                p.roll = (float) (Math.sin(time * 1.3 + k) * 0.25 * s);
            }
            case HydraHead.BELLOW, HydraHead.SHAKE -> {
                // 長く吼える（SHAKE は首を左右に振りながら）
                int len = h.mode == HydraHead.BELLOW ? HydraHead.BELLOW_TIME : HydraHead.SHAKE_TIME;
                double s = ease(Mth.clamp(Math.min(e / 10.0, (len - e) / 10.0), 0, 1));
                Vec3 up = rest.add(new Vec3(0, 3.0, 2.4).scale(s));
                double sw = h.mode == HydraHead.SHAKE ? Math.sin(e * 0.32 + k * 0.9) * 3.2 * s : 0;
                p.pos = up.add(sw, Math.sin(time * 1.9 + k) * 0.15 * s, 0);
                Vec3 d = norm(new Vec3(sw * 0.35, 0.75, -1));
                p.dir = norm(lerp(idleDir, d, s));
                p.jaw = (float) (s * (0.85 + 0.15 * Math.sin(time * 1.7 + k)));
                p.roll = (float) (Math.sin(time * 1.1 + k) * 0.3 * s + sw * 0.08);
                p.bend = new Vec3(-sw * 0.4, 0.6 * s, 0);
            }
            case HydraHead.MORTAR -> {
                // 首を高く掲げて、空へ毒の弾頭を撃ち上げる（撃つたびに反動）
                double s = ease(Mth.clamp(Math.min(e / 16.0, (HydraHead.MORTAR_END - e) / 12.0), 0, 1));
                Vec3 up = rest.add(new Vec3(0, 5.5, 3.0).scale(s));
                Vec3 d = norm(new Vec3(p.base.x * 0.05, 1, -0.45));
                double kick = 0;
                for (int i = 0; i < HydraHead.MORTAR_SHOTS; i++) {
                    double f = e - (HydraHead.MORTAR_FIRE0 + i * HydraHead.MORTAR_GAP);
                    if (f >= 0 && f < 6) kick = Math.max(kick, 1 - f / 6);
                }
                p.dir = norm(lerp(idleDir, d, s));
                p.pos = up.subtract(p.dir.scale(1.2 * kick));
                p.jaw = (float) (0.25 * s + 0.75 * kick);
                p.bend = new Vec3(0, 1.2 * s, 0.8 * s);
            }
            case HydraHead.ORB -> {
                // 首を空へ掲げ、頭上の巨大な水球に水を送る
                double s = ease(Mth.clamp(e / 24.0, 0, 1));
                Vec3 to = ORB_LOCAL.subtract(p.base);
                Vec3 up = p.base.add(to.scale(0.42)).add(Math.sin(time * 0.3 + k) * 0.3, 0, 0);
                p.pos = lerp(rest, up, s);
                p.dir = norm(lerp(idleDir, norm(ORB_LOCAL.subtract(p.pos)), s));
                p.jaw = (float) (s * (0.7 + 0.2 * Math.sin(time * 0.9 + k)));
                p.bend = new Vec3(0, 1.5 * s, 0);
            }
            case HydraHead.REGROW -> {
                Vec3 sd = norm(rest.subtract(p.base));
                Vec3 stump = p.base.add(sd.scale(1.6));
                double g = Mth.clamp(e / HydraHead.REGROW_TIME, 0, 1);
                p.pos = lerp(stump, rest, ease(g));
                p.dir = norm(lerp(sd, idleDir, g));
                p.grow = (float) (0.25 + 0.75 * g);
                p.jaw = (float) (0.5 * Math.sin(g * Math.PI));
            }
            default -> {
            }
        }
        // 斬られた首は一瞬のけぞる
        double since = time - h.hit;
        if (since >= 0 && since < 8 && p.head) {
            double f = 1 - since / 8;
            p.pos = p.pos.subtract(p.dir.scale(1.1 * f)).add(0, 0.5 * f, 0);
            p.jaw = (float) Math.max(p.jaw, 0.7 * f);
        }
        return p;
    }
}
