package luckytail.katanacraft.meikai;

import luckytail.katanacraft.Katanacraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 大穴の上昇気流。湖跡以外の所から大穴を落ちて下の層へ行こうとすると、雲海の上で吹き上がる風に押し戻される。
 * 風には波がある: 弱い時は濃い霧（雲海）のすぐ上でふわふわと浮き、強い時は一気に上空へ打ち上げられる。
 * 強さは時刻と場所（縁にそった区画）から決まるので、サーバーとクライアントで同じ。
 * 動きはクライアント（自分のプレイヤー）で付け（MeikaiUpdraftClient）、サーバーでは落下ダメージを消すだけ。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class MeikaiUpdraft {
    private MeikaiUpdraft() {}

    /** 風の届く高さ（これより下で吹き上がる） */
    public static final double TOP = MeikaiLayout.CLOUD_Y + 62;
    /** 突風（打ち上げ）になる強さ */
    public static final double GUST = 0.8;

    /** その場所が上昇気流の中か（大穴の中・湖跡の真下以外・風の届く高さ） */
    public static boolean inZone(double x, double y, double z) {
        if (y > TOP) return false;
        double r = Math.sqrt(x * x + z * z);
        if (r < MeikaiLayout.RES_OUTER + 12) return false;   // 湖（湖跡）の真下は、下の層へ続く道
        return r < MeikaiLayout.holeRadius(Math.atan2(z, x)) - 3;
    }

    /** 風の強さ 0..1（時刻と、縁にそった 300 ブロックごとの区画で変わる） */
    public static double strength(long time, double x, double z) {
        double ang = Math.atan2(z, x);
        int cell = (int) Math.floor((ang + Math.PI) * MeikaiLayout.R_HOLE / 300);
        double ph = ((cell * 0x9E3779B1L) & 0xFFFF) / 65536.0 * Math.PI * 2;
        double s = 0.5 + 0.3 * Math.sin(time * 0.009 + ph) + 0.22 * Math.sin(time * 0.031 + ph * 1.7) + 0.14 * Math.sin(time * 0.071 + ph * 3.1);
        return Math.max(0, Math.min(1, s));
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p)) return;
        if (p.level().dimension() != MeikaiTravel.MEIKAI) return;
        if (inZone(p.getX(), p.getY(), p.getZ()) || (p.getY() < TOP + 200 && wasLaunched(p))) p.fallDistance = 0;
    }

    /** 打ち上げられた後、落ちてくる間も落下ダメージを受けない */
    private static boolean wasLaunched(Player p) {
        return p.getPersistentData().getLong("katanacraft.updraft") > p.level().getGameTime() - 400;
    }

    public static void markLaunched(Player p) {
        p.getPersistentData().putLong("katanacraft.updraft", p.level().getGameTime());
    }
}
