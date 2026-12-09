package luckytail.katanacraft.client.raiei;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 雷影乱舞の杭（呪術廻戦の「帳」の杭のような形）。
 *  先端から: 長く細い針 → 鍔のような輪 → 首 → 平たく広い頭。
 *  八角の断面を、光の向きで陰影をつけて描く（黒鉄に紫の光）。
 */
public final class StakeMesh {
    private StakeMesh() {}

    private static final int SIDES = 8;
    /** {先端からの割合, 半径} */
    private static final float[][] PROFILE = {
            {0.00F, 0.004F},
            {0.08F, 0.028F},
            {0.66F, 0.075F},
            {0.69F, 0.13F}, // 鍔
            {0.72F, 0.13F},
            {0.74F, 0.075F},
            {0.86F, 0.08F}, // 首
            {0.875F, 0.27F}, // 頭（広く平たい）
            {0.96F, 0.28F},
            {0.99F, 0.19F},
            {1.00F, 0.00F},
    };
    private static final Vec3 LIGHT = new Vec3(0.3, 1.0, 0.45).normalize();

    /**
     * @param tip     先端（カメラ基準）
     * @param dir     先端が向いている向き
     * @param len     杭の長さ
     * @param visible 先端から見えている長さ（門から出てくる途中は短い）
     */
    public static void draw(Matrix4f m, VertexConsumer vc, Vec3 tip, Vec3 dir, double len, double visible, float alpha) {
        Vec3 d = dir.normalize();
        Vec3 u = Math.abs(d.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        u = u.cross(d).normalize();
        Vec3 v = d.cross(u).normalize();
        double cut = Math.min(visible, len) / len;
        for (int k = 0; k + 1 < PROFILE.length; k++) {
            float s0 = PROFILE[k][0], s1 = PROFILE[k + 1][0];
            if (s0 >= cut) break;
            float r0 = PROFILE[k][1], r1 = PROFILE[k + 1][1];
            if (s1 > cut) { // 門の中に隠れている部分は描かない
                float f = (float) ((cut - s0) / (s1 - s0));
                r1 = r0 + (r1 - r0) * f;
                s1 = (float) cut;
            }
            Vec3 c0 = tip.subtract(d.scale(s0 * len)), c1 = tip.subtract(d.scale(s1 * len));
            boolean head = k >= 6;
            for (int j = 0; j < SIDES; j++) {
                double a0 = j * Math.PI * 2 / SIDES, a1 = (j + 1) * Math.PI * 2 / SIDES;
                Vec3 n0 = u.scale(Math.cos(a0)).add(v.scale(Math.sin(a0)));
                Vec3 n1 = u.scale(Math.cos(a1)).add(v.scale(Math.sin(a1)));
                Vec3 nm = n0.add(n1).normalize();
                // 面の向き（半径が変わる部分は前後にも傾く）
                Vec3 fn = nm.scale(Math.abs(s1 - s0) * len).add(d.scale(r1 - r0)).normalize();
                float lit = (float) (0.35 + 0.65 * Math.max(0, fn.dot(LIGHT)));
                // 面ごとに少し色を変えて、角を立たせる
                float edge = (j % 2 == 0) ? 1F : 0.82F;
                float rr = (head ? 0.20F : 0.16F) * lit * edge + 0.05F;
                float gg = (head ? 0.17F : 0.14F) * lit * edge + 0.03F;
                float bb = (head ? 0.26F : 0.22F) * lit * edge + 0.09F;
                // 先端に近いほど紫に光る
                float glow = Math.max(0F, 1F - s0 / 0.35F) * 0.5F;
                rr += glow * 0.55F;
                gg += glow * 0.25F;
                bb += glow * 0.9F;
                quad(m, vc, c0.add(n0.scale(r0)), c0.add(n1.scale(r0)), c1.add(n1.scale(r1)), c1.add(n0.scale(r1)), rr, gg, bb, alpha);
            }
        }
    }

    private static void quad(Matrix4f m, VertexConsumer vc, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float r, float g, float bl, float al) {
        v(m, vc, a, r, g, bl, al);
        v(m, vc, b, r, g, bl, al);
        v(m, vc, c, r, g, bl, al);
        v(m, vc, d, r, g, bl, al);
    }

    private static void v(Matrix4f m, VertexConsumer vc, Vec3 p, float r, float g, float b, float a) {
        vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(Math.min(1F, r), Math.min(1F, g), Math.min(1F, b), a).endVertex();
    }
}
