package luckytail.katanacraft.client.hydra;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.entity.hydra.HydraEntity;
import luckytail.katanacraft.entity.hydra.HydraHead;
import luckytail.katanacraft.entity.hydra.HydraRig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

/**
 * ヒュドラの GeckoLib モデル（geo/entity/hydra.geo.json。tools/hydra/geo.py が作る）。
 * 首の節・頭・尾の節は「自由な骨」で、HydraRig が計算した位置・向きへ毎フレーム動かす（サーバーの頭の当たり判定と同じ式）。
 */
public class HydraModel extends GeoModel<HydraEntity> {
    private static final ResourceLocation GEO = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "geo/entity/hydra.geo.json");
    private static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/hydra/hydra.png");
    private static final ResourceLocation ANIM = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "animations/entity/hydra.animation.json");
    /** geo.py の節の長さ（px） */
    private static final float SEG_LEN = 16F, TAIL_LEN = 26F;

    @Override
    public ResourceLocation getModelResource(HydraEntity e) {
        return GEO;
    }

    @Override
    public ResourceLocation getTextureResource(HydraEntity e) {
        return TEX;
    }

    @Override
    public ResourceLocation getAnimationResource(HydraEntity e) {
        return ANIM;
    }

    private CoreGeoBone bone(String n) {
        return getAnimationProcessor().getBone(n);
    }

    /** 自由な骨を、ローカル（ブロック）の位置・向きへ */
    private static void place(CoreGeoBone b, Vec3 pos, Vec3 dir) {
        if (b == null) return;
        b.setPosX((float) (-pos.x * 16));
        b.setPosY((float) (pos.y * 16));
        b.setPosZ((float) (pos.z * 16));
        float[] r = HydraRig.orient(dir);
        b.setRotX(r[0]);
        b.setRotY(r[1]);
        b.setRotZ(0);
    }

    private static void scale(CoreGeoBone b, float x, float y, float z) {
        if (b == null) return;
        b.setScaleX(x);
        b.setScaleY(y);
        b.setScaleZ(z);
    }

    @Override
    public void setCustomAnimations(HydraEntity e, long id, AnimationState<HydraEntity> state) {
        super.setCustomAnimations(e, id, state);
        float partial = state.getPartialTick();
        double time = e.level().getGameTime() + partial;
        Vec3 pos = e.getPosition(partial);
        float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
        float pitch = e.bodyPitch(partial);
        float death = e.deathTime > 0 ? Math.min(1F, (e.deathTime + partial) / 50F) : 0F;

        // ---- 首と頭
        for (int k = 0; k < HydraRig.SLOTS; k++) {
            HydraHead h = e.heads[k];
            HydraRig.Pose p = e.headPose(k, time, pos, yaw, pitch);
            if (death > 0 && p.head) {
                // 倒れた: 首を垂れて水へ
                Vec3 down = p.base.add(p.pos.subtract(p.base).multiply(0.8, 0.15, 0.8)).add(0, -1.5, -2);
                p.pos = p.pos.add(down.subtract(p.pos).scale(death));
                p.dir = HydraRig.norm(p.dir.add(new Vec3(0, -1, -0.4).subtract(p.dir).scale(death)));
                p.jaw = 0.5F * death;
            }
            Vec3[] pts = HydraRig.neckPoints(p.base, p.pos, p.dir);
            // 首を蛇のようにうねらせる（根もとと頭は動かさない）
            Vec3 span = p.pos.subtract(p.base);
            Vec3 side = HydraRig.norm(span.cross(new Vec3(0, 1, 0)));
            double wave = (h.mode == HydraHead.IDLE || h.mode == HydraHead.DRINK) ? 0.4 : h.mode == HydraHead.ROAR ? 0.7 : 0.15;
            for (int i = 1; i < HydraRig.SEGS; i++) {
                double env = Math.sin(Math.PI * i / HydraRig.SEGS);
                double w = Math.sin(time * 0.13 + i * 0.7 + k * 1.9) * wave * env;
                double wy = Math.sin(time * 0.09 + i * 0.5 + k * 0.7) * wave * 0.5 * env;
                // しなり（叩きつけの鞭・噛みつきのくねり・伏せ）
                pts[i] = pts[i].add(side.scale(w)).add(0, wy, 0).add(p.bend.scale(env));
            }
            for (int i = 0; i < HydraRig.SEGS; i++) {
                CoreGeoBone b = bone("neck_" + k + "_" + i);
                if (b == null) continue;
                boolean show = p.neck && i < p.segVisible;
                b.setHidden(!show);
                if (!show) continue;
                Vec3 a = pts[i], c = pts[i + 1];
                Vec3 d = c.subtract(a);
                place(b, a.add(c).scale(0.5), d);
                // 生えかけの首は先ほど細い
                float th = Mth.lerp((float) i / HydraRig.SEGS, 1F, p.grow > 0 ? p.grow : 1F);
                scale(b, th, th, (float) Math.max(0.15, d.length() * 16 * 1.3 / SEG_LEN));
            }
            CoreGeoBone hb = bone("head_" + k);
            if (hb != null) {
                hb.setHidden(!p.head);
                if (p.head) {
                    place(hb, p.pos, p.dir);
                    hb.setRotZ(p.roll);
                    scale(hb, p.grow, p.grow, p.grow);
                    CoreGeoBone jaw = bone("jaw_" + k);
                    if (jaw != null) jaw.setRotX(-p.jaw * 0.85F);
                }
            }
        }

        // ---- 胴（跳ねる時は傾く）
        // 動いている速さ（這う・泳ぐ）と、首が攻めているか
        double speed = Math.sqrt((e.getX() - e.xo) * (e.getX() - e.xo) + (e.getZ() - e.zo) * (e.getZ() - e.zo));
        boolean attacking = false;
        for (HydraHead h : e.heads) if (h.mode == HydraHead.SLAM || h.mode == HydraHead.BEAM || h.mode == HydraHead.BITE) attacking = true;
        boolean closeLand = e.action == HydraEntity.ACT_CLOSE;
        CoreGeoBone body = bone("body");
        if (body != null) {
            body.setRotX(pitch + (closeLand ? (float) Math.sin(time * 0.25) * 0.03F * (float) Math.min(1, speed * 12) : 0F));
            body.setRotZ((float) Math.sin(time * 0.04) * 0.04F + (closeLand ? (float) Math.sin(time * 0.125) * 0.06F * (float) Math.min(1, speed * 12) : 0F));
            // 息づかい
            float br = (float) Math.sin(time * 0.09);
            body.setScaleY(1F + 0.022F * br);
            body.setScaleX(1F + 0.012F * br);
        }
        // ---- ひれ（ゆっくり水を掻く。跳ねる時は大きく広げる）
        boolean leap = e.action == HydraEntity.ACT_LEAP;
        float s = (float) Math.sin(time * 0.07);
        float s2 = (float) Math.sin(time * 0.07 - 1.2);
        if (closeLand && speed > 0.02) {
            // 陸を這う: 前のひれで交互に地面を掻く
            float c = (float) Math.sin(time * 0.25);
            rot("fin_fr", 0, 0.6F * c, -0.05F + 0.25F * Math.max(0, c));
            rot("fin_fl", 0, 0.6F * c, 0.05F - 0.25F * Math.max(0, -c));
            rot("fin_br", 0, -0.35F * c, -0.05F);
            rot("fin_bl", 0, -0.35F * c, 0.05F);
        } else if (leap) {
            rot("fin_fr", 0, 0.1F, 0.35F);
            rot("fin_fl", 0, -0.1F, -0.35F);
            rot("fin_br", 0, -0.1F, 0.2F);
            rot("fin_bl", 0, 0.1F, -0.2F);
        } else {
            rot("fin_fr", 0, 0.28F * s, -0.12F + 0.18F * s);
            rot("fin_fl", 0, -0.28F * s, 0.12F - 0.18F * s);
            rot("fin_br", 0, -0.2F * s2, -0.1F + 0.1F * s2);
            rot("fin_bl", 0, 0.2F * s2, 0.1F - 0.1F * s2);
        }
        rot("fin_fr_p", 0, 0, 0.12F * s);
        rot("fin_fl_p", 0, 0, -0.12F * s);

        // ---- 尾（うねって水を打つ。胴の傾きについていく）
        Vec3 prev = rotX(new Vec3(0, 1.17, 7.6), pitch);
        double L = TAIL_LEN / 16.0;
        // 攻めている時は尾を激しく打つ
        double amp = leap ? 0.4 : attacking ? 1.6 : 1.0;
        if (e.action == HydraEntity.ACT_DOWN) amp = 0.15;
        double freq = attacking ? 0.16 : closeLand ? 0.06 : 0.08;
        // 尾の薙ぎ払い: 付け根から先へ、だんだん大きく曲げて体の前まで巻き込む
        boolean tailAtk = e.action == HydraEntity.ACT_TAIL;
        double swing = tailAtk ? HydraEntity.tailSwing(time - e.actionT0) : 180;
        if (tailAtk) amp = 0.25;
        for (int i = 0; i < HydraRig.TAIL; i++) {
            double sway = Math.sin(time * freq - i * 0.45) * (0.05 + i * 0.022) * amp;
            Vec3 d = HydraRig.norm(new Vec3(sway, -0.02 + Math.sin(time * 0.05 - i * 0.3) * 0.03, 1.0));
            if (tailAtk) {
                double t = Math.min(1, (i + 1) / (HydraRig.TAIL * 0.55));
                double ang = Math.toRadians(180 + (swing - 180) * t);
                // 正面からの角度 ang（正 = 右 = ローカル +x）
                d = HydraRig.norm(new Vec3(Math.sin(ang), d.y + (i > HydraRig.TAIL / 2 ? 0.08 : 0), -Math.cos(ang)));
            }
            d = rotX(d, pitch * (1 - i / (float) HydraRig.TAIL * 0.5));
            Vec3 next = prev.add(d.scale(L));
            CoreGeoBone b = bone("tail_" + i);
            if (b != null) place(b, prev.add(next).scale(0.5), prev.subtract(next));
            prev = next;
        }
    }

    private void rot(String n, float x, float y, float z) {
        CoreGeoBone b = bone(n);
        if (b == null) return;
        b.setRotX(x);
        b.setRotY(y);
        b.setRotZ(z);
    }

    private static Vec3 rotX(Vec3 v, double a) {
        // 胴の回転の中心（y=1.3）まわり
        double c = Math.cos(a), s = Math.sin(a);
        double y = v.y - 1.3;
        return new Vec3(v.x, y * c - v.z * s + 1.3, y * s + v.z * c);
    }
}
