package luckytail.katanacraft.client.hraesvelgr;

import com.mojang.blaze3d.vertex.PoseStack;
import luckytail.katanacraft.entity.hraesvelgr.KaginawaHook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** 飛んでいく鍵縄の鉤と、投げた人の手から伸びる縄 */
public class KaginawaHookRenderer extends ThrownItemRenderer<KaginawaHook> {
    public KaginawaHookRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, 1.0F, true);
    }

    @Override
    public void render(KaginawaHook hook, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
        super.render(hook, yaw, partial, ps, buf, light);
        Entity owner = hook.getOwner();
        if (!(owner instanceof Player p)) return;
        Vec3 hand = handPos(p, partial);
        RopeRender.draw(ps, buf, Vec3.ZERO, hand.subtract(hook.getPosition(partial)), light, 0.06);
    }

    /** 投げた人の右手のあたり */
    public static Vec3 handPos(Player p, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (p == mc.player && mc.options.getCameraType().isFirstPerson()) {
            Vec3 eye = p.getEyePosition(partial);
            Vec3 look = p.getViewVector(partial);
            Vec3 right = look.cross(new Vec3(0, 1, 0));
            right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
            return eye.add(look.scale(0.6)).add(right.scale(0.35)).add(0, -0.3, 0);
        }
        float by = Mth.lerp(partial, p.yBodyRotO, p.yBodyRot) * Mth.DEG_TO_RAD;
        return p.getPosition(partial).add(-Mth.cos(by) * 0.38, 1.25, -Mth.sin(by) * 0.38);
    }
}
