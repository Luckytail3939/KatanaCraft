package luckytail.katanacraft.client.fp;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.RenderUtils;

/**
 * 一人称ビューモデルの描画。カメラ空間（RenderHandEvent の PoseStack）にそのまま描く。
 * 骨 "katana" に抜いた刀の3Dモデル、骨 "saya" に鞘だけの3Dモデルを付ける。
 * 骨の原点 = 柄の鍔寄りの握り。刀モデルの +Y が切っ先、-Z が刃。
 */
public class FpRenderer extends GeoObjectRenderer<FpViewmodel> implements software.bernie.geckolib.renderer.GeoRenderer<FpViewmodel> {
    /** 刀モデル（ピクセル）の握りの位置。ItemRenderer はモデルの中心(8,8,8)を原点に置く */
    private static final float GRIP_X = 8.25F, GRIP_Y = 8.5F, GRIP_Z = 8.5F;

    ItemStack stack = ItemStack.EMPTY;
    ResourceLocation katanaModel, sayaModel;
    int light;

    public FpRenderer() {
        super(new FpModel());
    }

    /** ブロック用の (0.5, 0.51, 0.5) ずらしをしない */
    @Override
    public void preRender(PoseStack poseStack, FpViewmodel animatable, BakedGeoModel model, MultiBufferSource bufferSource,
                          VertexConsumer buffer, boolean isReRender, float partialTick, int packedLight, int packedOverlay,
                          float red, float green, float blue, float alpha) {
        this.objectRenderTranslations = new Matrix4f(poseStack.last().pose());
    }

    /** GeckoLib のアニメーション処理は使わず、FpPlayer が決めた姿勢で骨を描く */
    @Override
    public void actuallyRender(PoseStack poseStack, FpViewmodel animatable, BakedGeoModel model, RenderType renderType,
                               MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender, float partialTick,
                               int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        poseStack.pushPose();
        FpPlayer.apply(model);
        for (GeoBone bone : model.topLevelBones()) {
            renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender, partialTick,
                    packedLight, packedOverlay, red, green, blue, alpha);
        }
        poseStack.popPose();
    }

    @Override
    public void renderRecursively(PoseStack poseStack, FpViewmodel animatable, GeoBone bone, RenderType renderType,
                                  MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender, float partialTick,
                                  int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        String n = bone.getName();
        ResourceLocation att = "katana".equals(n) ? katanaModel : "saya".equals(n) ? sayaModel : null;
        if (att != null && !stack.isEmpty()) {
            Minecraft mc = Minecraft.getInstance();
            BakedModel m = mc.getModelManager().getModel(att);
            if (m != null && m != mc.getModelManager().getMissingModel()) {
                poseStack.pushPose();
                RenderUtils.prepMatrixForBone(poseStack, bone);
                RenderUtils.translateToPivotPoint(poseStack, bone);
                if ("katana".equals(n) && FpViewmodel.trailAllowed()) FpTrail.record(poseStack.last().pose(), (float) FpPlayer.now());
                if ("katana".equals(n) && FpViewmodel.whipView) luckytail.katanacraft.client.kusari.KusariClient.renderFp(
                        new Matrix4f(poseStack.last().pose()).translate(-GRIP_X / 16F, -GRIP_Y / 16F, -GRIP_Z / 16F), stack, bufferSource, light);
                poseStack.translate(-(GRIP_X - 8F) / 16F, -(GRIP_Y - 8F) / 16F, -(GRIP_Z - 8F) / 16F);
                mc.getItemRenderer().render(stack, ItemDisplayContext.NONE, false, poseStack, bufferSource, light,
                        OverlayTexture.NO_OVERLAY, m);
                poseStack.popPose();
                // 別の RenderType を使ったので、腕のバッファを取り直す
                buffer = bufferSource.getBuffer(renderType);
            }
        }
        super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender, partialTick,
                packedLight, packedOverlay, red, green, blue, alpha);
    }
}
