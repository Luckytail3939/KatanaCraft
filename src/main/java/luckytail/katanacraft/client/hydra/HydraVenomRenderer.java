package luckytail.katanacraft.client.hydra;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ult.FxTypes;
import luckytail.katanacraft.entity.hydra.HydraVenomBall;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * ヒュドラの毒の塊（弾ける）。マイクラらしい箱の塊で、黒紫の太い輪郭をつけて、遠くからでも形がはっきり見えるように。
 * 飛ぶ向きへ少しとがり、後ろへ小さくなる箱が尾を引く。紫にうっすら光る。
 */
public class HydraVenomRenderer extends EntityRenderer<HydraVenomBall> {
    static final ResourceLocation BLOCK = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/hydra/venom_block.png");

    public HydraVenomRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(HydraVenomBall e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
        float t = e.tickCount + partial;
        Vec3 v = e.getDeltaMovement();
        float fYaw = (float) Math.atan2(v.x, v.z), fPitch = (float) Math.atan2(v.y, Math.sqrt(v.x * v.x + v.z * v.z));
        int full = LightTexture.FULL_BRIGHT;
        ps.pushPose();
        ps.translate(0, 0.45, 0);
        // 紫の光
        ps.pushPose();
        ps.mulPose(entityRenderDispatcher.cameraOrientation());
        HydraFx.glow(ps.last().pose(), buf.getBuffer(FxTypes.GLOW), 1.3F + 0.1F * Mth.sin(t * 0.7F), 0.75F, 0.3F, 1F, 0.45F);
        ps.popPose();

        ps.mulPose(Axis.YP.rotation(fYaw));
        ps.mulPose(Axis.XP.rotation(-fPitch));
        float spin = t * 0.3F;
        // 輪郭（黒紫の縁）
        VertexConsumer hull = buf.getBuffer(RenderType.entityCutout(BLOCK));
        HydraFx.hull(ps, hull, 0, 0, 0, 0.78F, 0.78F, 0.86F, 0.12F, 0.03F, 0.16F, spin, full);
        HydraFx.hull(ps, hull, 0, 0, 0.42F, 0.52F, 0.52F, 0.36F, 0.12F, 0.03F, 0.16F, spin, full);
        // 本体
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutout(BLOCK));
        HydraFx.cube(ps, vc, 0, 0, 0, 0.62F, 0.62F, 0.7F, 1F, 1F, 1F, 1F, spin, full);
        HydraFx.cube(ps, vc, 0, 0, 0.42F, 0.38F, 0.38F, 0.24F, 1F, 0.95F, 1F, 1F, spin, full);
        // 光る芯（少し顔を出す）
        HydraFx.cube(ps, vc, 0.18F * Mth.cos(spin), 0.18F * Mth.sin(spin), 0.12F, 0.2F, 0.2F, 0.2F, 1F, 0.85F, 1F, 1F, 0, full);
        // 尾: 後ろへ小さく、揺れながら
        for (int k = 1; k <= 5; k++) {
            float s = 0.42F * (1F - k * 0.16F);
            float z = -0.3F - k * 0.24F;
            float x = Mth.sin(t * 0.55F - k * 0.9F) * 0.05F * k;
            float y = Mth.cos(t * 0.47F - k * 0.8F) * 0.04F * k - k * 0.02F;
            float g = 1F - k * 0.1F;
            HydraFx.cube(ps, vc, x, y, z, s, s, s, 0.85F * g, 0.7F * g, 0.95F * g, 1F, t * 0.2F + k, full);
        }
        ps.popPose();
        super.render(e, yaw, partial, ps, buf, light);
    }

    @Override
    public ResourceLocation getTextureLocation(HydraVenomBall e) {
        return BLOCK;
    }
}
