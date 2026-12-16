package luckytail.katanacraft.client.spirit;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.entity.spirit.SpiritSpiderling;
import net.minecraft.client.model.SpiderModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.SpiderEyesLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/**
 * 黄泉の子蜘蛛: 蜘蛛の形を小さく、青白く透かして描く（霊体）。
 */
public class SpiritSpiderlingRenderer extends MobRenderer<SpiritSpiderling, SpiderModel<SpiritSpiderling>> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/entity/spider/cave_spider.png");
    private static final ModelLayerLocation LAYER = ModelLayers.CAVE_SPIDER;

    public SpiritSpiderlingRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new GhostModel(ctx.bakeLayer(LAYER)), 0.15F);
        addLayer(new SpiderEyesLayer<>(this));
    }

    /** 青白く、半分透けて見える蜘蛛の形 */
    static final class GhostModel extends SpiderModel<SpiritSpiderling> {
        GhostModel(ModelPart root) {
            super(root);
        }

        @Override
        public void renderToBuffer(PoseStack ps, VertexConsumer vc, int light, int overlay, float r, float g, float b, float a) {
            super.renderToBuffer(ps, vc, light, overlay, r * 0.62F, g * 0.86F, b, a * 0.5F);
        }
    }

    @Override
    protected void scale(SpiritSpiderling e, PoseStack ps, float partial) {
        ps.scale(0.55F, 0.55F, 0.55F);
    }

    @Override
    @Nullable
    protected RenderType getRenderType(SpiritSpiderling e, boolean visible, boolean translucent, boolean glowing) {
        return RenderType.entityTranslucent(TEXTURE);
    }

    @Override
    protected int getBlockLightLevel(SpiritSpiderling e, BlockPos pos) {
        return Math.max(11, super.getBlockLightLevel(e, pos));
    }

    @Override
    public ResourceLocation getTextureLocation(SpiritSpiderling e) {
        return TEXTURE;
    }
}
