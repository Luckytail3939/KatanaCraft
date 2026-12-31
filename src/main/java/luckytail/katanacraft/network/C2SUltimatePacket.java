package luckytail.katanacraft.network;

import luckytail.katanacraft.combat.JinraiManager;
import luckytail.katanacraft.combat.UltimateManager;
import luckytail.katanacraft.item.ShidenItem;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 奥義を放つ（シフトで溜め終えて、右クリック）。
 * どの技が出るかは、シフト + ホイールで八芒星の星を選んで決める。
 * targetId = ロックオンした敵（-1 で無し。刻断ちのみ）
 */
public class C2SUltimatePacket {
    private final int targetId;
    /** 八芒星で選んだ技（KatanaTechnique の番号） */
    private final int tech;
    /** 手動でロックオンした敵（極磁雷葬） */
    private final int[] locks;

    public C2SUltimatePacket(int targetId, int tech) {
        this(targetId, tech, new int[0]);
    }

    public C2SUltimatePacket(int targetId, int tech, int[] locks) {
        this.targetId = targetId;
        this.tech = tech;
        this.locks = locks;
    }

    public C2SUltimatePacket(FriendlyByteBuf buf) {
        this.targetId = buf.readVarInt();
        this.tech = buf.readVarInt();
        int n = Math.min(buf.readVarInt(), 16);
        this.locks = new int[n];
        for (int i = 0; i < n; i++) locks[i] = buf.readVarInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(targetId);
        buf.writeVarInt(tech);
        buf.writeVarInt(locks.length);
        for (int id : locks) buf.writeVarInt(id);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sp = ctx.get().getSender();
        if (sp == null) return;
        ItemStack st = sp.getMainHandItem();
        if (!(st.getItem() instanceof luckytail.katanacraft.item.KatanaItem)) return;
        KatanaTechnique[] all = KatanaTechnique.values();
        if (tech < 0 || tech >= all.length) return;
        KatanaTechnique t = all[tech];
        // 神格中は神刻断ちしか撃てない（神刻断ちは装備しなくても、刻断ちを会得していれば出る）
        if (t.isDivine()) {
            // 神格の技: 継承の座で選んだ技だけ（刀の種類か系譜が合うもの）
            if (!sp.hasEffect(luckytail.katanacraft.registry.ModEffects.DIVINITY.get()) || !KatanaSoul.divineReady(st, t)) return;
            if (t == KatanaTechnique.SHINKOKU) luckytail.katanacraft.combat.ShinkokuManager.tryStart(sp, targetId);
            else if (t == KatanaTechnique.MAGATSU) luckytail.katanacraft.combat.MagatsuManager.tryStart(sp, targetId);
            else if (t == KatanaTechnique.WATATSUMI) luckytail.katanacraft.combat.WatatsumiManager.tryStart(sp);     // 鞭の形態なら、そのまま伸ばす
            if (t != KatanaTechnique.WATATSUMI && luckytail.katanacraft.item.KusarihebiItem.casting(sp)) luckytail.katanacraft.item.KusarihebiItem.retract(sp);
            return;
        }
        if (sp.hasEffect(luckytail.katanacraft.registry.ModEffects.DIVINITY.get())) return;
        if (!t.isUltimate() || !KatanaSoul.isActive(st, t)) return;
        // 奥義のクールタイム
        long cd = luckytail.katanacraft.combat.OugiCooldown.remaining(sp, t);
        if (cd > 0) {
            sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("msg.katanacraft.ougi_cooldown",
                    net.minecraft.network.chat.Component.translatable("technique.katanacraft." + t.id),
                    luckytail.katanacraft.combat.OugiCooldown.format(cd)), true);
            return;
        }
        if (luckytail.katanacraft.combat.MizuchiFangManager.busy(sp)) return;       // 水の技を溜めている途中
        // 奥義は、ほかの技で決まった数の星を使ってから
        int need = KatanaSoul.ougiNeed(st, t), spent = KatanaSoul.spent(st);
        if (spent < need) {
            sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("msg.katanacraft.ougi_spend",
                    net.minecraft.network.chat.Component.translatable("technique.katanacraft." + t.id), need - spent, spent, need), true);
            return;
        }
        int starsBefore = KatanaSoul.stars(st);
        dispatch(sp, t);
        // 鎖蛇が鞭の形態なら、刀に戻してから放つ（水蛟ノ匣・牙・息吹・慈雨・揺籃は刀を振らないので、そのまま）
        if (t != KatanaTechnique.MIZUCHI && t != KatanaTechnique.MIZUCHI_FANG && t != KatanaTechnique.MIZUCHI_BREATH && t != KatanaTechnique.MIZUCHI_RAIN && t != KatanaTechnique.MIZUCHI_CRADLE && (KatanaSoul.stars(sp.getMainHandItem()) < starsBefore || luckytail.katanacraft.item.KusarihebiItem.casting(sp)))
            luckytail.katanacraft.item.KusarihebiItem.retract(sp);
        // 放てた（星が減った・奥義が始まった）なら、クールタイムを始める
        if (t.isOugi() && (KatanaSoul.stars(sp.getMainHandItem()) < starsBefore || UltimateManager.isCasting(sp))) {
            luckytail.katanacraft.combat.OugiCooldown.start(sp, t);
            KatanaSoul.setSpent(sp.getMainHandItem(), 0);
        }
    }

    private void dispatch(ServerPlayer sp, KatanaTechnique t) {
        if (t == KatanaTechnique.TOKITACHI) UltimateManager.tryStart(sp, targetId);
        else if (t == KatanaTechnique.JINRAI) JinraiManager.tryStart(sp);
        else if (t == KatanaTechnique.CHIKURAI) luckytail.katanacraft.combat.ChikuraiManager.tryStart(sp);
        else if (t == KatanaTechnique.RAIKYO) luckytail.katanacraft.combat.RaikyoManager.tryStart(sp);
        else if (t == KatanaTechnique.GOKUJIRAISOU) luckytail.katanacraft.combat.GokuManager.tryStart(sp, locks);
        else if (t == KatanaTechnique.RAIEI) luckytail.katanacraft.combat.RaieiManager.tryStart(sp, locks);
        else if (t == KatanaTechnique.JOROGUMO) luckytail.katanacraft.combat.JorogumoManager.tryStart(sp);
        else if (t == KatanaTechnique.JOROGUMO_MEISHI) luckytail.katanacraft.combat.JorogumoManager.tryStartMeishi(sp);
        else if (t == KatanaTechnique.KUMOJIN) luckytail.katanacraft.combat.MeishiTechs.tryKumojin(sp);
        else if (t == KatanaTechnique.YOMIYAIBA) luckytail.katanacraft.combat.MeishiTechs.tryYomiyaiba(sp);
        else if (t == KatanaTechnique.YOMIGUMO) luckytail.katanacraft.combat.MeishiTechs.tryYomigumo(sp);
        else if (t == KatanaTechnique.GETSURIN) luckytail.katanacraft.combat.MeishiTechs.tryGetsurin(sp);
        else if (t == KatanaTechnique.MIZUCHI_FANG) luckytail.katanacraft.combat.MizuchiFangManager.tryStart(sp);
        else if (t == KatanaTechnique.MIZUCHI_BREATH) luckytail.katanacraft.combat.MizuchiBreathManager.tryStart(sp);
        else if (t == KatanaTechnique.MIZUCHI_RAIN) luckytail.katanacraft.combat.MizuchiRainManager.tryStart(sp);
        else if (t == KatanaTechnique.MIZUCHI_CRADLE) luckytail.katanacraft.combat.MizuchiCradleManager.tryStart(sp);
        else if (t == KatanaTechnique.TAMAGUI) luckytail.katanacraft.combat.TamaguiManager.tryStart(sp);
        else if (t == KatanaTechnique.MIZUCHI) luckytail.katanacraft.combat.MizuchiManager.tryStart(sp);
        else if (t == KatanaTechnique.YOMIGAERI) luckytail.katanacraft.combat.YomigaeriManager.tryStart(sp);
    }
}
