package luckytail.katanacraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 「鎖蛇・水蛟ノ慈雨」。CALL 水を集め始めた / CANCEL やめた / RISE 水の蛇が空へ昇った（ticks = 続く長さ）
 * / RAIN もう雨を連れている人が見えた（ticks = 残り）/ STOP 雨が上がった
 */
public class S2CMizuchiRainPacket {
    public static final int CALL = 0, CANCEL = 1, RISE = 2, RAIN = 3, STOP = 4;

    public final int kind, casterId, ticks;

    public S2CMizuchiRainPacket(int kind, int casterId, int ticks) {
        this.kind = kind;
        this.casterId = casterId;
        this.ticks = ticks;
    }

    public S2CMizuchiRainPacket(FriendlyByteBuf buf) {
        this(buf.readByte(), buf.readVarInt(), buf.readVarInt());
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(kind);
        buf.writeVarInt(casterId);
        buf.writeVarInt(ticks);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.mizuchi.MizuchiRainClient.handle(this));
    }
}
