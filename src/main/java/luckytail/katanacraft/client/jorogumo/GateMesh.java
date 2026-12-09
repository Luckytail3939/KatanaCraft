package luckytail.katanacraft.client.jorogumo;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 空の門の本体（ゲートオブバビロン風の、波打つ立体の門）。下向きに開く。
 *  1) 穴の奥: 上へすぼまっていく漏斗。黒から紫へ、渦を巻く光の筋が奥へ吸い込まれていく
 *  2) 水面: 中心から外へ広がる波紋で上下に波打つ、半透明の紫の膜（光の向きで陰影）
 *  3) 縁の歪み: 縁の外側の空間が、暗い帯と淡い光の縞で揺らめいてねじれる（外ほど薄く）
 *  縁そのものも、いくつかの波でうねって、きれいな円にならない。
 */
public final class GateMesh {
    private GateMesh() {}

    /** 一度に見える波紋の数 */
    public static final int WAVES = 4;
    private static final float WAVE_SPEED = 0.022F; // 1tick に波紋が進む割合（半径に対して）
    private static final Vec3 LIGHT = new Vec3(0.3, -1.0, 0.4).normalize(); // 下から見るので下からの光

    /** 縁のうねり（半径の倍率） */
    public static float wobble(float a, float now, int k) {
        return 1F + 0.045F * Mth.sin(5F * a + now * 0.11F + k) + 0.03F * Mth.sin(9F * a - now * 0.17F + k * 2F)
                + 0.02F * Mth.sin(2F * a + now * 0.05F);
    }

    /** 波紋 j の今の半径 */
    public static float crest(float R, float now, int k, int j) {
        float ph = (now * WAVE_SPEED + k * 0.27F + j / (float) WAVES) % 1F;
        return R * ph;
    }

    /** 水面の高さ（上＝穴の奥へ）。中心ほど奥へくぼみ、波紋で上下する */
    public static double height(float r, float a, float R, float now, int k) {
        if (R <= 1e-3F) return 0;
        float f = Mth.clamp(r / R, 0F, 1.2F);
        double bowl = 0.18 * R * (1 - f * f); // 奥へのくぼみ（浅く）
        double wave = 0;
        float ph = now * WAVE_SPEED + k * 0.27F;
        // 外へ進む波（峰は crest() と一致する）
        wave += Math.cos((f - ph) * WAVES * Mth.TWO_PI) * 0.07 * R * Math.sin(Math.min(1F, f) * Mth.PI);
        wave += 0.015 * R * Math.sin(3 * a + now * 0.09 + f * 6);
        return bowl + wave;
    }

    public static void draw(Matrix4f m, VertexConsumer vc, Vec3 o, float R, float open, float now, int k, Vec3 unused) {
        if (R < 0.05F) return;
        int NS = 40;
        funnel(m, vc, o, R, open, now, k, NS);
        membrane(m, vc, o, R, open, now, k, NS);
        distortion(m, vc, o, R, open, now, k, NS);
    }

    // ------------------------------------------------------------------ 穴の奥

    private static void funnel(Matrix4f m, VertexConsumer vc, Vec3 o, float R, float open, float now, int k, int NS) {
        int NY = 8;
        double depth = 0.38 * R; // 横から見て厚みが目立たない浅さ。奥行きは暗さと渦の筋で見せる
        for (int iy = 0; iy < NY; iy++) {
            float v0 = iy / (float) NY, v1 = (iy + 1) / (float) NY;
            for (int is = 0; is < NS; is++) {
                float a0 = is / (float) NS * Mth.TWO_PI, a1 = (is + 1) / (float) NS * Mth.TWO_PI;
                Vec3 p00 = fpt(o, R, depth, v0, a0, now, k), p01 = fpt(o, R, depth, v0, a1, now, k);
                Vec3 p11 = fpt(o, R, depth, v1, a1, now, k), p10 = fpt(o, R, depth, v1, a0, now, k);
                float[] c0 = fcol(v0, a0, now, k), c1 = fcol(v0, a1, now, k), c2 = fcol(v1, a1, now, k), c3 = fcol(v1, a0, now, k);
                v(m, vc, p00, c0, 0.97F * open);
                v(m, vc, p01, c1, 0.97F * open);
                v(m, vc, p11, c2, 0.97F * open);
                v(m, vc, p10, c3, 0.97F * open);
            }
        }
        // 奥の底（いちばん暗い）
        float rb = fr(1F) * R;
        for (int is = 0; is < NS; is++) {
            float a0 = is / (float) NS * Mth.TWO_PI, a1 = (is + 1) / (float) NS * Mth.TWO_PI;
            Vec3 c = o.add(0, depth, 0);
            float[] col = {0.01F, 0F, 0.02F};
            v(m, vc, c, col, open);
            v(m, vc, c.add(Mth.cos(a0) * rb, 0, Mth.sin(a0) * rb), col, open);
            v(m, vc, c.add(Mth.cos(a1) * rb, 0, Mth.sin(a1) * rb), col, open);
            v(m, vc, c, col, open);
        }
    }

    /** 漏斗の半径の割合（奥ほどすぼまる） */
    private static float fr(float v) {
        return 1F - 0.35F * v * v; // ほとんどすぼまらない皿形
    }

    private static Vec3 fpt(Vec3 o, float R, double depth, float v, float a, float now, int k) {
        float rr = R * fr(v) * (v < 0.05F ? wobble(a, now, k) : 1F + (wobble(a, now, k) - 1F) * (1F - v));
        float tw = a + v * 0.8F; // 奥へ行くほどねじれる
        return o.add(Mth.cos(tw) * rr, depth * v, Mth.sin(tw) * rr);
    }

