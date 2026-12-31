package luckytail.katanacraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 「鎖蛇・水蛟ノ息吹」。INHALE 水を取り込み始めた / CANCEL やめた / IGNITE 蒸気が噴き出した（ticks = 続く長さ）
 * / STEAM もう蒸気をまとっている人が見えた（ticks = 残り）/ STOP 蒸気が止まった
 */
public class S2CMizuchiBreathPacket {
    public static final int INHALE = 0, CANCEL = 1, IGNITE = 2, STEAM = 3, STOP = 4;

    public final int kind, casterId, ticks;

    public S2CMizuchiBreathPacket(int kind, int casterId, int ticks) {
        this.kind = kind;
        this.casterId = casterId;
        this.ticks = ticks;
    }

    public S2CMizuchiBreathPacket(FriendlyByteBuf buf) {
        this(buf.readByte(), buf.readVarInt(), buf.readVarInt());
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(kind);
        buf.writeVarInt(casterId);
        buf.writeVarInt(ticks);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.mizuchi.MizuchiBreathClient.handle(this));
    }
}
