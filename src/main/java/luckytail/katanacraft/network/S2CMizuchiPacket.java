package luckytail.katanacraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 奥義「鎖蛇・水蛟ノ匣」。
 *  OPEN   顕現（a = 1: もう出ている物を見せるだけ。動きは付けない）、f = 残り
 *  CLOSE  崩れて消える
 *  ENERGY 残り（f。a = 1: 攻撃・防御で減った）
 *  SPEAR  刺突（a = 狙う相手、x,y,z = 相手の足もとから見た狙う所、f = しなる向き）
 *  SWEEP  薙ぎ払い（同じ。f = 薙ぐ向きと広さ）
 *  GUARD  体を覆う（a = 1）・ほどく（a = 0）
 *  HIT    護りの殻が攻撃を受けた（x,y,z = 受けた所。主の足もとから見て）
 */
public class S2CMizuchiPacket {
    public static final int OPEN = 0, CLOSE = 1, ENERGY = 2, SPEAR = 3, SWEEP = 4, GUARD = 5, HIT = 6;

    public final int kind, casterId, a;
    public final float x, y, z, f;

    public S2CMizuchiPacket(int kind, int casterId, int a, double x, double y, double z, float f) {
        this.kind = kind;
        this.casterId = casterId;
        this.a = a;
        this.x = (float) x;
        this.y = (float) y;
        this.z = (float) z;
        this.f = f;
    }

    public S2CMizuchiPacket(FriendlyByteBuf buf) {
        kind = buf.readByte();
        casterId = buf.readVarInt();
        a = buf.readVarInt();
        x = buf.readFloat();
        y = buf.readFloat();
        z = buf.readFloat();
        f = buf.readFloat();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(kind);
        buf.writeVarInt(casterId);
        buf.writeVarInt(a);
        buf.writeFloat(x);
        buf.writeFloat(y);
        buf.writeFloat(z);
        buf.writeFloat(f);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.mizuchi.MizuchiClient.handle(this));
    }
}
