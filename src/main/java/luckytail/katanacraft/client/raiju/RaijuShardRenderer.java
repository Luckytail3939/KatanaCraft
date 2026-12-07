package luckytail.katanacraft.client.raiju;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import luckytail.katanacraft.entity.raiju.RaijuShardEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/** 磁鉄鉱の欠片（厚みのある結晶）。回っている間はくるくる回り、飛ぶ時は先を前に向ける */
public class RaijuShardRenderer extends GeoEntityRenderer<RaijuShardEntity> {
    public RaijuShardRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new RaijuGeoModel<>("raiju_shard", null, "raiju_shard"));
        this.withScale(1.5F);
        this.shadowRadius = 0.2F;
        this.addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }

    @Override
    public void render(RaijuShardEntity e, float yaw, float partial, PoseStack ps, net.minecraft.client.renderer.MultiBufferSource buf, int light) {
        float age = e.tickCount + partial;
        ps.pushPose();
        ps.translate(0, 0.25, 0);
        if (e.phase() == RaijuShardEntity.PH_ORBIT) {
            ps.mulPose(Axis.YP.rotationDegrees(age * 9F + e.getId() * 40F));
            ps.mulPose(Axis.XP.rotationDegrees(age * 6F));
        } else {
            ps.mulPose(Axis.YP.rotationDegrees(Mth.rotLerp(partial, e.yRotO, e.getYRot())));
            ps.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(partial, e.xRotO, e.getXRot())));
            ps.mulPose(Axis.ZP.rotationDegrees(age * 25F));
        }
        ps.mulPose(Axis.YP.rotationDegrees(180F)); // GeckoLib が足す 180 度を打ち消す
        ps.translate(0, -0.375, 0);                // 模型の中心（高さ 4px × 1.5 倍）を回転の中心へ
        super.render(e, yaw, partial, ps, buf, light);
        ps.popPose();
    }
}