    private static float[] fcol(float v, float a, float now, int k) {
        // 奥へ吸い込まれていく渦の筋
        float s = Mth.sin(6F * a + v * 9F - now * 0.25F + k);
        float streak = (float) Math.pow(Math.max(0, s), 6) * (1F - v) * 0.6F;
        float base = (1F - v) * 0.1F;
        return new float[] {base * 0.8F + streak * 0.7F, base * 0.15F + streak * 0.35F, base * 1.3F + streak * 1F};
    }

    // ------------------------------------------------------------------ 波打つ水面

    private static void membrane(Matrix4f m, VertexConsumer vc, Vec3 o, float R, float open, float now, int k, int NS) {
        int NR = 12;
        for (int ir = 0; ir < NR; ir++) {
            float f0 = ir / (float) NR, f1 = (ir + 1) / (float) NR;
            for (int is = 0; is < NS; is++) {
                float a0 = is / (float) NS * Mth.TWO_PI, a1 = (is + 1) / (float) NS * Mth.TWO_PI;
                Vec3 p00 = mpt(o, R, f0, a0, now, k), p01 = mpt(o, R, f0, a1, now, k);
                Vec3 p11 = mpt(o, R, f1, a1, now, k), p10 = mpt(o, R, f1, a0, now, k);
                // 面の向きで陰影（波の斜面が光る）
                Vec3 n = p01.subtract(p00).cross(p10.subtract(p00));
                if (n.lengthSqr() < 1e-9) n = new Vec3(0, -1, 0);
                n = n.normalize();
                if (n.y > 0) n = n.scale(-1);
                float lit = (float) Math.max(0, n.dot(LIGHT));
                float spec = (float) Math.pow(lit, 12);
                float fm = (f0 + f1) * 0.5F;
                float[] c = {0.22F + 0.45F * lit + 0.5F * spec, 0.04F + 0.2F * lit + 0.45F * spec, 0.45F + 0.4F * lit + 0.5F * spec};
                float al = (0.42F + 0.45F * fm) * open; // 中ほど透けて、奥が見える
                v(m, vc, p00, c, al);
                v(m, vc, p01, c, al);
                v(m, vc, p11, c, al);
                v(m, vc, p10, c, al);
            }
        }
    }

    private static Vec3 mpt(Vec3 o, float R, float f, float a, float now, int k) {
        float rr = R * f * wobble(a, now, k);
        return o.add(Mth.cos(a) * rr, height(rr, a, R, now, k) - 0.02, Mth.sin(a) * rr);
    }

    // ------------------------------------------------------------------ 縁の空間の歪み

    private static void distortion(Matrix4f m, VertexConsumer vc, Vec3 o, float R, float open, float now, int k, int NS) {
        int NR = 6;
        float outer = 0.75F; // 縁から外へ R*0.75 まで
        for (int ir = 0; ir < NR; ir++) {
            float g0 = ir / (float) NR, g1 = (ir + 1) / (float) NR;
            for (int is = 0; is < NS; is++) {
                float a0 = is / (float) NS * Mth.TWO_PI, a1 = (is + 1) / (float) NS * Mth.TWO_PI;
                Vec3 p00 = dpt(o, R, outer, g0, a0, now, k), p01 = dpt(o, R, outer, g0, a1, now, k);
                Vec3 p11 = dpt(o, R, outer, g1, a1, now, k), p10 = dpt(o, R, outer, g1, a0, now, k);
                float[] c0 = dcol(g0, a0, now, k), c1 = dcol(g0, a1, now, k), c2 = dcol(g1, a1, now, k), c3 = dcol(g1, a0, now, k);
                v(m, vc, p00, c0, dal(g0) * open);
                v(m, vc, p01, c1, dal(g0) * open);
                v(m, vc, p11, c2, dal(g1) * open);
                v(m, vc, p10, c3, dal(g1) * open);
            }
        }
    }

    /** 外ほど薄く（縁ぎわは濃い影で、穴の縁が深く見える） */
    private static float dal(float g) {
        return 0.7F * (1F - g) * (1F - g);
    }

    private static Vec3 dpt(Vec3 o, float R, float outer, float g, float a, float now, int k) {
        // 外へ流れながら、ねじれる
        float tw = a + (1F - g) * 0.35F * Mth.sin(now * 0.07F + k) + g * 0.2F;
        float rr = R * (wobble(a, now, k) + outer * g) * (1F + 0.03F * Mth.sin(a * 7F - now * 0.2F + g * 5F));
        double h = height(R * wobble(a, now, k), a, R, now, k) * (1F - g) + 0.05 * R * g * Mth.sin(g * 8F - now * 0.15F + a * 3F);
        return o.add(Mth.cos(tw) * rr, h - 0.03, Mth.sin(tw) * rr);
    }

    private static float[] dcol(float g, float a, float now, int k) {
        // 外へ流れる淡い光の縞（空間がゆがんで光が曲がるように）
        float band = (float) Math.pow(Math.max(0, Mth.sin(g * 14F - now * 0.3F + Mth.sin(a * 4F + k) * 1.2F)), 4);
        float dark = 1F - g;
        return new float[] {0.05F * dark + 0.55F * band, 0.0F + 0.3F * band, 0.1F * dark + 0.75F * band};
    }

    private static void v(Matrix4f m, VertexConsumer vc, Vec3 p, float[] c, float a) {
        vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(Math.min(1F, c[0]), Math.min(1F, c[1]), Math.min(1F, c[2]), Mth.clamp(a, 0F, 1F))
                .endVertex();
    }
}
