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
        if (t == KatanaTechnique.SHINKOKU) {
            luckytail.katanacraft.combat.ShinkokuManager.tryStart(sp, targetId);
            return;
        }
        if (sp.hasEffect(luckytail.katanacraft.registry.ModEffects.DIVINITY.get())) return;
        if (!t.isUltimate() || !KatanaSoul.isActive(st, t)) return;
        if (t == KatanaTechnique.TOKITACHI) UltimateManager.tryStart(sp, targetId);
        else if (t == KatanaTechnique.JINRAI) JinraiManager.tryStart(sp);
        else if (t == KatanaTechnique.CHIKURAI) luckytail.katanacraft.combat.ChikuraiManager.tryStart(sp);
        else if (t == KatanaTechnique.RAIKYO) luckytail.katanacraft.combat.RaikyoManager.tryStart(sp);
        else if (t == KatanaTechnique.GOKUJIRAISOU) luckytail.katanacraft.combat.GokuManager.tryStart(sp, locks);
        else if (t == KatanaTechnique.RAIEI) luckytail.katanacraft.combat.RaieiManager.tryStart(sp, locks);
        else if (t == KatanaTechnique.JOROGUMO) luckytail.katanacraft.combat.JorogumoManager.tryStart(sp);
    }
}
