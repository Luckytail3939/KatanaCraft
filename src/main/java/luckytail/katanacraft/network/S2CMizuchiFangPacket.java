package luckytail.katanacraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 「鎖蛇・水蛟ノ牙」。
 *  CHARGE 溜め始め（a = 1: 慈雨の中。牙が大きくなる）
 *  CANCEL 溜めをやめた
 *  FIRE   放った（seq = 牙の番号、pos = 尾の位置、dir = 向き、a = 1: 慈雨の中で溜めた）
 *  HIT    敵を貫いた（pos = 貫いた所、dir = 向き）
 *  END    終わり（pos = 尾の位置、a = 1: 壁に当たった / 0: 届く距離の端）
 */
public class S2CMizuchiFangPacket {
    public static final int CHARGE = 0, CANCEL = 1, FIRE = 2, HIT = 3, END = 4;

    public final int kind, casterId, seq, a;
    public final Vec3 pos, dir;

    public S2CMizuchiFangPacket(int kind, int casterId, int seq, int a, Vec3 pos, Vec3 dir) {
        this.kind = kind;
        this.casterId = casterId;
        this.seq = seq;
        this.a = a;
        this.pos = pos;
        this.dir = dir;
    }

    public S2CMizuchiFangPacket(FriendlyByteBuf buf) {
        kind = buf.readByte();
        casterId = buf.readVarInt();
        seq = buf.readVarInt();
        a = buf.readVarInt();
        pos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        dir = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(kind);
        buf.writeVarInt(casterId);
        buf.writeVarInt(seq);
        buf.writeVarInt(a);
        buf.writeDouble(pos.x);
        buf.writeDouble(pos.y);
        buf.writeDouble(pos.z);
        buf.writeFloat((float) dir.x);
        buf.writeFloat((float) dir.y);
        buf.writeFloat((float) dir.z);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.mizuchi.MizuchiFangClient.handle(this));
    }
}
