package luckytail.katanacraft.network;

import luckytail.katanacraft.combat.JinraiManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 迅雷降臨中の空中の瞬き（動きはクライアント側。サーバーは落下距離を消して音と火花を出す） */
public class C2SJinraiDashPacket {
    public C2SJinraiDashPacket() {}

    public C2SJinraiDashPacket(FriendlyByteBuf buf) {}

    public void encode(FriendlyByteBuf buf) {}

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sp = ctx.get().getSender();
        if (sp != null) JinraiManager.onDash(sp);
    }
}
