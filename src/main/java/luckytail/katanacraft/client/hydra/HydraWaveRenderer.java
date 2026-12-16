package luckytail.katanacraft.client.hydra;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import luckytail.katanacraft.entity.hydra.HydraWave;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** 大波: 進む向きに巻きこむ、幅の広い水の壁。両端は渦（竜巻）になって立ち昇る */
public class HydraWaveRenderer extends EntityRenderer<HydraWave> {
    public HydraWaveRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(HydraWave e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
        float g = e.grow(partial);
        if (g <= 0.01F) return;
        float t = e.tickCount + partial;
        ps.pushPose();
        // ローカル +z = 進む向き、x = 横
        ps.mulPose(Axis.YP.rotationDegrees(-e.getYRot()));
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(HydraGeyserRenderer.WATER));
        Matrix4f m = ps.last().pose();
        Matrix3f nm = ps.last().normal();
        int cols = 40, rows = 12;
        float half = (float) HydraWave.WIDTH / 2 * g;
        for (int i = 0; i < cols; i++) {
            float x0 = -half + 2 * half * i / cols, x1 = -half + 2 * half * (i + 1) / cols;
            for (int j = 0; j < rows; j++) {
                float s0 = j / (float) rows, s1 = (j + 1) / (float) rows;
                float[] a = prof(x0, half, s0, t, g), b = prof(x1, half, s0, t, g), c = prof(x1, half, s1, t, g), d = prof(x0, half, s1, t, g);
                float u0 = x0 / 6F, u1 = x1 / 6F, v0 = s0 * 2.5F - t * 0.08F, v1 = s1 * 2.5F - t * 0.08F;
                // 手前の面: 根もとは濃く、上へいくほど明るく
                float l0 = 0.55F + 0.45F * s0, l1 = 0.55F + 0.45F * s1;
                quad(vc, m, nm, x0, a, x1, b, x1, c, x0, d, u0, u1, v0, v1, l0, l1, 0.85F, 0.92F, 0);
                // 奥の面（厚み）: 少し暗く
                float th0 = thick(s0, g), th1 = thick(s1, g);
                quad(vc, m, nm, x0, a, x1, b, x1, c, x0, d, u0, u1, v0, v1, l0 * 0.6F, l1 * 0.6F, 0.8F, 0.85F, -1, th0, th1);
                // 波頭の泡: 白く、少し外へふくらませて重ねる
                if (s1 > 0.7F) {
                    float f0 = Math.max(0, (s0 - 0.7F) / 0.3F), f1 = (s1 - 0.7F) / 0.3F;
                    foam(vc, m, nm, x0, a, x1, b, x1, c, x0, d, u0, u1, v0 * 1.7F, v1 * 1.7F, f0, f1);
                }
            }
            // 上のふた（手前と奥の面をつなぐ）
            float[] a = prof(x0, half, 1F, t, g), b = prof(x1, half, 1F, t, g);
            float th = thick(1F, g);
            HydraGeyserRenderer.v(vc, m, nm, x0, a[1], a[0], x0 / 6F, 0, 0.95F, 0xF000F0, 0, 1);
            HydraGeyserRenderer.v(vc, m, nm, x1, b[1], b[0], x1 / 6F, 0, 0.95F, 0xF000F0, 0, 1);
            HydraGeyserRenderer.v(vc, m, nm, x1, b[1], b[0] - th, x1 / 6F, 0.4F, 0.95F, 0xF000F0, 0, 1);
            HydraGeyserRenderer.v(vc, m, nm, x0, a[1], a[0] - th, x0 / 6F, 0.4F, 0.95F, 0xF000F0, 0, 1);
            // 足もとの泡（地面を這う白い帯）
            float[] f = prof(x0, half, 0F, t, g), f2 = prof(x1, half, 0F, t, g);
            float fw = 2.2F * g;
            HydraGeyserRenderer.v(vc, m, nm, x0, 0.15F, f[0] + 0.3F, x0 / 4F, -t * 0.1F, 0.85F, 0xF000F0, 0, 1);
            HydraGeyserRenderer.v(vc, m, nm, x1, 0.15F, f2[0] + 0.3F, x1 / 4F, -t * 0.1F, 0.85F, 0xF000F0, 0, 1);
            HydraGeyserRenderer.v(vc, m, nm, x1, 0.1F, f2[0] + 0.3F + fw, x1 / 4F, 0.5F - t * 0.1F, 0F, 0xF000F0, 0, 1);
            HydraGeyserRenderer.v(vc, m, nm, x0, 0.1F, f[0] + 0.3F + fw, x0 / 4F, 0.5F - t * 0.1F, 0F, 0xF000F0, 0, 1);
        }
        // 両端の渦
        for (int side = -1; side <= 1; side += 2) {
            ps.pushPose();
            ps.translate(side * half, 0, 0);
            ps.mulPose(Axis.YP.rotation(t * 0.35F * side));
            HydraGeyserRenderer.column(vc, ps, 1.2F * g, 4.5F * g, (float) HydraWave.HEIGHT * 1.6F * g, t * 0.15F, 0.7F, 0xF000F0);
            HydraGeyserRenderer.column(vc, ps, 0.6F * g, 2.6F * g, (float) HydraWave.HEIGHT * 1.9F * g, t * 0.25F, 0.5F, 0xF000F0);
            ps.popPose();
        }
        ps.popPose();
        super.render(e, yaw, partial, ps, buf, light);
    }

    /** 波の厚み（根もとは厚く、波頭は薄い） */
    private static float thick(float s, float g) {
        return (3.4F - 2.0F * s) * g;
    }

    /** 波の面1枚（back = -1 なら奥の面: 厚みぶん後ろへずらす） */
    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f nm, float x0, float[] a, float x1, float[] b, float x2, float[] c, float x3, float[] d,
                             float u0, float u1, float v0, float v1, float l0, float l1, float al0, float al1, int back, float... th) {
        float t0 = back < 0 ? th[0] : 0, t1 = back < 0 ? th[1] : 0;
        vtx(vc, m, nm, x0, a[1], a[0] - t0, u0, v0, l0, al0);
        vtx(vc, m, nm, x1, b[1], b[0] - t0, u1, v0, l0, al0);
        vtx(vc, m, nm, x2, c[1], c[0] - t1, u1, v1, l1, al1);
        vtx(vc, m, nm, x3, d[1], d[0] - t1, u0, v1, l1, al1);
    }

    /** 波頭の白い泡（手前へ少しふくらませる） */
    private static void foam(VertexConsumer vc, Matrix4f m, Matrix3f nm, float x0, float[] a, float x1, float[] b, float x2, float[] c, float x3, float[] d,
                             float u0, float u1, float v0, float v1, float f0, float f1) {
        float o0 = 0.25F * f0, o1 = 0.25F * f1;
        fv(vc, m, nm, x0, a[1] + o0, a[0] + o0, u0, v0, f0);
        fv(vc, m, nm, x1, b[1] + o0, b[0] + o0, u1, v0, f0);
        fv(vc, m, nm, x2, c[1] + o1, c[0] + o1, u1, v1, f1);
        fv(vc, m, nm, x3, d[1] + o1, d[0] + o1, u0, v1, f1);
    }

    private static void vtx(VertexConsumer vc, Matrix4f m, Matrix3f nm, float x, float y, float z, float u, float v, float l, float a) {
        vc.vertex(m, x, y, z).color(l, l, Math.min(1F, l * 1.1F), a).uv(u, v).overlayCoords(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                .uv2(0xF000F0).normal(nm, 0, 1, 0).endVertex();
    }

    private static void fv(VertexConsumer vc, Matrix4f m, Matrix3f nm, float x, float y, float z, float u, float v, float f) {
        vc.vertex(m, x, y, z).color(1F, 1F, 1F, 0.75F * f).uv(u, v).overlayCoords(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                .uv2(0xF000F0).normal(nm, 0, 1, 0).endVertex();
    }

    /**
     * 波の断面（s: 0 = 後ろの裾、1 = 前へ巻きこむ波頭）の点 {前後, 高さ}。
     * 横の端ほど低く、波頭は少しずつうねる。
     */
    private static float[] prof(float x, float half, float s, float t, float g) {
        float edge = 1F - (x / half) * (x / half);
        float H = (float) HydraWave.HEIGHT * g * (0.45F + 0.55F * edge) * (1F + 0.08F * Mth.sin(x * 0.4F + t * 0.3F));
        float ang = s * Mth.PI * 1.15F;   // 0 → 約 207°（巻きこむ）
        float r = H * 0.5F;
        float z = -2.5F * (1 - s) - Mth.sin(ang) * r * 0.9F + s * 1.5F;
        float y = (1 - Mth.cos(ang)) * r;
        return new float[]{z, y};
    }

    @Override
    public ResourceLocation getTextureLocation(HydraWave e) {
        return HydraGeyserRenderer.WATER;
    }
}
