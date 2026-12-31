package luckytail.katanacraft.combat;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 神格の技「冥糸・禍津大蜘蛛」の台本（サーバーとクライアントで同じ時刻・同じ大蜘蛛の形を使う）。
 *
 *  ゆっくり刀を天へ掲げる（刀身が黒く怪しく光る）→ 空に黒いシミが広がり、空が暗くなる
 *  → シミの中心に漆黒の沼（縁から黒い液が滴る）→ 沼から糸が垂れ、標的を簀巻きにして吊り上げる
 *  → 足もとの影がにじんで広がり、地も空も呑みこんで、黒い水と月だけの「影の世界」になる → 影が大蜘蛛の形になる
 *  → 黒い液をかぶった大蜘蛛が、影の沼から這い出る → 標的の後ろから: 大蜘蛛の口が迫り、ブラックホールのように吸い込む
 *  → 暗転 → 明けると大蜘蛛は影に沈み、刀は砕ける
 */
public final class MagatsuPlan {
    private MagatsuPlan() {}

    public static final int RAISE_LEN = 34;        // 刀をゆっくり掲げる
    public static final int STAIN = 30;            // 空にシミが出始める
    public static final int STAIN_LEN = 50;        // シミが広がりきるまで
    public static final int SWAMP = 50;            // シミの中心に沼ができ始める
    public static final int THREAD = 68;           // 沼から糸が垂れてくる
    public static final int WRAP = 82;             // 簀巻きにし始める
    public static final int WRAP_LEN = 26;
    public static final int LIFT = 110;            // 吊り上げ
    public static final int LIFT_LEN = 34;
    public static final int LOWER = 146;           // 足もとの場面へ（刀は掲げたまま）
    public static final int BLEED = 150;           // 自分の影が黒くにじみ、広がっていく
    public static final int SPREAD = 200;          // 落ちた影が、細い流れになって後ろへ伸びていく
    public static final int SPREAD_LEN = 26;
    /** 足もとの影の半径（ブロック）。はじめは足もとにじわりと溜まり、だんだん速く広がる。呑みこみ（VOID）は、この縁から始まる */
    public static double blotR(float t) {
        return 0.35 + 1.5 * k(t, BLEED, 16) + 3.6 * k(t, BLEED + 8, SPREAD - BLEED - 8);
    }
    /** 足もとの影が、地も空も呑みこみ始める → 影の世界に変わりきる（撃った本人の画面。client/magatsu/MagatsuVoid） */
    public static final int VOID = SPREAD - 22, VOID_FULL = SPREAD + 3;
    public static final int POOL = 222;            // 少し離れた所で、影が広がる
    public static final int POOL_LEN = 16;
    public static final int SHAPE = 234;           // 大蜘蛛の形になる
    public static final int SHAPE_LEN = 30;
    public static final int RISE = 266;            // 黒い液をかぶった大蜘蛛が、影の沼から這い出る
    public static final int RISE_LEN = 46;
    public static final int EYES = RISE + RISE_LEN; // 八つの眼が、一つずつ紫に灯る（眼のアップ）
    public static final int EYES_LEN = 30;
    public static final int EYE_GAP = 3;           // 眼と眼の間
    public static final int EYE_LAST = EYES + 3 + 7 * EYE_GAP;   // 最後の眼が開き、咆哮する
    public static final int REAR = EYES + EYES_LEN; // 前脚を振り上げて立ち上がる（ここから標的の後ろの視点）
    public static final int LUNGE = REAR + 14;     // 呑みに来る
    public static final int LUNGE_LEN = 26;
    public static final int PAUSE = LUNGE + LUNGE_LEN;      // 口を開けきって構える: 無音の間（心音だけ）
    public static final int PAUSE_LEN = 16;
    public static final int SUCK = PAUSE + PAUSE_LEN;       // 一気に吸い込み始める
    public static final int TAKE = SUCK + 40;      // 標的が呑み込まれる（死）
    public static final int SWALLOW = TAKE + 34;   // 続いてカメラも呑み込まれる（紫 → 白 → 牙が閉じる）
    public static final int LOST_PRE = 30;         // 呑まれるこれだけ前から、映像が乱れ始める
    public static final int CRT = SWALLOW;         // カメラが噛み砕かれる（0・10・18 tick。最後にレンズが砕け散る）→ 砂嵐 → 34 からブラウン管のように収束する（shaders/core/magatsu_lost.fsh）
    public static final int CRT_LEN = 64;          // 線 → 点 → 消えるまで（この後、ふつうの視点に戻る）
    public static final int TIME_STOP = CRT + 26;  // 時が止まるような「ブーン」という音が鳴り始める（10 tick ほどで一番大きくなり、収束に重なる）
    /** カメラがふつうの視点へ戻る */
    public static final int CAM_END = CRT + CRT_LEN;
    public static final int BLACK_END = CAM_END - 7;     // ボスを吐き出す
    public static final int END = BLACK_END + 30;  // 刀が砕ける
    /** 影が刀へ還っていく（視点が戻ってから、刀が砕けるまで） */
    public static final int RETURN = CAM_END + 2;
    /** 技の後に残る、大蜘蛛の焼け跡と千切れた糸（tick） */
    public static final int REMNANT_LEN = 700;
    /** 顎が開き、だんだん形をとどめなくなって、完全な円の口になる */
    public static final int MAW = REAR + 4, MAW_LEN = 24;
    /** 技名（吸い込まれる前） */
    public static final int TITLE_T = MAW;
    /** 大蜘蛛を遮る地形・建物が影へ沈む */
    public static final int SINK = RISE - 4, SINK_LEN = 34;
    /** 口の奥から光が差し始める（紫 → 白。だんだん強く） */
    public static final int LIGHT = TAKE + 4;

