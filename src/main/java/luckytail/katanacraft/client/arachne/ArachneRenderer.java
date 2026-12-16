package luckytail.katanacraft.client.arachne;

import luckytail.katanacraft.entity.arachne.ArachneEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/** アラクネ（GeckoLib）。紫の線・目・刃先は arachne_glowmask.png で光る */
public class ArachneRenderer extends GeoEntityRenderer<ArachneEntity> {
    /** 第一形態（蜘蛛）の大きさ */
    public static final float SCALE = 1.6F;
    /** 第二形態は身長がおよそ2メートル */
    public static final float SCALE_P2 = 0.75F;

    public ArachneRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new ArachneGeoModel());
        withScale(SCALE);
        this.shadowRadius = 2.0F;
        // 光る所も、倒れた後は一緒に薄れる
        addRenderLayer(new AutoGlowingGeoLayer<>(this) {
            @Override
            public void render(com.mojang.blaze3d.vertex.PoseStack ps, ArachneEntity e, software.bernie.geckolib.cache.object.BakedGeoModel model,
                               net.minecraft.client.renderer.RenderType rt, net.minecraft.client.renderer.MultiBufferSource buf,
                               com.mojang.blaze3d.vertex.VertexConsumer vc, float partial, int light, int overlay) {
                if (deathFade(e, partial) < 0.6F) return;
                super.render(ps, e, model, rt, buf, vc, partial, light, overlay);
            }
        });
    }

    @Override
    public void render(ArachneEntity e, float yaw, float partial, com.mojang.blaze3d.vertex.PoseStack ps,
                       net.minecraft.client.renderer.MultiBufferSource buf, int light) {
        float s = renderScale(e, partial);
        this.scaleWidth = s;
        this.scaleHeight = s;
        this.shadowRadius = e.getPhase() >= 2 ? 0.7F : 2.0F;
        super.render(e, yaw, partial, ps, buf, light);
    }

    /** 描く大きさ（変身の後半で、大きな姿から人の背丈へ縮む） */
    public static float renderScale(ArachneEntity e, float partial) {
        if (e.getPhase() < 2) return SCALE;
        float tr = e.transformProgress(partial);
        return tr > 0.5F && tr < 1F ? net.minecraft.util.Mth.lerp((tr - 0.5F) * 2F, SCALE, SCALE_P2) : SCALE_P2;
    }

    @Override
    protected float getDeathMaxRotation(ArachneEntity e) {
        return 0F;
    }

    /** 倒れた後、膝立ちのまま薄れて消える（0..1） */
    static float deathFade(ArachneEntity e, float partial) {
        if (e.deathTime <= 0) return 1F;
        float d = e.deathTime + partial;
        return net.minecraft.util.Mth.clamp(1F - (d - 32F) / (ArachneEntity.DEATH_TICKS - 34F), 0F, 1F);
    }

    @Override
    public software.bernie.geckolib.core.object.Color getRenderColor(ArachneEntity e, float partial, int light) {
        float a = deathFade(e, partial);
        return a >= 1F ? super.getRenderColor(e, partial, light) : software.bernie.geckolib.core.object.Color.ofRGBA(1F, 1F, 1F, a);
    }

    @Override
    public net.minecraft.client.renderer.RenderType getRenderType(ArachneEntity e, net.minecraft.resources.ResourceLocation tex,
                                                                  @javax.annotation.Nullable net.minecraft.client.renderer.MultiBufferSource buf, float partial) {
        if (e.deathTime > 0) return net.minecraft.client.renderer.RenderType.entityTranslucent(tex);
        return super.getRenderType(e, tex, buf, partial);
    }

    /** 倒れている間は赤くしない */
    @Override
    public int getPackedOverlay(ArachneEntity e, float u, float partial) {
        if (e.deathTime > 0) return net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY;
        return super.getPackedOverlay(e, u, partial);
    }
}
