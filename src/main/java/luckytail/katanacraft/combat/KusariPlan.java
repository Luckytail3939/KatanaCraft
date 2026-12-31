package luckytail.katanacraft.combat;

import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * 鎖蛇の鞭の振り方（サーバーの当たりと、クライアントの見た目の両方が使う）。
 * 鞭の形態でも、ふだんは刀の長さに縮んでいる。振りかぶって斬る瞬間に伸び、振り終わると縮んで噛み合う。
 * 振りごとに「手元の鞭がどちらを向くか」と「伸び縮み」の時間割を持つ。先の方は lag だけ遅れてついてくるので、弧を描いて広がる。
 * 伸びる時は切っ先の刃から順に飛び出し、縮む時は鍔元の刃から 1 枚ずつ噛み合う（先へ行くほど間隔が短くなる）。
 *
 *  OPEN   固有技「大蛇薙ぎ」（刀 → 鞭の形態）: 抜きながら掛け金が外れ、薙ぎながら伸び、返して、叩きつけ、縮む
 *  CLOSE  固有技（鞭の形態 → 刀）: 大きく薙いで縮み、掛け金が閉じて、納刀する
 *  LIGHT_1〜3・HEAVY・FLURRY・DASH: 鞭の形態の通常攻撃
 */
public final class KusariPlan {
    private KusariPlan() {}

    /** 伸びきった時の、鍔元から切っ先まで（ブロック） */
    public static final float REACH = 5F;

    /**
     * 振り 1 つ。keys は {時刻, 正面から右へ何度, 上へ何度}。
     * ext0〜ext1: 伸びる時間、ret0〜ret1: 縮む時間。
     * in: 前の振りの途中から始めた時に、軌道へ乗せる tick 数。out: ここから手を離して、勢いのまま流す。end: 終わり
     */
    public static final class Clip {
        public final float lag, in, out, end, ext0, ext1, ret0, ret1;
        final float[][] keys;
        /** 神格「海神穿ち」の振りか（刀の形態からでも、掛け金が外れて伸びる） */
        public boolean divine;

        Clip(float lag, float ext0, float ext1, float ret0, float ret1, float in, float out, float end, float[]... keys) {
            this.ext0 = ext0;
            this.ext1 = ext1;
            this.ret0 = ret0;
            this.ret1 = ret1;
            this.lag = lag;
            this.in = in;
            this.out = out;
            this.end = end;
            this.keys = keys;
        }

        /** 時刻 t に、どれだけ軌道に乗っているか（0 = 勢いのまま、1 = 軌道の通り） */
        public float weight(float t) {
            float a = in <= 0 ? 1F : smooth(t / in);
            return a * (1 - smooth((t - out) / 3.5F));
        }
    }

    private static float[] k(float t, float az, float el) {
        return new float[] {t, az, el};
    }

    // ---- 刀 → 鞭
    public static final int DRAW = 2, OPEN_END = 40;
    /** 薙ぎ・返しの薙ぎ・叩きつけの、当たりの tick */
    public static final int OPEN_HIT_1 = 11, OPEN_HIT_2 = 19, OPEN_HIT_3 = 30;
    /** この tick から、刀は鞭の形態になる（NBT） */
    public static final int OPEN_SET = 25;
    public static final Clip OPEN = new Clip(3.8F, 5.2F, 9.8F, 31.5F, 41.5F, 0F, 31F, 43F,
            k(0, -118, -8), k(5, -118, -6), k(9, 82, 0), k(11.5F, 112, 10), k(12.5F, 112, 9), k(16.5F, -84, 0), k(18.5F, -108, 22),
            k(21.5F, -40, 105), k(23.5F, 0, 138), k(24.2F, 0, 138), k(26.6F, 0, -13), k(OPEN_END, 0, -13));

    // ---- 鞭 → 刀
    public static final int CLOSE_HIT = 9, CLOSE_SET = 16, CLOSE_SHEATHE = 21, CLOSE_END = 24;
    public static final Clip CLOSE = new Clip(3.0F, 3.8F, 7.4F, 9.2F, 17.4F, 2F, 10F, CLOSE_END,
            k(0, 70, 0), k(3, 114, 10), k(4, 114, 10), k(8, -84, 0), k(11, -92, 4), k(CLOSE_END, -92, 4));

