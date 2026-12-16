package luckytail.katanacraft.client.arachne;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ult.FxTypes;
import luckytail.katanacraft.entity.arachne.ArachneVenom;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * アラクネの毒液の見た目（マイクラらしい、カクカクした箱の集まり）。
 * 飛ぶ向きへとがった弾の形: 先の小さな箱・毒の塊の本体（くるくる回る）・まわりにまとわりつく毒のしずく。
 * 後ろへは、だんだん小さくなる箱が揺れながら尾を引いて、なびく。うっすら緑に光る。
 */
public class ArachneVenomRenderer extends EntityRenderer<ArachneVenom> {
    private static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/arachne/venom.png");

    public ArachneVenomRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(ArachneVenom e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
        float t = e.tickCount + partial;
        Vec3 v = e.getDeltaMovement();
        float fYaw = (float) Math.atan2(v.x, v.z), fPitch = (float) Math.atan2(v.y, Math.sqrt(v.x * v.x + v.z * v.z));
        int full = LightTexture.FULL_BRIGHT;

        ps.pushPose();
        ps.translate(0, e.getBbHeight() * 0.5, 0);
        // うっすらした光（画面へ向けた丸）
        ps.pushPose();
        ps.mulPose(entityRenderDispatcher.cameraOrientation());
        glow(ps.last().pose(), buf.getBuffer(FxTypes.GLOW), 0.55F + 0.05F * Mth.sin(t * 0.8F));
        ps.popPose();

        // 飛ぶ向きへ（+Z が前）
        ps.mulPose(Axis.YP.rotation(fYaw));
        ps.mulPose(Axis.XP.rotation(-fPitch));
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(TEX));

        // 尾: 後ろへだんだん小さく、揺れてなびく
        for (int k = 1; k <= 6; k++) {
            float s = 0.24F * (1F - k * 0.13F);
            float z = -0.12F - k * 0.15F;
            float x = Mth.sin(t * 0.55F - k * 0.9F) * 0.035F * k;
            float y = Mth.cos(t * 0.47F - k * 0.8F) * 0.03F * k - k * 0.012F;   // 少し垂れる
            float g = 1F - k * 0.07F;
            cube(ps, vc, x, y, z, s, s, s * 1.2F, 0.55F * g, 0.9F * g, 0.45F * g, t * 0.2F + k, full);
        }
        // 本体（くるくる回る毒の塊）
        cube(ps, vc, 0, 0, 0, 0.3F, 0.3F, 0.34F, 1F, 1F, 1F, t * 0.25F, full);
        // 先（とがった弾の頭）
        cube(ps, vc, 0, 0, 0.21F, 0.19F, 0.19F, 0.14F, 1F, 1F, 0.95F, t * 0.25F, full);
        cube(ps, vc, 0, 0, 0.31F, 0.09F, 0.09F, 0.08F, 1F, 1F, 0.95F, 0F, full);
        // まとわりつく毒のしずく（ぷるぷる揺れる）
        for (int i = 0; i < 6; i++) {
            float a = i * Mth.TWO_PI / 6 + t * 0.15F;
            float rr = 0.17F + 0.025F * Mth.sin(t * 0.9F + i * 1.7F);
            float s = 0.09F + 0.03F * ((i * 7) % 3) / 2F;
            float z = -0.05F - 0.06F * (i % 3) + 0.02F * Mth.sin(t * 0.7F + i);
            boolean dark = i % 3 == 2;   // ところどころ黒紫（アラクネの毒）
            cube(ps, vc, Mth.cos(a) * rr, Mth.sin(a) * rr, z, s, s, s * 1.4F,
                    dark ? 0.45F : 0.8F, dark ? 0.25F : 1F, dark ? 0.55F : 0.7F, a, full);
        }
        ps.popPose();
        super.render(e, yaw, partial, ps, buf, light);
    }

    /** 箱（中心 x,y,z・大きさ sx,sy,sz・色・Z 軸まわりの回転） */
    private static void cube(PoseStack ps, VertexConsumer vc, float x, float y, float z, float sx, float sy, float sz,
                             float r, float g, float b, float roll, int light) {
        ps.pushPose();
        ps.translate(x, y, z);
        ps.mulPose(Axis.ZP.rotation(roll));
        Matrix4f m = ps.last().pose();
        Matrix3f n = ps.last().normal();
        float hx = sx / 2, hy = sy / 2, hz = sz / 2;
        // 6面（各面にテクスチャ全体）
        face(m, n, vc, r, g, b, light, 0, 0, 1, -hx, -hy, hz, hx, -hy, hz, hx, hy, hz, -hx, hy, hz);
        face(m, n, vc, r, g, b, light, 0, 0, -1, hx, -hy, -hz, -hx, -hy, -hz, -hx, hy, -hz, hx, hy, -hz);
        face(m, n, vc, r, g, b, light, 1, 0, 0, hx, -hy, hz, hx, -hy, -hz, hx, hy, -hz, hx, hy, hz);
        face(m, n, vc, r, g, b, light, -1, 0, 0, -hx, -hy, -hz, -hx, -hy, hz, -hx, hy, hz, -hx, hy, -hz);
        face(m, n, vc, r * 1.05F, g * 1.05F, b * 1.05F, light, 0, 1, 0, -hx, hy, hz, hx, hy, hz, hx, hy, -hz, -hx, hy, -hz);
        face(m, n, vc, r * 0.75F, g * 0.75F, b * 0.75F, light, 0, -1, 0, -hx, -hy, -hz, hx, -hy, -hz, hx, -hy, hz, -hx, -hy, hz);
        ps.popPose();
    }

    private static void face(Matrix4f m, Matrix3f n, VertexConsumer vc, float r, float g, float b, int light, float nx, float ny, float nz,
                             float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3) {
        r = Math.min(1F, r);
        g = Math.min(1F, g);
        b = Math.min(1F, b);
        vc.vertex(m, x0, y0, z0).color(r, g, b, 1F).uv(0F, 1F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
        vc.vertex(m, x1, y1, z1).color(r, g, b, 1F).uv(1F, 1F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
        vc.vertex(m, x2, y2, z2).color(r, g, b, 1F).uv(1F, 0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
        vc.vertex(m, x3, y3, z3).color(r, g, b, 1F).uv(0F, 0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
    }

    /** うっすらした緑の光 */
    private static void glow(Matrix4f m, VertexConsumer vc, float rad) {
        int n = 16;
        for (int i = 0; i < n; i++) {
            float a0 = i * Mth.TWO_PI / n, a1 = (i + 1) * Mth.TWO_PI / n;
            vc.vertex(m, 0, 0, 0).color(0.45F, 1F, 0.35F, 0.32F).endVertex();
            vc.vertex(m, Mth.cos(a0) * rad, Mth.sin(a0) * rad, 0).color(0.45F, 1F, 0.35F, 0F).endVertex();
            vc.vertex(m, Mth.cos(a1) * rad, Mth.sin(a1) * rad, 0).color(0.45F, 1F, 0.35F, 0F).endVertex();
            vc.vertex(m, 0, 0, 0).color(0.45F, 1F, 0.35F, 0.32F).endVertex();
        }
    }

    @Override
    public ResourceLocation getTextureLocation(ArachneVenom e) {
        return TEX;
    }
}
