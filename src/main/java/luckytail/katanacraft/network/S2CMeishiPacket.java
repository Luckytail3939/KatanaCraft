package luckytail.katanacraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 冥糸の技の見た目（クライアントへ）。
 *  GETSURIN_START: 月輪八脚の脚が生える（a = 長さ）
 *  GETSURIN_SLASH: 月の輪の斬撃（x,y,z = 中心, f1 = 面の傾き, f2 = 大きさ, a = 斬った脚）
 *  KUMOJIN_OPEN / KUMOJIN_CLOSE: 蜘蛛陣を張る（a = 長さ）・消える
 *  KUMOJIN_COUNTER: 巣が反撃した（x,y,z = 相手の位置, f1 = 相手の番号, a = 1 なら飛び道具を斬り落とした）
 *  KUMOJIN_HIDE: 刀を持っていない間、陣が引っ込む（a = 1 引っ込む / 0 戻る）
 *  THREAD: 冥糸の固有技「魂縫い」の糸の先（x,y,z, a = 0 飛んでいる / 1 縫い止めた / 2 消えた）
 */
public class S2CMeishiPacket {
    public static final int GETSURIN_START = 0, GETSURIN_SLASH = 1, KUMOJIN_OPEN = 2, KUMOJIN_CLOSE = 3, KUMOJIN_COUNTER = 4, THREAD = 5, KUMOJIN_HIDE = 6;

    public final int kind, casterId, a;
    public final float x, y, z, f1, f2;

    public S2CMeishiPacket(int kind, int casterId, int a, double x, double y, double z, float f1, float f2) {
        this.kind = kind;
        this.casterId = casterId;
        this.a = a;
        this.x = (float) x;
        this.y = (float) y;
        this.z = (float) z;
        this.f1 = f1;
        this.f2 = f2;
    }

    public S2CMeishiPacket(FriendlyByteBuf buf) {
        kind = buf.readByte();
        casterId = buf.readVarInt();
        a = buf.readVarInt();
        x = buf.readFloat();
        y = buf.readFloat();
        z = buf.readFloat();
        f1 = buf.readFloat();
        f2 = buf.readFloat();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(kind);
        buf.writeVarInt(casterId);
        buf.writeVarInt(a);
        buf.writeFloat(x);
        buf.writeFloat(y);
        buf.writeFloat(z);
        buf.writeFloat(f1);
        buf.writeFloat(f2);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.meishi.MeishiFx.handle(this));
    }
}
