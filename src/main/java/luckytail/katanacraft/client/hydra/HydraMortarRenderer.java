package luckytail.katanacraft.client.hydra;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import luckytail.katanacraft.client.ult.FxTypes;
import luckytail.katanacraft.entity.hydra.HydraMortar;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 毒の弾頭（専用の形）: 毒をつめた殻の砲弾。とがった頭・黒い帯・後ろに4枚の羽根。飛ぶ向きを向いて回りながら落ちてくる。
 * 黒紫の輪郭と、明滅する紫の光（落ちてくるほど強く）。後ろに毒のしずくを引く。
 */
public class HydraMortarRenderer extends EntityRenderer<HydraMortar> {
    public HydraMortarRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(HydraMortar e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
        float t = e.tickCount + partial;
        Vec3 v = e.getDeltaMovement();
        float fYaw = (float) Math.atan2(v.x, v.z), fPitch = (float) Math.atan2(v.y, Math.sqrt(v.x * v.x + v.z * v.z));
        int full = LightTexture.FULL_BRIGHT;
        // 落ちてくる時ほど速く明滅する（弾くタイミングの目安）
        float falling = (float) Mth.clamp(-v.y / 1.2, 0, 1);
        float blink = 0.5F + 0.5F * Mth.sin(t * (0.5F + 1.2F * falling));
        ps.pushPose();
        ps.translate(0, 0.4, 0);
        ps.pushPose();
        ps.mulPose(entityRenderDispatcher.cameraOrientation());
        HydraFx.glow(ps.last().pose(), buf.getBuffer(FxTypes.GLOW), 1.5F + 0.4F * blink, 0.8F, 0.3F, 1F, 0.35F + 0.3F * blink);
        ps.popPose();

        ps.mulPose(Axis.YP.rotation(fYaw));
        ps.mulPose(Axis.XP.rotation(-fPitch));
        float spin = t * 0.35F;
        VertexConsumer hull = buf.getBuffer(RenderType.entityCutout(HydraVenomRenderer.BLOCK));
        HydraFx.hull(ps, hull, 0, 0, 0, 0.82F, 0.82F, 1.12F, 0.1F, 0.02F, 0.14F, spin, full);
        HydraFx.hull(ps, hull, 0, 0, 0.66F, 0.58F, 0.58F, 0.46F, 0.1F, 0.02F, 0.14F, spin, full);
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutout(HydraVenomRenderer.BLOCK));
        // 胴
        HydraFx.cube(ps, vc, 0, 0, 0, 0.66F, 0.66F, 0.96F, 1F, 1F, 1F, 1F, spin, full);
        // 黒い帯
        HydraFx.cube(ps, vc, 0, 0, 0.18F, 0.72F, 0.72F, 0.14F, 0.25F, 0.12F, 0.3F, 1F, spin, full);
        // 頭（とがる）。先は光る
        HydraFx.cube(ps, vc, 0, 0, 0.62F, 0.46F, 0.46F, 0.3F, 1F, 0.9F, 1F, 1F, spin, full);
        float hot = 0.7F + 0.3F * blink;
        HydraFx.cube(ps, vc, 0, 0, 0.84F, 0.22F, 0.22F, 0.18F, hot, 0.8F * hot, 1F, 1F, spin, full);
        // 羽根4枚
        for (int i = 0; i < 4; i++) {
            ps.pushPose();
            ps.mulPose(Axis.ZP.rotation(spin + i * Mth.HALF_PI));
            HydraFx.cube(ps, vc, 0.44F, 0, -0.42F, 0.3F, 0.07F, 0.34F, 0.55F, 0.35F, 0.65F, 1F, 0, full);
            ps.popPose();
        }
        // 尾のしずく
        for (int k = 1; k <= 4; k++) {
            float s = 0.26F * (1F - k * 0.18F);
            float z = -0.62F - k * 0.22F;
            float x = Mth.sin(t * 0.6F - k) * 0.04F * k;
            float y = Mth.cos(t * 0.5F - k) * 0.04F * k;
            HydraFx.cube(ps, vc, x, y, z, s, s, s, 0.8F, 0.6F, 0.95F, 1F, t * 0.3F + k, full);
        }
        ps.popPose();
        super.render(e, yaw, partial, ps, buf, light);
    }

    @Override
    public ResourceLocation getTextureLocation(HydraMortar e) {
        return HydraVenomRenderer.BLOCK;
    }
}
