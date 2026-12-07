package luckytail.katanacraft.client.goku;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.Katanacraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 極磁雷葬で磁力に引き寄せられる岩（ゴツゴツした多面体）。
 * 二十面体を細かく割り、頂点を乱数で押し引きして作る。形は数種類を最初に一度だけ作る。
 * 暗い磁鉄の岩肌に、ひびの中を紫の雷が走る（光る筋は別の描き方で重ねる）。
 */
public final class MagnetRocks {
    private MagnetRocks() {}

    private static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/fx/magnet_rock.png");
    private static final ResourceLocation GLOW = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/fx/magnet_rock_glow.png");

    private static final int VARIANTS = 6;
    /** 形ごとの三角形（9つずつ: 頂点3つ × xyz） */
    private static final List<float[]>[] SHAPES = build();

    @SuppressWarnings("unchecked")
    private static List<float[]>[] build() {
        List<float[]>[] out = new List[VARIANTS];
        float t = (1F + (float) Math.sqrt(5)) / 2F;
        float[][] v0 = {
                {-1, t, 0}, {1, t, 0}, {-1, -t, 0}, {1, -t, 0},
                {0, -1, t}, {0, 1, t}, {0, -1, -t}, {0, 1, -t},
                {t, 0, -1}, {t, 0, 1}, {-t, 0, -1}, {-t, 0, 1}};
        int[][] f0 = {
                {0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11},
                {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6}, {7, 1, 8},
                {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9},
                {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}};
        for (int s = 0; s < VARIANTS; s++) {
            Random r = new Random(9173L * (s + 1));
            // 1回だけ細かく割る（80面）
            List<Vector3f> verts = new ArrayList<>();
            List<int[]> faces = new ArrayList<>();
            for (float[] v : v0) verts.add(new Vector3f(v[0], v[1], v[2]).normalize());
            java.util.Map<Long, Integer> mid = new java.util.HashMap<>();
            for (int[] f : f0) {
                int a = midpoint(verts, mid, f[0], f[1]), b = midpoint(verts, mid, f[1], f[2]), c = midpoint(verts, mid, f[2], f[0]);
                faces.add(new int[] {f[0], a, c});
                faces.add(new int[] {f[1], b, a});
                faces.add(new int[] {f[2], c, b});
                faces.add(new int[] {a, b, c});
            }
            // ゴツゴツさせる: 頂点ごとに押し引き＋全体を少し潰す・伸ばす
            float sx = 0.8F + r.nextFloat() * 0.5F, sy = 0.65F + r.nextFloat() * 0.45F, sz = 0.8F + r.nextFloat() * 0.5F;
            for (Vector3f v : verts) {
                float k = 0.72F + r.nextFloat() * 0.42F;
                v.mul(k * sx, k * sy, k * sz);
            }
            // 削いだような平らな面を数か所
            for (int cut = 0; cut < 3; cut++) {
                Vector3f n = new Vector3f(r.nextFloat() - 0.5F, r.nextFloat() - 0.5F, r.nextFloat() - 0.5F).normalize();
                float d = 0.55F + r.nextFloat() * 0.2F;
                for (Vector3f v : verts) {
                    float p = v.dot(n);
                    if (p > d) v.sub(new Vector3f(n).mul(p - d));
                }
            }
            List<float[]> tris = new ArrayList<>();
            for (int[] f : faces) {
                Vector3f a = verts.get(f[0]), b = verts.get(f[1]), c = verts.get(f[2]);
                tris.add(new float[] {a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z});
            }
            out[s] = tris;
        }
        return out;
    }

    private static int midpoint(List<Vector3f> verts, java.util.Map<Long, Integer> cache, int i, int j) {
        long key = i < j ? ((long) i << 32) | j : ((long) j << 32) | i;
        Integer hit = cache.get(key);
        if (hit != null) return hit;
        Vector3f m = new Vector3f(verts.get(i)).add(verts.get(j)).mul(0.5F).normalize();
        verts.add(m);
        cache.put(key, verts.size() - 1);
        return verts.size() - 1;
    }

    /** 岩を1つ描く（ps は岩の中心・大きさ・回転を適用済み） */
    public static void render(PoseStack ps, MultiBufferSource buf, int variant, int light, float glow) {
        List<float[]> tris = SHAPES[Math.floorMod(variant, VARIANTS)];
        Matrix4f m = ps.last().pose();
        Matrix3f nm = ps.last().normal();
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(TEX));
        emit(vc, m, nm, tris, light, 1F, 1F, 1F, 1F);
        if (glow > 0.01F) {
            VertexConsumer g = buf.getBuffer(RenderType.eyes(GLOW));
            emit(g, m, nm, tris, LightTexture.FULL_BRIGHT, glow, glow, glow, 1F);
        }
    }

    private static void emit(VertexConsumer vc, Matrix4f m, Matrix3f nm, List<float[]> tris, int light, float r, float g, float b, float a) {
        for (float[] t : tris) {
            Vector3f e1 = new Vector3f(t[3] - t[0], t[4] - t[1], t[5] - t[2]);
            Vector3f e2 = new Vector3f(t[6] - t[0], t[7] - t[1], t[8] - t[2]);
            Vector3f n = e1.cross(e2).normalize();
            // 面の向きに合わせた平面投影で UV を決める（三面投影）
            float ax = Math.abs(n.x), ay = Math.abs(n.y), az = Math.abs(n.z);
            for (int k = 0; k < 4; k++) {
                int i = Math.min(k, 2) * 3; // 三角形を四角形として送る（最後の頂点を重ねる）
                float x = t[i], y = t[i + 1], z = t[i + 2];
                float u, v;
                if (ax >= ay && ax >= az) { u = z; v = y; } else if (ay >= az) { u = x; v = z; } else { u = x; v = y; }
                vc.vertex(m, x, y, z).color(r, g, b, a).uv(u * 0.5F + 0.5F, v * 0.5F + 0.5F)
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nm, n.x, n.y, n.z).endVertex();
            }
        }
    }
}
