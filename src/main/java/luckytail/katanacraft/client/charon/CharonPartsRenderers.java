package luckytail.katanacraft.client.charon;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.entity.charon.CharonGiantBone;
import luckytail.katanacraft.entity.charon.CharonOar;
import luckytail.katanacraft.entity.charon.CharonPalm;
import luckytail.katanacraft.entity.charon.CharonPrison;
import luckytail.katanacraft.entity.charon.CharonSkull;
import luckytail.katanacraft.entity.charon.CharonSpike;
import luckytail.katanacraft.entity.charon.CharonTurret;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/** カロンの呼ぶもの（髑髏・骨のトゲ・大髑髏の砲台・水牢）の見た目 */
public final class CharonPartsRenderers {
    private CharonPartsRenderers() {}

    static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/charon/charon.png");

    private static ResourceLocation geo(String n) {
        return ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "geo/entity/" + n + ".geo.json");
    }

    /** GeckoLib は生きもの以外の向き（yRot）を回さないので、描く前に自分で回す */
    static void faceYaw(PoseStack ps, net.minecraft.world.entity.Entity e, float partial) {
        ps.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, e.yRotO, e.getYRot())));
    }

    /** 同じテクスチャ・空の動きファイルを使う、小さなモデルのひな形 */
    abstract static class Simple<T extends software.bernie.geckolib.core.animatable.GeoAnimatable> extends GeoModel<T> {
        private final ResourceLocation g;

        Simple(String name) {
            g = geo(name);
        }

        @Override
        public ResourceLocation getModelResource(T a) {
            return g;
        }

        @Override
        public ResourceLocation getTextureResource(T a) {
            return TEX;
        }

        @Override
        public ResourceLocation getAnimationResource(T a) {
            return CharonGeoModel.ANIM;
        }

        CoreGeoBone bone(String n) {
            return getAnimationProcessor().getBone(n);
        }
    }

    // ================================================================== 追尾する髑髏

    public static class Skull extends GeoEntityRenderer<CharonSkull> {
        public Skull(EntityRendererProvider.Context ctx) {
            super(ctx, new Simple<CharonSkull>("charon_skull") {
                @Override
                public void setCustomAnimations(CharonSkull e, long id, AnimationState<CharonSkull> st) {
                    float t = e.tickCount + st.getPartialTick();
                    CoreGeoBone s = bone("skull"), j = bone("jaw");
                    if (s != null) s.setRotX(-e.getXRot() * Mth.DEG_TO_RAD);
                    // カタカタと歯を鳴らす
                    if (j != null) j.setRotX(0.25F + 0.25F * Mth.sin(t * 1.1F));
                }
            });
            withScale(1.4F);
            addRenderLayer(new AutoGlowingGeoLayer<>(this));
        }

        @Override
        public void render(CharonSkull e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
            ps.pushPose();
            faceYaw(ps, e, partial);
            super.render(e, yaw, partial, ps, buf, light);
            ps.popPose();
        }

        @Override
        public RenderType getRenderType(CharonSkull e, ResourceLocation tex, @javax.annotation.Nullable MultiBufferSource buf, float partial) {
            return RenderType.entityTranslucent(tex);
        }
    }

    // ================================================================== 骨のトゲ / 尾の切っ先

    public static class Spike extends GeoEntityRenderer<CharonSpike> {
        public Spike(EntityRendererProvider.Context ctx) {
            super(ctx, new Simple<CharonSpike>("charon_bone") {
                @Override
                public void setCustomAnimations(CharonSpike e, long id, AnimationState<CharonSpike> st) {
                    boolean tail = e.variant() == CharonSpike.TAIL;
                    CoreGeoBone bo = bone("bones"), sp = bone("spike");
                    if (bo != null) bo.setHidden(tail);
                    if (sp != null) sp.setHidden(!tail);
                    float rise = e.rise(st.getPartialTick());
                    // 尾の切っ先は 5m ほど（モデルは 2.8m なので縦に伸ばす）
                    float sy = tail ? 1.8F : 1F;
                    if (sp != null) {
                        sp.setScaleY(sy);
                        sp.setScaleX(tail ? 1.25F : 1F);
                        sp.setScaleZ(tail ? 1.25F : 1F);
                    }
                    CoreGeoBone r = bone("root");
                    if (r != null) r.setPosY(-(1 - rise) * 44F * sy);
                }
            });
            withScale(1.0F);
            addRenderLayer(new AutoGlowingGeoLayer<>(this));
        }

        @Override
        public void render(CharonSpike e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
            float w = e.warn(partial);
            float time = e.tickCount + partial;
            CharonFx.ring(ps, buf, e.variant() == CharonSpike.TAIL ? 1.5F : 1.1F, w * 0.9F, time * 0.05F + e.getId());
            if (e.rise(partial) > 0) {
                ps.pushPose();
                faceYaw(ps, e, partial);
                super.render(e, yaw, partial, ps, buf, light);
                ps.popPose();
            }
        }
    }

    // ================================================================== 大髑髏の砲台

    public static class Turret extends GeoEntityRenderer<CharonTurret> {
        public Turret(EntityRendererProvider.Context ctx) {
            super(ctx, new Simple<CharonTurret>("charon_bigskull") {
                @Override
                public void setCustomAnimations(CharonTurret e, long id, AnimationState<CharonTurret> st) {
                    float p = st.getPartialTick();
                    CoreGeoBone s = bone("bigskull"), j = bone("bjaw");
                    if (s != null) s.setRotX(Mth.clamp(-e.aimPitch() * Mth.DEG_TO_RAD, -0.6F, 0.6F));
                    float c = e.cycle(p);
                    // 撃つ時に口を開ける
                    float open = c >= CharonTurret.CHARGE - 6 && c < CharonTurret.CHARGE + CharonTurret.FIRE + 4 ? 0.45F : 0.08F;
                    if (j != null) j.setRotX(open);
                }
            });
            withScale(1.0F);
            this.shadowRadius = 1.4F;
            addRenderLayer(new AutoGlowingGeoLayer<>(this));
        }

        @Override
        public void render(CharonTurret e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
            float up = e.up(partial);
            ps.pushPose();
            ps.translate(0, -(1 - up) * 3.5F, 0);
            super.render(e, yaw, partial, ps, buf, light);
            ps.popPose();
            float time = e.level().getGameTime() + partial;
            float c = e.cycle(partial);
            Vec3 org = e.getPosition(partial);
            if (e.firing(partial)) {
                float f = c - CharonTurret.CHARGE;
                float w = Mth.clamp(Math.min(f / 2F, (CharonTurret.FIRE - f) / 4F), 0, 1);
                CharonFx.beam(e, ps, buf, org, e.eye(partial), e.beamDir(), 40, 0.8F * w, time);
            }
        }

        @Override
        protected float getDeathMaxRotation(CharonTurret e) {
            return 0F;
        }
    }

    // ================================================================== 水牢

    public static class Prison extends EntityRenderer<CharonPrison> {
        public Prison(EntityRendererProvider.Context ctx) {
            super(ctx);
        }

        @Override
        public void render(CharonPrison e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
            int s = e.state();
            float st = e.stateTime(partial);
            float time = e.tickCount + partial;
            if (s == 0) {
                // 足もとに渦: だんだん小さく、濃くなる
                float k = Mth.clamp(st / CharonPrison.FORM, 0, 1);
                CharonFx.ring(ps, buf, 2.0F - 0.6F * k, 0.4F + 0.6F * k, -time * (0.1F + 0.3F * k));
                return;
            }
            float grow = s == 1 ? Mth.clamp(st / 5F, 0, 1) : 1F + st / 10F;
            float alpha = s == 1 ? 0.75F : Math.max(0, 0.75F * (1 - st / 10F));
            if (alpha <= 0) return;
            float hw = 1.1F * Math.min(1.2F, grow), h = 2.8F * Math.min(1F, grow);
            VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(CharonFx.WATER));
            ps.pushPose();
            ps.mulPose(Axis.YP.rotation(time * 0.02F));
            Matrix4f m = ps.last().pose();
            Matrix3f n = ps.last().normal();
            float v0 = time * 0.02F;
            float[][] c = {{-hw, -hw}, {hw, -hw}, {hw, hw}, {-hw, hw}};
            for (int i = 0; i < 4; i++) {
                float[] a = c[i], b = c[(i + 1) % 4];
                q(vc, m, n, a[0], 0, a[1], 0, v0 + 1, alpha);
                q(vc, m, n, b[0], 0, b[1], 1, v0 + 1, alpha);
                q(vc, m, n, b[0], h, b[1], 1, v0, alpha);
                q(vc, m, n, a[0], h, a[1], 0, v0, alpha);
                // 内側からも見えるように裏面も
                q(vc, m, n, a[0], h, a[1], 0, v0, alpha);
                q(vc, m, n, b[0], h, b[1], 1, v0, alpha);
                q(vc, m, n, b[0], 0, b[1], 1, v0 + 1, alpha);
                q(vc, m, n, a[0], 0, a[1], 0, v0 + 1, alpha);
            }
            // ふた
            q(vc, m, n, -hw, h, -hw, 0, 0, alpha);
            q(vc, m, n, -hw, h, hw, 0, 1, alpha);
            q(vc, m, n, hw, h, hw, 1, 1, alpha);
            q(vc, m, n, hw, h, -hw, 1, 0, alpha);
            ps.popPose();
        }

        private static void q(VertexConsumer vc, Matrix4f m, Matrix3f n, float x, float y, float z, float u, float v, float a) {
            vc.vertex(m, x, y, z).color(0.8F, 0.85F, 1F, a).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(0xF000F0).normal(n, 0, 1, 0).endVertex();
        }

        @Override
        public ResourceLocation getTextureLocation(CharonPrison e) {
            return CharonFx.WATER;
        }
    }

    // ================================================================== 見えざる手（張り手）と、体から伸びる霊の腕

    static final ResourceLocation ARM = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/charon/arm.png");

    public static class Palm extends GeoEntityRenderer<CharonPalm> {
        public Palm(EntityRendererProvider.Context ctx) {
            super(ctx, new Simple<CharonPalm>("charon_palm") {
                @Override
                public void setCustomAnimations(CharonPalm e, long id, AnimationState<CharonPalm> st) {
                    // 手のひらを向ける向き（上下の傾き）。少し震える
                    CoreGeoBone p = bone("palm");
                    float t = e.tickCount + st.getPartialTick();
                    if (p != null) {
                        p.setRotX(-e.getXRot() * Mth.DEG_TO_RAD);
                        p.setRotZ(Mth.sin(t * 0.9F) * 0.05F);
                    }
                }
            });
            addRenderLayer(new AutoGlowingGeoLayer<>(this));
        }

        @Override
        public void render(CharonPalm e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
            float sz = e.size();
            float back = e.retract(partial);
            // 出てすぐは小さく、ふくらむ。戻る時は縮む
            float grow = Mth.clamp((e.tickCount + partial) / 4F, 0.3F, 1F) * (1F - 0.7F * back);
            ps.pushPose();
            faceYaw(ps, e, partial);
            ps.scale(sz * grow, sz * grow, sz * grow);
            // 手のひらのまん中が当たりの中心に来るように
            ps.translate(0, -6.5F / 16F, 0);
            super.render(e, yaw, partial, ps, buf, 0xF000F0);
            ps.popPose();
            arm(e, partial, ps, buf, sz * grow);
        }

        /** 体（右手・背中）から手のひらまで伸びる霊の腕。弧の時は、たどってきた弧にそう */
        private static void arm(CharonPalm e, float partial, PoseStack ps, MultiBufferSource buf, float sz) {
            var c = e.ownerEntity();
            if (c == null) return;
            Vec3 me = e.getPosition(partial);
            Vec3 p0 = CharonPalm.origin(c, e.from(), partial), p2 = me;
            Vec3 p1;
            if (e.mode() == CharonPalm.ARC) {
                float t = e.arcProgress(partial);
                p1 = p0.lerp(e.ctrl(), Math.max(0.05F, t));
            } else p1 = p0.lerp(p2, 0.5);
            VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(ARM));
            int n = 14;
            Vec3 prev = p0;
            float time = e.tickCount + partial;
            for (int i = 1; i <= n; i++) {
                double s = i / (double) n, u = 1 - s;
                Vec3 q = p0.scale(u * u).add(p1.scale(2 * u * s)).add(p2.scale(s * s));
                // 腕はゆらゆらと波打つ
                double wob = Math.sin(time * 0.6 + i * 0.9) * 0.06 * Math.sin(s * Math.PI);
                q = q.add(wob, wob * 0.6, -wob);
                float w0 = (float) Mth.lerp(s - 1.0 / n, 0.28, 0.45 * sz), w1 = (float) Mth.lerp(s, 0.28, 0.45 * sz);
                CharonFx.ribbon(ps, vc, prev.subtract(me), q.subtract(me), (w0 + w1) * 0.5F, 0.55F, 0.45F, 1F, 0.85F);
                prev = q;
            }
        }

        @Override
        public RenderType getRenderType(CharonPalm e, ResourceLocation tex, @javax.annotation.Nullable MultiBufferSource buf, float partial) {
            return RenderType.entityTranslucent(tex);
        }

        @Override
        public boolean shouldRender(CharonPalm e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) {
            return true;
        }
    }

    // ================================================================== 地面から斜めに突き出る大きな骨（乗れる）

    public static class GiantBone extends GeoEntityRenderer<CharonGiantBone> {
        public GiantBone(EntityRendererProvider.Context ctx) {
            super(ctx, new Simple<CharonGiantBone>("charon_bigbone") {
                @Override
                public void setCustomAnimations(CharonGiantBone e, long id, AnimationState<CharonGiantBone> st) {
                    CoreGeoBone g = bone("gb");
                    // 骨の +Y を、前（向いている方）へ傾ける
                    if (g != null) g.setRotX(-e.tilt() * Mth.DEG_TO_RAD);
                }
            });
            this.shadowRadius = 0F;
        }

        @Override
        public void render(CharonGiantBone e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
            float t = e.tickCount + partial;
            // 予告の輪
            if (t < CharonGiantBone.WARN + 4) {
                float a = t < CharonGiantBone.WARN ? Math.min(1F, t / 6F) : 1F - (t - CharonGiantBone.WARN) / 4F;
                CharonFx.ring(ps, buf, 2.8F, a, t * 0.06F + e.getId());
                CharonFx.ring(ps, buf, 1.6F, a * 0.7F, -t * 0.1F);
            }
            float out = e.out(partial);
            if (out <= 0) return;
            // 根もと（地面の下）へずらしてから描く
            Vec3 d = e.dir().scale(-1.2 - CharonGiantBone.LENGTH * (1 - out));
            ps.pushPose();
            ps.translate(d.x, d.y, d.z);
            faceYaw(ps, e, partial);
            super.render(e, yaw, partial, ps, buf, light);
            ps.popPose();
        }

        @Override
        public boolean shouldRender(CharonGiantBone e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) {
            return true;
        }
    }

    // ================================================================== 投げたオール（くるくる回る）

    public static class Oar extends GeoEntityRenderer<CharonOar> {
        public Oar(EntityRendererProvider.Context ctx) {
            super(ctx, new Simple<CharonOar>("charon_oar") {
                @Override
                public void setCustomAnimations(CharonOar e, long id, AnimationState<CharonOar> st) {
                    CoreGeoBone b = bone("spin");
                    if (b == null) return;
                    if (e.stopped()) {
                        // 止まったら、飛んできた向きに刃を前へ向けて刺さる
                        b.setRotX(-Mth.HALF_PI - e.getXRot() * Mth.DEG_TO_RAD);
                    } else {
                        b.setRotX((e.tickCount + st.getPartialTick()) * 0.9F);
                    }
                }
            });
            addRenderLayer(new AutoGlowingGeoLayer<>(this));
        }

        /** 霊気の大鎌の刃を置く行列（回る骨 → 原点） */
        private final org.joml.Matrix4f inv = new org.joml.Matrix4f(), spinMat = new org.joml.Matrix4f();
        private boolean spinOk = false;
        /** 水かきの先（回る骨の空間のピクセル） */
        private static final org.joml.Vector3f TIP = new org.joml.Vector3f(0F, -45.7F, 0F);

        @Override
        public void render(CharonOar e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
            inv.set(ps.last().pose()).invert();
            spinOk = false;
            ps.pushPose();
            faceYaw(ps, e, partial);
            super.render(e, yaw, partial, ps, buf, light);
            ps.popPose();
            // 投げたオールにも大鎌の刃（第二形態の技）
            if (spinOk) CharonScythe.draw(ps, buf, spinMat, TIP, e.tickCount + partial, 1F, 1F);
        }

        @Override
        public void renderRecursively(PoseStack ps, CharonOar e, software.bernie.geckolib.cache.object.GeoBone bone, RenderType rt, MultiBufferSource buf,
                                      VertexConsumer vc, boolean reRender, float partial, int light, int overlay, float r, float g, float b, float a) {
            if (!reRender && bone.getName().equals("spin")) {
                ps.pushPose();
                software.bernie.geckolib.util.RenderUtils.prepMatrixForBone(ps, bone);
                spinMat.set(inv).mul(ps.last().pose());
                ps.popPose();
                spinOk = true;
            }
            super.renderRecursively(ps, e, bone, rt, buf, vc, reRender, partial, light, overlay, r, g, b, a);
        }

        @Override
        public boolean shouldRender(CharonOar e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) {
            return true;
        }
    }
}
