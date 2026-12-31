package luckytail.katanacraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 「鎖蛇・水蛟ノ揺籃」。FORM 水に包まれ始めた（a = 癒える長さ）/ HIT 攻撃を水が受けた / END 玉が消えた（a = 下の終わり方）。
 * water = 残りの水 0〜1
 */
public class S2CMizuchiCradlePacket {
    public static final int FORM = 0, HIT = 1, END = 2;
    /** 終わり方: 癒えきった・割られた・途中で出た */
    public static final int DONE = 0, BROKEN = 1, LEFT = 2;

    public final int kind, casterId, a;
    public final float water;

    public S2CMizuchiCradlePacket(int kind, int casterId, int a, float water) {
        this.kind = kind;
        this.casterId = casterId;
        this.a = a;
        this.water = water;
    }

    public S2CMizuchiCradlePacket(FriendlyByteBuf buf) {
        this(buf.readByte(), buf.readVarInt(), buf.readVarInt(), buf.readFloat());
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(kind);
        buf.writeVarInt(casterId);
        buf.writeVarInt(a);
        buf.writeFloat(water);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.mizuchi.MizuchiCradleClient.handle(this));
    }
}
