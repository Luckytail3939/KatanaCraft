package luckytail.katanacraft.client.raiju;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.entity.raiju.RaijuBoltEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** 雷獣の紫の落雷: 予兆の輪 → 天から落ちる雷 */
public class RaijuBoltRenderer extends EntityRenderer<RaijuBoltEntity> {
    public RaijuBoltRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public boolean shouldRender(RaijuBoltEntity e, Frustum f, double x, double y, double z) {
        return true;
    }

    @Override
    public void render(RaijuBoltEntity e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
        float age = e.tickCount + partial;
        int delay = e.getDelay();
        VertexConsumer vc = buf.getBuffer(RenderType.lightning());
        PoseStack.Pose pose = ps.last();
        if (age < delay) {
            float p = age / delay;
            float pulse = 0.5F + 0.5F * Mth.sin(age * 1.3F);
            RaijuFx.ring(pose, vc, RaijuBoltEntity.RADIUS, 0.18F, 0.06F, 0.7F, 0.35F, 1F, 0.35F + 0.5F * p * pulse);
            RaijuFx.ring(pose, vc, RaijuBoltEntity.RADIUS * p, 0.12F, 0.07F, 0.9F, 0.7F, 1F, 0.5F * p);
            return;
        }
        float t = age - delay;
        if (t > RaijuBoltEntity.AFTER) return;
        float fade = 1F - t / RaijuBoltEntity.AFTER;
        long seed = e.getId() * 17L + (long) (t / 2);
        Vec3 top = new Vec3(0, 48, 0), ground = new Vec3(0, 0, 0);
        RaijuFx.glowBolt(pose, vc, top, ground, seed, 0.35F, 18, 3.0F, fade);
        // 枝分かれ
        for (int i = 0; i < 3; i++) {
            float h = 12 + i * 9;
            Vec3 from = new Vec3(0, h, 0);
            double a = (seed * 13 + i * 2.1) % 6.28;
            Vec3 to = from.add(Math.cos(a) * 5, -6 - i * 2, Math.sin(a) * 5);
            RaijuFx.glowBolt(pose, vc, from, to, seed + i, 0.12F, 6, 1.2F, fade * 0.7F);
        }
        // 地面の閃光
        RaijuFx.ring(pose, vc, RaijuBoltEntity.RADIUS * (1F + t * 0.25F), 0.5F, 0.08F, 0.85F, 0.6F, 1F, fade * 0.8F);
    }

    @Override
    public ResourceLocation getTextureLocation(RaijuBoltEntity e) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
