package luckytail.katanacraft.client.raiju;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.entity.raiju.RaijuEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * 雷獣の描画（GeckoLib、2 倍の大きさ）。
 *  本体 ＋ 光る部分（目・コア・鬣・角・尾の先・体の雷の筋: raiju_glowmask.png）＋ 体を流れる紫の雷の膜
 *  尾からの雷と、二又の尾の間のアーク放電もここで描く。
 */
public class RaijuRenderer extends GeoEntityRenderer<RaijuEntity> {
    public static final ResourceLocation ELECTRIC = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/raiju/raiju_electric.png");

    public RaijuRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new RaijuGeoModel<>("raiju", "raiju", "raiju"));
        this.withScale(2.0F);
        this.shadowRadius = 2.2F;
        this.addRenderLayer(new AutoGlowingGeoLayer<>(this) {
            @Override
            public void render(PoseStack ps, RaijuEntity e, BakedGeoModel model, RenderType rt, MultiBufferSource buf, VertexConsumer vc,
                               float partial, int light, int overlay) {
                if (!ghostPass) super.render(ps, e, model, rt, buf, vc, partial, light, overlay);
            }
        });
        this.addRenderLayer(new ElectricLayer<>(this, e -> {
            int st = e.getState();
            float k = e.isPhase2() ? 0.65F : 0.35F;
            if (st == RaijuEntity.STATE_RUSH || st == RaijuEntity.STATE_TAIL_BEAM || st == RaijuEntity.STATE_PURGE) k = 1.0F;
            if (st == RaijuEntity.STATE_CHARGE) k = Math.min(1.0F, 0.4F + e.stateTime(0) / RaijuEntity.CHARGE_WINDUP * 0.6F); // 溜めるほど強く帯電
            if (st == RaijuEntity.STATE_STUN || st == RaijuEntity.STATE_DOWN) k = (e.tickCount / 3) % 3 == 0 ? 0.8F : 0.08F;
            return k;
        }));
    }

    // ---- 第二形態の残像（サンデヴィスタンのような色付きの残像） ----
    private static final float[][] GHOST_COLORS = {
            {0.25F, 1.0F, 0.85F}, {0.45F, 1.0F, 0.45F}, {1.0F, 0.95F, 0.35F}, {1.0F, 0.35F, 0.85F}, {0.6F, 0.45F, 1.0F}};
    static boolean ghostPass;
    private float gr, gg, gb, ga;

    @Override
    public RenderType getRenderType(RaijuEntity e, ResourceLocation tex, @org.jetbrains.annotations.Nullable MultiBufferSource buf, float partial) {
        return ghostPass ? RenderType.entityTranslucentEmissive(tex) : super.getRenderType(e, tex, buf, partial);
    }

    @Override
    public software.bernie.geckolib.core.object.Color getRenderColor(RaijuEntity e, float partial, int light) {
        return ghostPass ? software.bernie.geckolib.core.object.Color.ofRGBA(gr, gg, gb, ga) : super.getRenderColor(e, partial, light);
    }

    private void renderGhosts(RaijuEntity e, float yaw, float partial, PoseStack ps, MultiBufferSource buf) {
        if (e.trail.isEmpty()) return;
        Vec3 now = e.getPosition(partial);
        float bodyNow = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
        ghostPass = true;
        try {
            for (RaijuEntity.Ghost g : e.trail) {
                float age = e.tickCount + partial - g.tick();
                if (age < 1.0F || age > RaijuEntity.GHOST_LIFE) continue;
                float k = 1F - age / RaijuEntity.GHOST_LIFE;
                float[] c = GHOST_COLORS[Math.floorMod(g.hue() / 2, GHOST_COLORS.length)];
                gr = c[0]; gg = c[1]; gb = c[2]; ga = 0.45F * k;
                ps.pushPose();
                ps.translate(g.pos().x - now.x, g.pos().y - now.y, g.pos().z - now.z);
                ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(bodyNow - g.yaw()));
                super.render(e, yaw, partial, ps, buf, 0xF000F0);
                ps.popPose();
            }
        } finally {
            ghostPass = false;
        }
    }

    @Override
    public void render(RaijuEntity e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
        if (e.isPhase2()) renderGhosts(e, yaw, partial, ps, buf);
        super.render(e, yaw, partial, ps, buf, light);
        // 帯電: 体のまわりに小さな雷がパリパリ走る
        float elec = e.electrified(partial);
        if (elec > 0.05F) {
            int n = Math.round(2 + elec * 10);
            RaijuFx.crackles(ps.last(), buf.getBuffer(RenderType.lightning()), new Vec3(0, 2.4, 0), new Vec3(1.7, 1.6, 2.6),
                    Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot), n, e.getId() * 7919L + e.tickCount / 2, 0.6F + elec * 0.4F);
        }
        if (e.getState() == RaijuEntity.STATE_TAIL_BEAM && !e.isDeadOrDying()) {
            drawTailArcs(e.stateTime(partial), e.getPosition(partial), e.position(), e.tailTip(), e.getBeamEnd(), e.yBodyRot, e.getId(), e.tickCount, ps, buf, 1F);
        }
    }

    /** 尾の先のアーク放電（溜め）と、撃った雷（雷獣と幻影で共通） */
    static void drawTailArcs(float st, Vec3 base, Vec3 pos, Vec3 tipWorld, Vec3 beamEnd, float bodyYaw, int id, int ticks,
                             PoseStack ps, MultiBufferSource buf, float alpha) {
        VertexConsumer vc = buf.getBuffer(RenderType.lightning());
        PoseStack.Pose pose = ps.last();
        Vec3 tip = tipWorld.subtract(pos);
        long seed = id * 31L + (ticks / 2);
        if (st >= RaijuEntity.BEAM_RAISE && st < RaijuEntity.BEAM_FIRE) {
            float grow = Mth.clamp((st - RaijuEntity.BEAM_RAISE) / (RaijuEntity.BEAM_FIRE - RaijuEntity.BEAM_RAISE), 0F, 1F);
            Vec3 side = new Vec3(0.45, 0, 0).yRot(-bodyYaw * Mth.DEG_TO_RAD);
            for (int i = 0; i < 1 + (int) (grow * 3); i++) {
                RaijuFx.glowBolt(pose, vc, tip.add(side), tip.subtract(side), seed + i * 13, 0.04F + grow * 0.05F, 5, 0.25F + grow * 0.3F, alpha);
            }
            // 弾きの合図: 撃つ直前の強い光
            if (st >= RaijuEntity.BEAM_CUE) RaijuFx.ring(pose, vc, 0.6F + (st - RaijuEntity.BEAM_CUE) * 0.4F, 0.25F, (float) tip.y, 1F, 0.9F, 1F, alpha * 0.8F);
        }
        if (st >= RaijuEntity.BEAM_FIRE && st < RaijuEntity.BEAM_FIRE + 9) {
            float fade = (1F - (st - RaijuEntity.BEAM_FIRE) / 9F) * alpha;
            Vec3 end = beamEnd.subtract(base);
            double len = end.subtract(tip).length();
            int segs = Math.max(6, (int) (len / 1.5));
            RaijuFx.glowBolt(pose, vc, tip, end, seed, 0.12F, segs, 1.2F, fade);
            RaijuFx.glowBolt(pose, vc, tip, end, seed + 7, 0.05F, segs, 2.0F, fade * 0.7F);
        }
    }

    /** 体を流れる雷の膜（帯電したクリーパーと同じ描き方） */
    static class ElectricLayer<T extends net.minecraft.world.entity.Entity & GeoAnimatable> extends GeoRenderLayer<T> {
        private final java.util.function.ToDoubleFunction<T> strength;

        ElectricLayer(GeoRenderer<T> renderer, java.util.function.ToDoubleFunction<T> strength) {
            super(renderer);
            this.strength = strength;
        }

        @Override
        public void render(PoseStack ps, T e, BakedGeoModel model, RenderType renderType, MultiBufferSource buf, VertexConsumer buffer,
                           float partial, int light, int overlay) {
            if (ghostPass) return;
            float k = (float) strength.applyAsDouble(e);
            if (k <= 0.01F) return;
            float age = e.tickCount + partial;
            RenderType rt = RenderType.energySwirl(ELECTRIC, (age * 0.018F) % 1F, (age * 0.011F) % 1F);
            getRenderer().reRender(model, ps, buf, e, rt, buf.getBuffer(rt), partial, 0xF000F0, OverlayTexture.NO_OVERLAY,
                    0.75F * k, 0.45F * k, 1.0F * k, 1F);
        }
    }
}
