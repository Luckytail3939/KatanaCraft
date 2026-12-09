package luckytail.katanacraft.combat;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 奥義「紫電・雷影乱舞」の時間割と道すじ（サーバーとクライアントで同じものを使う）。
 *
 *  0〜RISE           本体が空へ舞い上がる
 *  stakeThrow(i)     空から雷の杭を投げる（3本）。刺さると敵を縛る
 *  cloneStart(k)     体から分身を呼び出し、敵へ斬り込ませる（5体）。分身は敵を少し通り抜けて止まる
 *  finalStart        本体と分身5体が、一斉に斬りかかる
 *  finalHit          一斉攻撃が当たる
 *  〜landEnd         本体が敵のそばに降り立つ
 *  〜total           カメラがいつもの視点へ戻る
 */
public final class RaieiPlan {
    public static final int RISE = 20;
    /** 跳ぶ前に屈んで溜める */
    public static final int JUMP_PREP = 6;
    /** 杭: 刀を掲げると空に門が開き（PORTAL_LEAD 前）、杭が少しずつ姿を現して（EMERGE）、順に飛んでいく */
    public static final int STAKES = 3, STAKE_FIRST = 32, STAKE_GAP = 3, STAKE_FLIGHT = 4, PORTAL_LEAD = 12, EMERGE = 6;
    /** 分身: 体から抜け出して遠くの空へ散り（APPEAR）、一気に斬り込み（STRIKE）、敵を通り抜けて地面を滑る（SLIDE） */
    public static final int CLONES = 5, CLONE_FIRST = 56, CLONE_GAP = 10, CLONE_APPEAR = 5, CLONE_STRIKE = 3, CLONE_SLIDE = 6;
    public static final int CLONE_DASH = CLONE_STRIKE + CLONE_SLIDE;
    public static final int FINAL_DASH = 6, LAND = 14, RETURN = 16;
    /** 一斉攻撃の後、敵の体に斬撃の線が浮かび（SLASH_SHOW）、一気に爆ぜる（BURST_DELAY） */
    public static final int SLASH_SHOW = 5, BURST_DELAY = 11;
    /** 分身が滑った跡の地面が、少し遅れて手前から順に爆ぜる */
    public static final int ERUPT_DELAY = 5;
    public static final double ERUPT_STEP = 1.3;
    /** 止まった分身を結ぶ星形の順番 */
    public static final int[] STAR = {0, 2, 4, 1, 3};
    /** 舞い上がる高さと、敵からの距離 */
    public static final double SKY_HEIGHT = 6, SKY_BACK = 16;
    /** 分身が敵を通り抜けて、地面を滑って止まる距離 */
    public static final double PASS = 6.0;
    /** 分身が散る空の遠さ */
    public static final double CLONE_FAR = 13;

    public final int targetId;
    public final Vec3 start;
    public final Vec3 enemy;     // 敵の足元
    public final float enemyH;   // 敵の背の高さ
    public final Vec3 sky;       // 空で止まる場所（足元）
    public final Vec3[] spawn = new Vec3[CLONES];
    public final Vec3[] end = new Vec3[CLONES];
    public final Vec3[] stakeEnd = new Vec3[STAKES];
    public final Vec3[] portal = new Vec3[STAKES]; // 杭が現れる空の門
    /** 杭が飛ぶ弧の曲がり具合（ベジェ曲線の制御点）。左右の杭は外へふくらんで、横から刺さる */
    public final Vec3[] stakeCtrl = new Vec3[STAKES];
    /** 杭の長さ（頭まで） */
    public static final double STAKE_LEN = 4.6;
    public final Vec3 land;

    public final int finalStart, finalHit, burst, landEnd, total;

