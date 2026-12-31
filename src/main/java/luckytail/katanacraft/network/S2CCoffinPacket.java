package luckytail.katanacraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 石棺から第二層へ行く演出（クライアントへ）。
 *  ENTER: 石棺に入った（x,y,z = 棺の中心の床, yaw = 頭の向き）
 *  FALL: 落ち始めた
 *  ARRIVE: 着いた（x,y,z = 立つ所, yaw = 向き）
 *  END: 演出の終わり
 *  ASCEND: 第二層の石棺から、光に包まれて昇っていく（x,y,z = 棺の中心）
 *  ASCEND_ARRIVE: 第一層の中央の島へ降りてくる（x,y,z = 降りてくる所）
 */
public class S2CCoffinPacket {
    public static final int ENTER = 0, FALL = 1, ARRIVE = 2, END = 3, ASCEND = 4, ASCEND_ARRIVE = 5;

    public final int kind;
    public final double x, y, z;
    public final float yaw;

    public S2CCoffinPacket(int kind, double x, double y, double z, float yaw) {
        this.kind = kind;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
    }

    public S2CCoffinPacket(FriendlyByteBuf buf) {
        kind = buf.readByte();
        x = buf.readDouble();
        y = buf.readDouble();
        z = buf.readDouble();
        yaw = buf.readFloat();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(kind);
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeFloat(yaw);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.meikai.sea.MeikaiCinema.handle(this));
    }
}
