package luckytail.katanacraft.client.hraesvelgr;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.Katanacraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** 冥蜘蛛の糸の縄（鍵縄）。十字に組んだ細い帯で、少したわませて描く */
public final class RopeRender {
    private RopeRender() {}

    private static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/hraesvelgr/rope.png");
    private static final float W = 0.05F;
    private static final int SEG = 16;

    /** a から b へ（どちらも PoseStack の原点からの位置）。sag はたわみ（長さに対する割合） */
    public static void draw(PoseStack ps, MultiBufferSource buf, Vec3 a, Vec3 b, int light, double sag) {
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(TEX));
        Matrix4f m = ps.last().pose();
        Matrix3f n = ps.last().normal();
        Vec3 d = b.subtract(a);
        double len = d.length();
        if (len < 1e-3) return;
        Vec3 dir = d.scale(1 / len);
        // 縄に直角な2つの向き
        Vec3 side = dir.cross(new Vec3(0, 1, 0));
        if (side.lengthSqr() < 1e-4) side = new Vec3(1, 0, 0);
        side = side.normalize();
        Vec3 up = side.cross(dir).normalize();
        for (int band = 0; band < 2; band++) {
            Vec3 w = (band == 0 ? side : up).scale(W);
            for (int i = 0; i < SEG; i++) {
                float t0 = (float) i / SEG, t1 = (float) (i + 1) / SEG;
                Vec3 p0 = point(a, d, len, sag, t0), p1 = point(a, d, len, sag, t1);
                float v0 = (float) (t0 * len * 2), v1 = (float) (t1 * len * 2);
                vert(vc, m, n, p0.subtract(w), 0, v0, light);
                vert(vc, m, n, p0.add(w), 1, v0, light);
                vert(vc, m, n, p1.add(w), 1, v1, light);
                vert(vc, m, n, p1.subtract(w), 0, v1, light);
            }
        }
    }

    private static Vec3 point(Vec3 a, Vec3 d, double len, double sag, float t) {
        double s = Mth.sin((float) (t * Math.PI)) * sag * len;
        return a.add(d.scale(t)).add(0, -s, 0);
    }

    private static void vert(VertexConsumer vc, Matrix4f m, Matrix3f n, Vec3 p, float u, float v, int light) {
        vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(255, 255, 255, 255).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, 0, 1, 0).endVertex();
    }
}
