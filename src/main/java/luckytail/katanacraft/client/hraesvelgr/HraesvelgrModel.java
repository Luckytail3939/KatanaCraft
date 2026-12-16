package luckytail.katanacraft.client.hraesvelgr;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.entity.hraesvelgr.HraesvelgrEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * フレースヴェルグ（角の生えた大鷲）の GeckoLib モデル（geo/entity/hraesvelgr.geo.json。tools/hraesvelgr/geo.py が作る）。
 * 動きは全部ここで手続きで作る（tools/hraesvelgr/pose.py と同じ値）。値は描画される空間（y 上・前が -Z）のラジアン。
 * 姿勢が変わる時（降りる・翼をたたむ等）は、前の姿勢からなめらかに移る。
 */
public class HraesvelgrModel extends GeoModel<HraesvelgrEntity> {
    private static final ResourceLocation GEO = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "geo/entity/hraesvelgr.geo.json");
    private static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/hraesvelgr/hraesvelgr.png");
    private static final ResourceLocation ANIM = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "animations/entity/hraesvelgr.animation.json");

    // 姿勢の値の並び（x,y,z の回転 × 骨）
    private static final String[] BONES = {"root", "neck", "head", "jaw", "wing_r", "fore_r", "hand_r", "wing_l", "fore_l", "hand_l",
            "tail", "thigh_r", "shin_r", "foot_r", "thigh_l", "shin_l", "foot_l"};
    private static final int ROOT = 0, NECK = 1, HEAD = 2, JAW = 3, WR = 4, FR = 5, HR = 6, WL = 7, FL = 8, HL = 9, TAIL = 10,
            THR = 11, SHR = 12, FTR = 13, THL = 14, SHL = 15, FTL = 16;
    private static final int N = BONES.length * 3;
    /** 追加の値: 翼のたたみ具合（付け根を上へずらす）、指の握り、体の沈み（px） */
    private static final int FOLD = N, TOE = N + 1, ROOTY = N + 2, SIZE = N + 3;

    private static final class Smooth {
        final float[] v = new float[SIZE];
        float lastT = -1;
        boolean init;
    }

    private final Map<HraesvelgrEntity, Smooth> smooth = new WeakHashMap<>();

    @Override
    public ResourceLocation getModelResource(HraesvelgrEntity e) {
        return GEO;
    }

    @Override
    public ResourceLocation getTextureResource(HraesvelgrEntity e) {
        return TEX;
    }

    @Override
    public ResourceLocation getAnimationResource(HraesvelgrEntity e) {
        return ANIM;
    }

    private static void r(float[] p, int b, float x, float y, float z) {
        p[b * 3] = x;
        p[b * 3 + 1] = y;
        p[b * 3 + 2] = z;
    }

    // ---------------------------------------------------------------- 姿勢（pose.py と同じ）

    private static void fold(float[] p) {
        r(p, WR, Mth.HALF_PI, -Mth.HALF_PI + 0.1F, 0.12F);
        r(p, FR, 0, -2.9F, 0);
        r(p, HR, 0, 2.75F, 0);
        r(p, WL, Mth.HALF_PI, Mth.HALF_PI - 0.1F, -0.12F);
        r(p, FL, 0, 2.9F, 0);
        r(p, HL, 0, -2.75F, 0);
        p[FOLD] = 1F;
    }

    private static void perch(float[] p, float t) {
        fold(p);
        r(p, NECK, 0.15F, 0, 0);
        // 時々あたりを見回し、首をかしげる
        float look = Mth.sin(t * 0.031F) * 0.55F * Mth.clamp(Mth.sin(t * 0.011F) * 3F, -1F, 1F);
        float tilt = Mth.sin(t * 0.023F) * 0.3F * Mth.clamp(Mth.sin(t * 0.017F + 1F) * 3F, 0F, 1F);
        r(p, HEAD, -0.1F + Mth.sin(t * 0.07F) * 0.04F, look, tilt);
        // 尾を振る
        r(p, TAIL, -0.35F, Mth.sin(t * 0.05F) * 0.12F, 0);
        // 毛づくろい: 首を後ろへ回して、翼の羽をくちばしで整える
        float cyc = (t % 420F + 420F) % 420F;
        if (cyc < 80F) {
            float env = Mth.sin(cyc / 80F * Mth.PI);
            p[NECK * 3] = Mth.lerp(env, 0.15F, 0.45F);
            p[NECK * 3 + 1] = 1.9F * env;
            p[HEAD * 3] = Mth.lerp(env, -0.1F, 0.7F);
            p[HEAD * 3 + 1] = 0.9F * env;
            p[JAW * 3] = -0.25F * env * Math.max(0F, Mth.sin(t * 0.9F));
            // 翼を少し浮かせる
            p[WR * 3 + 2] += 0.25F * env;
        }
        // 翼をゆすってたたみ直す
        float shuf = (t + 170F) % 300F;
        if (shuf < 16F) {
            float b = Mth.sin(shuf / 16F * Mth.PI);
            p[WR * 3 + 2] += 0.3F * b;
            p[WL * 3 + 2] -= 0.3F * b;
        }
        // 鳴く
        float scr = (t + 60F) % 260F;
        if (scr < 18F) {
            float b = Mth.sin(scr / 18F * Mth.PI);
            p[JAW * 3] = -0.6F * b;
            p[HEAD * 3] -= 0.35F * b;
            p[NECK * 3] -= 0.2F * b;
        }
    }

    private static void fly(float[] p, float ph, float amp) {
        float f = Mth.sin(ph);
        r(p, WR, 0, Mth.cos(ph) * amp * 0.2F, -0.08F + f * amp);
        r(p, WL, 0, -Mth.cos(ph) * amp * 0.2F, 0.08F - f * amp);
        float fo = Mth.sin(ph - 0.7F) * amp * 0.45F, ha = Mth.sin(ph - 1.3F) * amp * 0.55F;
        r(p, FR, 0, 0, fo);
        r(p, FL, 0, 0, -fo);
        r(p, HR, 0, 0, ha);
        r(p, HL, 0, 0, -ha);
        r(p, THR, -1.25F, 0, 0);
        r(p, THL, -1.25F, 0, 0);
        r(p, SHR, -0.5F, 0, 0);
        r(p, SHL, -0.5F, 0, 0);
        r(p, FTR, -0.9F, 0, 0);
        r(p, FTL, -0.9F, 0, 0);
        r(p, NECK, -0.3F, 0, 0);
        r(p, HEAD, 0.15F, 0, 0);
        r(p, TAIL, Mth.sin(ph + 0.5F) * amp * 0.08F, 0, 0);
    }

    private static void breath(float[] p, float ph, float t) {
        fly(p, ph, 0.75F);
        p[ROOT * 3] += 0.4F;
        r(p, NECK, -0.85F, 0, 0);
        r(p, HEAD, -0.15F + Mth.sin(t * 0.9F) * 0.03F, 0, 0);
        r(p, JAW, -0.55F, 0, 0);
        r(p, THR, 0.2F, 0, 0);
        r(p, THL, 0.2F, 0, 0);
        r(p, SHR, 0.1F, 0, 0);
        r(p, SHL, 0.1F, 0, 0);
        r(p, FTR, 0.3F, 0, 0);
        r(p, FTL, 0.3F, 0, 0);
    }

    private static void dive(float[] p) {
        p[ROOT * 3] -= 0.35F;
        r(p, WR, 0, -0.75F, 0.25F);
        r(p, WL, 0, 0.75F, -0.25F);
        r(p, FR, 0, 0.55F, 0);
        r(p, FL, 0, -0.55F, 0);
        r(p, HR, 0, 0.5F, 0);
        r(p, HL, 0, -0.5F, 0);
        r(p, THR, 1.25F, 0, 0);
        r(p, THL, 1.25F, 0, 0);
        r(p, SHR, 0.2F, 0, 0);
        r(p, SHL, 0.2F, 0, 0);
        r(p, FTR, 0.5F, 0, 0);
        r(p, FTL, 0.5F, 0, 0);
        r(p, NECK, -0.2F, 0, 0);
        p[TOE] = 0.6F;   // 爪を開く
    }

    private static void drink(float[] p, float t) {
        perch(p, t);
        p[ROOT * 3] -= 0.3F;
        // 顔を湖につけて、すくっては飲む
        float sip = Mth.sin(t * 0.29F);
        r(p, NECK, -1.15F + Math.max(0F, sip) * 0.12F, 0, 0);
        r(p, HEAD, -0.55F + sip * 0.08F, 0, 0);
        r(p, JAW, -0.15F - Math.max(0F, -sip) * 0.2F, 0, 0);
        r(p, TAIL, 0.1F, 0, 0);
    }

    /** 墜落して倒れている: 体を横に傾けて地面に伏せ、翼を投げ出し、くちばしを開けて喘ぐ */
    private static void downed(float[] p, float t) {
        float pant = Mth.sin(t * 0.35F);
        r(p, ROOT, -0.1F, 0, 0.1F);
        p[ROOTY] = -10F + pant * 0.3F;
        // 翼を地面へ投げ出す
        r(p, WR, 0, 0.25F, -0.3F);
        r(p, FR, 0, 0.1F, -0.1F);
        r(p, HR, 0, -0.15F, 0.06F);
        r(p, WL, 0, -0.25F, 0.14F);
        r(p, FL, 0, -0.1F, 0.1F);
        r(p, HL, 0, 0.15F, -0.06F);
        r(p, NECK, -0.95F, 0.3F, 0);
        r(p, HEAD, -0.3F + pant * 0.05F, 0.2F, 0.25F);
        r(p, JAW, -0.25F - Math.max(0F, pant) * 0.12F, 0, 0);
        r(p, THR, 0.9F, 0, 0);
        r(p, THL, 0.9F, 0, 0);
        r(p, SHR, -1.4F, 0, 0);
        r(p, SHL, -1.4F, 0, 0);
        r(p, FTR, 0.5F, 0, 0);
        r(p, FTL, 0.5F, 0, 0);
        r(p, TAIL, 0.25F, 0.3F, 0);
        p[TOE] = -0.6F;
    }

    /** 墜落中: もがくように羽ばたく */
    private static void falling(float[] p, float t) {
        fly(p, t * 0.75F, 0.95F);
        p[ROOT * 3] = 0.35F + Mth.sin(t * 0.23F) * 0.25F;
        p[ROOT * 3 + 2] = Mth.sin(t * 0.31F) * 0.45F;
        r(p, NECK, 0.2F, 0, 0);
        r(p, HEAD, 0.3F, Mth.sin(t * 0.4F) * 0.4F, 0);
        r(p, JAW, -0.4F, 0, 0);
        r(p, THR, 0.6F, 0, 0);
        r(p, THL, 0.3F, 0, 0);
        p[TOE] = 0.6F;
    }

    private static void carry(float[] p, float ph) {
        fly(p, ph, 0.75F);
        r(p, THR, 0.05F, 0, 0);
        r(p, THL, 0.05F, 0, 0);
        r(p, SHR, 0, 0, 0);
        r(p, SHL, 0, 0, 0);
        r(p, FTR, 0, 0, 0);
        r(p, FTL, 0, 0, 0);
        p[TOE] = -0.7F;  // 縄を握る
    }

    @Override
    public void setCustomAnimations(HraesvelgrEntity e, long id, AnimationState<HraesvelgrEntity> state) {
        super.setCustomAnimations(e, id, state);
        float partial = state.getPartialTick();
        float t = e.tickCount + partial;
        int st = e.state(), act = e.action();
        float[] p = new float[SIZE];

        float pitch = Mth.lerp(partial, e.xRotO, e.getXRot()) * Mth.DEG_TO_RAD;
        boolean ground = e.onGround() && !e.isVehicle();
        float phase = t * 0.32F + e.getId() * 1.7F;
        if (st == HraesvelgrEntity.DOWNED) {
            if (e.onGround()) downed(p, t);
            else falling(p, t);
        } else if (ground) {
            if (act == HraesvelgrEntity.ACT_DRINK) drink(p, t);
            else perch(p, t + e.getId() * 53F);
        } else {
            p[ROOT * 3] = -pitch;
            if (act == HraesvelgrEntity.ACT_BREATH) {
                breath(p, t * 0.55F + e.getId(), t);
            } else if (act == HraesvelgrEntity.ACT_DIVE) {
                dive(p);
                p[JAW * 3] = -0.55F;   // 急降下しながら鳴く
            } else if (e.isVehicle()) {
                carry(p, t * 0.4F + e.getId());
            } else if (st == HraesvelgrEntity.ATTACK) {
                fly(p, t * 0.42F + e.getId(), 0.65F);
            } else {
                // ゆっくり羽ばたいたり、滑空したり（湖へ向かう鳥は休まず羽ばたく）
                float glide = st == HraesvelgrEntity.TO_LAKE ? 0.3F : Mth.clamp(Mth.sin(t * 0.015F + e.getId()) * 2.5F, 0F, 1F);
                fly(p, phase, 0.6F * (1F - glide) + 0.06F);
                // 見張り: 首を振ってあたりを見回す
                if (st == HraesvelgrEntity.FLY) {
                    p[HEAD * 3 + 1] = Mth.sin(t * 0.045F + e.getId()) * 0.6F;
                    p[NECK * 3 + 2] = Mth.sin(t * 0.045F + e.getId()) * 0.15F;
                }
            }
            // 曲がる時に体を傾ける
            float turn = Mth.wrapDegrees(e.yBodyRot - e.yBodyRotO);
            p[ROOT * 3 + 2] = Mth.clamp(turn * 0.06F, -0.5F, 0.5F);
        }

        // 前の姿勢からなめらかに
        Smooth s = smooth.computeIfAbsent(e, k -> new Smooth());
        float dt = s.lastT < 0 ? 1F : Mth.clamp(t - s.lastT, 0F, 2F);
        s.lastT = t;
        float k = s.init ? 1F - (float) Math.exp(-dt * 0.55F) : 1F;
        s.init = true;
        for (int i = 0; i < SIZE; i++) {
            // 羽ばたき（速く変わる値）は、飛んでいる間はそのまま使う
            boolean fast = !ground && st != HraesvelgrEntity.DOWNED && i >= WR * 3 && i < TAIL * 3 && p[FOLD] == 0F && s.v[FOLD] < 0.05F;
            s.v[i] = fast ? p[i] : s.v[i] + (p[i] - s.v[i]) * k;
        }
        float[] v = s.v;

        for (int b = 0; b < BONES.length; b++) {
            CoreGeoBone bone = getAnimationProcessor().getBone(BONES[b]);
            if (bone == null) continue;
            bone.setRotX(v[b * 3]);
            bone.setRotY(v[b * 3 + 1]);
            bone.setRotZ(v[b * 3 + 2]);
        }
        CoreGeoBone rootBone = getAnimationProcessor().getBone("root");
        if (rootBone != null) rootBone.setPosY(v[ROOTY]);
        // たたんだ翼は付け根を背の上へ
        for (String w : new String[] {"wing_r", "wing_l"}) {
            CoreGeoBone bone = getAnimationProcessor().getBone(w);
            if (bone != null) {
                bone.setPosY(6F * v[FOLD]);
                bone.setPosZ(2F * v[FOLD]);
            }
        }
        for (String sd : new String[] {"r", "l"}) {
            for (int i = 0; i < 3; i++) {
                CoreGeoBone toe = getAnimationProcessor().getBone("toe_" + sd + i);
                if (toe != null) toe.setRotX(v[TOE]);
            }
            CoreGeoBone back = getAnimationProcessor().getBone("toe_" + sd + "b");
            if (back != null) back.setRotX(-v[TOE] * 0.7F);
        }
    }
}
