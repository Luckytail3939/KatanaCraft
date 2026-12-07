package luckytail.katanacraft.client.raiju;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import luckytail.katanacraft.entity.raiju.RaijuArmorPieceEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** はがれ落ちた鎧（雷獣と同じ大きさ: 2 倍） */
public class RaijuArmorPieceRenderer extends GeoEntityRenderer<RaijuArmorPieceEntity> {
    public RaijuArmorPieceRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new RaijuGeoModel<>("raiju_armor_piece", null, "raiju"));
        this.withScale(2.0F);
        this.shadowRadius = 0.6F;
    }

    @Override
    public void render(RaijuArmorPieceEntity e, float yaw, float partial, PoseStack ps, net.minecraft.client.renderer.MultiBufferSource buf, int light) {
        ps.pushPose();
        ps.translate(0, 0.25, 0);
        ps.mulPose(Axis.YP.rotationDegrees(e.getYRot()));
        ps.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partial, e.rollO, e.roll)));
        ps.mulPose(Axis.YP.rotationDegrees(180F)); // GeckoLib が足す 180 度を打ち消す
        ps.translate(0, -0.25, 0);                 // 模型の中心（高さ 2px × 2 倍）を回転の中心へ
        super.render(e, yaw, partial, ps, buf, light);
        ps.popPose();
    }
}
