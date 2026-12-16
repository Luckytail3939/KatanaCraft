package luckytail.katanacraft.client.meikai;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.meikai.MeikaiLayout;
import luckytail.katanacraft.meikai.MeikaiTravel;
import luckytail.katanacraft.meikai.MeikaiUpdraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 上昇気流の動き（自分のプレイヤー）と、吹き上がる風の粒 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class MeikaiUpdraftClient {
    private MeikaiUpdraftClient() {}

    private static long lastGust = -1000;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.isPaused() || p.level().dimension() != MeikaiTravel.MEIKAI) return;
        long t = mc.level.getGameTime();
        double s = MeikaiUpdraft.strength(t, p.getX(), p.getZ());
        // 雲海の近くでは、いつも風が吹き上がっている（粒）
        if (p.getY() < MeikaiUpdraft.TOP + 40) particles(p, s, 1 + (int) (s * 4));
        if (p.isPassenger() || p.isSpectator() || p.getAbilities().flying || p.isFallFlying()) return;
        if (!MeikaiUpdraft.inZone(p.getX(), p.getY(), p.getZ())) return;
        p.fallDistance = 0;
        Vec3 v = p.getDeltaMovement();
        double depth = Mth.clamp((MeikaiUpdraft.TOP - p.getY()) / (MeikaiUpdraft.TOP - MeikaiLayout.CLOUD_Y), 0, 1.5);
        if (s > MeikaiUpdraft.GUST && t - lastGust > 60) {
            // 突風: 一気に上空へ
            lastGust = t;
            double up = 2.4 + (s - MeikaiUpdraft.GUST) * 8;
            p.setDeltaMovement(v.x * 0.5, up, v.z * 0.5);
            p.level().playLocalSound(p.getX(), p.getY(), p.getZ(), SoundEvents.ENDER_DRAGON_FLAP, net.minecraft.sounds.SoundSource.AMBIENT, 2F, 0.4F, false);
            p.level().playLocalSound(p.getX(), p.getY(), p.getZ(), SoundEvents.PHANTOM_SWOOP, net.minecraft.sounds.SoundSource.AMBIENT, 1.5F, 0.5F, false);
            p.displayClientMessage(Component.translatable("message.katanacraft.meikai_updraft"), true);
            particles(p, 1, 40);
            luckytail.katanacraft.meikai.MeikaiUpdraft.markLaunched(p);
            return;
        }
        // ふだん: 雲海のすぐ上で、波のある風に浮かされる
        double target = MeikaiLayout.CLOUD_Y + 8 + s * 40;
        double vy = v.y;
        if (p.getY() < target) {
            if (vy < 0) vy *= 0.82;
            vy += 0.06 + 0.18 * depth * (0.5 + s);
            vy = Math.min(vy, 0.5 + s * 0.6);
        } else if (vy < -0.6) {
            vy *= 0.9;
        }
        p.setDeltaMovement(v.x, vy, v.z);
    }

    /** 下から吹き上がる風の粒 */
    private static void particles(LocalPlayer p, double s, int n) {
        var lv = p.level();
        for (int i = 0; i < n; i++) {
            double x = p.getX() + (lv.random.nextDouble() - 0.5) * 24;
            double z = p.getZ() + (lv.random.nextDouble() - 0.5) * 24;
            double y = p.getY() + (lv.random.nextDouble() - 0.7) * 20;
            if (!MeikaiUpdraft.inZone(x, Math.min(y, MeikaiUpdraft.TOP - 1), z)) continue;
            lv.addParticle(ParticleTypes.CLOUD, x, y, z, 0, 0.25 + s * 0.7, 0);
            if (lv.random.nextInt(3) == 0) lv.addParticle(ParticleTypes.WHITE_ASH, x, y, z, 0, 0.3 + s, 0);
        }
    }
}
