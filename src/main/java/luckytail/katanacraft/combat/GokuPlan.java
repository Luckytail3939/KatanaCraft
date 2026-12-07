package luckytail.katanacraft.combat;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 「紫電・極磁雷葬」の時間割と道すじ（サーバーとクライアントで同じものを使う）。
 *
 *  0〜PREP        構え。狙った敵に印が付き、雷の道筋が走る
 *  〜dashEnd      近い順に超高速で突進。刺した敵は刀に串刺しのまま次の敵へ
 *  〜upEnd        刀を上へ振り抜き、刺した敵を空へ打ち上げる
 *  〜crouchEnd    自分は屈んで溜める
 *  〜launchEnd    上へ跳んで、打ち上げた敵に追いつく
 *  〜hangEnd      空中で一瞬止まる
 *  〜slamEnd      刺したまま地面へ急降下して叩きつける
 *  〜backEnd      刀を残して、自分だけ後ろへ跳ぶ
 *  〜dischargeEnd 刀から敵の内側へ雷を流し込む
 *  〜recallEnd    磁力で刀を引き戻す（最後の一撃）
 *  〜sheatheClick 刀を鞘に納める。「カチン」と鳴った瞬間、残った敵が一斉に爆ぜる
 *  〜total        カメラがいつもの視点へ戻る
 */
public final class GokuPlan {
    public static final int PREP = 16;
    public static final int UPSWING = 8, CROUCH = 5, JUMP = 7, HANG = 6, SLAM = 5, BACK = 12, DISCHARGE = 16, RECALL = 12, RETURN = 14;
    /** 跳び退いてから、雷が一瞬で迸るまで */
    public static final int FLASH_DELAY = 3, FLASH_LEN = 5;
    /** 跳び退く距離（刀からどれだけ離れて雷を流すか） */
    public static final double BACK_DIST = 11.0;
    /** 雷が届く範囲（刺さっていない敵も、刀からこの距離なら巻き込む） */
    public static final double DISCHARGE_RADIUS = 7.0;
    /** 打ち上げる高さ */
    public static final double LIFT = 9.0;
    /** 刀の先（体の前）の距離と、串刺しの間隔 */
    public static final double TIP = 1.3, STACK = 0.55;

    /** 攻撃（踏み込み）の回数。ロックオンした敵が少なければ、残りはジグザグに斬り込む */
    public static final int STRIKES = 6;

    public final Vec3 start;
    public final Vec3[] stops;        // 踏み込みの到着点（攻撃1回ごと）
    public final int[] stopTarget;    // その踏み込みで斬る敵（targetIds の番号。-1 = ジグザグの斬り込み）
    public final int[] targetIds;     // ロックオンした敵
    public final boolean[] carriable; // 串刺しにして運べるか（巨大な敵は運べない）
    public final int[] firstHit;      // 敵を最初に斬る（刺す）tick
    public final Vec3 slamPos;        // 叩きつける地点（地面）
    public final Vec3 backPos;        // 跳び退いた先

    public final int[] segEnd;        // 踏み込みごとの到着 tick
    public final int dashEnd, upEnd, crouchEnd, launchEnd, hangEnd, slamEnd, backEnd, dischargeEnd, recallEnd, sheatheClick, total;
    /** 納刀の長さ（引き戻してから「カチン」まで）と、その後の余韻 */
    public static final int SHEATHE = 12, AFTER = 8;
    /** 叩きつけた地面から伸びる地割れ（本数・長さ）。少し遅れて中心から外へ順に爆ぜる */
    public static final int CRACKS = 8, CRACK_DELAY = 3;
    public static final double CRACK_STEP = 1.25;
    /** 磁力で浮き上がる地面のかけら */
    public static final int DEBRIS = 12;

    public GokuPlan(Vec3 start, Vec3[] stops, int[] stopTarget, int[] targetIds, boolean[] carriable, Vec3 slamPos, Vec3 backPos) {
        this.start = start;
        this.stops = stops;
        this.stopTarget = stopTarget;
        this.targetIds = targetIds;
        this.carriable = carriable;
        this.slamPos = slamPos;
        this.backPos = backPos;
        this.segEnd = new int[stops.length];
        this.firstHit = new int[targetIds.length];
        java.util.Arrays.fill(firstHit, Integer.MAX_VALUE);
        int t = PREP;
        Vec3 from = start;
        for (int i = 0; i < stops.length; i++) {
            double d = from.distanceTo(stops[i]);
            t += Mth.clamp((int) Math.ceil(d / 3.4), 3, 9);
            segEnd[i] = t;
            int k = stopTarget[i];
            if (k >= 0 && firstHit[k] == Integer.MAX_VALUE) firstHit[k] = t;
            from = stops[i];
        }
        dashEnd = t;
        upEnd = dashEnd + UPSWING;
        crouchEnd = upEnd + CROUCH;
        launchEnd = crouchEnd + JUMP;
        hangEnd = launchEnd + HANG;
        slamEnd = hangEnd + SLAM;
        backEnd = slamEnd + BACK;
        dischargeEnd = backEnd + DISCHARGE;
        recallEnd = dischargeEnd + RECALL;
        sheatheClick = recallEnd + SHEATHE;
        total = sheatheClick + AFTER + RETURN;
    }

