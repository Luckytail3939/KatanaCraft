package luckytail.katanacraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 紫電・蓄雷／雷鏡のシールドの表示 */
public class S2CChikuraiPacket {
    public static final int CLOSE = 0, OPEN = 1, DISCHARGE = 2, COUNTER = 3;
    /** 蓄雷を始めた（体の動きを付ける） */
    public static final int START = 4;
    /** どの技のシールドか（蓄雷 = 紫 / 雷鏡 = 銀） */
    public static final int KIND_CHIKURAI = 0, KIND_RAIKYO = 1;

    public final int entityId;
    public final int state;
    public final int kind;
    /** 雷鏡の反撃: 斬った相手（-1 で無し） */
    public final int target;

    public S2CChikuraiPacket(int entityId, int state) {
        this(entityId, state, KIND_CHIKURAI);
    }

    public S2CChikuraiPacket(int entityId, int state, int kind) {
        this(entityId, state, kind, -1);
    }

    public S2CChikuraiPacket(int entityId, int state, int kind, int target) {
        this.entityId = entityId;
        this.state = state;
        this.kind = kind;
        this.target = target;
    }

    public S2CChikuraiPacket(FriendlyByteBuf buf) {
        this.entityId = buf.readVarInt();
        this.state = buf.readByte();
        this.kind = buf.readByte();
        this.target = buf.readVarInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeByte(state);
        buf.writeByte(kind);
        buf.writeVarInt(target);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.chikurai.ChikuraiClient.handle(this));
    }
}
