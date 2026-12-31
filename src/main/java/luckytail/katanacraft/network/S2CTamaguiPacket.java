package luckytail.katanacraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 「冥糸・魂喰」。START 糸を放った（ids = 刺す相手）/ PULSE ひと脈吸った / RIP 引き抜いた / DEVOUR 倒した敵の残りを喰らった
 * / CUT 糸が切れて終わった
 */
public class S2CTamaguiPacket {
    public static final int START = 0, PULSE = 1, RIP = 2, DEVOUR = 3, CUT = 4;

    public final int kind, casterId;
    public final int[] ids;

    public S2CTamaguiPacket(int kind, int casterId, int[] ids) {
        this.kind = kind;
        this.casterId = casterId;
        this.ids = ids;
    }

    public S2CTamaguiPacket(FriendlyByteBuf buf) {
        this(buf.readByte(), buf.readVarInt(), buf.readVarIntArray());
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(kind);
        buf.writeVarInt(casterId);
        buf.writeVarIntArray(ids);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.meishi.TamaguiClient.handle(this));
    }
}