    public RaieiPlan(int targetId, Vec3 start, Vec3 enemy, float enemyH, Vec3 land) {
        this.targetId = targetId;
        this.start = start;
        this.enemy = enemy;
        this.enemyH = enemyH;
        this.land = land;
        Vec3 h = new Vec3(start.x - enemy.x, 0, start.z - enemy.z);
        h = h.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : h.normalize();
        this.sky = enemy.add(h.scale(SKY_BACK)).add(0, SKY_HEIGHT, 0);
        Vec3 side = new Vec3(-h.z, 0, h.x);
        Vec3 mid = center();
        // 分身は本体の体から抜け出し、敵のまわりの空（毎回ちがう方角）へ散ってから斬り込む
        double base = Math.atan2(h.z, h.x);
        double[] angs = {0.0, 2.5, -2.3, 1.2, -1.1};
        double[] heights = {4.0, 2.5, 5.0, 2.0, 5.5};
        for (int k = 0; k < CLONES; k++) {
            double a = base + angs[k];
            spawn[k] = enemy.add(Math.cos(a) * CLONE_FAR, heights[k] + enemyH * 0.5, Math.sin(a) * CLONE_FAR);
            Vec3 d = new Vec3(mid.x - spawn[k].x, 0, mid.z - spawn[k].z).normalize();
            // 体の真ん中を通り抜けて、そのまま地面を滑って止まる（足元の位置）
            end[k] = new Vec3(enemy.x + d.x * PASS, enemy.y, enemy.z + d.z * PASS);
        }
        // 杭の門: 本体の後ろの空に、左右に並んで開く
        for (int i = 0; i < STAKES; i++) {
            double sx = (i - 1) * 2.8;
            portal[i] = sky.add(side.scale(sx)).add(h.scale(1.2)).add(0, 3.2 + (i == 1 ? 1.2 : 0), 0);
        }
        // 杭は三方向（正面・左・右）から敵の体に打ち込まれる
        for (int i = 0; i < STAKES; i++) {
            Vec3 from = i == 1 ? h : h.scale(0.15).add(side.scale(i == 0 ? -1 : 1)).normalize();
            double y = enemyH * (i == 1 ? 0.55 : 0.4);
            stakeEnd[i] = enemy.add(from.x * 0.15, y, from.z * 0.15);
            Vec3 sm = portal[i].add(stakeEnd[i]).scale(0.5);
            // 左右の杭: 外側へ大きくふくらむ弧
            stakeCtrl[i] = i == 1 ? sm.add(0, 1.0, 0) : sm.add(side.scale((i == 0 ? -1 : 1) * 7.0)).add(0, 1.5, 0);
        }
        finalStart = cloneStart(CLONES - 1) + CLONE_APPEAR + CLONE_DASH + 8;
        finalHit = finalStart + FINAL_DASH;
        burst = finalHit + BURST_DELAY;
        landEnd = finalHit + LAND;
        total = landEnd + RETURN;
    }

    /** 分身 k が地面を滑り終える tick */
    public static int slideEnd(int k) {
        return cloneStart(k) + CLONE_APPEAR + CLONE_DASH;
    }

    /** 分身 k が止まっているか（一斉攻撃の前まで） */
    public boolean cloneStopped(int k, float t) {
        return t >= slideEnd(k) && t < finalStart;
    }

    /** 刺さった杭の数 */
    public static int stakesIn(float t) {
        int n = 0;
        for (int i = 0; i < STAKES; i++) if (t >= stakeHit(i)) n++;
        return n;
    }

    /** 分身 k が滑った跡の、地面が爆ぜる点 */
    public java.util.List<Vec3> eruptPoints(int k) {
        java.util.List<Vec3> out = new java.util.ArrayList<>();
        Vec3 d = end[k].subtract(enemy);
        double len = d.length();
        for (double s = 1.0; s <= len + 0.01; s += ERUPT_STEP) out.add(enemy.add(d.scale(s / len)));
        return out;
    }

    /** 分身 k の跡の j 番目が爆ぜる tick */
    public static int eruptTick(int k, int j) {
        return slideEnd(k) + ERUPT_DELAY + j;
    }

    public Vec3 center() {
        return enemy.add(0, enemyH * 0.5, 0);
    }

    public static int stakeThrow(int i) {
        return STAKE_FIRST + i * STAKE_GAP;
    }

    public static int stakeHit(int i) {
        return stakeThrow(i) + STAKE_FLIGHT;
    }

    public static int cloneStart(int k) {
        return CLONE_FIRST + k * CLONE_GAP;
    }

    /** 分身 k が敵を斬る（通り抜ける）tick */
    public static int cloneHit(int k) {
        return cloneStart(k) + CLONE_APPEAR + CLONE_STRIKE;
    }

    private static Vec3 lerp(Vec3 a, Vec3 b, double f) {
        return a.add(b.subtract(a).scale(f));
    }

    private static double easeOut(double f) {
        f = Mth.clamp(f, 0, 1);
        return 1 - (1 - f) * (1 - f) * (1 - f);
    }

    /** 本体の足元 */
    public Vec3 playerPos(float t) {
        if (t < JUMP_PREP) return start;
        if (t < RISE) {
            double f = easeOut((t - JUMP_PREP) / (double) (RISE - JUMP_PREP));
            Vec3 p = lerp(start, sky, f);
            return p.add(0, Math.sin(f * Math.PI) * 1.5, 0);
        }
        if (t < finalStart) {
            return sky.add(0, Math.sin((t - RISE) * 0.12) * 0.25, 0); // 空でゆらゆら
        }
        if (t < finalHit) {
            double f = (t - finalStart) / (double) FINAL_DASH;
            Vec3 to = center().subtract(0, 1, 0).add(sky.subtract(center()).multiply(1, 0, 1).normalize().scale(-0.8));
            return lerp(sky, to, f * f);
        }
        if (t < landEnd) {
            Vec3 from = center().subtract(0, 1, 0);
            double f = easeOut((t - finalHit) / (double) LAND);
            return lerp(from, land, f).add(0, Math.sin(f * Math.PI) * 1.2, 0);
        }
        return land;
    }

