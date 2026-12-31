package luckytail.katanacraft.client;

import dev.kosmx.playerAnim.api.TransformType;
import dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer;
import dev.kosmx.playerAnim.core.data.KeyframeAnimation;
import dev.kosmx.playerAnim.core.util.Vec3f;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;

/**
 * 足さばきまで付いた動き（通常斬撃・横薙ぎ・連撃・突進・固有技・奥義・納刀）の再生。
 * 立ち止まっている時は脚と腰もアニメーションの通りに動かし、歩いている・宙にいる時は、上半身だけにしてふつうの歩きに任せる（足が滑って見えないように）。
 * 突進や固有技のように、体ごと飛び出す所（legsFrom〜legsTo）は、動いていても脚をアニメーションの通りにする。
 * しゃがみ姿勢の時にゲームがずらす胴・頭・脚の位置は、立っている時の位置に直す（腰の高さはアニメーションが決める。ずれると体がばらばらに見える）。
 */
final class BodyAnimationPlayer extends KeyframeAnimationPlayer {
    /** これより速く動いていたら「歩いている」（ブロック/tick） */
    private static final double WALK = 0.04;
    /** 切り替わる速さ（1 tick あたり） */
    private static final float BLEND = 0.34F;

    private final AbstractClientPlayer player;
    /** 脚と腰にアニメーションを効かせる割合（0..1） */
    private float legs, legsO;
    /** 動いていても脚をアニメーションの通りにする間（tick。無ければ -1） */
    private final int legsFrom, legsTo;
    /** 頭を、見ている方へ向けるか（長く構える動き。動きの中の首の角度に、見ている向きを足す） */
    private boolean followLook;

    BodyAnimationPlayer(KeyframeAnimation anim, AbstractClientPlayer player, int legsFrom, int legsTo) {
        super(anim);
        this.player = player;
        this.legsFrom = legsFrom;
        this.legsTo = legsTo;
        legs = legsO = still() ? 1F : 0F;
    }

    BodyAnimationPlayer followLook() {
        followLook = true;
        return this;
    }

    /** 筋書きの通りに体を運ぶ動き（奥義など）か */
    boolean staged() {
        return legsFrom == 0 && legsTo == Integer.MAX_VALUE;
    }

    private boolean forced() {
        int t = getCurrentTick();
        return legsFrom >= 0 && t >= legsFrom && t <= legsTo;
    }

    private boolean still() {
        double dx = player.getX() - player.xo, dz = player.getZ() - player.zo;
        return dx * dx + dz * dz < WALK * WALK && player.onGround() && !player.isPassenger() && !player.isSwimming();
    }

    @Override
    public void tick() {
        super.tick();
        legsO = legs;
        legs = Mth.clamp(legs + (forced() || still() ? BLEND : -BLEND), 0F, 1F);
    }

    @Override
    public @NotNull Vec3f get3DTransform(@NotNull String part, @NotNull TransformType type, float tickDelta, @NotNull Vec3f value0) {
        Vec3f v = super.get3DTransform(part, type, tickDelta, value0);
        if (followLook && type == TransformType.ROTATION && part.equals("head")) return v.add(value0);
        boolean leg = part.equals("rightLeg") || part.equals("leftLeg");
        if (type == TransformType.POSITION) {
            switch (part) {
                case "torso", "head" -> { return new Vec3f(0F, 0F, 0F); }
                case "rightLeg" -> { return new Vec3f(-1.9F, 12F, 0.1F); }
                case "leftLeg" -> { return new Vec3f(1.9F, 12F, 0.1F); }
                default -> { }
            }
        }
        boolean hip = part.equals("body") && type == TransformType.POSITION;
        if (!leg && !hip) return v;
        float w = Mth.lerp(tickDelta, legsO, legs);
        Vec3f r = v.scale(w).add(value0.scale(1F - w));
        // しゃがみ姿勢では、ゲームが体全体を 0.125 下げる分を戻す
        return hip && player.isCrouching() ? r.add(new Vec3f(0F, 0.125F, 0F)) : r;
    }
}