    // ---- 鞭の形態の通常攻撃（長さは KatanaAction、当たりは KusariMoves）
    public static final Clip LIGHT_1 = new Clip(2.9F, 4.2F, 7.4F, 9.2F, 19F, 2F, 9.4F, 20F,
            k(0, 60, 20), k(3, 108, 44), k(4, 110, 45), k(7.4F, -78, -12), k(9, -96, -14), k(14, -96, -14));
    public static final Clip LIGHT_2 = new Clip(2.6F, 1.0F, 4.0F, 6.6F, 16.4F, 1F, 6.8F, 18F,
            k(0, -92, -12), k(0.8F, -102, -10), k(4.2F, 80, 20), k(6, 104, 30), k(12, 104, 30));
    public static final Clip LIGHT_3 = new Clip(2.6F, 4.9F, 7.6F, 10.6F, 20.4F, 2F, 10.4F, 22F,
            k(0, 100, 30), k(2, 50, 85), k(4, 0, 126), k(5, 0, 130), k(7.4F, 0, -14), k(16, 0, -14));
    public static final Clip HEAVY = new Clip(3.4F, 12.4F, 15.8F, 18.6F, 29F, 3F, 18.6F, 30F,
            k(0, -40, -5), k(5, -122, -8), k(12.2F, -136, -8), k(15.8F, 92, 2), k(18, 112, 4), k(26, 112, 4));
    /** 左長押し: 頭の上で振り回す */
    public static final Clip FLURRY = new Clip(2.8F, 2F, 5.6F, 14F, 24F, 2F, 14F, 25F,
            k(0, -50, 8), k(2, -84, 10), k(4.5F, 10, 9), k(7.5F, 190, 9), k(10.5F, 370, 9), k(13.5F, 470, 2), k(20, 480, 0));
    /** 右長押し: 突進 → 薙ぎ → 返し → 叩きつけ */
    public static final Clip DASH = new Clip(3.0F, 10.8F, 14.2F, 28F, 38.4F, 3F, 28F, 39.5F,
            k(0, -50, -5), k(5, -125, -10), k(10.5F, -128, -8), k(13.6F, 88, 0), k(15.2F, 112, 8), k(15.8F, 112, 8), k(19, -88, 0),
            k(20.5F, -90, 40), k(22.4F, 0, 126), k(23.2F, 0, 126), k(25.6F, 0, -14), k(34, 0, -14));

    /**
     * 神格「鎖蛇・海神穿ち」: 掲げた刀が鎖になって天へまっすぐ伸び、前へ振り下ろされる（時刻は WatatsumiPlan、向きは動き watatsumi_cast と合わせる）。
     * @param el 狙う向きの上下（度、上が正）
     */
    public static Clip divine(float el) {
        Clip c = new Clip(1.6F, 20F, 29F, WatatsumiPlan.BREAK - 21F, WatatsumiPlan.BREAK - 8F, 10F, WatatsumiPlan.BREAK - 18F, WatatsumiPlan.BREAK - 4F,
                k(0, 0, 90), k(106, 0, 90), k(112, 0, 106), k(113.2F, 0, 103), k(WatatsumiPlan.LIGHT, 0, el), k(WatatsumiPlan.END, 0, el));
        c.divine = true;
        return c;
    }

    private static float smooth(float x) {
        x = Math.max(0F, Math.min(1F, x));
        return x * x * (3 - 2 * x);
    }

    private static float clamp(float x) {
        return Math.max(0F, Math.min(1F, x));
    }

    /** 刃の数 */
    public static final int PARTS = 9;
    /** 1 枚ごとに、次の刃までの間隔がこの割合で短くなる */
    private static final float QUICKEN = 0.84F;
    /** i 枚が噛み合い終わる時刻（縮む時間の中の割合 0〜1） */
    private static final float[] STEP = new float[PARTS + 1];
    static {
        float w = 1, sum = 0;
        for (int i = 0; i < PARTS; i++) {
            STEP[i + 1] = sum += w;
            w *= QUICKEN;
        }
        for (int i = 1; i <= PARTS; i++) STEP[i] /= sum;
    }

    /** 刃 i（0 = 鍔元）が噛み合う時刻 */
    public static float lock(Clip c, int i) {
        return c.ret0 + (c.ret1 - c.ret0) * STEP[i + 1];
    }