    /** 本体の向き（水平） */
    public Vec3 facing(float t) {
        Vec3 from = t < landEnd && t >= finalHit ? land : playerPos(t);
        Vec3 d = enemy.subtract(from);
        if (t >= finalHit) d = enemy.subtract(land);
        d = new Vec3(d.x, 0, d.z);
        return d.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : d.normalize();
    }

    /** 分身 k の足元。null = まだ／もういない */
    public Vec3 clonePos(int k, float t) {
        int s = cloneStart(k);
        if (t < s || t > finalHit + 2) return null;
        if (t < s + CLONE_APPEAR) {
            // 本体から抜け出す
            return lerp(playerPos(t), spawn[k], easeOut((t - s) / CLONE_APPEAR));
        }
        Vec3 through = enemy; // 敵の足元を通り抜ける
        if (t < s + CLONE_APPEAR + CLONE_STRIKE) {
            double f = (t - s - CLONE_APPEAR) / (double) CLONE_STRIKE;
            return lerp(spawn[k], through, f);
        }
        if (t < s + CLONE_APPEAR + CLONE_DASH) {
            double f = (t - s - CLONE_APPEAR - CLONE_STRIKE) / (double) CLONE_SLIDE;
            return lerp(through, end[k], 1 - (1 - f) * (1 - f)); // 勢いのまま滑って、止まる
        }
        if (t < finalStart) return end[k];
        // 一斉攻撃: 止まった所から、もう一度敵へ
        double f = Mth.clamp((t - finalStart) / (double) FINAL_DASH, 0, 1);
        Vec3 back = end[k].add(end[k].subtract(center().subtract(0, 1, 0)).normalize().scale(0.0));
        return lerp(back, center().subtract(0, 1, 0), f * f);
    }

    /** 分身 k の向き（ヨー、度） */
    public float cloneYaw(int k, float t) {
        Vec3 p = clonePos(k, t);
        if (p == null) return 0F;
        Vec3 d = center().subtract(p);
        if (t >= cloneHit(k) + 1 && t < finalStart) d = end[k].subtract(spawn[k]); // 通り抜けた向きのまま止まる
        return (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
    }

    /** 門が開いている強さ（0〜1） */
    public float portalOpen(int i, float t) {
        float open = Mth.clamp((t - (STAKE_FIRST - PORTAL_LEAD)) / 5F, 0F, 1F);
        float close = Mth.clamp(1F - (t - stakeThrow(i) - 2) / 4F, 0F, 1F);
        return open * close;
    }

    /** 杭 i の先端の位置（門から現れる間・飛んでいる間・刺さっている間）。null = まだ／消えた */
    public Vec3 stakeTip(int i, float t) {
        int th = stakeThrow(i);
        if (t < th - EMERGE || t > burst) return null;
        Vec3 dir = stakeDir(i);
        if (t < th) {
            double f = (t - (th - EMERGE)) / (double) EMERGE;
            return portal[i].add(dir.scale(STAKE_LEN * f)); // 門から少しずつ姿を現す
        }
        double f = Mth.clamp((t - th) / (double) STAKE_FLIGHT, 0, 1);
        return bezier(i, f * (0.4 + 0.6 * f));
    }

    private Vec3 bezier(int i, double f) {
        Vec3 a = portal[i].add(stakeDir(i).scale(STAKE_LEN)), b = stakeCtrl[i], c = stakeEnd[i];
        double g = 1 - f;
        return a.scale(g * g).add(b.scale(2 * g * f)).add(c.scale(f * f));
    }

    /** 杭 i が門から出てくる向き */
    public Vec3 stakeDir(int i) {
        return stakeCtrl[i].subtract(portal[i]).normalize();
    }

    /** 杭 i の今の向き（弧の接線。刺さった後はそのまま） */
    public Vec3 stakeDirAt(int i, float t) {
        int th = stakeThrow(i);
        if (t < th) return stakeDir(i);
        double f = Mth.clamp((t - th) / (double) STAKE_FLIGHT, 0, 1);
        f = f * (0.4 + 0.6 * f);
        Vec3 a = portal[i].add(stakeDir(i).scale(STAKE_LEN));
        Vec3 d = stakeCtrl[i].subtract(a).scale(2 * (1 - f)).add(stakeEnd[i].subtract(stakeCtrl[i]).scale(2 * f));
        return d.lengthSqr() < 1e-6 ? stakeDir(i) : d.normalize();
    }

    // ------------------------------------------------------------------ 通信

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(targetId);
        vec(buf, start);
        vec(buf, enemy);
        buf.writeFloat(enemyH);
        vec(buf, land);
    }

    public static RaieiPlan read(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        Vec3 start = vec(buf);
        Vec3 enemy = vec(buf);
        float h = buf.readFloat();
        Vec3 land = vec(buf);
        return new RaieiPlan(id, start, enemy, h, land);
    }

    private static void vec(FriendlyByteBuf buf, Vec3 v) {
        buf.writeDouble(v.x);
        buf.writeDouble(v.y);
        buf.writeDouble(v.z);
    }

    private static Vec3 vec(FriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }
}
