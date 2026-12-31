package luckytail.katanacraft.client.charon;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 第二形態のカロンが逆さに持つオールの、水かきから生える霊気の大鎌の刃。
 * オールの骨の空間（ピクセル。軸 +Y は柄のほう、+X は外側）で三日月を作り、骨の行列で置いて描く。
 * 刃の背（外側の弧）から炎のような霊気がゆらめき、内側の弧（切っ先へ向かう刃）は白く鋭く光る。
 */
public final class CharonScythe {
    private CharonScythe() {}

    /** 刃の背の弧（水かきのまん中 → 外へ張り出して → 柄のほうへ反り返る切っ先） */
    private static final float[] P0 = {1F, 4F}, P1 = {22F, -15F}, P2 = {42F, 8F};
    /** 刃の幅（ピクセル。根もと） */
    private static final float WIDTH = 10F;
    private static final int N = 18;

    private static float[] curve(float s) {
        float u = 1 - s;
        return new float[]{u * u * P0[0] + 2 * u * s * P1[0] + s * s * P2[0], u * u * P0[1] + 2 * u * s * P1[1] + s * s * P2[1]};
    }

    /** 弧の内側（反り返る側）を向く、単位の向き */
    private static float[] inward(float s) {
        float u = 1 - s;
        float dx = 2 * u * (P1[0] - P0[0]) + 2 * s * (P2[0] - P1[0]);
        float dy = 2 * u * (P1[1] - P0[1]) + 2 * s * (P2[1] - P1[1]);
        float l = Mth.sqrt(dx * dx + dy * dy);
        // 進む向きを左へ 90 度（弧は左回りに反る）
        return new float[]{-dy / l, dx / l};
    }

    /**
     * 刃を描く。
     * @param bone  骨の空間 → 描く原点（ps の今の位置）の空間への行列（ブロック単位）
     * @param tipPx 水かきの先（骨の空間のピクセル。x は GeckoLib の焼いた向き）
     * @param a     濃さ（0..1）
     * @param grow  大きさ（0..1。生える時）
     */
    public static void draw(PoseStack ps, MultiBufferSource buf, Matrix4f bone, Vector3f tipPx, float time, float a, float grow) {
        if (a <= 0.01F || grow <= 0.01F) return;
        float flick = 0.88F + 0.12F * Mth.sin(time * 1.7F) * Mth.sin(time * 0.63F + 1F);
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(CharonFx.BEAM));
        Matrix4f m = ps.last().pose();
        Matrix3f nm = ps.last().normal();
        // 外の霊気（大きく、薄く、ゆらめく）→ 刃の体 → 白く光る刃先
        layer(vc, m, nm, bone, tipPx, time, grow, 1.0F, 3.4F, true, 0.25F, 0.18F, 0.85F, 0.55F * a * flick);
        layer(vc, m, nm, bone, tipPx, time, grow, 1.0F, 0.6F, false, 0.45F, 0.42F, 1.0F, 0.95F * a);
        edge(vc, m, nm, bone, tipPx, time, grow, 0.85F, 0.9F, 1.0F, a);
    }

    /** 三日月の帯。pad は外へふくらませる量（ピクセル）、fire は背の炎のゆらめき */
    private static void layer(VertexConsumer vc, Matrix4f m, Matrix3f nm, Matrix4f bone, Vector3f tip, float time, float grow,
                              float wk, float pad, boolean fire, float r, float g, float b, float al) {
        Vector3f[] back = new Vector3f[N + 1], in = new Vector3f[N + 1];
        for (int i = 0; i <= N; i++) {
            float s = i / (float) N;
            float[] c = curve(s), n = inward(s);
            float w = WIDTH * wk * (float) Math.pow(1 - s, 0.7) + 0.4F;
            float f = fire ? pad * (0.7F + 0.6F * Mth.sin(time * 0.9F - s * 9F) * Mth.sin(time * 0.37F + s * 5F)) : pad;
            // 背は外へ、刃は内へ、少しずつふくらませる
            float bx = c[0] - n[0] * f, by = c[1] - n[1] * f;
            float ix = c[0] + n[0] * (w + pad * 0.5F), iy = c[1] + n[1] * (w + pad * 0.5F);
            back[i] = pt(bone, tip, bx * grow, by * grow);
            in[i] = pt(bone, tip, ix * grow, iy * grow);
        }
        for (int i = 0; i < N; i++) {
            float v0 = i / (float) N, v1 = (i + 1) / (float) N;
            float a0 = al * fade(v0), a1 = al * fade(v1);
            quad(vc, m, nm, back[i], in[i], in[i + 1], back[i + 1], v0, v1, r, g, b, a0, a1);
        }
    }

    /** 内側の刃先（細く白い光） */
    private static void edge(VertexConsumer vc, Matrix4f m, Matrix3f nm, Matrix4f bone, Vector3f tip, float time, float grow,
                             float r, float g, float b, float al) {
        Vector3f[] o = new Vector3f[N + 1], i2 = new Vector3f[N + 1];
        for (int i = 0; i <= N; i++) {
            float s = i / (float) N;
            float[] c = curve(s), n = inward(s);
            float w = WIDTH * (float) Math.pow(1 - s, 0.7) + 0.4F;
            float ex = c[0] + n[0] * w, ey = c[1] + n[1] * w;
            float h = 0.9F * (1 - s * 0.6F);
            o[i] = pt(bone, tip, (ex - n[0] * h) * grow, (ey - n[1] * h) * grow);
            i2[i] = pt(bone, tip, (ex + n[0] * h * 0.4F) * grow, (ey + n[1] * h * 0.4F) * grow);
        }
        for (int i = 0; i < N; i++) {
            float v0 = i / (float) N, v1 = (i + 1) / (float) N;
            quad(vc, m, nm, o[i], i2[i], i2[i + 1], o[i + 1], v0, v1, r, g, b, al * fade(v0), al * fade(v1));
        }
    }

    /** 根もとは水かきに溶けこみ、切っ先は細く消える */
    private static float fade(float s) {
        return Mth.clamp(s * 6F, 0F, 1F) * (1F - 0.6F * s * s);
    }

    /** 骨の空間（水かきの先からのピクセル。+Y は柄のほう、+X は外側）→ 描く空間 */
    private static Vector3f pt(Matrix4f bone, Vector3f tip, float x, float y) {
        return bone.transformPosition(new Vector3f((tip.x + x) / 16F, (tip.y + y) / 16F, tip.z / 16F));
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f nm, Vector3f a, Vector3f b, Vector3f c, Vector3f d,
                             float v0, float v1, float r, float g, float bl, float al0, float al1) {
        // 表と裏（どちらから見ても光る）
        v(vc, m, nm, a, 0, v0, r, g, bl, al0);
        v(vc, m, nm, b, 1, v0, r, g, bl, al0);
        v(vc, m, nm, c, 1, v1, r, g, bl, al1);
        v(vc, m, nm, d, 0, v1, r, g, bl, al1);
        v(vc, m, nm, d, 0, v1, r, g, bl, al1);
        v(vc, m, nm, c, 1, v1, r, g, bl, al1);
        v(vc, m, nm, b, 1, v0, r, g, bl, al0);
        v(vc, m, nm, a, 0, v0, r, g, bl, al0);
    }

    private static void v(VertexConsumer vc, Matrix4f m, Matrix3f n, Vector3f p, float u, float v, float r, float g, float b, float a) {
        vc.vertex(m, p.x, p.y, p.z).color(r, g, b, a).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(0xF000F0).normal(n, 0, 1, 0).endVertex();
    }
}
