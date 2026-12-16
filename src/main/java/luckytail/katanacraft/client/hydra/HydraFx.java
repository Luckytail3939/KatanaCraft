package luckytail.katanacraft.client.hydra;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** ヒュドラの弾・弾頭・水球の、マイクラらしい箱の描き方 */
public final class HydraFx {
    private HydraFx() {}

    /** 箱（中心 x,y,z・大きさ・色・Z 軸まわりの回転）。各面にテクスチャ全体 */
    public static void cube(PoseStack ps, VertexConsumer vc, float x, float y, float z, float sx, float sy, float sz,
                            float r, float g, float b, float a, float roll, int light) {
        ps.pushPose();
        ps.translate(x, y, z);
        if (roll != 0) ps.mulPose(Axis.ZP.rotation(roll));
        box(ps.last().pose(), ps.last().normal(), vc, sx / 2, sy / 2, sz / 2, r, g, b, a, light, false, 0x3F);
        ps.popPose();
    }

    /**
     * 輪郭: 少し大きな箱を「裏返して」描く（表を向いた面は消え、外側にはみ出た縁だけが見える）。
     * 裏面を描かない（カリングのある）描き方と組み合わせる。
     */
    public static void hull(PoseStack ps, VertexConsumer vc, float x, float y, float z, float sx, float sy, float sz,
                            float r, float g, float b, float roll, int light) {
        ps.pushPose();
        ps.translate(x, y, z);
        if (roll != 0) ps.mulPose(Axis.ZP.rotation(roll));
        box(ps.last().pose(), ps.last().normal(), vc, sx / 2, sy / 2, sz / 2, r, g, b, 1F, light, true, 0x3F);
        ps.popPose();
    }

    /**
     * 箱の面を描く。faces は描く面のビット（1:+Z 2:-Z 4:+X 8:-X 16:+Y 32:-Y）。flip で裏返す
     */
    public static void box(Matrix4f m, Matrix3f n, VertexConsumer vc, float hx, float hy, float hz,
                           float r, float g, float b, float a, int light, boolean flip, int faces) {
        if ((faces & 1) != 0) face(m, n, vc, r, g, b, a, light, 0, 0, 1, flip, -hx, -hy, hz, hx, -hy, hz, hx, hy, hz, -hx, hy, hz);
        if ((faces & 2) != 0) face(m, n, vc, r, g, b, a, light, 0, 0, -1, flip, hx, -hy, -hz, -hx, -hy, -hz, -hx, hy, -hz, hx, hy, -hz);
        if ((faces & 4) != 0) face(m, n, vc, r, g, b, a, light, 1, 0, 0, flip, hx, -hy, hz, hx, -hy, -hz, hx, hy, -hz, hx, hy, hz);
        if ((faces & 8) != 0) face(m, n, vc, r, g, b, a, light, -1, 0, 0, flip, -hx, -hy, -hz, -hx, -hy, hz, -hx, hy, hz, -hx, hy, -hz);
        if ((faces & 16) != 0) face(m, n, vc, r * 1.05F, g * 1.05F, b * 1.05F, a, light, 0, 1, 0, flip, -hx, hy, hz, hx, hy, hz, hx, hy, -hz, -hx, hy, -hz);
        if ((faces & 32) != 0) face(m, n, vc, r * 0.75F, g * 0.75F, b * 0.75F, a, light, 0, -1, 0, flip, -hx, -hy, -hz, hx, -hy, -hz, hx, -hy, hz, -hx, -hy, hz);
    }

    /** 中心をずらした箱の面（水球の箱をまとめて描く時に使う） */
    public static void boxAt(Matrix4f m, Matrix3f n, VertexConsumer vc, float cx, float cy, float cz, float h,
                             float r, float g, float b, float a, int light, int faces) {
        float x0 = cx - h, x1 = cx + h, y0 = cy - h, y1 = cy + h, z0 = cz - h, z1 = cz + h;
        if ((faces & 1) != 0) face(m, n, vc, r, g, b, a, light, 0, 0, 1, false, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        if ((faces & 2) != 0) face(m, n, vc, r, g, b, a, light, 0, 0, -1, false, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
        if ((faces & 4) != 0) face(m, n, vc, r, g, b, a, light, 1, 0, 0, false, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
        if ((faces & 8) != 0) face(m, n, vc, r, g, b, a, light, -1, 0, 0, false, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        if ((faces & 16) != 0) face(m, n, vc, r * 1.08F, g * 1.08F, b * 1.08F, a, light, 0, 1, 0, false, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
        if ((faces & 32) != 0) face(m, n, vc, r * 0.8F, g * 0.8F, b * 0.8F, a, light, 0, -1, 0, false, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
    }

    private static void face(Matrix4f m, Matrix3f n, VertexConsumer vc, float r, float g, float b, float a, int light,
                             float nx, float ny, float nz, boolean flip,
                             float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3) {
        r = Math.min(1F, r);
        g = Math.min(1F, g);
        b = Math.min(1F, b);
        if (flip) {
            v(vc, m, n, x3, y3, z3, 0F, 0F, r, g, b, a, light, -nx, -ny, -nz);
            v(vc, m, n, x2, y2, z2, 1F, 0F, r, g, b, a, light, -nx, -ny, -nz);
            v(vc, m, n, x1, y1, z1, 1F, 1F, r, g, b, a, light, -nx, -ny, -nz);
            v(vc, m, n, x0, y0, z0, 0F, 1F, r, g, b, a, light, -nx, -ny, -nz);
        } else {
            v(vc, m, n, x0, y0, z0, 0F, 1F, r, g, b, a, light, nx, ny, nz);
            v(vc, m, n, x1, y1, z1, 1F, 1F, r, g, b, a, light, nx, ny, nz);
            v(vc, m, n, x2, y2, z2, 1F, 0F, r, g, b, a, light, nx, ny, nz);
            v(vc, m, n, x3, y3, z3, 0F, 0F, r, g, b, a, light, nx, ny, nz);
        }
    }

    private static void v(VertexConsumer vc, Matrix4f m, Matrix3f n, float x, float y, float z, float u, float vv,
                          float r, float g, float b, float a, int light, float nx, float ny, float nz) {
        vc.vertex(m, x, y, z).color(r, g, b, a).uv(u, vv).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
    }

    /** 画面へ向けた、ふんわりした光の丸（FxTypes.GLOW で描く） */
    public static void glow(Matrix4f m, VertexConsumer vc, float rad, float r, float g, float b, float a) {
        int n = 20;
        for (int i = 0; i < n; i++) {
            float a0 = i * Mth.TWO_PI / n, a1 = (i + 1) * Mth.TWO_PI / n;
            vc.vertex(m, 0, 0, 0).color(r, g, b, a).endVertex();
            vc.vertex(m, Mth.cos(a0) * rad, Mth.sin(a0) * rad, 0).color(r, g, b, 0F).endVertex();
            vc.vertex(m, Mth.cos(a1) * rad, Mth.sin(a1) * rad, 0).color(r, g, b, 0F).endVertex();
            vc.vertex(m, 0, 0, 0).color(r, g, b, a).endVertex();
        }
    }
}
