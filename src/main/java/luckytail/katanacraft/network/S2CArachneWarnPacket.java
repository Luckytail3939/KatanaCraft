package luckytail.katanacraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * アラクネの攻撃の予告範囲（地面に出す）。
 *  CIRCLE: 中心 x,y,z・半径 a
 *  LINE  : 始点 x,y,z・向き yaw・長さ a・幅 b
 *  SECTOR: 中心 x,y,z・向き yaw・半径 a・半角 b（度）
 * dur tick かけて内側から満ち、満ちた時に攻撃が来る。
 *
 * 地面の割れ（攻撃が当たった所。dur = 残る時間）:
 *  CRACK        : 中心 x,y,z・半径 a・強さ b（土煙と火花の量）
 *  CRACK_LINE   : 始点 x,y,z・向き yaw・長さ a・幅 b
 *  CRACK_SECTOR : 中心 x,y,z・向き yaw・半径 a・半角 b（度）
 */
public class S2CArachneWarnPacket {
    public static final int CIRCLE = 0, LINE = 1, SECTOR = 2, CRACK = 10, CRACK_LINE = 11, CRACK_SECTOR = 12;

    public final int shape, dur;
    public final float x, y, z, yaw, a, b;

    public S2CArachneWarnPacket(int shape, double x, double y, double z, float yaw, float a, float b, int dur) {
        this.shape = shape;
        this.x = (float) x;
        this.y = (float) y;
        this.z = (float) z;
        this.yaw = yaw;
        this.a = a;
        this.b = b;
        this.dur = dur;
    }

    public S2CArachneWarnPacket(FriendlyByteBuf buf) {
        shape = buf.readByte();
        x = buf.readFloat();
        y = buf.readFloat();
        z = buf.readFloat();
        yaw = buf.readFloat();
        a = buf.readFloat();
        b = buf.readFloat();
        dur = buf.readVarInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(shape);
        buf.writeFloat(x);
        buf.writeFloat(y);
        buf.writeFloat(z);
        buf.writeFloat(yaw);
        buf.writeFloat(a);
        buf.writeFloat(b);
        buf.writeVarInt(dur);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.arachne.ArachneFx.handle(this));
    }
}
