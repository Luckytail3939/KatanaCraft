package luckytail.katanacraft.entity.hydra;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/**
 * ヒュドラの首1本の状態。サーバーとクライアントで同じ（HydraEntity が CompoundTag で送る）。
 * 首の位置は、この状態とゲーム時刻から HydraRig が計算する（両方で同じ式）。
 */
public final class HydraHead {
    public static final int NONE = 0, IDLE = 1, SLAM = 2, DRINK = 3, BEAM = 4, SPIT = 5, BITE = 6, DEAD = 7, REGROW = 8, DYING = 9, ROAR = 10, DOWN = 11,
            SHAKE = 12, MORTAR = 13, ORB = 14, BELLOW = 15, RISE = 16;
    /** ダウンから起き上がる */
    public static final int RISE_TIME = 44;

    // 動きの長さ（tick）
    /**
     * 叩きつけ: 振り上げる → 高く構えて狙う（地面の予告がプレイヤーを追う）→ ぴたりと止まって溜める → 振り下ろす。
     */
    public static final int SLAM_RISE = 18, SLAM_LOCK = 50, SLAM_SWING = 60, SLAM_STRIKE = 66, SLAM_REST = 108, SLAM_END = 128;
    /** 叩きつけの当たる半径（地面の予告の大きさも同じ） */
    public static final double SLAM_RADIUS = 3.8;
    public static final int BEAM_CHARGE = 26, BEAM_FIRE = 70, BEAM_END = BEAM_CHARGE + BEAM_FIRE;
    public static final int SPIT_AT = 15, SPIT_END = 30;
    public static final int BITE_AT = 20, BITE_END = 46;
    public static final int REGROW_TIME = 40;
    /** 落ちた首: 頭が弾け、首の節が先から1つずつ爆ぜて消える（根もとの2節は切り株に残る） */
    public static final int DYING_HEAD = 3, DYING_STEP = 3, DYING_TIME = DYING_HEAD + DYING_STEP * (HydraRig.SEGS - 2) + 2;
    public static final int ROAR_TIME = 34;
    /** 長い咆哮（着地直後の間欠泉） */
    public static final int BELLOW_TIME = 60;
    /** 首を横に振りながら吼える（竜巻を呼ぶ） */
    public static final int SHAKE_TIME = 56, SHAKE_SUMMON = 24;
    /** 首を高く掲げて、毒の弾頭を3発ずつ撃ち上げる */
    public static final int MORTAR_FIRE0 = 26, MORTAR_GAP = 10, MORTAR_SHOTS = 3, MORTAR_END = 70;

    public int mode = NONE;
    /** 今の動きを始めたゲーム時刻 */
    public long t0;
    /** 狙う所（ワールド座標） */
    public double tx, ty, tz;
    /** 焼かれた切り口（再生が遅い・黒く焦げる） */
    public boolean burnt;
    /** 最後に斬られたゲーム時刻（のけぞる） */
    public long hit = -100;

    // サーバーだけ
    public float hp;
    public long regrowAt;

    public boolean alive() {
        return mode != NONE && mode != DEAD && mode != REGROW && mode != DYING;
    }

    /** 首として数える（生えかけを含む。落ちていく首・切り株は数えない） */
    public boolean counts() {
        return mode != NONE && mode != DEAD && mode != DYING;
    }

    /** 戦える（当たり判定がある）か。生えかけも、ほぼ生えていれば斬れる */
    public boolean targetable(long now) {
        if (alive()) return true;
        return mode == REGROW && now - t0 > REGROW_TIME * 0.6;
    }

    public Vec3 target() {
        return new Vec3(tx, ty, tz);
    }

    public void set(int mode, long now, Vec3 target) {
        this.mode = mode;
        this.t0 = now;
        if (target != null) {
            tx = target.x;
            ty = target.y;
            tz = target.z;
        }
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putByte("m", (byte) mode);
        t.putLong("t", t0);
        t.putFloat("x", (float) tx);
        t.putFloat("y", (float) ty);
        t.putFloat("z", (float) tz);
        if (burnt) t.putBoolean("b", true);
        t.putLong("h", hit);
        return t;
    }

    public void load(CompoundTag t) {
        mode = t.getByte("m");
        t0 = t.getLong("t");
        tx = t.getFloat("x");
        ty = t.getFloat("y");
        tz = t.getFloat("z");
        burnt = t.getBoolean("b");
        hit = t.contains("h") ? t.getLong("h") : -100;
    }
}
