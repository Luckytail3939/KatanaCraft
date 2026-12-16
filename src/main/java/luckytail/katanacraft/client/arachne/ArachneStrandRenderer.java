package luckytail.katanacraft.client.arachne;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.client.raiju.RaijuFx;
import luckytail.katanacraft.client.ult.FxTypes;
import luckytail.katanacraft.entity.arachne.ArachneStrand;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * アラクネの糸: ピンと張った、白く光る細い糸（黒い縁取り）。
 * 1本に見えて、細い糸が数本より合わさっている。光の粒が糸の上を走る。
 *  設置の糸は、紫の毒の滴が伝う。降りる糸はいちばん細い。
 */
public class ArachneStrandRenderer extends EntityRenderer<ArachneStrand> {
    public ArachneStrandRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public boolean shouldRender(ArachneStrand e, Frustum f, double x, double y, double z) {
        return f.isVisible(e.getBoundingBoxForCulling());
    }

    @Override
    public void render(ArachneStrand e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
        float t = e.tickCount + partial;
        // 張る瞬間: 一端から一気に伸びる
        float grow = Mth.clamp(t / 4F, 0F, 1F);
        Vec3 a = Vec3.ZERO;
        Vec3 full = e.end().subtract(e.position());
        Vec3 b = full.scale(grow);
        int k = e.kind();
        float w = switch (k) {
            case ArachneStrand.KIND_ANCHOR -> 0.032F;
            case ArachneStrand.KIND_DROP -> 0.012F;
            default -> 0.024F;
        };
        // 黒い縁取り
        VertexConsumer dark = buf.getBuffer(FxTypes.DARK);
        RaijuFx.bolt(ps.last(), dark, a, b, 0, w * 2.6F, 1, 0F, 0.0F, 0.0F, 0.02F, 0.55F);
        VertexConsumer glow = buf.getBuffer(FxTypes.GLOW);
        // ふわっとした光
        RaijuFx.bolt(ps.last(), glow, a, b, 0, w * 3.5F, 1, 0F, 0.55F, 0.5F, 0.7F, 0.12F);
        // より合わさった細い糸（ほんの少しずつずらす）
        Vec3 side = b.cross(new Vec3(0, 1, 0));
        if (side.lengthSqr() < 1e-6) side = new Vec3(1, 0, 0);
        side = side.normalize().scale(w * 0.9);
        Vec3 up = side.cross(b).normalize().scale(w * 0.9);
        RaijuFx.bolt(ps.last(), glow, a, b, 0, w * 0.5F, 1, 0F, 1F, 1F, 1F, 0.95F);
        RaijuFx.bolt(ps.last(), glow, a.add(side), b.add(side), 0, w * 0.25F, 1, 0F, 0.9F, 0.9F, 1F, 0.55F);
        RaijuFx.bolt(ps.last(), glow, a.add(up), b.add(up), 0, w * 0.25F, 1, 0F, 0.9F, 0.9F, 1F, 0.55F);
        // 張る瞬間の、先端の光
        if (grow < 1F) RaijuFx.spark(ps.last(), glow, b, 0.18F, 1F);
        // 糸の上を走る光
        float len = (float) full.length();
        if (len > 0.5F) {
            int n = Math.max(1, (int) (len / 8F));
            for (int i = 0; i < n; i++) {
                float u = ((t * 0.6F / len) + i / (float) n + e.getId() * 0.137F) % 1F;
                if (u > grow) continue;
                RaijuFx.spark(ps.last(), glow, full.scale(u), w * 2.5F, 0.7F);
            }
        }
        if (k == ArachneStrand.KIND_TRAP) {
            float u = (t * 0.03F) % 1F;
            RaijuFx.spark(ps.last(), glow, full.scale(u * grow), 0.09F, 0.7F + 0.3F * Mth.sin(t * 0.3F));
        }
    }

    @Override
    public ResourceLocation getTextureLocation(ArachneStrand e) {
        return ResourceLocation.fromNamespaceAndPath("minecraft", "textures/misc/white.png");
    }
}
