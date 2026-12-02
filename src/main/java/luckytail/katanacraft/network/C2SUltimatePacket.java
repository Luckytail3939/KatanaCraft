package luckytail.katanacraft.network;

import luckytail.katanacraft.combat.UltimateManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 奥義を放つ（溜め終えて右クリック）。targetId = ロックオンした敵（-1 で無し） */
public class C2SUltimatePacket {
    private final int targetId;

    public C2SUltimatePacket(int targetId) {
        this.targetId = targetId;
    }

    public C2SUltimatePacket(FriendlyByteBuf buf) {
        this.targetId = buf.readVarInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(targetId);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sp = ctx.get().getSender();
        if (sp != null) UltimateManager.tryStart(sp, targetId);
    }
}
