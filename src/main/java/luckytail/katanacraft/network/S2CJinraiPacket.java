package luckytail.katanacraft.network;

import luckytail.katanacraft.client.ClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 紫電・迅雷降臨の始まり／終わり。slow = 周りの時間の遅さ（0〜1） */
public class S2CJinraiPacket {
    public final int entityId;
    public final boolean active;
    public final float slow;
    /** 刀の段階（空中で瞬ける回数に使う） */
    public final int level;

    public S2CJinraiPacket(int entityId, boolean active, float slow, int level) {
        this.entityId = entityId;
        this.active = active;
        this.slow = slow;
        this.level = level;
    }

    public S2CJinraiPacket(FriendlyByteBuf buf) {
        this.entityId = buf.readVarInt();
        this.active = buf.readBoolean();
        this.slow = buf.readFloat();
        this.level = buf.readVarInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeBoolean(active);
        buf.writeFloat(slow);
        buf.writeVarInt(level);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandler.handleJinrai(this));
    }
}
