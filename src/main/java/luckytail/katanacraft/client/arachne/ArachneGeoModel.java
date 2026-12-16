package luckytail.katanacraft.client.arachne;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.entity.arachne.ArachneEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * アラクネの GeckoLib モデル（geo/entity/arachne.geo.json。Blockbench で開いて直せる）。
 * 動きは手続きで作る: 脚は地面を踏むように IK で曲げ、技ごとに腕・大鎌・羽を構える。
 * 座標は描画される空間（y 上・前が -Z）。右の脚・羽は +x、左は -x に向けて作ってある。
 */
public class ArachneGeoModel extends GeoModel<ArachneEntity> {
    private static final ResourceLocation GEO = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "geo/entity/arachne.geo.json");
    private static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/arachne/arachne.png");
    private static final ResourceLocation ANIM = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "animations/entity/arachne.animation.json");

    // geo.json と同じ寸法（tools/arachne/geo.py）
    private static final float TY = 11F, TZ = 1F;
    private static final float[] LEG_Z = {-4F, -1.5F, 1.5F, 4F};
    private static final float[] LEG_ANG = {32F, 68F, 104F, 140F};
    private static final float L1 = 18F;
    private static final float[] L2 = {30F, 27F, 27F, 26F};
    /** 羽の休みの角度 [対][付け根の向き, 節a, 節b, 節c, 刃]（tools/arachne/pose.py と同じ） */
    private static final float[][] WING_REST = {{-0.45F, 1.0F, 0.45F, -1.2F, 0F}, {-0.75F, 0.2F, 0.3F, -0.85F, 0F}, {-1.0F, -0.5F, 0.25F, -0.6F, 0F}};
    private static final String[] WING_J = {"_a", "_b", "_c", "_blade"};
    /** 後ろ髪の房の数・裳裾の枚数（geo.py と同じ） */
    private static final int HAIR_N = 9, SKIRT_N = 16;
    /** 人の上半身の見た目の大きさ（第一形態でも第二形態と同じくらいにする） */
    private static final float HUMAN_SIZE = 0.96F;   // 第一形態（大きさ 1.6）では 0.6 倍

    @Override
    public ResourceLocation getModelResource(ArachneEntity e) {
        return GEO;
    }

    @Override
    public ResourceLocation getTextureResource(ArachneEntity e) {
        return TEX;
    }

    @Override
    public ResourceLocation getAnimationResource(ArachneEntity e) {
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

    /** 技で動く上半身の姿勢。at の関数なので、少し前の姿勢と比べて髪・服・羽の「遅れ」を作れる */
    private static final class Pose {
        float chX, chY, chZ;                              // 胸
        float arX = 0.35F, arZ = 0.26F, frX = 0.6F, sc = -0.96F;   // 右腕・大鎌
        float alX = 0.25F, alZ = -0.35F, flX = 0.6F;      // 左腕
        float dip;          // 沈み込み（px）
        float wingFold;     // +: 羽を後ろへたたむ（タメ） / -: 大きく広げる
        float strike;       // 打ち込みの強さ 0..1
        float tremble;      // 力を溜める震え 0..1
        float scZ;          // 大鎌の横への傾き（水平に構える時）
        float spin;         // 体ごと回る角度（回転突進。2π の倍数で終わる）
        float spinVel;      // 回る速さ（髪・裾の遅れに使う）

        void blend(Pose o, float w) {
            chX = Mth.lerp(w, chX, o.chX); chY = Mth.lerp(w, chY, o.chY); chZ = Mth.lerp(w, chZ, o.chZ);
            arX = Mth.lerp(w, arX, o.arX); arZ = Mth.lerp(w, arZ, o.arZ); frX = Mth.lerp(w, frX, o.frX); sc = Mth.lerp(w, sc, o.sc);
            alX = Mth.lerp(w, alX, o.alX); alZ = Mth.lerp(w, alZ, o.alZ); flX = Mth.lerp(w, flX, o.flX);
            dip = Mth.lerp(w, dip, o.dip); wingFold = Mth.lerp(w, wingFold, o.wingFold);
            strike = Mth.lerp(w, strike, o.strike); tremble = Mth.lerp(w, tremble, o.tremble);
            scZ = Mth.lerp(w, scZ, o.scZ); spin = Mth.lerp(w, spin, o.spin); spinVel = Mth.lerp(w, spinVel, o.spinVel);
        }
    }

    private static float ease(float x) {
        x = Mth.clamp(x, 0F, 1F);
        return x * x * (3F - 2F * x);
    }

    private static float pulse(float at, float c, float w) {
        float d = (at - c) / w;
        return (float) Math.exp(-d * d);
    }

    // ---- 腕の骨の位置（geo.py と同じ。描画される空間、胸の中） ----
    private static final float SH_Y = 27.6F, SH_X = 4.4F, ARM_Z = -4F, UPPER = 5.8F, FORE = 6.0F, GRIP_DOWN = 4.0F;

    /** 回転（X → Y → Z の順にかける。GeckoLib と同じ） */
    private static float[] rotv(float rx, float ry, float rz, float x, float y, float z) {
        float c = Mth.cos(rx), s = Mth.sin(rx);
        float y1 = c * y - s * z, z1 = s * y + c * z;
        c = Mth.cos(ry); s = Mth.sin(ry);
        float x2 = c * x + s * z1, z2 = -s * x + c * z1;
        c = Mth.cos(rz); s = Mth.sin(rz);
        return new float[] {c * x2 - s * y1, s * x2 + c * y1, z2};
    }

    /** 右手の大鎌の柄の、左手で握る所（握りから石突き側へ GRIP_DOWN）。胸の中の座標 */
    private static float[] gripPoint(Pose p) {
        float hy = SH_Y - UPPER - FORE - 1F;          // 大鎌の骨の位置（手の中）
        // 大鎌の中: 柄の下へ
        float[] v = rotv(p.sc, 0, p.scZ, 0, -GRIP_DOWN, 0);
        float x = SH_X + v[0], y = hy + v[1], z = ARM_Z + v[2];
        // 前腕（肘まわり）
        float ey = SH_Y - UPPER;
        v = rotv(p.frX, 0, 0, x - SH_X, y - ey, z - ARM_Z);
        x = SH_X + v[0]; y = ey + v[1]; z = ARM_Z + v[2];
        // 上腕（肩まわり）
        v = rotv(p.arX, 0, p.arZ, x - SH_X, y - SH_Y, z - ARM_Z);
        return new float[] {SH_X + v[0], SH_Y + v[1], ARM_Z + v[2]};
    }

    /** 左腕を IK で伸ばして、点 t（胸の中）をつかむ */
    private static void leftArmTo(Pose p, float[] t) {
        float dx = t[0] + SH_X, dy = t[1] - SH_Y, dz = t[2] - ARM_Z;
        float d = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        float L2 = FORE + 1.2F;
        float dc = Mth.clamp(d, Math.abs(UPPER - L2) + 0.05F, UPPER + L2 - 0.05F);
        float ux = dx / d, uy = dy / d, uz = dz / d;
        // まっすぐ向ける角度（腕は下向き (0,-1,0) に作ってある: dir = (sin z cos x, -cos z cos x, -sin x)）
        float x0 = (float) Math.asin(Mth.clamp(-uz, -1F, 1F));
        float z0 = (float) Math.atan2(ux, -uy);
        float a = (float) Math.acos(Mth.clamp((UPPER * UPPER + dc * dc - L2 * L2) / (2 * UPPER * dc), -1F, 1F));
        float bb = (float) Math.acos(Mth.clamp((UPPER * UPPER + L2 * L2 - dc * dc) / (2 * UPPER * L2), -1F, 1F));
        p.alX = x0 - a;
        p.alZ = z0;
        p.flX = Mth.PI - bb;
    }

    /**
     * 大鎌を両手で: v = -1 は頭上へ振りかぶった形、+1 は左下へ振り抜いた形（その外側は、さらにひねった形）。
     * 右手が握りを持ち、左手は IK で柄の少し下を握る。
     */
    private static void scythePose(Pose p, float v) {
        float f = (v + 1F) * 0.5F;
        p.chY = 0.55F * v;
        p.arX = Mth.lerp(f, 2.9F, 0.55F);
        p.arZ = Mth.lerp(f, -0.1F, -0.7F);
        p.frX = Mth.lerp(f, 0.5F, 0.2F);
        p.sc = Mth.lerp(f, 0.55F, -1.35F);
        leftArmTo(p, gripPoint(p));
    }

    /**
     * 連続の振り: wind = 最初のタメ, period = 1振りの長さ, hit = 振りの中で当たる tick, count = 回数。
     * 振る前に一度ぐっと引いて（タメ）、3〜4 tick で一気に振り抜き、行き過ぎてから戻る。
     */
    private static Pose swings(float at, float wind, float period, float hit, int count) {
        Pose p = new Pose();
        float k = at - wind;
        int n = k < 0 ? 0 : Math.min(count - 1, (int) (k / period));
        float local = k - n * period;
        float start = (n % 2 == 0) ? -1F : 1F, end = -start;
        float v, dip, lean, str = 0F, trem = 0F, fold;
        float pre = hit - 3F;
        if (k < 0) {                       // 最初の大きなタメ
            float u = wind > 0 ? ease(1F + k / wind) : 1F;
            v = start * (1F + 0.4F * u);
            dip = 2.2F * u; lean = -0.22F * u; trem = u; fold = u;
        } else if (local < pre) {          // 次の振りへ引き絞る
            float u = ease(local / pre);
            float base = (n == 0 && wind > 0) ? 1.4F : 1F + 0.4F * u;
            v = start * base;
            dip = (n == 0 && wind > 0) ? 2.2F : 0.8F + 1.4F * u;
            lean = -0.22F * (n == 0 && wind > 0 ? 1F : u); trem = (n == 0 && wind > 0) ? 1F : u * 0.6F; fold = (n == 0 && wind > 0) ? 1F : u;
        } else if (local < hit + 1F) {     // 振り抜く
            float s = (local - pre) / 4F;
            float e = 1F - (1F - s) * (1F - s) * (1F - s);
            v = Mth.lerp(e, start * 1.4F, end * 1.2F);
            dip = Mth.lerp(e, 2.2F, 0.8F); lean = Mth.lerp(e, -0.22F, 0.3F); str = 1F; fold = Mth.lerp(e, 1F, -0.8F);
        } else {                           // 振り抜いた後、少し戻る
            float r = ease((local - hit - 1F) / 5F);
            v = Mth.lerp(r, end * 1.2F, end);
            dip = 0.8F * (1F - r); lean = 0.3F * (1F - r); str = 1F - r; fold = -0.8F * (1F - r);
        }
        scythePose(p, v);
        p.chX = lean; p.dip = dip; p.strike = str; p.tremble = trem; p.wingFold = fold;
        return p;
    }

    /** 技の姿勢（技をしていない時は構えのまま） */
    private static Pose attackPose(int atk, float at, float t, boolean p2) {
        Pose idle = new Pose();
        Pose p;
        float w;   // 構えからの混ざり具合
        switch (atk) {
            case ArachneEntity.A_SCYTHE -> { p = swings(at, 10F, 18F, 6F, 2); w = fade(at, 46F); }
            case ArachneEntity.A_COMBO -> {
                // 走りながら、前のめりに振りかぶって斬る
                p = swings(at, ArachneEntity.COMBO_WIND, ArachneEntity.COMBO_PER, ArachneEntity.COMBO_HIT, 3);
                p.chX += 0.3F;
                p.dip += 0.6F;
                w = fade(at, ArachneEntity.COMBO_END + 2);
            }
            case ArachneEntity.A_COMBO_SPIN -> {
                // 大鎌を水平に構え、独楽のように回って突っ込む
                p = new Pose();
                // 腰の高さで柄を水平に、刃は右へ（左手は IK で柄の石突き側を握る）
                p.chY = 0F;
                p.arX = 0.7F; p.arZ = -0.5F; p.frX = 0.5F; p.sc = -0.5F; p.scZ = -1.4F;
                leftArmTo(p, gripPoint(p));
                if (at < 10) {
                    float u = ease(at / 9F);
                    p.chY = -0.9F * u; p.chX = 0.35F * u; p.dip = 2.2F * u; p.tremble = u; p.wingFold = u;
                } else {
                    float u = Mth.clamp((at - 10F) / 30F, 0F, 1F);
                    float e = ease(u);
                    p.chY = 0F; p.chX = 0.25F; p.dip = 1.5F;
                    p.strike = 1F - ease((at - 40F) / 8F);
                    p.wingFold = Mth.lerp(ease((at - 40F) / 8F), -1.2F, 0F);
                    p.spin = at < 40 ? 12F * Mth.PI * e : 0F;           // 6回転
                    p.spinVel = at < 40 ? 12F * Mth.PI * 6F * u * (1F - u) / 30F : 0F;
                }
                w = fade(at, 52F);
            }
            case ArachneEntity.A_COMBO_SLAM -> {
                // 跳んで頭上に大きく振りかぶり、地面へ叩きつける
                p = new Pose();
                if (at < 6) {
                    float u = ease(at / 5F);
                    scythePose(p, -1F - 0.3F * u);
                    p.chY *= 0.2F; p.chX = 0.3F * u; p.dip = 2.5F * u; p.wingFold = u;
                } else if (at < 16) {
                    scythePose(p, -1.6F);
                    p.chY *= 0.15F; p.chX = -0.35F; p.tremble = ease((at - 6F) / 10F); p.wingFold = -1.3F;
                } else if (at < 19) {
                    float e = 1F - (1F - (at - 16F) / 3F) * (1F - (at - 16F) / 3F);
                    scythePose(p, Mth.lerp(e, -1.6F, 1.3F));
                    p.chY *= 0.15F; p.chX = Mth.lerp(e, -0.35F, 0.75F); p.dip = 3.5F * e; p.strike = 1F; p.wingFold = Mth.lerp(e, -1.3F, 1.2F);
                } else {
                    scythePose(p, 1.3F);
                    float r = ease((at - 19F) / 15F);
                    p.chY *= 0.15F; p.chX = 0.7F; p.dip = 3.2F; p.strike = 1F - r; p.wingFold = 1.2F * (1F - r);
                }
                w = fade(at, 40F);
            }
            case ArachneEntity.A_WAVES -> { p = swings(at, 10F, 10F, 3F, 5); w = fade(at, 62F); }
            case ArachneEntity.A_DEATH_BLADE -> { p = swings(at, 0F, 28F, 12F, 1); w = fade(at, 28F); }
            case ArachneEntity.A_REEL -> {
                // 糸を張り巡らせ（左手を掲げる）、巻き取り（引く）、引き寄せた所を回って斬る
                p = new Pose();
                if (at < 26) {
                    float u = ease(at / 10F);
                    p.alX = Mth.lerp(u, 0.25F, 2.8F); p.alZ = -1.0F * u; p.wingFold = -1F * u; p.tremble = u * 0.5F;
                } else {
                    float pull = Mth.sin((at - 26F) * 0.7F);
                    p.alX = 1.2F + pull * 0.5F; p.alZ = -0.5F; p.chX = -0.2F; p.chY = 0.15F * pull; p.dip = 1.2F;
                    p.tremble = 1F; p.wingFold = 0.8F;
                }
                if (at > 36) p.blend(swings(at, 42F, 30F, 4F, 1), ease((at - 36F) / 4F));
                w = fade(at, 66F);
            }
            case ArachneEntity.A_VENOM -> {
                p = new Pose();
                float u = ease(at / 9F);
                float pl = pulse(at, 10F, 1.5F) + pulse(at, 15F, 1.5F) + pulse(at, 20F, 1.5F);
                p.chX = -0.25F * u * (at < 10 ? 1F : 0.4F) + 0.35F * pl;
                p.dip = 1F * u + pl;
                p.tremble = at < 10 ? u : 0F;
                p.strike = Math.min(1F, pl);
                p.alX = 0.6F; p.alZ = -0.6F;
                w = fade(at, 30F);
            }
            case ArachneEntity.A_SUMMON, ArachneEntity.A_TRAP, ArachneEntity.A_SNARE -> {
                float hit = atk == ArachneEntity.A_SNARE ? 12F : 15F;
                p = new Pose();
                if (at < hit) {                   // 左手を高く掲げて、糸を溜める
                    float u = ease(at / (hit - 1F));
                    p.alX = Mth.lerp(u, 0.25F, 2.9F); p.alZ = Mth.lerp(u, -0.35F, -0.6F);
                    p.chX = -0.18F * u; p.chZ = 0.08F * u; p.tremble = u; p.wingFold = -0.6F * u;
                } else {                          // 振り下ろす・投げる
                    float r = ease((at - hit) / 3F);
                    float back = ease((at - hit - 4F) / 8F);
                    p.alX = Mth.lerp(r, 2.9F, atk == ArachneEntity.A_SUMMON ? 0.3F : 1.4F);
                    p.alZ = -0.6F;
                    p.chX = 0.3F * r * (1F - back); p.dip = 1.6F * r * (1F - back);
                    p.strike = 1F - back; p.wingFold = -0.8F * (1F - back);
                }
                w = fade(at, atk == ArachneEntity.A_SNARE ? 26F : 30F);
            }
            case ArachneEntity.A_CHARGE -> {
                p = new Pose();
                if (at < 14) {
                    float u = ease(at / 12F);
                    p.chX = -0.45F * u; p.dip = 2F * u; p.arX = -0.9F; p.arZ = 0.6F; p.tremble = u; p.wingFold = u;
                } else {
                    p.chX = 0.35F; p.arX = -0.6F; p.arZ = 0.6F; p.strike = 1F; p.wingFold = 1.2F;
                }
                w = fade(at, 30F);
            }
            case ArachneEntity.A_LINE_DASH -> {
                if (at < 22) {                     // 低く構えて、羽を引き絞る
                    p = new Pose();
                    float u = ease(at / 18F);
                    p.chX = -0.2F * u; p.dip = 2.6F * u; p.arX = Mth.lerp(u, 0.35F, -0.9F); p.arZ = 0.7F; p.sc = -1.4F;
                    p.tremble = u; p.wingFold = 1.2F * u;
                } else if (at < 32) {              // 糸を辿って一直線に
                    p = new Pose();
                    p.chX = 0.6F; p.arX = -1.0F; p.arZ = 0.7F; p.sc = -1.4F; p.strike = 1F; p.wingFold = 1.5F;
                } else {                           // 抜けた先で振り抜く
                    p = swings(at - 32F + 10F, 10F, 20F, 2F, 1);
                    p.wingFold = -0.6F * (1F - ease((at - 36F) / 8F));
                }
                w = fade(at, 44F);
            }
            case ArachneEntity.A_SKY_DROP -> {
                p = new Pose();
                if (at < 38) {                     // 舞い上がり、両手で大鎌を頭上に
                    float u = ease(at / 12F);
                    p.arX = Mth.lerp(u, 0.35F, 2.9F); p.arZ = 0.2F; p.alX = Mth.lerp(u, 0.25F, 2.9F); p.alZ = -0.2F; p.sc = -0.4F;
                    p.chX = -0.25F * u; p.wingFold = -1.2F * u; p.tremble = ease((at - 20F) / 18F);
                } else {                           // 叩きつける
                    float r = ease((at - 38F) / 5F);
                    float back = ease((at - 46F) / 10F);
                    p.arX = Mth.lerp(r, 2.9F, 0.4F); p.alX = Mth.lerp(r, 2.9F, 0.6F); p.arZ = 0.2F; p.alZ = -0.2F; p.sc = Mth.lerp(r, -0.4F, -1.5F);
                    p.chX = 0.5F * r * (1F - back); p.dip = 3F * pulse(at, 44F, 3F);
                    p.wingFold = Mth.lerp(r, -1.2F, 1.0F) * (1F - back); p.strike = 1F - back;
                }
                w = fade(at, 60F);
            }
            case ArachneEntity.A_FLURRY_ULT -> {
                float end = ArachneEntity.FLURRY_END;
                if (at < 50) {                     // 力を溜める
                    p = new Pose();
                    float u = ease(at / 30F);
                    p.arX = Mth.lerp(u, 0.35F, 2.6F); p.arZ = 0.4F; p.sc = -0.4F; p.alZ = -0.9F * u; p.alX = 0.6F * u;
                    p.dip = 1.5F * u; p.chX = -0.2F * u; p.tremble = ease(at / 50F); p.wingFold = -1.3F * u;
                } else if (at < end - 16) {        // 乱れ斬り
                    p = new Pose();
                    scythePose(p, Mth.sin(t * 0.9F) * 1.2F);
                    p.chX = 0.15F + Mth.sin(t * 1.3F) * 0.1F; p.strike = 0.8F; p.dip = 1F + Mth.sin(t * 1.1F) * 0.6F;
                } else {                           // とどめの一振り
                    p = swings(at - (end - 16) + 6F, 6F, 30F, 4F, 1);
                }
                w = fade(at, end);
            }
            case ArachneEntity.A_LEG_SLASH -> {
                p = new Pose();
                float u = ease(at / 8F);
                float pl = pulse(at, 9.5F, 1.5F) + pulse(at, 15.5F, 1.5F);
                p.chX = -0.2F * u * (at < 9 ? 1F : 0.3F) + 0.25F * pl;
                p.chY = 0.3F * (pulse(at, 9.5F, 2F) - pulse(at, 15.5F, 2F));
                p.alX = 0.25F + 0.6F * u; p.alZ = -0.7F;
                p.tremble = at < 9 ? u : 0F; p.strike = Math.min(1F, pl);
                w = fade(at, 26F);
            }
            default -> {
                return idle;
            }
        }
        w = Math.min(w, ease(at / 4F));
        idle.blend(p, w);
        return idle;
    }

    /** 技の終わり（end tick）までに構えへ戻る */
    private static float fade(float at, float end) {
        return 1F - ease((at - end + 8F) / 8F);
    }

    @Override
    public void setCustomAnimations(ArachneEntity e, long id, AnimationState<ArachneEntity> state) {
        super.setCustomAnimations(e, id, state);
        float partial = state.getPartialTick();
        float t = e.tickCount + partial;
        boolean p2 = e.getPhase() >= 2;
        int atk = e.getAttack();
        float at = e.attackTime(partial);
        float walk = Math.min(1F, state.getLimbSwingAmount() * 1.6F);
        float swing = state.getLimbSwing();
        float tr = e.transformProgress(partial);

        hide("spider", p2);
        hide("seat", p2);
        for (String n : new String[] {"thigh_l", "thigh_r", "skirt"}) hide(n, !p2);
        for (int i = 0; i < 6; i++) hide("wing" + i, !p2);

        // 人の上半身: 第一形態でも、第二形態と同じくらいの背丈に見えるように縮める
        float hs = Math.min(1F, HUMAN_SIZE / ArachneRenderer.renderScale(e, partial));
        CoreGeoBone human = b("human");
        if (human != null) {
            human.setScaleX(hs);
            human.setScaleY(hs);
            human.setScaleZ(hs);
        }

        // ---- 姿勢と、少し前の姿勢（遅れて付いてくる髪・服・羽に使う） ----
        Pose P = attackPose(atk, at, t, p2);
        Pose L1p = attackPose(atk, at - 2.5F, t - 2.5F, p2);
        Pose L2p = attackPose(atk, at - 5F, t - 5F, p2);
        Pose L3p = attackPose(atk, at - 8F, t - 8F, p2);
        float dY = P.chY - L1p.chY + Mth.clamp(P.spinVel * 0.6F, 0F, 1.2F), dX = P.chX - L1p.chX, dDip = P.dip - L1p.dip;
        float dY2 = P.chY - L2p.chY + Mth.clamp(P.spinVel * 0.9F, 0F, 1.5F), dX2 = P.chX - L2p.chX;
        float dY3 = P.chY - L3p.chY + Mth.clamp(P.spinVel * 1.2F, 0F, 1.8F), dX3 = P.chX - L3p.chX;
        float trem = P.tremble * (Mth.sin(t * 2.7F) * 0.025F + Mth.sin(t * 4.1F) * 0.015F);
        float br = Mth.sin(t * 0.11F);              // 呼吸
        float breath = br * 0.5F + 0.5F;

        // 頭は相手の方を見る
        EntityModelData md = state.getData(DataTickets.ENTITY_MODEL_DATA);
        float hy = md != null ? md.netHeadYaw() * Mth.DEG_TO_RAD * 0.7F : 0F;
        float hp = md != null ? md.headPitch() * Mth.DEG_TO_RAD * 0.6F : 0F;
        // P.chX は + が前へ倒れる向き（骨の X 回転は + が反る向き）
        rot("head", -hp - br * 0.015F + P.chX * 0.4F, -hy - P.chY * 0.35F, 0);
        rot("chest", -P.chX - Mth.sin(t * 0.08F) * 0.03F + br * 0.02F + trem, P.chY, P.chZ);
        rot("hips", 0, P.chY * 0.25F, 0);
        // 肩が呼吸で上下する
        pos("arm_r", 0, breath * 0.35F, 0);
        pos("arm_l", 0, breath * 0.35F, 0);
        rot("arm_r", P.arX + Mth.sin(t * 0.09F) * 0.04F + trem * 2F, 0, P.arZ + breath * 0.03F);
        rot("forearm_r", P.frX, 0, 0);
        rot("hand_r", 0, 0, 0);
        rot("scythe", P.sc, 0, P.scZ);
        rot("arm_l", P.alX + Mth.sin(t * 0.09F + 1F) * 0.04F, 0, P.alZ - breath * 0.03F);
        rot("forearm_l", P.flX, 0, 0);

        // ---- 髪・フード・裳裾: 体の動きに遅れて揺れる（節ごとに、少しずつ前の姿勢に付いてくる） ----
        // 髪・フードの先は X 回転の + が前（体の方）、- が後ろへなびく向き
        float wind = 0.04F + 0.12F * P.strike;
        rot("hair_back", -0.04F + Mth.sin(t * 0.1F) * 0.04F - walk * 0.18F - dX * 0.7F - Math.max(0F, dDip) * 0.06F - P.strike * 0.12F,
                0, Mth.sin(t * 0.07F) * 0.03F - dY * 0.6F);
        float[] hdX = {dX, dX2, dX3}, hdY = {dY, dY2, dY3};
        for (int j = 0; j < HAIR_N; j++) {
            for (int k = 0; k < 3; k++) {
                float ph = t * 0.11F - k * 0.9F + j * 0.55F;
                float x = 0.03F * k + Mth.sin(ph) * 0.035F * (1 + k) - walk * 0.07F * (1 + k) - hdX[k] * 0.35F - P.strike * 0.06F
                        + Mth.sin(t * 0.7F - k + j) * wind * 0.3F * k;
                float z = Mth.sin(ph * 0.8F + 1F) * 0.03F * (1 + k) - hdY[k] * 0.35F;
                rot("hair" + j + "_" + k, x, 0, z);
            }
        }
        // 前髪: 顔から離れる向き（前）にだけ浮く
        for (int k = 0; k < 7; k++) {
            rot("bang_" + k, 0.02F + Math.abs(dY) * 0.3F + P.strike * 0.1F + walk * 0.04F + Mth.sin(t * 0.13F + k * 0.8F) * 0.025F,
                    0, -dY * 0.35F + Mth.sin(t * 0.09F + k) * 0.03F);
        }
        // もみあげ（フードの外、胸まで。左右2房 × 3節）: 胸の前へ少し出し、遅れて揺れる
        for (int si = 0; si < 2; si++) {
            String sd = si == 0 ? "l" : "r";
            float sx = si == 0 ? -1F : 1F;
            for (int s2 = 0; s2 < 2; s2++) {
                for (int k = 0; k < 3; k++) {
                    float ph = t * 0.12F - k * 0.9F + s2 * 1.3F + si;
                    float base = k == 0 ? 0F : k == 1 ? 0.12F : 0.08F;
                    rot("side_" + sd + s2 + "_" + k, base - walk * 0.06F * (1 + k) - hdX[k] * 0.3F + Mth.sin(ph) * 0.03F * (1 + k),
                            0, -hdY[k] * 0.35F + sx * P.strike * 0.06F * k + Mth.sin(ph * 0.7F) * 0.02F * (1 + k));
                }
            }
        }
        rot("hood_tip", Mth.sin(t * 0.09F) * 0.06F - dX2 * 0.5F - walk * 0.1F - P.strike * 0.12F, -dY2 * 0.6F, Mth.sin(t * 0.13F) * 0.04F);
        if (p2) {
            rot("skirt", -walk * 0.2F - dX * 0.4F, -dY * 0.6F, 0);
            // 脚の振り（biped と同じ式）。前へ出た脚の前の裾・後ろへ引いた脚の後ろの裾を、その分だけ外へ逃がす
            float cw = Mth.cos(swing * 0.6662F);
            float thL = -cw * 0.6F * walk + 0.1F + P.dip * 0.12F, thR = cw * 0.6F * walk - 0.05F + P.dip * 0.12F;
            if (atk == ArachneEntity.A_SKY_DROP) thL = 0.8F;
            // 1枚ずつ外へ開き（その向きへ回す）、裾は遅れてはためく
            for (int j = 0; j < SKIRT_N; j++) {
                float a = j * Mth.TWO_PI / SKIRT_N;
                float ca = Mth.cos(a), sa = Mth.sin(a);
                // その裾に近い側の脚（右脚は +x 側）が、裾の向き（前 / 後ろ）へ出ている分
                float wl = (1F - sa) * 0.5F, wr = (1F + sa) * 0.5F;
                float leg = ca > 0 ? (Math.max(0F, thL) * wl + Math.max(0F, thR) * wr) * ca
                        : (Math.max(0F, -thL) * wl + Math.max(0F, -thR) * wr) * -ca;
                float f1 = 0.18F + leg * 0.5F + Mth.sin(t * 0.25F + j * 0.9F) * wind + Math.max(0F, dDip) * 0.08F + P.strike * 0.12F;
                float f2 = 0.08F + leg * 0.3F + Mth.sin(t * 0.25F + j * 0.9F - 1.3F) * wind * 1.6F + Math.max(0F, dDip) * 0.1F + P.strike * 0.16F
                        + walk * 0.06F;
                // 体のひねり・前後の傾きに裾が遅れる
                float lagX = -(dX2 - dX) * 0.5F, lagZ = 0F;
                rot("sk" + j, ca * f1, 0, sa * f1);
                rot("sk" + j + "b", ca * f2 + lagX, -(dY2 - dY) * 0.4F, sa * f2 + lagZ);
            }
        }

        // ---- 表情 ----
        face(e, t, P, tr, hy, hp);

        float spiderY = 0F, spiderRx = 0F, abdomenRx = 0F;
        if (!p2) {
            spiderY = Mth.sin(t * 0.1F) * 0.3F - walk * 0.5F;
            abdomenRx = 0.06F + Mth.sin(t * 0.07F) * 0.04F;
            legs(e, swing, walk, t, atk, at, spiderY);
            pos("human", 0, spiderY - P.dip * 0.5F, 0);
            rot("fang_l", Mth.sin(t * 0.2F) * 0.1F, 0, 0);
            rot("fang_r", Mth.sin(t * 0.2F) * 0.1F, 0, 0);
        } else {
            float bob = Mth.sin(t * 0.08F) * 0.4F;
            pos("human", 0, 9F + bob - P.dip, 4F);
            rot("human", 0, P.spin, 0);
            biped(swing, walk);
            wings(t, atk, at, P, dY, dY2, br);
            // 沈み込む時は膝を曲げる
            for (String sd : new String[] {"l", "r"}) {
                CoreGeoBone th = b("thigh_" + sd), sh = b("shin_" + sd);
                if (th != null) th.setRotX(th.getRotX() + P.dip * 0.12F);
                if (sh != null) sh.setRotX(sh.getRotX() - P.dip * 0.2F);
            }
        }

        // ---- 技ごとの細かい所 ----
        switch (atk) {
            case ArachneEntity.A_VENOM -> {
                spiderRx = 0.25F;
                float open = at < 10 ? ease(at / 9F) : 1F;
                rot("fang_l", 0, 0, -0.4F * open);
                rot("fang_r", 0, 0, 0.4F * open);
            }
            case ArachneEntity.A_TRAP, ArachneEntity.A_SNARE -> abdomenRx = -0.35F * ease(at / 10F);
            case ArachneEntity.A_CHARGE -> {
                if (!p2 && at < 14) spiderY -= 2F * ease(at / 12F);
            }
            case ArachneEntity.A_SKY_DROP -> {
                rot("thigh_l", 0.8F, 0, 0);
                rot("shin_l", -1.2F, 0, 0);
            }
            default -> {
            }
        }
        if (!p2) {
            pos("spider", 0, spiderY, 0);
            rot("spider", spiderRx, 0, 0);
            rot("abdomen", abdomenRx, 0, 0);
        }
        if (e.deathTime > 0) death(e.deathTime + partial, p2, t);
        // 変身: 上半身を反らし、腕を広げる
        if (tr > 0 && tr < 1) {
            float s = Mth.sin(tr * Mth.PI);
            rot("chest", 0.4F * s, 0, 0);
            rot("arm_r", 0.3F, 0, 0.26F + 1.2F * s);
            rot("arm_l", 0.3F, 0, -0.35F - 1.2F * s);
        }
    }

    /**
     * 倒れる: 膝から崩れ落ちて膝立ちになり、うなだれる（そのあと描画側で薄れて消える）。
     * 第一形態は、蜘蛛の脚が縮こまって腹から沈む。
     */
    private void death(float dt, boolean p2, float t) {
        // 崩れ落ちる（重さで加速し、膝をついた所で少し弾む）
        float fall = dt < 8F ? (dt / 8F) * (dt / 8F) : 1F;
        float bounce = dt >= 8F && dt < 14F ? Mth.sin((dt - 8F) / 6F * Mth.PI) * 0.12F : 0F;
        float slump = ease((dt - 6F) / 14F);           // うなだれる
        float limp = ease(dt / 10F);
        if (p2) {
            float drop = 11.5F * (fall - bounce);
            pos("human", 0, 9F - drop, 4F);
            // 太ももは縦のまま、すねを後ろへ倒して膝立ちに
            for (String sd : new String[] {"l", "r"}) {
                float sx = sd.equals("l") ? -1F : 1F;
                rot("thigh_" + sd, -0.15F * fall, 0, sx * 0.08F * fall);
                rot("shin_" + sd, -1.5F * fall, 0, 0);
            }
            rot("skirt", 0, 0, 0);
            for (int j = 0; j < SKIRT_N; j++) {      // 裳裾は地面に広がる
                float a = j * Mth.TWO_PI / SKIRT_N;
                float f1 = Mth.lerp(fall, 0.18F, 0.35F), f2 = Mth.lerp(fall, 0.08F, 0.5F);
                rot("sk" + j, Mth.cos(a) * f1, 0, Mth.sin(a) * f1);
                rot("sk" + j + "b", Mth.cos(a) * f2, 0, Mth.sin(a) * f2);
            }
            // 羽は力を失って垂れる
            for (int i = 0; i < 6; i++) {
                float sx = (i % 2 == 0) ? -1F : 1F;
                float[] r = WING_REST[i / 2];
                float k = ease((dt - 4F) / 20F);
                rot("wing" + i, 0, sx * (r[0] - 0.5F * k), 0);
                rot("wing" + i + "_a", 0, 0, sx * Mth.lerp(k, r[1], r[1] * 0.3F - 0.35F));
                rot("wing" + i + "_b", 0, 0, sx * Mth.lerp(k, r[2], -0.5F));
                rot("wing" + i + "_c", 0, 0, sx * Mth.lerp(k, r[3], -0.3F));
                rot("wing" + i + "_blade", 0, 0, sx * Mth.lerp(k, r[4], 0.2F));
            }
        } else {
            // 蜘蛛: 脚を縮めて腹から沈む
            for (int s = 0; s < 2; s++) {
                float sx = s == 0 ? -1F : 1F;
                String side = s == 0 ? "l" : "r";
                for (int i = 0; i < 4; i++) {
                    CoreGeoBone up = b("leg_" + side + i + "_up"), lo = b("leg_" + side + i + "_lo");
                    if (up != null) up.setRotZ(Mth.lerp(limp, up.getRotZ(), sx * 0.9F));
                    if (lo != null) lo.setRotZ(Mth.lerp(limp, lo.getRotZ(), -sx * 2.4F));
                }
            }
            pos("spider", 0, -7F * fall, 0);
            pos("human", 0, -7F * fall, 0);
        }
        // 上半身: 前へ崩れ、頭を垂れ、腕はだらりと
        rot("chest", -0.45F * slump - 0.15F * bounce, 0, 0.06F * slump);
        rot("head", -0.55F * slump, 0.1F * slump, 0.12F * slump);
        rot("arm_r", Mth.lerp(limp, 0.35F, 0.15F), 0, Mth.lerp(limp, 0.26F, 0.12F));
        rot("forearm_r", Mth.lerp(limp, 0.6F, 0.15F), 0, 0);
        rot("arm_l", Mth.lerp(limp, 0.25F, 0.1F), 0, Mth.lerp(limp, -0.35F, -0.12F));
        rot("forearm_l", Mth.lerp(limp, 0.6F, 0.1F), 0, 0);
        rot("scythe", Mth.lerp(limp, -0.96F, -0.25F), 0, 0.35F * limp);   // 手から鎌が傾く
        pos("arm_r", 0, 0, 0);
        pos("arm_l", 0, 0, 0);
        rot("hair_back", 0.15F * slump, 0, 0);
    }

    /** 八本脚: 地面を踏む。歩けば互い違いに踏み出す。ぶら下がる時は上の糸をつかむ */
    private void legs(ArachneEntity e, float swing, float walk, float t, int atk, float at, float spiderY) {
        boolean hang = e.isHanging();
        for (int s = 0; s < 2; s++) {
            float sx = s == 0 ? -1F : 1F;
            String side = s == 0 ? "l" : "r";
            for (int i = 0; i < 4; i++) {
                float hx = sx * 6F, hy = TY + 0.5F + spiderY, hz = TZ + LEG_Z[i];
                float ang = LEG_ANG[i] * Mth.DEG_TO_RAD;
                float reach = i == 0 ? 30F : 27F;
                float fx = sx * (6F + Mth.sin(ang) * reach);
                float fz = TZ + LEG_Z[i] - Mth.cos(ang) * reach * 0.9F;
                float fy = 0F;
                boolean groupA = (i % 2 == 0) == (s == 0);
                float ph = swing * 0.75F + (groupA ? 0F : Mth.PI);
                fz += Mth.sin(ph) * 5F * walk;
                fy += Math.max(0F, Mth.cos(ph)) * 4F * walk;
                if (hang) {
                    fy = hy + 14F + Mth.sin(t * 0.2F + i) * 1.5F;
                    fx *= 0.55F;
                }
                if (i == 0 && (atk == ArachneEntity.A_LEG_SLASH || atk == ArachneEntity.A_CHARGE)) {
                    float u = legSlash(atk, at);
                    fy = Mth.lerp(u, hy + 12F, 2F);
                    fz = Mth.lerp(u, -16F, -30F);
                    fx = sx * Mth.lerp(u, 10F, 15F);
                }
                ik(side + i, L2[i], hx, hy, hz, fx, fy, fz, sx);
            }
        }
    }

    private static float legSlash(int atk, float at) {
        if (atk == ArachneEntity.A_CHARGE) return at < 14 ? 0.15F : 0.7F;
        if (at < 8) return 0F;
        if (at < 11) return (at - 8) / 3F;
        if (at < 14) return 1F - (at - 11) / 3F;
        if (at < 17) return (at - 14) / 3F;
        return Math.max(0F, 1F - (at - 17) / 6F);
    }

    /** 二本の骨の IK（根もと → 上の節 → 下の節） */
    private void ik(String leg, float l2, float hx, float hy, float hz, float fx, float fy, float fz, float sx) {
        float dx = fx - hx, dy = fy - hy, dz = fz - hz;
        float dh = Mth.sqrt(dx * dx + dz * dz);
        float yaw = sx > 0 ? (float) Math.atan2(-dz, dx) : (float) Math.atan2(dz, -dx);
        float d = Math.min(Mth.sqrt(dh * dh + dy * dy), L1 + l2 - 0.05F);
        d = Math.max(d, Math.abs(L1 - l2) + 0.05F);
        float phi = (float) Math.atan2(-dy, dh);
        float a = (float) Math.acos(Mth.clamp((L1 * L1 + d * d - l2 * l2) / (2 * L1 * d), -1F, 1F));
        float bb = (float) Math.acos(Mth.clamp((L1 * L1 + l2 * l2 - d * d) / (2 * L1 * l2), -1F, 1F));
        rot("leg_" + leg, 0, yaw, 0);
        rot("leg_" + leg + "_up", 0, 0, sx * (a - phi));
        rot("leg_" + leg + "_lo", 0, 0, -sx * (Mth.PI - bb));
    }

    /** 第二形態: 二本脚（宙に浮いて、少し揺れる） */
    private void biped(float swing, float walk) {
        float c = Mth.cos(swing * 0.6662F);
        rot("thigh_l", -c * 0.6F * walk + 0.1F, 0, -0.04F);
        rot("thigh_r", c * 0.6F * walk - 0.05F, 0, 0.04F);
        rot("shin_l", Math.max(0F, Mth.sin(swing * 0.6662F)) * -0.6F * walk - 0.15F, 0, 0);
        rot("shin_r", Math.max(0F, -Mth.sin(swing * 0.6662F)) * -0.6F * walk - 0.05F, 0, 0);
    }

    /**
     * 表情は目だけ（口はない）: ときどき瞬きし、力を溜める時は少し細め、攻撃を受けた時・倒れる時は閉じる。
     * 目は縦に縮めて閉じる（まつ毛も一緒に下がる）。
     */
    private void face(ArachneEntity e, float t, Pose P, float tr, float hy, float hp) {
        float bt = (t + e.getId() * 37F) % 97F;
        float close = bt < 4F ? Mth.sin(bt / 4F * Mth.PI) : 0F;              // 瞬き
        close = Math.max(close, P.tremble * 0.35F);                            // 溜め: 細める
        if (e.hurtTime > 0) close = Math.max(close, e.hurtTime / 10F);        // 痛み
        if (e.deathTime > 0) close = Math.max(close, Mth.clamp((e.deathTime - 8F) / 10F, 0F, 1F));
        if (tr > 0 && tr < 1) close = Math.min(close, 0.1F);                   // 変身: 見開く
        float sy = 1F - 0.92F * close;
        float drop = (1F - sy) * EYE_TOP;
        for (String sd : new String[] {"l", "r"}) {
            scale("eye_" + sd, 1F, sy, 1F);
            pos("lash_" + sd, 0, -drop, 0);
        }
    }

    /** 目の上の縁から、閉じる所までの高さ（geo.py: 1.75 × 0.65） */
    private static final float EYE_TOP = 1.75F * 0.65F;

    /**
     * 背中の羽（3対6本・節は a, b, c と先の刃）。
     * 休みでは根もとから先へ波が伝わるようにゆらめき、呼吸で少し上下する。
     * タメでは後ろへ引き絞って刃を起こし、打ち込みで前へ開いて刃を振る。体のひねりには遅れて付いてくる。
     */
    private void wings(float t, int atk, float at, Pose P, float dY, float dY2, float br) {
        boolean flurry = atk == ArachneEntity.A_FLURRY_ULT && at >= 50 && at < ArachneEntity.FLURRY_END - 16;
        for (int i = 0; i < 6; i++) {
            float sx = (i % 2 == 0) ? -1F : 1F;
            int pr = i / 2;
            float[] r = WING_REST[pr];
            float fold = P.wingFold, str = P.strike;
            float yaw = r[0] - fold * 0.35F + str * 0.25F;
            float[] j = new float[4];
            for (int k = 0; k < 4; k++) {
                // 根もとから先へ伝わる波（先ほど大きく）
                j[k] = r[k + 1] + Mth.sin(t * 0.1F - k * 0.7F + i * 0.9F) * 0.05F * (1F + k * 0.6F);
            }
            j[0] += br * 0.03F + fold * 0.2F;
            j[2] += -fold * 0.35F + str * 0.35F;
            j[3] += -fold * 0.3F + str * 0.6F;
            if (fold < 0) {   // 広げる: 節を伸ばす
                j[1] -= fold * 0.25F;
                j[2] -= fold * 0.45F;
            }
            if (flurry) {
                float k = t * 2.2F + i * 1.7F;
                j[0] += Mth.sin(k) * 0.5F;
                j[2] += Mth.cos(k * 1.3F) * 0.7F;
                j[3] += Mth.sin(k * 1.7F) * 0.8F;
                yaw += Mth.sin(k * 0.7F) * 0.4F;
            }
            // 体のひねりに遅れる（左右で同じ向きへ流れる）
            float lag = -(pr == 0 ? dY : dY2) * 0.9F;
            rot("wing" + i, 0, sx * yaw + lag, 0);
            for (int k = 0; k < 4; k++) rot("wing" + i + WING_J[k], 0, 0, sx * j[k]);
        }
    }
}
