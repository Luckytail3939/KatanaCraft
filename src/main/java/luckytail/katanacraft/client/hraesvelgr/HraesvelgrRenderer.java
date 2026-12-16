package luckytail.katanacraft.client.hraesvelgr;

import com.mojang.blaze3d.vertex.PoseStack;
import luckytail.katanacraft.entity.hraesvelgr.HraesvelgrEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/** フレースヴェルグ（GeckoLib）。目・角の割れ目・口の中は hraesvelgr_glowmask.png で光る。人がぶら下がっていれば縄も描く */
public class HraesvelgrRenderer extends GeoEntityRenderer<HraesvelgrEntity> {
    public HraesvelgrRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new HraesvelgrModel());
        this.shadowRadius = 1.6F;
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }

    @Override
    public void render(HraesvelgrEntity e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
        super.render(e, yaw, partial, ps, buf, light);
        Entity rider = e.getFirstPassenger();
        if (rider != null) {
            Vec3 me = e.getPosition(partial);
            // 縄を握る手（頭の上）
            Vec3 hands = rider.getPosition(partial).add(0, rider.getBbHeight() + 0.3, 0).subtract(me);
            Vec3 talon = new Vec3(0, 0.15, 0);
            // たるみ: 縄の長さと、両端の間の距離の差から
            double dist = hands.subtract(talon).length();
            double sag = Math.max(0.02, Math.min(0.45, (e.ropeLength() + 0.6 - dist) / Math.max(1.0, e.ropeLength()) * 0.6));
            RopeRender.draw(ps, buf, talon, hands, light, sag);
        }
        // 縄でつながっている（まだぶら下がっていない）人へ
        net.minecraft.world.entity.player.Player tp = e.tether();
        if (tp != null) {
            Vec3 me = e.getPosition(partial);
            Vec3 talon = e.talon(partial).subtract(me);
            Vec3 hand = KaginawaHookRenderer.handPos(tp, partial).subtract(me);
            double dist = hand.subtract(talon).length();
            double sag = Math.max(0.02, Math.min(0.5, (e.ropeLength() - dist) / Math.max(1.0, e.ropeLength()) * 0.8 + 0.03));
            RopeRender.draw(ps, buf, talon, hand, light, sag);
        }
    }
}
