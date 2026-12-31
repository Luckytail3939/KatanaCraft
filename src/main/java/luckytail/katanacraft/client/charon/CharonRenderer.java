package luckytail.katanacraft.client.charon;

import com.mojang.blaze3d.vertex.PoseStack;
import luckytail.katanacraft.entity.charon.CharonEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/** カロン（GeckoLib）。目・角灯・死者の手・光る刃は charon_glowmask.png で光る。怨霊のビームもここで描く */
public class CharonRenderer extends GeoEntityRenderer<CharonEntity> {
    public static final float SCALE = 1.0F;
    /** 潜る深さ（ブロック） */
    public static final float SINK_BLOCKS = 3.8F;

    public CharonRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new CharonGeoModel());
        withScale(SCALE);
        this.shadowRadius = 1.4F;
        addRenderLayer(new AutoGlowingGeoLayer<>(this) {
            @Override
            public void render(PoseStack ps, CharonEntity e, software.bernie.geckolib.cache.object.BakedGeoModel model, RenderType rt,
                               MultiBufferSource buf, com.mojang.blaze3d.vertex.VertexConsumer vc, float partial, int light, int overlay) {
                if (deathFade(e, partial) < 0.5F || ghost > 0F) return;
                super.render(ps, e, model, rt, buf, vc, partial, light, overlay);
            }
        });
    }

    /** 残像を描いている間の濃さ（0 = ふつうに描く） */
    private float ghost = 0F;
    /** 目印の骨の位置を取る（ふつうに描く時だけ） */
    private boolean tracking = false;
    private final org.joml.Matrix4f invOrigin = new org.joml.Matrix4f();
    private Vec3 originPos = Vec3.ZERO;
    /** 大鎌の刃を置く行列（オールの水かきの骨 → 体の原点）。この描画で拾えた時だけ有効 */
    private final org.joml.Matrix4f scytheMat = new org.joml.Matrix4f();
    private final org.joml.Vector3f scytheTip = new org.joml.Vector3f();
    private boolean scytheOk = false;

    private void body(CharonEntity e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light, float sink) {
        ps.pushPose();
        ps.translate(0, -sink * SINK_BLOCKS, 0);
        // 壁・天井・骨に足をつけている間は、足もとを中心に体ごと傾ける
        Pose wp = pose(e, partial);
        if (wp != null) {
            ps.translate(wp.off.x, wp.off.y, wp.off.z);
            ps.mulPose(wp.q);
        }
        if (sink < 0.98F) super.render(e, yaw, partial, ps, buf, light);
        ps.popPose();
    }

    @Override
    public void render(CharonEntity e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
        this.shadowRadius = e.onBoat() ? 2.2F : 1.0F;
        float sink = e.sink(partial);
        float time = e.level().getGameTime() + partial;
        Vec3 here = e.getPosition(partial);
        // 突っこむ時の残像（少し前の位置に、青白く透けた体）
        float speed = 0;
        Vec3 ago1 = CharonTrails.posAgo(e, time, 1F);
        if (ago1 != null) speed = (float) here.distanceTo(ago1);
        int act = e.action();
        boolean dash = act == CharonEntity.A_WALL || act == CharonEntity.A_OAR || act == CharonEntity.A_COMBO || act == CharonEntity.A_STAB;
        float gk = dash ? Mth.clamp((speed - 0.55F) / 0.5F, 0, 1) : 0;
        if (gk > 0.01F && e.deathTime <= 0) {
            for (int i = 3; i >= 1; i--) {
                Vec3 g = CharonTrails.posAgo(e, time, i * 1.3F);
                if (g == null) continue;
                ghost = gk * (0.42F - i * 0.1F);
                ps.pushPose();
                ps.translate(g.x - here.x, g.y - here.y, g.z - here.z);
                body(e, yaw, partial, ps, buf, light, sink);
                ps.popPose();
            }
            ghost = 0F;
        }
        // 本体（刃・尾の先の目印も拾う）
        invOrigin.set(ps.last().pose()).invert();
        originPos = here;
        tracking = true;
        scytheOk = false;
        body(e, yaw, partial, ps, buf, light, sink);
        tracking = false;
        // 第二形態: 逆さに持ったオールの水かきから、霊気の大鎌の刃
        if (scytheOk && CharonGeoModel.form2(e, partial) && !e.oarOut() && sink < 0.98F) {
            float grow = act == CharonEntity.A_TRANSFORM ? k(e.actionTime(partial), 28, 44) : 1F;
            CharonScythe.draw(ps, buf, scytheMat, scytheTip, time, deathFade(e, partial), grow);
        }
        CharonTrails.record(e, here, time);
        // 刃と尾の先が通った跡
        if (e.deathTime <= 0) CharonTrails.draw(e, ps, buf, here, time);
        // 怨霊のビーム（溜めの間は、集まった怨霊の玉）
        if (e.action() == CharonEntity.A_BEAM) {
            float at = e.actionTime(partial);
            Vec3 org = e.getPosition(partial);
            Vec3 o = e.beamOrigin(partial);

            if (at < CharonEntity.BEAM_CHARGE) {
                float k = Mth.clamp(at / CharonEntity.BEAM_CHARGE, 0, 1);
                Vec3 a = o.subtract(org);
                var vc = buf.getBuffer(RenderType.energySwirl(CharonFx.BEAM, 0, -time * 0.1F % 1F));
                for (int i = 0; i < 3; i++) {
                    Vec3 d = new Vec3(Math.cos(time * 0.3 + i * 2.1), Math.sin(time * 0.5 + i), Math.sin(time * 0.3 + i * 2.1)).scale(0.6 * k);
                    CharonFx.ribbon(ps, vc, a.subtract(d), a.add(d), 0.9F * k, 0.4F, 0.4F, 1F, 1F);
                }
            } else if (e.beamFiring(partial)) {
                float fire = at - CharonEntity.BEAM_CHARGE;
                float w = Mth.clamp(Math.min(fire / 4F, (CharonEntity.BEAM_FIRE - fire) / 6F), 0, 1);
                CharonFx.beam(e, ps, buf, org, o, e.beamDir(), 48, w * (1F + 0.08F * Mth.sin(time * 1.3F)), time);
            }
        }
    }

    /** 張りつきの姿勢: 足もとへずらす量（ブロック）と、体の傾き */
    public record Pose(Vec3 off, org.joml.Quaternionf q) {
    }

    private static float ease(float x) {
        x = Mth.clamp(x, 0F, 1F);
        return x * x * (3 - 2 * x);
    }

    private static float k(float t, float a, float b) {
        return ease((t - a) / (b - a));
    }

    /** 張りついている度合い（0 = 立っている, 1 = 足を面につけている） */
    public static float wallWeight(CharonEntity e, float partial) {
        int a = e.action();
        if (a != CharonEntity.A_WALL && a != CharonEntity.A_WSTAB && a != CharonEntity.A_OAR) return 0F;
        float at = e.actionTime(partial);
        float in = k(at, CharonEntity.WALL_CROUCH + 2, CharonEntity.WALL_CROUCH + CharonEntity.WALL_FLY);
        float out;
        if (a == CharonEntity.A_WALL) {
            int ce = CharonEntity.WALL_CROUCH + CharonEntity.WALL_FLY + CharonEntity.WALL_CLING;
            out = k(at, ce, ce + 5);
        } else if (a == CharonEntity.A_WSTAB) out = k(at, CharonEntity.WSTAB_END, CharonEntity.WSTAB_END + 8);
        else out = k(at, CharonEntity.OAR_DASH, CharonEntity.OAR_DASH + 5);
        return in * (1 - out);
    }

    /** 張りつきの姿勢。立っている時は null */
    @javax.annotation.Nullable
    public static Pose pose(CharonEntity e, float partial) {
        float w = wallWeight(e, partial);
        if (w <= 0.001F) return null;
        Vec3 foot = e.footPoint(), n = e.footNormal();
        if (n.lengthSqr() < 0.5) return null;
        var tg = e.syncedTarget();
        Vec3 tc = tg != null ? tg.getPosition(partial).add(0, tg.getBbHeight() * 0.5, 0) : foot.add(n.scale(4));
        Vec3 to = tc.subtract(foot);
        to = to.lengthSqr() < 1e-4 ? n : to.normalize();
        // 体の上は、面の外向きから少し相手のほうへ。顔は相手を向く
        Vec3 up = n.add(to.scale(0.6)).normalize();
        Vec3 f = to.subtract(up.scale(to.dot(up)));
        if (f.lengthSqr() < 1e-4) f = Math.abs(up.y) < 0.9 ? new Vec3(0, -1, 0).subtract(up.scale(-up.y)) : new Vec3(1, 0, 0);
        f = f.normalize();
        Vec3 right = up.cross(f);
        float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot) * Mth.DEG_TO_RAD;
        Vec3 f0 = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw)), up0 = new Vec3(0, 1, 0), r0 = up0.cross(f0);
        org.joml.Matrix3f m0 = new org.joml.Matrix3f().setColumn(0, (float) r0.x, (float) r0.y, (float) r0.z)
                .setColumn(1, 0, 1, 0).setColumn(2, (float) f0.x, (float) f0.y, (float) f0.z);
        org.joml.Matrix3f m1 = new org.joml.Matrix3f().setColumn(0, (float) right.x, (float) right.y, (float) right.z)
                .setColumn(1, (float) up.x, (float) up.y, (float) up.z).setColumn(2, (float) f.x, (float) f.y, (float) f.z);
        org.joml.Quaternionf q = new org.joml.Quaternionf().setFromNormalized(m1.mul(m0.transpose()));
        q = new org.joml.Quaternionf().slerp(q, w);
        Vec3 off = foot.subtract(e.getPosition(partial)).scale(w);
        return new Pose(off, q);
    }

    @Override
    public void renderRecursively(PoseStack ps, CharonEntity e, software.bernie.geckolib.cache.object.GeoBone bone, RenderType rt, MultiBufferSource buf,
                                  com.mojang.blaze3d.vertex.VertexConsumer vc, boolean reRender, float partial, int light, int overlay,
                                  float r, float g, float b, float a) {
        if (tracking) {
            String n = bone.getName();
            if (n.equals("oar_mid") || n.equals("oar_tip") || n.equals("tail11") || n.equals("tail_tip")) {
                ps.pushPose();
                software.bernie.geckolib.util.RenderUtils.prepMatrixForBone(ps, bone);
                org.joml.Vector4f v = new org.joml.Vector4f(bone.getPivotX() / 16F, bone.getPivotY() / 16F, bone.getPivotZ() / 16F, 1F);
                ps.last().pose().transform(v);
                invOrigin.transform(v);
                ps.popPose();
                Vec3 w = originPos.add(v.x, v.y, v.z);
                CharonTrails.State s = CharonTrails.of(e);
                if (n.equals("oar_tip")) {
                    ps.pushPose();
                    software.bernie.geckolib.util.RenderUtils.prepMatrixForBone(ps, bone);
                    scytheMat.set(invOrigin).mul(ps.last().pose());
                    ps.popPose();
                    scytheTip.set(bone.getPivotX(), bone.getPivotY(), bone.getPivotZ());
                    scytheOk = true;
                }
                switch (n) {
                    case "oar_mid" -> s.oarMid = w;
                    case "oar_tip" -> s.oarTip = w;
                    case "tail11" -> s.tailMid = w;
                    default -> s.tailTip = w;
                }
            }
        }
        super.renderRecursively(ps, e, bone, rt, buf, vc, reRender, partial, light, overlay, r, g, b, a);
    }

    @Override
    protected float getDeathMaxRotation(CharonEntity e) {
        return 0F;
    }

    /** 倒れた後、灰になって薄れる（0..1） */
    static float deathFade(CharonEntity e, float partial) {
        if (e.deathTime <= 0) return 1F;
        return Mth.clamp(1F - (e.deathTime + partial - 10F) / (CharonEntity.DEATH_TICKS - 12F), 0F, 1F);
    }

    @Override
    public software.bernie.geckolib.core.object.Color getRenderColor(CharonEntity e, float partial, int light) {
        if (ghost > 0F) return software.bernie.geckolib.core.object.Color.ofRGBA(0.5F, 0.75F, 1F, ghost);
        float a = deathFade(e, partial);
        return a >= 1F ? super.getRenderColor(e, partial, light) : software.bernie.geckolib.core.object.Color.ofRGBA(1F, 1F, 1F, a);
    }

    @Override
    public RenderType getRenderType(CharonEntity e, ResourceLocation tex, @javax.annotation.Nullable MultiBufferSource buf, float partial) {
        return RenderType.entityTranslucent(tex);
    }

    @Override
    public int getPackedOverlay(CharonEntity e, float u, float partial) {
        if (e.deathTime > 0) return net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY;
        return super.getPackedOverlay(e, u, partial);
    }

    @Override
    public boolean shouldShowName(CharonEntity e) {
        return false;
    }
}
