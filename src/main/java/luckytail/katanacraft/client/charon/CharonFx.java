package luckytail.katanacraft.client.charon;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.Katanacraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** カロンの光もの（ビーム・地面の予告の輪）を描く道具 */
public final class CharonFx {
    private CharonFx() {}

    static final ResourceLocation BEAM = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/charon/beam.png");
    static final ResourceLocation RING = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/charon/ring.png");
    static final ResourceLocation WATER = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/charon/water.png");

    /** from から dir の向きへ、ブロックに当たるまでのビーム（描く原点は org。太さ w） */
    static Vec3 beam(Entity e, PoseStack ps, MultiBufferSource buf, Vec3 org, Vec3 from, Vec3 dir, double max, float w, float time) {
        Vec3 far = from.add(dir.scale(max));
        BlockHitResult bh = e.level().clip(new ClipContext(from, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
        Vec3 end = bh.getType() == HitResult.Type.MISS ? far : bh.getLocation();
        float scroll = time * 0.15F % 1F;
        VertexConsumer vc = buf.getBuffer(RenderType.energySwirl(BEAM, 0, -scroll));
        Vec3 a = from.subtract(org), b = end.subtract(org);
        ribbon(ps, vc, a, b, 1.5F * w, 0.25F, 0.2F, 0.7F, 0.9F);
        ribbon(ps, vc, a, b, 0.85F * w, 0.45F, 0.5F, 1.0F, 1F);
        ribbon(ps, vc, a, b, 0.3F * w, 0.9F, 0.95F, 1.0F, 1F);
        return end;
    }

    /** a から b への、十字に組んだ2枚の帯（幅 w） */
    static void ribbon(PoseStack ps, VertexConsumer vc, Vec3 a, Vec3 b, float w, float r, float g, float bl, float al) {
        Vec3 d = b.subtract(a);
        double len = d.length();
        if (len < 1e-3) return;
        Vec3 dir = d.scale(1 / len);
        Vec3 s1 = dir.cross(new Vec3(0, 1, 0));
        if (s1.lengthSqr() < 1e-4) s1 = new Vec3(1, 0, 0);
        s1 = s1.normalize();
        Vec3 s2 = s1.cross(dir).normalize();
        Matrix4f mat = ps.last().pose();
        Matrix3f nm = ps.last().normal();
        float v1 = (float) (len / 3.0);
        for (Vec3 s : new Vec3[]{s1.scale(w / 2), s2.scale(w / 2)}) {
            v(vc, mat, nm, a.subtract(s), 0, 0, r, g, bl, al);
            v(vc, mat, nm, a.add(s), 1, 0, r, g, bl, al);
            v(vc, mat, nm, b.add(s), 1, v1, r, g, bl, al);
            v(vc, mat, nm, b.subtract(s), 0, v1, r, g, bl, al);
        }
    }

    static void v(VertexConsumer vc, Matrix4f m, Matrix3f n, Vec3 p, float u, float v, float r, float g, float b, float a) {
        vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(r, g, b, a).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(0xF000F0).normal(n, 0, 1, 0).endVertex();
    }

    /** 地面に寝かせた、光る輪（半径 rad, 濃さ a, 回転 spin） */
    static void ring(PoseStack ps, MultiBufferSource buf, float rad, float a, float spin) {
        if (a <= 0.01F) return;
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(RING));
        ps.pushPose();
        ps.translate(0, 0.03, 0);
        ps.mulPose(com.mojang.math.Axis.YP.rotation(spin));
        Matrix4f m = ps.last().pose();
        Matrix3f n = ps.last().normal();
        v(vc, m, n, new Vec3(-rad, 0, -rad), 0, 0, 0.75F, 0.85F, 1F, a);
        v(vc, m, n, new Vec3(-rad, 0, rad), 0, 1, 0.75F, 0.85F, 1F, a);
        v(vc, m, n, new Vec3(rad, 0, rad), 1, 1, 0.75F, 0.85F, 1F, a);
        v(vc, m, n, new Vec3(rad, 0, -rad), 1, 0, 0.75F, 0.85F, 1F, a);
        ps.popPose();
    }
}
