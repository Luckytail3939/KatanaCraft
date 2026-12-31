package luckytail.katanacraft.client.charon;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.entity.charon.CharonEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

import static luckytail.katanacraft.entity.charon.CharonEntity.*;

/**
 * カロンの GeckoLib モデル。眠り・第一形態は geo/entity/charon_phase1.geo.json（脚・小舟・角灯・オール）、
 * 第二形態は geo/entity/charon.geo.json（脚の無い、浮かぶ長衣・蛇骨の尾・逆さに持つオール）。どちらも Blockbench で作ったもの。
 * 第二形態のオールの水かきには、霊気の大鎌の刃が付く（描くのは CharonScythe）。
 * 動きは手続きで作る: 同期した「技の番号・始まった時刻・狙い」から、腕・オール・頭巾・外套・死者の手・尾を動かす。
 * 座標は描画される空間（y 上・前が -Z・単位はピクセル）。右の腕は +x。回転の向きは tools/charon/preview.py と同じ。
 */
public class CharonGeoModel extends GeoModel<CharonEntity> {
    private static final ResourceLocation GEO = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "geo/entity/charon.geo.json");
    private static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/charon/charon.png");
    private static final ResourceLocation GEO1 = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "geo/entity/charon_phase1.geo.json");
    private static final ResourceLocation TEX1 = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/charon/charon_phase1.png");
    /** 変身で第二形態の姿に変わる時（尾が生え、衝撃波が出る所） */
    static final float SWAP_AT = 24F;
    /** 第二形態は脚が無く、長衣の裾が地面に付かないよう浮かぶ（ピクセル） */
    private static final float HOVER = 11F;
    static final ResourceLocation ANIM = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "animations/entity/charon.animation.json");

    // geo.py と同じ寸法
    private static final float BOAT_FLOOR = 3.2F;
    private static final int TAIL_N = 14, RAGS = 14;
    private static final float TAIL_LEN = TAIL_N * 6.5F + 9F;
    private static final float[] TAIL_ROOT = {0F, 20.5F, 4.6F};

    private static final String[] RESET = {"boat", "prow", "lantern", "body", "chest", "head", "cape0", "cape1", "cape2", "arm_r", "forearm_r", "hand_r",
            "arm_l", "forearm_l", "hand_l", "oar", "oar_edge", "skirt", "skirt_r", "skirt_l", "leg_r", "shin_r", "foot_r", "leg_l", "shin_l", "foot_l"};
    /** 腿・すねの長さ（geo.py: 腰 20 → ひざ 11 → 足首 2） */
    private static final float LEG = 9F, CROUCH_MAX = 9F;

    /** 第二形態の姿か（変身の途中、尾が生えるまでは第一形態の姿） */
    public static boolean form2(CharonEntity e, float partial) {
        return e.getPhase() >= 2 && !(e.action() == A_TRANSFORM && e.actionTime(partial) < SWAP_AT);
    }

    @Override
    public ResourceLocation getModelResource(CharonEntity e) {
        return form2(e, 1F) ? GEO : GEO1;
    }

    @Override
    public ResourceLocation getTextureResource(CharonEntity e) {
        return form2(e, 1F) ? TEX : TEX1;
    }

    @Override
    public ResourceLocation getAnimationResource(CharonEntity e) {
        return ANIM;
    }

    private CoreGeoBone b(String name) {
        return getAnimationProcessor().getBone(name);
    }

    private void rot(String name, float x, float y, float z) {
        CoreGeoBone bone = b(name);
        if (bone == null) return;
        bone.setRotX(x);
        bone.setRotY(y);
        bone.setRotZ(z);
    }

    private void pos(String name, float x, float y, float z) {
        CoreGeoBone bone = b(name);
        if (bone == null) return;
        bone.setPosX(-x);   // GeckoLib は x を反転して動かす
        bone.setPosY(y);
        bone.setPosZ(z);
    }

    private void scale(String name, float x, float y, float z) {
        CoreGeoBone bone = b(name);
        if (bone == null) return;
        bone.setScaleX(x);
        bone.setScaleY(y);
        bone.setScaleZ(z);
    }

    private void hide(String name, boolean h) {
        CoreGeoBone bone = b(name);
        if (bone != null) bone.setHidden(h);
    }

    private static float ease(float x) {
        x = Mth.clamp(x, 0F, 1F);
        return x * x * (3 - 2 * x);
    }

    /** 区間 [a, b] での 0→1 */
    private static float k(float t, float a, float b) {
        return ease((t - a) / (b - a));
    }

    /** 腕などの姿勢（x, z の回転） */
    private static final class Arm {
        float ax, az, fx, ox, oz, ay;

        Arm set(float ax, float az, float fx, float ox, float oz) {
            this.ax = ax;
            this.az = az;
            this.fx = fx;
            this.ox = ox;
            this.oz = oz;
            return this;
        }

        Arm lerp(Arm o, float k) {
            Arm r = new Arm();
            r.ax = Mth.lerp(k, ax, o.ax);
            r.az = Mth.lerp(k, az, o.az);
            r.fx = Mth.lerp(k, fx, o.fx);
            r.ox = Mth.lerp(k, ox, o.ox);
            r.oz = Mth.lerp(k, oz, o.oz);
            r.ay = Mth.lerp(k, ay, o.ay);
            return r;
        }
    }

    // 右腕の構え（オールを持つ）
    private static final Arm R_REST = new Arm().set(0.49F, 0.14F, 0.73F, -1.08F, -0.1F);
    /** 第二形態: オールを逆さに立てて持つ（水かき＝大鎌の刃が上で、少し前） */
    private static final Arm R_REST2 = new Arm().set(0.45F, 0.2F, 0.75F, 1.55F, -0.1F);
    private static final Arm R_RAISE = new Arm().set(2.8F, 0.25F, 0.2F, -0.6F, -0.1F);         // オールを掲げる
    private static final Arm R_SLAM = new Arm().set(0.9F, 0.2F, 0.3F, -0.6F, -0.05F);          // オールを地面に突く
    private static final Arm R_FWD = new Arm().set(1.45F, 0.05F, 0.1F, -1.55F, 0F);            // オールを前へ（突き）
    private static final Arm R_OUT = new Arm().set(1.3F, 1.35F, 0.25F, -1.5F, 0F);             // 横へ振りかぶる
    private static final Arm R_ACROSS = new Arm().set(1.3F, -0.5F, 0.25F, -1.5F, 0F);          // 振り抜いた
    private static final Arm L_REST = new Arm().set(0.35F, -0.17F, 0.87F, 0, 0);
    private static final Arm L_FWD = new Arm().set(1.4F, -0.1F, 0.2F, 0, 0);
    private static final Arm L_OUT = new Arm().set(0.5F, -1.3F, 0.3F, 0, 0);
    private static final Arm R_SPREAD = new Arm().set(0.6F, 1.2F, 0.3F, -1.0F, -0.1F);
    private static final Arm R_PALM = new Arm().set(1.55F, -0.05F, 0.0F, -1.55F, 0.0F);         // 右腕をまっすぐ突き出す
    private static final Arm R_PULL = new Arm().set(-0.5F, 0.35F, 1.3F, -0.6F, -0.1F);          // 突き出す前に引く
    private static final Arm R_UP = new Arm().set(2.6F, 0.5F, 0.3F, -1.2F, 0F);                 // 両手を掲げる
    private static final Arm L_UP = new Arm().set(2.6F, -0.5F, 0.3F, 0, 0);
    // 両手持ち（オールの柄を両手で握る）
    private static final Arm R_OVER = new Arm().set(2.75F, -0.35F, 0.75F, 0.9F, 0F);       // 頭上に振りかぶる（刃は後ろ）
    private static final Arm L_OVER = new Arm().set(2.75F, 0.35F, 0.75F, 0, 0);
    private static final Arm R_SLAM2 = new Arm().set(1.05F, -0.25F, 0.15F, 0.0F, 0F);       // 振り下ろした
    private static final Arm L_SLAM2 = new Arm().set(1.05F, 0.45F, 0.15F, 0, 0);
    private static final Arm R_SIDE = new Arm().set(1.35F, 1.1F, 0.4F, -1.5F, 0F);          // 右に構える
    private static final Arm L_SIDE = new Arm().set(1.25F, 0.55F, 0.6F, 0, 0);
    private static final Arm R_SIDE2 = new Arm().set(1.35F, -0.55F, 0.4F, -1.5F, 0F);       // 左へ振り抜いた
    private static final Arm L_SIDE2 = new Arm().set(1.3F, -1.15F, 0.5F, 0, 0);
    private static final Arm R_THRUST = new Arm().set(1.5F, -0.2F, 0.05F, 0.0F, 0F);        // 刃を前へ突く
    private static final Arm L_THRUST = new Arm().set(1.45F, 0.35F, 0.15F, 0, 0);
    private static final Arm R_DRAW = new Arm().set(0.7F, 0.1F, 1.3F, 0.4F, 0F);            // 突く前に引く
    private static final Arm L_DRAW = new Arm().set(0.8F, 0.3F, 1.2F, 0, 0);

    @Override
    public void setCustomAnimations(CharonEntity e, long instanceId, AnimationState<CharonEntity> st) {
        super.setCustomAnimations(e, instanceId, st);
        float partial = st.getPartialTick();
        float t = e.tickCount + partial;
        int act = e.action();
        float at = e.actionTime(partial);
        int phase = e.getPhase();
        boolean f2 = form2(e, partial);
        Arm rr = f2 ? R_REST2 : R_REST;

        for (String n : RESET) {
            rot(n, 0, 0, 0);
            pos(n, 0, 0, 0);
            scale(n, 1, 1, 1);
        }

        // ---- 小舟
        boolean boat = e.onBoat() || (act == A_SUMMON && at > 14);
        hide("boat", !boat);
        float boatUp = 1F;
        if (act == A_SUMMON && phase <= 1) boatUp = k(at, 14, 34);
        if (boat) {
            pos("boat", 0, -14F * (1 - boatUp) + Mth.sin(t * 0.1F) * 0.4F, 0);
            rot("boat", Mth.sin(t * 0.05F) * 0.02F, 0, Mth.sin(t * 0.07F) * 0.03F);
            rot("lantern", Mth.sin(t * 0.13F) * 0.12F, 0, Mth.sin(t * 0.09F) * 0.1F);
        }
        float bodyY = boat ? BOAT_FLOOR * boatUp + Mth.sin(t * 0.1F) * 0.4F : 0F;
        if (act == A_TRANSFORM) bodyY = BOAT_FLOOR * (1 - k(at, 4, 14));

        // ---- 基本の姿勢（前かがみ・ゆっくり息をする）
        float breath = Mth.sin(t * 0.08F);
        float chestX = -0.25F + breath * 0.03F, headX = 0.17F, headY = 0;
        Arm r = rr, l = L_REST;
        float bodyRotY = 0, bodyRotX = 0;
        float crouch = 0;   // 脚を曲げてしゃがむ度合い（0..1）
        // 地上を歩く（第二形態）
        // 歩き: 進んだ距離で位相が進む（足がすべらない）。速いほど大股で前のめりに、腕も振る
        float amt = boat ? 0F : e.gaitAmount(partial), ph = e.gait(partial);
        float gs = Mth.sin(ph), gc = Mth.cos(ph);
        float chestY = 0, bodyRotZ = 0;
        if (amt > 0.01F) {
            chestX -= 0.16F * amt;
            headX += 0.1F * amt;
            // 腰は前に出る脚のほうへひねり、胸は逆へ（重心が左右に移る）
            bodyRotY += 0.12F * gs * amt;
            bodyRotZ += 0.035F * gc * amt;
            chestY = -0.18F * gs * amt;
            headY = -chestY * 0.7F;
            // 左腕は右脚と一緒に前へ。右手のオールは、刃を後ろへ低く引きずるように構える
            Arm la = new Arm().set(0.35F + 0.45F * gs, -0.18F, 0.7F + 0.35F * amt, 0, 0);
            l = l.lerp(la, amt);
            Arm ra = f2 ? new Arm().set(0.3F - 0.1F * gs, 0.3F, 0.7F, 1.95F, 0.05F)      // 第二形態: 大鎌を立てて肩の後ろへ
                    : new Arm().set(0.2F - 0.15F * gs, 0.3F, 0.6F, -1.7F, 0.05F);   // 刃を後ろ下へ引きずる（大鎌の構え）
            r = r.lerp(ra, amt);
        }

        // ---- 技ごと
        switch (act) {
            case A_SUMMON -> {
                if (phase == 0 || at < 30) {
                    r = rr.lerp(R_RAISE, k(at, 0, 14));
                    headX = -0.25F * k(at, 0, 14);
                    if (at > 26) r = R_RAISE.lerp(R_SLAM, k(at, 26, 32));
                } else r = R_SLAM.lerp(rr, k(at, 40, SUMMON_T));
                l = L_REST.lerp(L_OUT, k(at, 4, 16) * (1 - k(at, 40, SUMMON_T)));
            }
            case A_PALM -> {
                float pull = k(at, 0, PALM_FIRE - 4), thrust = k(at, PALM_FIRE - 3, PALM_FIRE), back = k(at, PALM_FIRE + 10, PALM_T);
                r = rr.lerp(R_PULL, pull).lerp(R_PALM, thrust).lerp(rr, back);
                chestX += 0.1F * pull * (1 - thrust) - 0.25F * thrust * (1 - back);
                bodyRotY = (0.35F * pull * (1 - thrust) - 0.2F * thrust) * (1 - back);
                l = L_REST.lerp(L_OUT, 0.3F * thrust * (1 - back));
            }
            case A_PALMS -> {
                float s = k(at, 0, PALMS_START - 2) * (1 - k(at, PALMS_T - 14, PALMS_T));
                r = rr.lerp(R_UP, s);
                l = L_REST.lerp(L_UP, s);
                chestX -= 0.35F * s;
                headX -= 0.25F * s;
                bodyY -= 1.5F * s;   // 少し屈む
            }
            case A_SKULLS -> {
                float s = k(at, 0, 10) * (1 - k(at, 30, SKULLS_T));
                r = rr.lerp(R_SPREAD, s);
                l = L_REST.lerp(new Arm().set(0.9F, -1.4F, 0.1F, 0, 0), s);
                headX -= 0.35F * s;
                chestX += 0.15F * s;
            }
            case A_PRISON -> {
                float s = k(at, 0, 8) * (1 - k(at, 34, PRISON_T));
                l = L_REST.lerp(L_FWD, s);
                // 握りしめる（水を閉じる）
                rot("hand_l", 0, 0, -0.6F * k(at, 18, 26));
            }
            case A_BONES, A_TURRET -> {
                float up = k(at, 0, 6), down = k(at, 6, 10), back = k(at, 30, 50);
                r = rr.lerp(R_RAISE, up).lerp(R_SLAM, down).lerp(rr, back);
                chestX -= 0.35F * down * (1 - back);
            }
            case A_BEAM -> {
                float c = k(at, 0, 12) * (1 - k(at, BEAM_CHARGE + BEAM_FIRE, BEAM_T));
                r = rr.lerp(R_FWD, c);
                l = L_REST.lerp(L_FWD, c);
                // 溜めの間は少しのけぞり、撃つと前へ
                chestX += at < BEAM_CHARGE ? 0.25F * c : -0.2F * c;
                headX = Mth.lerp(c, headX, e.aimPitch() * Mth.DEG_TO_RAD * 0.6F);
            }
            case A_DIVE -> {
                float s = e.sink(partial);
                chestX -= 0.3F * s;
                l = L_REST.lerp(L_OUT, s * 0.5F);
            }
            case A_TRANSFORM -> {
                float hunch = k(at, 4, 14) * (1 - k(at, 22, 30));
                float roar = k(at, 24, 32) * (1 - k(at, 58, 72));
                chestX += -0.6F * hunch + 0.45F * roar;
                crouch = 0.5F * hunch;
                headX += -0.5F * roar;
                r = rr.lerp(R_SPREAD, roar);
                l = L_REST.lerp(L_OUT, roar);
            }
            case A_COMBO -> {
                // 両手でオールを持つ: 振りかぶって溜め → 振り下ろし → 横薙ぎ → 突き（どれも溜めを長く、なめらかに）
                if (at < COMBO_DASH) {
                    chestX -= 0.45F;
                    float up = k(at, 0, COMBO_DASH);
                    r = rr.lerp(R_OVER, up);
                    l = L_REST.lerp(L_OVER, up);
                    crouch = 0.25F * up;
                } else {
                    float q = at - COMBO_DASH;
                    if (q < COMBO_HIT1 + 4) {
                        // 溜め（刃が震え、だんだん反る）→ 振り下ろす
                        float hold = k(q, 0, COMBO_HIT1 - 8), down = k(q, COMBO_HIT1 - 7, COMBO_HIT1);
                        float trem = Mth.sin(t * 2.3F) * 0.035F * hold * (1 - down);
                        r = R_OVER.lerp(R_SLAM2, down);
                        l = L_OVER.lerp(L_SLAM2, down);
                        r.ax += trem + 0.2F * hold * (1 - down);
                        l.ax += trem + 0.2F * hold * (1 - down);
                        chestX += 0.3F * hold * (1 - down) - 0.6F * down;
                        headX -= 0.25F * hold * (1 - down);
                        crouch = Mth.lerp(down, 0.25F + 0.25F * hold, 0.7F);
                    } else if (q < COMBO_HIT2 + 4) {
                        float wind = k(q, COMBO_HIT1 + 4, COMBO_HIT2 - 7), sw = k(q, COMBO_HIT2 - 6, COMBO_HIT2);
                        r = R_SLAM2.lerp(R_SIDE, wind).lerp(R_SIDE2, sw);
                        l = L_SLAM2.lerp(L_SIDE, wind).lerp(L_SIDE2, sw);
                        bodyRotY = 0.8F * wind * (1 - sw) - 0.7F * sw;
                        chestX -= 0.3F + 0.1F * wind * (1 - sw);
                        crouch = Mth.lerp(wind, 0.7F, 0.45F);
                    } else {
                        float draw = k(q, COMBO_HIT2 + 4, COMBO_HIT3 - 7), thrust = k(q, COMBO_HIT3 - 5, COMBO_HIT3), back = k(q, COMBO_HIT3 + 8, COMBO_T);
                        r = R_SIDE2.lerp(R_DRAW, draw).lerp(R_THRUST, thrust).lerp(rr, back);
                        l = L_SIDE2.lerp(L_DRAW, draw).lerp(L_THRUST, thrust).lerp(L_REST, back);
                        bodyRotY = (Mth.lerp(draw, -0.7F, 0.45F) * (1 - thrust) - 0.1F * thrust) * (1 - back);
                        chestX -= (0.2F + 0.1F * draw * (1 - thrust) + 0.35F * thrust) * (1 - back);
                        crouch = Mth.lerp(thrust, 0.45F + 0.3F * draw, 0.6F) * (1 - back);
                    }
                }
            }
            case A_SWEEP -> {
                float wind = k(at, 0, SWEEP_WIND - 2), spin = k(at, SWEEP_WIND - 2, SWEEP_HIT + 2);
                chestX -= 0.4F * wind * (1 - k(at, SWEEP_HIT + 4, SWEEP_T));
                bodyRotY = 0.5F * wind - spin * Mth.TWO_PI;
                r = rr.lerp(R_SPREAD, wind * (1 - k(at, SWEEP_HIT + 4, SWEEP_T)));
                l = L_REST.lerp(L_OUT, wind * (1 - k(at, SWEEP_HIT + 4, SWEEP_T)));
            }
            case A_STAB -> {
                // 体の少し前の地面へ、尾を突き刺す
                float s = k(at, 0, STAB_DIVE) * (1 - k(at, STAB_T - 12, STAB_T));
                chestX -= 0.45F * s;
                headX += 0.25F * s;
                r = rr.lerp(R_SLAM, s * 0.4F);
                l = L_REST.lerp(L_OUT, s * 0.5F);
                crouch = 0.45F * s;
            }
            case A_WALL -> {
                // 尾を刺す → 引かれて面に足をつく → 脚を曲げて力をためる → 蹴って突っこむ → 相手の手前で振りかぶって斬る
                float c0 = WALL_CROUCH + WALL_FLY, ce = c0 + WALL_CLING;
                float shoot = k(at, 0, WALL_CROUCH), pulled = k(at, WALL_CROUCH, c0);
                float land = k(at, c0 - 3, c0 + 3), charge = k(at, c0 + 2, ce - 3), kick = k(at, ce - 1, ce + 3);
                float sa = e.slashAge(partial);
                float up = sa < 0 ? 0 : k(sa, 0, SLASH_UP), cut = sa < 0 ? 0 : k(sa, SLASH_UP, SLASH_HIT + 1), back = sa < 0 ? 0 : k(sa, SLASH_END, SLASH_END + 8);
                // 腕: 尾を撃つ時は横へ、張りつくとオールを後ろへ引いて構え、斬る時は両手で頭上から
                r = rr.lerp(R_OUT, shoot * 0.6F).lerp(R_PULL, pulled).lerp(R_OVER, up).lerp(R_SIDE2, cut).lerp(rr, back);
                l = L_REST.lerp(L_OUT, shoot * 0.6F + pulled * 0.4F).lerp(L_OVER, up).lerp(L_SIDE2, cut).lerp(L_REST, back);
                float trem = Mth.sin(t * 2.1F) * 0.04F * charge * (1 - kick);
                r.ax += trem;
                chestX -= 0.3F * shoot * (1 - pulled);
                // 張りついている間: 前のめりに相手をにらみ、だんだん深くしゃがむ
                chestX -= (0.25F + 0.35F * charge) * land * (1 - kick);
                headX -= 0.35F * land * (1 - kick);
                crouch = Mth.lerp(charge, 0.4F * land, 1F) * (1 - kick) + 0.25F * kick * (1 - back);
                // 突っこみ: 前へ倒れこんで、斬る時に体をひねる
                chestX -= 0.45F * kick * (1 - back);
                chestX += 0.25F * up * (1 - cut) - 0.35F * cut * (1 - back);
                bodyRotY = (0.6F * up * (1 - cut) - 0.9F * cut) * (1 - back);
            }
            case A_WSTAB -> {
                // 張りついたら、オールを足もとの面へ突き刺して体を支える
                float c0 = WALL_CROUCH + WALL_FLY;
                float shoot = k(at, 0, WALL_CROUCH), pulled = k(at, WALL_CROUCH, c0), plant = k(at, c0, c0 + 6), drop = k(at, WSTAB_END, WSTAB_T);
                r = rr.lerp(R_OUT, shoot * 0.6F).lerp(R_PULL, pulled).lerp(R_SLAM, plant).lerp(rr, drop);
                l = L_REST.lerp(L_OUT, (shoot * 0.6F + pulled * 0.4F) * (1 - drop));
                chestX -= (0.2F * shoot + 0.3F * plant) * (1 - drop);
                headX -= 0.3F * plant * (1 - drop);
                crouch = 0.6F * k(at, c0 - 3, c0 + 4) * (1 - drop);
            }
            case A_OAR -> {
                // 張りついて、ゆっくり振りかぶって投げる。投げた後は手ぶらで、オールへ突っこむ
                float c0 = WALL_CROUCH + WALL_FLY;
                float shoot = k(at, 0, WALL_CROUCH), pulled = k(at, WALL_CROUCH, c0);
                float wind = k(at, c0 + 2, OAR_THROW - 5), thr = k(at, OAR_THROW - 5, OAR_THROW + 1);
                float dash = k(at, OAR_DASH - 4, OAR_DASH), back = k(at, OAR_T - 14, OAR_T);
                r = rr.lerp(R_OUT, shoot * 0.6F).lerp(R_PULL, Math.max(pulled * 0.5F, wind)).lerp(R_PALM, thr).lerp(R_THRUST, dash).lerp(rr, back);
                l = L_REST.lerp(L_OUT, (shoot * 0.6F + pulled * 0.4F + 0.3F * wind) * (1 - back));
                bodyRotY = (0.7F * wind * (1 - thr) - 0.4F * thr) * (1 - dash);
                chestX += 0.2F * wind * (1 - thr) - 0.35F * thr * (1 - dash);
                chestX -= 0.4F * dash * (1 - back);
                crouch = Mth.lerp(k(at, c0 - 3, c0 + 4), 0F, 0.5F + 0.3F * wind * (1 - thr)) * (1 - dash);
            }
            case A_STAGGER -> {
                float s = 1 - k(at, STAGGER_T - 10, STAGGER_T);
                chestX += 0.5F * s;
                headX -= 0.3F * s;
                r = rr.lerp(R_SPREAD, s);
                l = L_REST.lerp(L_OUT, s);
            }
            default -> {
                if (boat) {
                    // 舟をこぐように、ゆっくりオールを動かす
                    float row = Mth.sin(t * 0.09F);
                    r = rr.lerp(new Arm().set(0.8F, 0.3F, 0.5F, -1.2F, -0.2F), 0.5F + 0.5F * row);
                }
            }
        }

        // ---- 脚: しゃがみ（足の裏を面につけたまま腰を落とす）と、歩き（脚を前後に運ぶ）
        crouch = Mth.clamp(crouch, 0F, 1F);
        float d = CROUCH_MAX * crouch;
        float ca = (float) Math.acos(Mth.clamp((2 * LEG - d) / (2 * LEG), -1F, 1F));
        float wk = amt * (1 - crouch);
        float sw = CharonEntity.gaitSwing(amt) * wk;
        float bend = (0.42F + 0.4F * amt) * wk;
        // 前へ運ぶ脚（右は cos > 0 の間）はひざを曲げて持ち上げ、着いた脚は伸ばして後ろへ蹴る
        float thR = ca + sw * gs, thL = ca - sw * gs;
        float shR = -2 * ca - bend * Math.max(0, gc) - 0.1F * wk, shL = -2 * ca - bend * Math.max(0, -gc) - 0.1F * wk;
        // 低いほうの足が地面に着くよう腰を下げるが、上下のはずみは抑えて、すべるようにゆったり
        if (f2) {
            // 第二形態は脚が無い: 浮かんで、ゆっくり上下する。しゃがむ時は沈みこみ、進む時は少し前へ倒れる
            bodyY += HOVER + 1.2F * Mth.sin(t * 0.09F) - 7F * crouch;
            if (act == A_TRANSFORM) bodyY = (HOVER + 1.2F * Mth.sin(t * 0.09F)) * k(at, SWAP_AT, SWAP_AT + 14) - 7F * crouch;
            bodyRotX -= 0.1F * amt;
        } else {
            float drop = legDrop(ca, sw, bend, wk, gs, gc), dropMid = legDrop(ca, sw, bend, wk, 0.7071F, 0.7071F);
            bodyY -= dropMid + 0.35F * (drop - dropMid);
        }
        float spread = 0.12F * crouch;
        rot("leg_r", thR, 0, spread);
        rot("shin_r", shR, 0, 0);
        rot("foot_r", -(thR + shR) * 0.85F + 0.25F * wk * Math.max(0, -gs) * Math.max(0, -gc), 0, -spread);
        rot("leg_l", thL, 0, -spread);
        rot("shin_l", shL, 0, 0);
        rot("foot_l", -(thL + shL) * 0.85F + 0.25F * wk * Math.max(0, gs) * Math.max(0, gc), 0, spread);
        // 長衣の裾: しゃがむとたくし上がって広がり、歩くと左右の裾が脚に引っぱられて前後に割れる
        if (crouch > 0.001F) {
            scale("skirt", 1F + 0.2F * crouch, 1F - 0.66F * crouch, 1F + 0.3F * crouch);
            rot("skirt", 0.25F * crouch, 0, 0);
        }
        float flap = Mth.sin(t * 0.5F) * 0.04F * amt;
        rot("skirt_r", (thR - ca) * 0.65F + ca * 0.3F + flap + 0.12F * amt, 0, 0.05F * amt);
        rot("skirt_l", (thL - ca) * 0.65F + ca * 0.3F - flap + 0.12F * amt, 0, -0.05F * amt);
        pos("body", 0, bodyY, 0);
        rot("body", bodyRotX, bodyRotY, bodyRotZ);
        rot("chest", chestX, chestY, 0);
        rot("head", headX, headY, Mth.sin(t * 0.05F) * 0.03F);
        rot("arm_r", r.ax, r.ay, r.az);
        rot("forearm_r", r.fx, 0, 0);
        rot("oar", r.ox, 0, r.oz);
        rot("arm_l", l.ax, l.ay, l.az);
        rot("forearm_l", l.fx, 0, 0);
        // 外套とぼろは、ゆるく揺れる
        float wind = 0.05F + (boat ? 0.03F : 0.08F * amt);
        // 新しいモデルの外套は背中に沿って作られているので、開きは小さく（大きく開くと背中との間にすき間が見える）
        rot("cape0", 0.12F + 0.2F * amt + Mth.sin(t * 0.1F + ph * 0.5F) * wind - chestX * 0.5F, 0, 0);
        rot("cape1", 0.1F + Mth.sin(t * 0.1F + 1F) * wind * 1.6F, 0, 0);
        rot("cape2", Mth.sin(t * 0.1F + 2F) * wind * 2.2F, 0, 0);
        for (int i = 0; i < RAGS; i++) {
            float a = i * Mth.TWO_PI / RAGS;
            float s = Mth.sin(t * 0.12F + i * 1.7F) * (0.08F + 0.15F * amt);
            rot("rag" + i, Mth.cos(a) * -s, 0, Mth.sin(a) * s);
        }
        cloth(t, amt);

        // ---- 投げている間はオールが手もとにない（第二形態の大鎌の刃は CharonScythe が描く）
        hide("oar", e.oarOut());

        tail(e, act, at, t, partial, phase, bodyY);
    }

    /** 第二形態の長衣の細かい布（ぼろの先・長衣の帯・袖・頭巾のたれ）を、風にゆらす */
    private void cloth(float t, float amt) {
        float w = 0.06F + 0.12F * amt;
        for (int i = 0; i < RAGS; i++) {
            float s = Mth.sin(t * 0.17F + i * 2.3F) * w * 1.4F;
            rot("rag" + i + "_tip", 0.12F * amt + s, 0, s * 0.5F);
        }
        String[] side = {"r", "l"};
        for (int row = 0; row < 3; row++)
            for (int sd = 0; sd < 2; sd++)
                for (int j = 0; j < 2; j++) {
                    String n = "robe_" + row + "_" + side[sd] + "_" + j;
                    float ph = row * 1.3F + sd * 2.1F + j * 0.7F;
                    float sw = Mth.sin(t * 0.11F + ph) * w;
                    // 前の帯（j=0）は脚の前、後ろの帯（j=1）は後ろへなびく
                    rot(n, (j == 0 ? -0.05F : 0.15F) * amt * (1 + row * 0.5F) + sw, 0, (sd == 0 ? -1 : 1) * Math.abs(sw) * 0.4F);
                    rot(n + "_tip", Mth.sin(t * 0.15F + ph + 1F) * w * 1.6F + (j == 1 ? 0.1F * amt : 0F), 0, 0);
                }
        for (int sd = 0; sd < 2; sd++)
            for (int j = 1; j <= 3; j++) {
                String n = "sleeve_" + side[sd] + "_" + j;
                float sw = Mth.sin(t * 0.13F + j * 1.1F + sd * 1.7F) * w;
                rot(n, sw, 0, (sd == 0 ? 1 : -1) * Math.abs(sw) * 0.5F);
                rot(n + "_tip", Mth.sin(t * 0.17F + j + sd) * w * 1.5F, 0, 0);
            }
        rot("hood_flap_r", Mth.sin(t * 0.1F) * 0.04F, 0, -Math.abs(Mth.sin(t * 0.08F)) * 0.05F);
        rot("hood_flap_l", Mth.sin(t * 0.1F + 1F) * 0.04F, 0, Math.abs(Mth.sin(t * 0.08F + 1F)) * 0.05F);
        rot("hood_tip", 0.05F * amt + Mth.sin(t * 0.07F) * 0.05F, 0, 0);
    }

    /** 脚の運びで腰が下がる量（ピクセル） */
    private static float legDrop(float ca, float sw, float bend, float wk, float gs, float gc) {
        float thR = ca + sw * gs, thL = ca - sw * gs;
        float shR = -2 * ca - bend * Math.max(0, gc) - 0.1F * wk, shL = -2 * ca - bend * Math.max(0, -gc) - 0.1F * wk;
        float hR = LEG * Mth.cos(thR) + LEG * Mth.cos(thR + shR), hL = LEG * Mth.cos(thL) + LEG * Mth.cos(thL + shL);
        return 2 * LEG - Math.max(hR, hL);
    }

    private static float wrapNear(float a, float ref) {
        while (a - ref > Mth.PI) a -= Mth.TWO_PI;
        while (a - ref < -Mth.PI) a += Mth.TWO_PI;
        return a;
    }

    /** 世界の点を、体（body）の描画空間のピクセルへ（骨の pivot からの向き） */
    private static Vec3 toModel(CharonEntity e, Vec3 world, float partial, float[] pivot, float bodyY) {
        Vec3 p = e.getPosition(partial);
        float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
        double th = Math.toRadians(-(180.0 - yaw));
        double dx = world.x - p.x, dy = world.y - p.y, dz = world.z - p.z;
        // 張りついて傾いている時は、その傾きを戻してから
        CharonRenderer.Pose wp = CharonRenderer.pose(e, partial);
        if (wp != null) {
            org.joml.Vector3f v = new org.joml.Vector3f((float) (dx - wp.off().x), (float) (dy - wp.off().y), (float) (dz - wp.off().z));
            new org.joml.Quaternionf(wp.q()).conjugate().transform(v);
            dx = v.x;
            dy = v.y;
            dz = v.z;
        }
        // 描画では Y 軸まわりに (180 - yaw) 回る。その逆
        double mx = dx * Math.cos(th) + dz * Math.sin(th);
        double mz = -dx * Math.sin(th) + dz * Math.cos(th);
        double s = 16.0 / CharonRenderer.SCALE;
        // GeckoLib の空間は x が逆
        return new Vec3(-mx * s - pivot[0], dy * s - pivot[1] - bodyY - sinkPx(e, partial), mz * s - pivot[2]);
    }

    private static float sinkPx(CharonEntity e, float partial) {
        return -e.sink(partial) * CharonRenderer.SINK_BLOCKS * 16F;
    }

    // ================================================================== 尾

    private void tail(CharonEntity e, int act, float at, float t, float partial, int phase, float bodyY) {
        boolean show = phase >= 2 && !(act == A_TRANSFORM && at < 24);
        hide("tail0", !show);
        if (!show) return;
        float grow = act == A_TRANSFORM ? k(at, 24, 56) : 1F;
        // 尾は伸び縮みする: ふだんは短くたたんで、技の時に伸ばす
        float rx0 = 0.55F, ry0 = 0F;
        float len = 0.62F + 0.06F * Mth.sin(t * 0.07F);
        if (act == A_TRANSFORM) len *= k(at, 24, 64);
        float[] segX = new float[TAIL_N], segY = new float[TAIL_N];
        // 休み: 地面近くを、ゆっくりうねる
        for (int k = 1; k < TAIL_N; k++) {
            segX[k] = -0.07F + 0.05F * Mth.sin(t * 0.08F + k * 0.6F);
            segY[k] = 0.14F * Mth.sin(t * 0.11F + k * 0.55F);
        }
        switch (act) {
            case A_SWEEP -> {
                float s = k(at, SWEEP_WIND - 6, SWEEP_WIND) * (1 - k(at, SWEEP_HIT + 4, SWEEP_T));
                rx0 = Mth.lerp(s, rx0, 0.12F);
                for (int k = 1; k < TAIL_N; k++) {
                    segX[k] *= 1 - s;
                    segY[k] = Mth.lerp(s, segY[k], 0.04F);
                }
                len = Mth.lerp(s, len, 1.2F);
            }
            case A_STAB -> {
                float s = k(at, 2, STAB_DIVE) * (1 - k(at, STAB_T - 12, STAB_T));
                // 尾を腰から前へ回して、体の少し前の地面へ刺す
                rx0 = Mth.lerp(s, rx0, 0.95F);
                ry0 = Mth.lerp(s, ry0, Mth.PI);
                for (int k = 1; k < TAIL_N; k++) {
                    segX[k] = Mth.lerp(s, segX[k], 0.05F);
                    segY[k] *= 1 - s;
                }
                // 突き上げるたびに、さらに伸びて縮む
                float pump = 0;
                for (int i = 0; i < STAB_N; i++) {
                    float q = at - (STAB_DIVE + i * STAB_GAP + 10);
                    if (q > -4 && q < 8) pump = Math.max(pump, 1 - Math.abs(q - 1) / 6F);
                }
                len = Mth.lerp(s, len, 0.75F + 0.25F * pump);
            }
            case A_WALL, A_WSTAB, A_OAR -> {
                // 尾をまず刺す所まで伸ばして（CROUCH の間）、それから体が引かれていく（体が近づくと縮む）
                float hold1 = act == A_WALL ? WALL_CROUCH + WALL_FLY + WALL_CLING : act == A_WSTAB ? WALL_CROUCH + WALL_FLY + WSTAB_PLANT / 2F : OAR_DASH;
                float aimS = k(at, 0, 2) * (1 - k(at, hold1 - 2, hold1 + 4));
                float shoot = k(at, 0, WALL_CROUCH);
                if (aimS > 0) {
                    Vec3 d = toModel(e, e.wallPoint(), partial, TAIL_ROOT, bodyY);
                    double dl = Math.max(1, d.length());
                    rx0 = Mth.lerp(aimS, rx0, (float) -Math.asin(Mth.clamp(d.y / dl, -1, 1)));
                    ry0 = Mth.lerp(aimS, ry0, wrapNear((float) Mth.atan2(d.x, d.z), 0));
                    for (int k = 1; k < TAIL_N; k++) {
                        segX[k] *= 1 - aimS;
                        segY[k] *= 1 - aimS;
                    }
                    len = Mth.lerp(aimS * shoot, len, (float) Math.max(0.3, dl / TAIL_LEN));
                }
                // 乱れ突き: 尾を相手へ向けて、伸ばしては縮める
                if (act == A_WSTAB && at >= WSTAB_START - 4 && at < WSTAB_END + 6 && e.syncedTarget() != null) {
                    var tg = e.syncedTarget();
                    Vec3 d = toModel(e, tg.getPosition(partial).add(0, tg.getBbHeight() * 0.5, 0), partial, TAIL_ROOT, bodyY);
                    double dl = Math.max(1, d.length());
                    float on = k(at, WSTAB_START - 4, WSTAB_START) * (1 - k(at, WSTAB_END, WSTAB_END + 6));
                    rx0 = Mth.lerp(on, rx0, (float) -Math.asin(Mth.clamp(d.y / dl, -1, 1)));
                    ry0 = Mth.lerp(on, ry0, wrapNear((float) Mth.atan2(d.x, d.z), 0));
                    float q = ((at - WSTAB_START) % WSTAB_GAP + WSTAB_GAP) % WSTAB_GAP / WSTAB_GAP;
                    float ext = q < 0.4F ? q / 0.4F : 1 - (q - 0.4F) / 0.6F;
                    float reach = (float) Math.min(dl, WSTAB_REACH * 16 / CharonRenderer.SCALE) / TAIL_LEN;
                    for (int k = 1; k < TAIL_N; k++) {
                        segX[k] *= 1 - on;
                        segY[k] = Mth.lerp(on, segY[k], 0.03F * Mth.sin(at * 2F + k));
                    }
                    len = Mth.lerp(on, len, Mth.lerp(ext, 0.5F, reach));
                }
            }
            case A_COMBO -> {
                // 振るたびに、尾もしなって伸びる
                float q = at - COMBO_DASH;
                float lash = Math.max(Math.max(1 - Math.abs(q - COMBO_HIT1) / 6F, 1 - Math.abs(q - COMBO_HIT2) / 6F), 1 - Math.abs(q - COMBO_HIT3) / 6F);
                lash = Math.max(0, lash);
                for (int k = 1; k < TAIL_N; k++) segY[k] += 0.1F * Mth.sin(at * 0.5F + k * 0.4F);
                len = Mth.lerp(lash, len, 1.0F);
            }
            default -> {
            }
        }
        rot("tail0", rx0, ry0, 0);
        scale("tail0", grow, grow, grow * len);
        for (int k = 1; k < TAIL_N; k++) rot("tail" + k, segX[k], segY[k], 0);
    }
}