    /**
     * 刃 i の手前の鎖の伸び具合。0 = 手前の刃と噛み合っている、1 = 伸びきっている。振っていない時（null）は 0
     */
    public static float gap(@Nullable Clip c, int i, float t) {
        if (c == null || t <= c.ext0) return 0F;
        // 伸びる: 切っ先の刃から順に、勢いよく飛び出す
        float d = c.ext1 - c.ext0, a = clamp((t - c.ext0 - 0.5F * d * STEP[PARTS - 1 - i] / STEP[PARTS - 1]) / (0.5F * d));
        // 縮む: 鍔元の刃から 1 枚ずつ。だんだん速く引かれて、噛み合った所で止まる
        float t1 = lock(c, i), t0 = c.ret0 + (c.ret1 - c.ret0) * STEP[i], step = t1 - t0;
        float b = clamp((t - t0 + 0.5F * step) / (1.5F * step));
        return (1 - (1 - a) * (1 - a)) * (1 - b * b * b);
    }

    /** 縮んでいる時の、牙の掛け金の開き（鞭の形態の間は、いつでも伸びられるように少し浮いている） */
    private static final float AJAR = 0.30F;

    /**
     * 牙の掛け金 i（0 = 鍔元）の開き具合 0〜1（固有技で外れる時は行き過ぎて、少し戻る）
     * @param g つかむ相手の刃（i + 1）の、今の伸び具合。噛み合うと同時に、牙が落ちる
     */
    public static float latch(@Nullable Clip c, int i, float t, float g) {
        float swing = AJAR + (1 - AJAR) * smooth(g / 0.3F);
        if (c == CLOSE) return swing * (1 - smooth((t - lock(c, i + 1)) / 0.7F));
        if (c == null || c != OPEN && !c.divine || t > c.ext1) return swing;
        float a = (t - c.ext0 + 3.8F - 0.42F * i) / 0.9F;
        if (a <= 0) return 0;
        return a < 1 ? 1.18F * smooth(a) : 1F + 0.18F * (float) (Math.exp(-(a - 1) * 1.1) * Math.cos((a - 1) * 4.2));
    }

    /** 紫の毒の気: 鍔元からどこまでまとっているか（0〜1 で切っ先まで） */
    public static float auraFront(@Nullable Clip c, float t) {
        return c == OPEN ? clamp((t - 4F) / 6F) : 1F;
    }

    /** 紫の毒の気の強さ（縮んでいる時は控えめ、伸びると燃え上がる） */
    public static float aura(@Nullable Clip c, float t, float e) {
        if (c != null && c.divine) return 0.62F * (1 - smooth((t - WatatsumiPlan.GATHER) / 24F));     // 水が毒を洗い流す
        return (0.62F + 0.38F * smooth(e * 2F)) * (c == CLOSE ? 1 - smooth((t - c.ret1) / 5F) : 1F);
    }

    /**
     * 時刻 t に、鍔元から s ブロック先の鞭が向く方向。
     * @param yaw プレイヤーの向き（ラジアン。マイクラの yRot）
     */
    public static Vector3f dir(Clip c, float t, float s, float yaw, Vector3f out) {
        float[][] keys = c.keys;
        int i = 0;
        while (i < keys.length - 2 && t > keys[i + 1][0]) i++;
        float[] a = keys[i], b = keys[i + 1];
        float x = clamp((t - a[0]) / (b[0] - a[0]));
        // 一定に近い速さで振ると、遅れてついてくる鞭が、折れずに丸い弧になる。振り回す間は、止まらずに回り続ける
        float f = c == FLURRY && i > 0 && i < keys.length - 2 ? x : 0.25F * smooth(x) + 0.75F * x;
        float azd = a[1] + (b[1] - a[1]) * f, eld = a[2] + (b[2] - a[2]) * f;
        double az = Math.toRadians(azd), el = Math.toRadians(eld);
        double fw = Math.cos(az) * Math.cos(el), rt = Math.sin(az) * Math.cos(el);
        double sn = Math.sin(yaw), cs = Math.cos(yaw);
        return out.set((float) (-sn * fw - cs * rt), (float) Math.sin(el), (float) (cs * fw - sn * rt));
    }
}
