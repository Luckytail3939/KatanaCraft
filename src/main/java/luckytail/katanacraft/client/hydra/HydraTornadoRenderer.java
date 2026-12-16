package luckytail.katanacraft.client.hydra;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import luckytail.katanacraft.entity.hydra.HydraTornado;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/** 竜巻: 下が細く上が広い、回る水の筒を何重かに重ねる（少しずつ傾いてうねる） */
public class HydraTornadoRenderer extends EntityRenderer<HydraTornado> {
    public HydraTornadoRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(HydraTornado e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
        float g = e.grow(partial);
        if (g <= 0.01F) return;
        float t = e.tickCount + partial;
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(HydraGeyserRenderer.WATER));
        int bands = 5;
        float H = (float) HydraTornado.HEIGHT * g;
        for (int i = 0; i < bands; i++) {
            float y0 = H * i / bands, y1 = H * (i + 1) / bands;
            float r0 = (0.9F + y0 * 0.24F) * g, r1 = (0.9F + y1 * 0.24F) * g;
            // 上ほど横へずれてうねる
            float off = (float) Math.sin(t * 0.08 + i * 0.7) * i * 0.35F;
            ps.pushPose();
            ps.translate(off, y0, (float) Math.cos(t * 0.07 + i * 0.6) * i * 0.3F);
            ps.mulPose(Axis.YP.rotation(-t * (0.5F - i * 0.04F)));
            HydraGeyserRenderer.column(vc, ps, r0, r1, y1 - y0 + 0.3F, t * 0.15F, 0.55F - i * 0.04F, 0xF000F0);
            HydraGeyserRenderer.column(vc, ps, r0 * 0.6F, r1 * 0.6F, y1 - y0 + 0.3F, t * 0.25F, 0.35F, 0xF000F0);
            ps.popPose();
        }
        super.render(e, yaw, partial, ps, buf, light);
    }

    @Override
    public ResourceLocation getTextureLocation(HydraTornado e) {
        return HydraGeyserRenderer.WATER;
    }
}
