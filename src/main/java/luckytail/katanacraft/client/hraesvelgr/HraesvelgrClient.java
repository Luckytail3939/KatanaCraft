package luckytail.katanacraft.client.hraesvelgr;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.entity.hraesvelgr.HraesvelgrEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * フレースヴェルグの縄（鍵縄）。
 * <ul>
 *   <li>縄でつながっている間（鳥がまだ地面にいる）は自由に動けるが、縄の長さより離れられない（ここで止める）。</li>
 *   <li>ぶら下がっている人は、両腕を真上へ上げて縄を握る。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class HraesvelgrClient {
    private HraesvelgrClient() {}

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre e) {
        if (!(e.getEntity().getVehicle() instanceof HraesvelgrEntity)) return;
        PlayerModel<?> m = e.getRenderer().getModel();
        // THROW_SPEAR は腕をまっすぐ上へ上げる構え
        m.rightArmPose = HumanoidModel.ArmPose.THROW_SPEAR;
        m.leftArmPose = HumanoidModel.ArmPose.THROW_SPEAR;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || p.isPassenger()) return;
        HraesvelgrEntity bird = tetheredBird(p);
        if (bird == null) return;
        Vec3 a = bird.talon(1F);
        Vec3 off = p.position().subtract(a);
        double d = off.length();
        double len = bird.ropeLength();
        if (d <= len || d < 1e-3) return;
        // 縄の長さの所まで戻し、外へ向かう速さを消す
        Vec3 dir = off.scale(1 / d);
        Vec3 np = a.add(dir.scale(len));
        p.setPos(np.x, np.y, np.z);
        Vec3 v = p.getDeltaMovement();
        double out = v.dot(dir);
        if (out > 0) p.setDeltaMovement(v.subtract(dir.scale(out)));
    }

    /** この人と縄でつながっている鳥 */
    public static HraesvelgrEntity tetheredBird(net.minecraft.world.entity.player.Player p) {
        for (HraesvelgrEntity b : p.level().getEntitiesOfClass(HraesvelgrEntity.class, p.getBoundingBox().inflate(48))) {
            if (b.tetheredTo(p)) return b;
        }
        return null;
    }
}