    /** シミの大きさ・沼の大きさ（ブロック） */
    public static final float STAIN_R = 48F, SWAMP_R = 11F;
    /** 吊るす高さ（沼の下） */
    public static final double HANG_BELOW = 6.5;
    /** 巻き込む範囲と数 */
    public static final double GRAB_R = 12;
    public static final int MAX_TARGETS = 12;

    public static float ease(float u) {
        u = Mth.clamp(u, 0F, 1F);
        return u * u * (3 - 2 * u);
    }

    public static float k(float t, float a, float len) {
        return ease((t - a) / len);
    }

    /** 吊るした標的の位置（沼の下に輪になって並ぶ） */
    public static Vec3 hang(Vec3 sky, int i, int n) {
        if (n <= 1) return sky.add(0, -HANG_BELOW, 0);
        double a = i * Math.PI * 2 / n;
        double r = 2.2 + 0.35 * n;
        return sky.add(Math.cos(a) * r, -HANG_BELOW - (i % 2) * 1.2, Math.sin(a) * r);
    }

    /** 空のシミの高さ（標的の真上。天井があれば下げる） */
    public static double skyHeight(net.minecraft.world.entity.Entity by, Vec3 center) {
        net.minecraft.world.level.Level lv = by.level();
        Vec3 from = center.add(0, 2, 0), to = center.add(0, 30, 0);
        var hit = lv.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, by));
        double top = hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? to.y : hit.getLocation().y - 1.5;
        return Math.max(center.y + 9, Math.min(top, lv.getMaxBuildHeight() - 4));
    }

    // ================================================================== 刀の切っ先（下ろした構えの時。体の向き基準）

    /** 切っ先を地へ向けた構えの、切っ先の位置（右へ・上へ・前へ） */
    public static final double TIP_SIDE = 0.34, TIP_UP = 0.37, TIP_FWD = 1.72;

    public static Vec3 dripTip(Vec3 caster, float yaw) {
        Vec3 f = Vec3.directionFromRotation(0, yaw), side = new Vec3(-f.z, 0, f.x);
        return caster.add(f.scale(TIP_FWD)).add(side.scale(TIP_SIDE)).add(0, TIP_UP, 0);
    }

    // ================================================================== 影の大蜘蛛の形（大蜘蛛の中の座標: x 右, y 上, z 前。単位は S ブロック）

    /** 大蜘蛛の大きさ（脚を広げて約 90 × S ブロック。ヒュドラも丸呑みできる大きさ） */
    public static final double S = 4.8;
    /** 前の大きさ（S = 2.6）からの倍率。カメラの引きや影の大きさに掛ける */
    public static final double SF = S / 2.6;
    /** 影の溜まり（大蜘蛛の真下）は、撃った所から少なくともこれだけ後ろ */
    public static final double BACK = 13 * S;
    /** 円い口が向く角度（斜め上。ラジアン）。手前上から カメラ → 標的 → 口 の順に一直線に並ぶ */
    public static final double MAW_ELEV = 0.6;
    /** 標的は、構えた口から（口の向きに）これだけ先の空に吊るす */
    public static final double FEED_GAP = 6 * S;
    /** 口は、標的のこれだけ手前で止まって待つ（そこから吸い込む） */
    public static final double FEED_STOP = 4 * S;
    /** 呑みに行く時の体の傾き（前を持ち上げる） */
    public static final double LUNGE_PITCH = 0.35;
    /** 口の向き（大蜘蛛の中の座標） */
    public static final Vec3 MAW_N_LOCAL = new Vec3(0, Math.sin(MAW_ELEV), Math.cos(MAW_ELEV));

    /** 空の沼の位置: 大蜘蛛の口の斜め上（口の向きの先）に標的を吊るし、その上に沼を作る */
    public static Vec3 feedSky(Vec3 caster, Vec3 target, float yaw, double maxY) {
        Vec3 fwd = Vec3.directionFromRotation(0, yaw);
        Vec3 h = new Vec3(target.x - caster.x, 0, target.z - caster.z);
        Vec3 sf = h.lengthSqr() > 4 ? h.normalize() : fwd;
        Vec3 base = caster.subtract(sf.scale(BACK));
        Vec3 mouth = base.add(sf.scale(MOUTH.z * S)).add(0, MOUTH.y * S, 0);
        Vec3 hang = mouth.add(sf.scale(MAW_N_LOCAL.z * FEED_GAP)).add(0, MAW_N_LOCAL.y * FEED_GAP, 0);
        Vec3 sky = hang.add(0, HANG_BELOW, 0);
        return new Vec3(sky.x, Math.min(sky.y, maxY), sky.z);
    }

    public static final Vec3 THORAX = new Vec3(0, 11, 6), THORAX_R = new Vec3(7, 5.2, 9.5);
    public static final Vec3 ABDOMEN = new Vec3(0, 14.5, -15), ABDOMEN_R = new Vec3(11.5, 9.5, 14.5);
    public static final Vec3 MOUTH = new Vec3(0, 11, 17), PIVOT = new Vec3(0, 11, -6);
    /** 脚の向き（横から前へ何度） */
    public static final double[] LEG_ANG = {58, 22, -16, -50};

    /** 大蜘蛛の置き場所と向き（撃った位置・空の沼から決まる） */
    public static final class Frame {
        public final Vec3 base, sf, sr, hangCenter;
        public final double lungePitch;
        public final Vec3 lungeT;
        /** 円い口が向く向き（世界。斜め上） */
        public final Vec3 mawN;

        public Frame(Vec3 caster, Vec3 sky, float yaw) {
            Vec3 fwd = Vec3.directionFromRotation(0, yaw);
            hangCenter = sky.add(0, -HANG_BELOW, 0);
            Vec3 h = new Vec3(sky.x - caster.x, 0, sky.z - caster.z);
            sf = h.lengthSqr() > 4 ? h.normalize() : fwd;
            sr = new Vec3(sf.z, 0, -sf.x);
            base = caster.subtract(sf.scale(BACK));
            mawN = sf.scale(MAW_N_LOCAL.z).add(0, MAW_N_LOCAL.y, 0);
            // 呑みに行く姿勢: 前を持ち上げ、口が吊るした所（斜め上）に届くまで伸び上がる
            lungePitch = LUNGE_PITCH;
            Vec3 q = MOUTH.subtract(PIVOT);
            double cs = Math.cos(lungePitch), sn = Math.sin(lungePitch);
            Vec3 mp = new Vec3(q.x, q.y * cs + q.z * sn, q.z * cs - q.y * sn).add(PIVOT);
            lungeT = toLocal(hangCenter.subtract(mawN.scale(FEED_STOP))).subtract(mp);
        }

        public Vec3 toLocal(Vec3 w) {
            Vec3 d = w.subtract(base);
            return new Vec3(d.dot(sr) / S, d.y / S, d.dot(sf) / S);
        }

        public Vec3 toWorld(Vec3 l) {
            return base.add(sr.scale(l.x * S)).add(0, l.y * S, 0).add(sf.scale(l.z * S));
        }

        /** その時の姿勢 */
        public Pose pose(float t) {
            double sink = (1 - k(t, RISE, RISE_LEN)) * 30;
            double rear = k(t, REAR - 6, 16) * 0.36;
            double x = Mth.clamp((t - LUNGE) / LUNGE_LEN, 0F, 1F);
            double l = x * x; // だんだん速く
            double pitch = rear + (lungePitch - rear) * l;
            Vec3 tr = lungeT.scale(l);
            // 標的を呑んだ後も、そのままカメラへ迫る
            double more = k(t, TAKE - 4, SWALLOW - TAKE + 4);
            if (more > 0) tr = tr.add(MAW_N_LOCAL.scale(more * more * 8.5));
            double fang = k(t, REAR, 12) * (1 - k(t, SWALLOW - 2, 4));
            double raise = k(t, REAR - 6, 16) * (1 - 0.6 * l);
            if (t >= SWALLOW + 4) {
                // 呑んだ後（暗転の間に）元の姿勢へ戻り、影へ沈んでいく
                pitch = 0;
                tr = Vec3.ZERO;
                fang = 0;
                raise = 0;
                sink = k(t, SWALLOW + 6, 26) * 32;
            }
            return new Pose(pitch, tr, sink, fang, raise, Math.sin(t * 0.07) * 0.6);
        }

        /** 大蜘蛛の中の座標を、姿勢をつけて世界へ */
        public Vec3 at(Pose p, Vec3 l) {
            Vec3 q = l.subtract(PIVOT);
            double cs = Math.cos(p.pitch()), sn = Math.sin(p.pitch());
            q = new Vec3(q.x, q.y * cs + q.z * sn, q.z * cs - q.y * sn);
            q = q.add(PIVOT).add(p.t()).add(0, -p.sink(), 0);
            return toWorld(q);
        }

        /** 口の位置（世界） */
        public Vec3 mouth(float t) {
            return at(pose(t), MOUTH);
        }
    }

    /** 大蜘蛛の姿勢: 傾き・ずれ・沈み・牙の開き・前脚の振り上げ・揺れ */
    public record Pose(double pitch, Vec3 t, double sink, double fang, double raise, double sway) {}

    /** 脚 i（0..3）、向き s（+1 右 / -1 左）の付け根・膝・脛・足先 */
    public static Vec3[] leg(Pose p, int i, int s, float t) {
        double a = Math.toRadians(LEG_ANG[i]);
        Vec3 dir = new Vec3(s * Math.cos(a), 0, Math.sin(a));
        Vec3 hip = new Vec3(s * 5.2, 10.5, 10.5 - i * 4.3);
        double sw = Math.sin(t * 0.09 + i * 1.3 + (s > 0 ? 0 : 2)) * p.sway();
        Vec3 knee = hip.add(dir.scale(15)).add(0, 17 + sw, 0);
        Vec3 mid = hip.add(dir.scale(30)).add(0, 9 + sw * 0.5, 0);
        Vec3 foot = hip.add(dir.scale(43)).add(0, -10.5, 0);
        if (i == 0 && p.raise() > 0) {
            knee = knee.add(0, 8 * p.raise(), 4 * p.raise());
            mid = mid.add(0, 20 * p.raise(), 8 * p.raise());
            foot = foot.add(0, 30 * p.raise(), 12 * p.raise());
        } else if (i == 1 && p.raise() > 0) {
            mid = mid.add(0, 6 * p.raise(), 2 * p.raise());
            foot = foot.add(0, 9 * p.raise(), 3 * p.raise());
        }
        return new Vec3[] {hip, knee, mid, foot};
    }
}
