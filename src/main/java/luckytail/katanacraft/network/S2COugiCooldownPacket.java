package luckytail.katanacraft.network;

import luckytail.katanacraft.client.ClientKatanaState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 奥義のクールタイムの残り（技ごと、tick）。サーバー → クライアント */
public class S2COugiCooldownPacket {
    public final int[] remaining;

    public S2COugiCooldownPacket(int[] remaining) {
        this.remaining = remaining;
    }

    public S2COugiCooldownPacket(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), 64);
        remaining = new int[n];
        for (int i = 0; i < n; i++) remaining[i] = buf.readVarInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(remaining.length);
        for (int r : remaining) buf.writeVarInt(r);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> ClientKatanaState.setOugiCooldowns(remaining)));
        ctx.get().setPacketHandled(true);
    }
}
