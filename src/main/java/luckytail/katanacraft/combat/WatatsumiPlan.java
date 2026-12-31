package luckytail.katanacraft.combat;

/**
 * 神格の技「鎖蛇・海神穿ち（わたつみうがち）」の筋書き（サーバーの当たりと、クライアントの見た目の両方が使う。Minecraft のクラスは使わない）。
 *  掲げる → 掛け金が外れ、鎖が天へまっすぐ伸びる → 水の粒が集まり、二重螺旋になって鎖と右腕に巻きつく
 *  → 螺旋が回り、最高速に達する → 腕を前へ倒す → 渦が空間を削りながら進み、水の蛇の首が 3 つ、絡みあって先を行く → 果てで弾ける
 * 時刻は tick、長さはブロック。場所は、撃った者の足もとを原点とした (右, 上, 前)。
 */
public final class WatatsumiPlan {
    private WatatsumiPlan() {}

    /**
     * 掲げ終わる・鎖が伸びる・水が集まる・腕にも巻きつく・回転が上がる・最高速・前へ倒し終わって鎖の先が青白く光る（LIGHT）
     * ・放つ・果てに届く・渦がほどける・刀が砕ける・終わり（この後も AFTER の間、雨と虹が残る）
     */
    public static final int RAISE = 16, UNLOCK = 20, GATHER = 34, ARM = 57, SPIN = 82, MAX = 112, LIGHT = 118, FIRE = 120, ARRIVE = 180, FADE = 208, BREAK = 248, END = 287, AFTER = 215;

    /** 渦の長さと、いちばん太い所の半径 */
    public static final double LENGTH = 200, RADIUS = 16;
    /** 果てで弾ける大波が届く半径・噴き上がる水柱の高さ・放った瞬間に撃った者のまわりへ広がる波の半径 */
    public static final double BLAST = 56, TOWER = 170, WAVE = 18;
    /** 渦の付け根（右, 上, 前）と、進むにつれて浮き上がる高さ（地面を浅く削りながら進む） */
    private static final double[] ROOT = {0.18, 1.38, 1.15};
    private static final double LIFT = 15;
    /** 撃てる向きの上下（度）。下を向いていても、地面に潜らない */
    public static final float PITCH_DOWN = 6F, PITCH_UP = 50F;

    private static double smooth(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    /** 蛇の首が進んだ長さ（果ての先も続く） */
    public static double front(double t) {
        double u = Math.max(0, t - FIRE);
        return 0.80 * u + 0.04222 * u * u;
    }

    /** 渦の半径 */
    public static double radius(double s) {
        return 0.26 + (RADIUS - 0.26) * smooth(s / 46);
    }

    /**
     * 時刻 t の渦の芯。まっすぐな芯から、左右・上下に大きくぶれながら、らせんを描いて進む（うねりは前へ流れていく）。
     * 手もとと、果ての手前では、ぶれが収まる（狙った所に当たる）
     */
    public static void axis(double s, double up, double t, double[] out) {
        axis(s, up, out);
        double k = smooth((s - 6) / 48) * (1 - smooth((s - LENGTH + 38) / 34));
        if (k <= 0) return;
        double u = t - FIRE, a = 0.052 * s - 0.16 * u + 0.6;
        double side = k * (11.5 * Math.sin(a) + 4.0 * Math.sin(0.113 * s + 0.21 * u)), high = k * (6.5 * Math.cos(a) + 2.6 * Math.sin(0.094 * s - 0.27 * u + 1));
        out[0] += side;
        out[1] += high * Math.cos(up);
        out[2] -= high * Math.sin(up);
    }

    /** 渦の芯（ぶれていない、狙った向きのまま）。up: 狙う向きの上下（ラジアン、上が正） */
    public static void axis(double s, double up, double[] out) {
        double c = Math.cos(up), n = Math.sin(up), l = LIFT * smooth(s / 48);
        out[0] = ROOT[0] * (1 - smooth(s / 10));
        out[1] = ROOT[1] + n * s + c * l;
        out[2] = ROOT[2] + c * s - n * l;
    }
}
