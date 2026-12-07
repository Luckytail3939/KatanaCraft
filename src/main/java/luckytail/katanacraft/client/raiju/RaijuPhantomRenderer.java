package luckytail.katanacraft.client.raiju;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import luckytail.katanacraft.entity.raiju.RaijuPhantomEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.core.object.Color;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** 雷でできた幻影: 半透明に光る紫の体と、流れる雷。ちらつく */
public class RaijuPhantomRenderer extends GeoEntityRenderer<RaijuPhantomEntity> {
    public RaijuPhantomRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new RaijuGeoModel<>("raiju", "raiju", "raiju_phantom"));
        this.withScale(2.0F);
        this.shadowRadius = 0F;
        this.addRenderLayer(new RaijuRenderer.ElectricLayer<>(this, e -> 0.9 * e.fade(0)));
    }

    @Override
    public RenderType getRenderType(RaijuPhantomEntity e, ResourceLocation tex, @Nullable MultiBufferSource buf, float partial) {
        return RenderType.entityTranslucentEmissive(tex);
    }

    @Override
    public Color getRenderColor(RaijuPhantomEntity e, float partial, int light) {
        float a = (0.5F + 0.15F * Mth.sin((e.tickCount + partial) * 0.9F)) * e.fade(partial);
        if (((e.tickCount + e.getId()) % 23) == 0) a *= 0.3F; // 時々ちらつく
        return Color.ofRGBA(0.85F, 0.7F, 1.0F, a);
    }

    @Override
    public boolean shouldRender(RaijuPhantomEntity e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) {
        return e.getState() == RaijuPhantomEntity.S_FINALE || super.shouldRender(e, f, x, y, z);
    }

    /** 終わりの大技: 尾から玉へ流れ込む雷、リーダーは玉と極太のビーム */
    private void renderFinale(RaijuPhantomEntity e, float partial, PoseStack ps, MultiBufferSource buf) {
        float t = e.stateTime(partial);
        Vec3 base = e.getPosition(partial);
        Vec3 orb = e.getOrb().subtract(base);
        VertexConsumer vc = buf.getBuffer(RenderType.lightning());
        PoseStack.Pose pose = ps.last();
        long seed = e.getId() * 131L + e.tickCount / 2;
        float endFade = Mth.clamp((RaijuPhantomEntity.F_END - t) / 16F, 0F, 1F);
        boolean beam = t >= RaijuPhantomEntity.F_BEAM && t < RaijuPhantomEntity.F_BEAM + RaijuPhantomEntity.F_BEAM_LEN;
        if (t >= RaijuPhantomEntity.F_GATHER && t < RaijuPhantomEntity.F_BEAM + RaijuPhantomEntity.F_BEAM_LEN) {
            float k = Mth.clamp((t - RaijuPhantomEntity.F_GATHER) / 10F, 0F, 1F);
            Vec3 tip = e.raisedTailTip().subtract(e.position());
            RaijuFx.glowBolt(pose, vc, tip, orb, seed, 0.12F + k * 0.12F, 10, 0.9F, k);
            RaijuFx.glowBolt(pose, vc, tip, orb, seed + 3, 0.05F, 10, 1.6F, k * 0.7F);
        }
        if (!e.isLeader()) return;
        // 玉: 集めるほど大きく、合図で脈打ち、撃っている間は少し縮みながら光る
        float grow = Mth.clamp((t - RaijuPhantomEntity.F_GATHER) / (RaijuPhantomEntity.F_CHARGE_END - RaijuPhantomEntity.F_GATHER), 0F, 1F);
        float radius = 0.4F + grow * grow * 3.4F;
        if (t >= RaijuPhantomEntity.F_CHARGE_END && t < RaijuPhantomEntity.F_BEAM) radius *= 1F + 0.18F * Mth.sin(t * 2.2F);
        if (beam) radius *= 0.85F + 0.05F * Mth.sin(t * 3.1F);
        if (t >= RaijuPhantomEntity.F_BEAM + RaijuPhantomEntity.F_BEAM_LEN) radius *= endFade;
        if (t >= RaijuPhantomEntity.F_GATHER - 6) RaijuFx.orb(pose, vc, orb, radius, seed, Math.min(1F, endFade + 0.2F));
        if (beam) {
            Vec3 end = e.getBeamEnd().subtract(base);
            double len = end.subtract(orb).length();
            int segs = Math.max(8, (int) (len / 2.5));
            float start = Mth.clamp((t - RaijuPhantomEntity.F_BEAM) / 4F, 0F, 1F);
            float stop = Mth.clamp((RaijuPhantomEntity.F_BEAM + RaijuPhantomEntity.F_BEAM_LEN - t) / 6F, 0F, 1F);
            float w = start * stop;
            // 極太の芯 + まわりを巻く雷
            RaijuFx.bolt(pose, vc, orb, end, seed, 3.2F * w, segs, 0.25F, 0.45F, 0.15F, 0.85F, 0.25F);
            RaijuFx.bolt(pose, vc, orb, end, seed, 2.0F * w, segs, 0.2F, 0.7F, 0.4F, 1F, 0.5F);
            RaijuFx.bolt(pose, vc, orb, end, seed, 1.0F * w, segs, 0.1F, 1F, 0.92F, 1F, 0.95F);
            for (int i = 0; i < 4; i++) RaijuFx.glowBolt(pose, vc, orb, end, seed + 11 * i, 0.08F, segs, 2.2F, 0.8F);
            // 濃い紫の雷: 加算の光の上に、色の濃い雷を重ねて締める
            VertexConsumer dark = buf.getBuffer(RenderType.debugQuads());
            for (int i = 0; i < 5; i++) {
                RaijuFx.darkBolt(pose, dark, orb, end, seed * 7 + 19 * i, (0.12F + 0.05F * (i % 2)) * w, segs, 2.6F + i * 0.4F, 0.85F);
            }
            // 濃い紫の光（加算）で、まわりを深い紫に染める
            vc = buf.getBuffer(RenderType.lightning());
            for (int i = 0; i < 3; i++) {
                RaijuFx.bolt(pose, vc, orb, end, seed * 5 + 23 * i, 0.35F * w, segs, 3.0F, 0.42F, 0.02F, 0.85F, 0.55F);
            }
            RaijuFx.ring(pose, vc, 3.5F + Mth.sin(t * 1.7F) * 0.5F, 1.2F, (float) end.y + 0.1F, 1F, 0.8F, 1F, 0.7F);
        }
    }

    @Override
    public void render(RaijuPhantomEntity e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
        if (e.getState() == RaijuPhantomEntity.S_FINALE) renderFinale(e, partial, ps, buf);
        // 雷でできた体: いつも小さな雷がパリパリ走っている
        RaijuFx.crackles(ps.last(), buf.getBuffer(RenderType.lightning()), new Vec3(0, 2.4, 0), new Vec3(1.7, 1.6, 2.6),
                Mth.rotLerp(partial, e.yRotO, e.getYRot()), 6, e.getId() * 7919L + e.tickCount / 2, 0.8F * e.fade(partial));
        // 生き物ではないので GeckoLib は向きを付けない（180 度だけ回す）。その前に体の向きを足す
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, e.yRotO, e.getYRot())));
        super.render(e, yaw, partial, ps, buf, 0xF000F0);
        ps.popPose();
        if (e.getState() == RaijuPhantomEntity.S_BEAM) {
            RaijuRenderer.drawTailArcs(e.stateTime(partial), e.getPosition(partial), e.position(), e.tailTip(), e.getBeamEnd(),
                    e.getYRot(), e.getId(), e.tickCount, ps, buf, e.fade(partial));
        }
    }
}