    /** ロックオンした敵の数 */
    public int count() {
        return targetIds.length;
    }

    /** 踏み込みの回数 */
    public int stopCount() {
        return stops.length;
    }

    /** 踏み込み i の始まりの tick */
    public int segStart(int i) {
        return i == 0 ? PREP : segEnd[i - 1];
    }

    private static double smooth(double x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static Vec3 lerp(Vec3 a, Vec3 b, double f) {
        return a.add(b.subtract(a).scale(f));
    }

    /** 何番目の突進の途中か（突進前は -1、突進後は count） */
    public int segmentAt(float t) {
        if (t < PREP) return -1;
        for (int i = 0; i < segEnd.length; i++) if (t < segEnd[i]) return i;
        return segEnd.length;
    }

    public Vec3 top() {
        return stops[stops.length - 1].add(0, LIFT, 0);
    }

    /** 使用者の足元の位置 */
    public Vec3 playerPos(float t) {
        if (t < PREP) return start;
        if (t < dashEnd) {
            int i = segmentAt(t);
            int s0 = i == 0 ? PREP : segEnd[i - 1];
            Vec3 from = i == 0 ? start : stops[i - 1];
            double f = (t - s0) / (double) (segEnd[i] - s0);
            f = 1 - (1 - f) * (1 - f); // 一度の踏み込みで飛び出し、着く前に少し緩む
            return lerp(from, stops[i], f);
        }
        Vec3 last = stops[stops.length - 1];
        if (t < crouchEnd) return last; // 刀を振り上げて、屈む
        if (t < launchEnd) {
            double f = (t - crouchEnd) / (double) JUMP;
            f = 1 - (1 - f) * (1 - f) * (1 - f); // 一気に上がって、ゆるむ
            return lerp(last, top(), f);
        }
        if (t < hangEnd) {
            return top().add(0, 0.25 * Math.sin((t - launchEnd) / (double) HANG * Math.PI), 0);
        }
        if (t < slamEnd) {
            double f = (t - hangEnd) / (double) SLAM;
            return lerp(top(), slamPos, f * f);
        }
        if (t < backEnd) {
            double f = 1 - Math.pow(1 - (t - slamEnd) / (double) BACK, 3);
            Vec3 p = lerp(slamPos, backPos, f);
            return p.add(0, 2.2 * Math.sin(f * Math.PI), 0); // 弧を描いて大きく跳ぶ
        }
        return backPos;
    }

    /** 使用者が向いている方向（水平） */
    public Vec3 facing(float t) {
        Vec3 d;
        if (t < dashEnd) {
            int i = Math.max(0, Math.min(segmentAt(t), stops.length - 1));
            Vec3 from = i == 0 ? start : stops[i - 1];
            d = stops[i].subtract(from);
            if (i == 0 && t < PREP) d = stops[0].subtract(start);
        } else if (t < slamEnd) {
            Vec3 from = stops.length > 1 ? stops[stops.length - 2] : start;
            d = stops[stops.length - 1].subtract(from);
        } else {
            d = slamPos.subtract(backPos);
        }
        d = new Vec3(d.x, 0, d.z);
        return d.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : d.normalize();
    }

    /** 叩きつけた後の向き（刺さった敵の並び） */
    public Vec3 pileFacing() {
        return facing(hangEnd);
    }

    /** k 番目に串刺しになった敵の位置（足元）。null = まだ刺していない／運べない */
    public Vec3 carriedPos(int index, float t) {
        if (!carriable[index] || t < firstHit[index]) return null;
        int behind = 0; // 後から刺した敵ほど刀の根元側
        for (int j = 0; j < count(); j++) if (j != index && carriable[j] && firstHit[j] > firstHit[index] && t >= firstHit[j]) behind++;
        double along = TIP + STACK * behind;
        if (t >= slamEnd) {
            Vec3 f = pileFacing();
            return slamPos.add(f.scale(along));
        }
        Vec3 f = facing(t);
        if (t >= dashEnd && t < launchEnd) {
            // 振り上げた刀から離れて、空へ舞い上がる（自分より少し先に上へ着く）
            double g = Mth.clamp((t - dashEnd) / (double) (launchEnd - dashEnd - 2), 0, 1);
            g = 1 - (1 - g) * (1 - g) * (1 - g);
            Vec3 from = stops[stops.length - 1].add(f.scale(along));
            Vec3 to = top().add(f.scale(along)).add(0, -0.4, 0);
            return lerp(from, to, g);
        }
        if (t >= launchEnd && t < hangEnd) return top().add(f.scale(along)).add(0, -0.4, 0);
        Vec3 p = playerPos(t);
        return p.add(f.scale(along)).add(0, t >= dashEnd ? 0.2 : 0.0, 0);
    }

    /** 雷が迸る瞬間 */
    public int flashTick() {
        return backEnd + FLASH_DELAY;
    }

    /** 刀が刺さっている場所（叩きつけた後、引き戻すまで） */
    public Vec3 bladePos() {
        return slamPos.add(pileFacing().scale(TIP)).add(0, 0.9, 0);
    }

    // ------------------------------------------------------------------ 地割れ・かけら

    /** 地割れ k の、地面が爆ぜる点（中心から外へ） */
    public java.util.List<Vec3> crackPoints(int k) {
        java.util.List<Vec3> out = new java.util.ArrayList<>();
        double a = k / (double) CRACKS * Math.PI * 2 + seed() * 0.7;
        double len = 6.0 + ((seed() * 1000 + k * 37) % 4);
        Vec3 d = new Vec3(Math.cos(a), 0, Math.sin(a));
        for (double s = 1.6; s <= len; s += CRACK_STEP) {
            double wob = Math.sin(s * 1.3 + k) * 0.35;
            out.add(slamPos.add(d.scale(s)).add(-d.z * wob, 0, d.x * wob));
        }
        return out;
    }

    /** 地割れ k の j 番目が爆ぜる tick */
    public int crackTick(int k, int j) {
        return slamEnd + CRACK_DELAY + j;
    }

    /** 道すじから決まる 0〜1 の値（サーバーとクライアントで同じ乱れ方にするため） */
    private double seed() {
        double v = Math.sin(slamPos.x * 12.9898 + slamPos.z * 78.233) * 43758.5453;
        return v - Math.floor(v);
    }

    /** かけら i の位置（null = まだ地面の中／もう砕けた） */
    public Vec3 debrisPos(int i, float t) {
        if (t < upEnd || t >= slamEnd) return null;
        double a = i / (double) DEBRIS * Math.PI * 2 + seed() * 3;
        double r0 = 3.0 + (i * 7 % 5) * 0.8;
        Vec3 ground = stops[stops.length - 1].add(Math.cos(a) * r0, 0, Math.sin(a) * r0);
        double spin = t * 0.25 + i;
        double r1 = 2.4 + (i % 3) * 0.8;
        if (t < hangEnd) {
            // 地面から浮き上がり、掲げた刀のまわりを回る
            Vec3 orbit = top().add(Math.cos(a + spin) * r1, 1.4 + (i % 4) * 0.6, Math.sin(a + spin) * r1);
            double f = Mth.clamp((t - upEnd) / (double) (hangEnd - upEnd), 0, 1);
            f = 1 - (1 - f) * (1 - f);
            return ground.add(orbit.subtract(ground).scale(f));
        }
        // 叩きつけと一緒に降り注ぐ
        Vec3 p = playerPos(t);
        return p.add(Math.cos(a + spin) * r1, 1.4 + (i % 4) * 0.6, Math.sin(a + spin) * r1);
    }

    // ------------------------------------------------------------------ 通信

    public void write(FriendlyByteBuf buf) {
        vec(buf, start);
        buf.writeVarInt(targetIds.length);
        for (int i = 0; i < targetIds.length; i++) {
            buf.writeVarInt(targetIds[i]);
            buf.writeBoolean(carriable[i]);
        }
        buf.writeVarInt(stops.length);
        for (int i = 0; i < stops.length; i++) {
            vec(buf, stops[i]);
            buf.writeVarInt(stopTarget[i]);
        }
        vec(buf, slamPos);
        vec(buf, backPos);
    }

    public static GokuPlan read(FriendlyByteBuf buf) {
        Vec3 start = vec(buf);
        int n = Math.min(buf.readVarInt(), 32);
        int[] ids = new int[n];
        boolean[] carry = new boolean[n];
        for (int i = 0; i < n; i++) {
            ids[i] = buf.readVarInt();
            carry[i] = buf.readBoolean();
        }
        int m = Math.min(buf.readVarInt(), 64);
        Vec3[] stops = new Vec3[m];
        int[] st = new int[m];
        for (int i = 0; i < m; i++) {
            stops[i] = vec(buf);
            st[i] = buf.readVarInt();
        }
        Vec3 slam = vec(buf);
        Vec3 back = vec(buf);
        return new GokuPlan(start, stops, st, ids, carry, slam, back);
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
