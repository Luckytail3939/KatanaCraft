package luckytail.katanacraft.combat;

import luckytail.katanacraft.Config;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2COugiCooldownPacket;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/**
 * 奥義（名前に「奥義」が付く技）のクールタイム。サーバーで持ち、プレイヤーのデータに残す（死んでも消えない）。
 * 終わる時刻はワールドの時刻（ゲーム時間）で持つ。クライアントへは残り時間を送る。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class OugiCooldown {
    private OugiCooldown() {}

    private static final String KEY = "katanacraft_ougi_cd";

    private static CompoundTag tag(Player p) {
        CompoundTag root = p.getPersistentData();
        CompoundTag pers = root.getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag cd = pers.getCompound(KEY);
        pers.put(KEY, cd);
        root.put(Player.PERSISTED_NBT_TAG, pers);
        return cd;
    }

    private static long now(ServerPlayer p) {
        return p.server.overworld().getGameTime();
    }

    /** 残りの tick（0 なら放てる） */
    public static long remaining(ServerPlayer p, KatanaTechnique t) {
        if (!t.isOugi()) return 0;
        long end = tag(p).getLong(t.id);
        return Math.max(0, end - now(p));
    }

    /** 放った: クールタイムを始めて、クライアントへ知らせる */
    public static void start(ServerPlayer p, KatanaTechnique t) {
        if (!t.isOugi()) return;
        int sec = Config.OUGI_COOLDOWN_SECONDS.get();
        tag(p).putLong(t.id, now(p) + sec * 20L);
        sync(p);
    }

    /** クールタイムをすべて消す（コマンド用） */
    public static void reset(ServerPlayer p) {
        CompoundTag cd = tag(p);
        for (KatanaTechnique t : KatanaTechnique.values()) cd.remove(t.id);
        sync(p);
    }

    public static void sync(ServerPlayer p) {
        KatanaTechnique[] all = KatanaTechnique.values();
        int[] rem = new int[all.length];
        for (int i = 0; i < all.length; i++) rem[i] = (int) Math.min(Integer.MAX_VALUE, remaining(p, all[i]));
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new S2COugiCooldownPacket(rem));
    }

    /** m:ss */
    public static String format(long ticks) {
        long s = (ticks + 19) / 20;
        return (s / 60) + ":" + String.format("%02d", s % 60);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) sync(sp);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) sync(sp);
    }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) sync(sp);
    }
}
