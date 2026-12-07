package luckytail.katanacraft.network;

import luckytail.katanacraft.client.ult.UltClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 奥義の進行（領域の展開・時が動き出す・終わり）を周りのプレイヤーに知らせる */
public class S2CUltimatePacket {
    public static final int START = 0, RESUME = 1, END = 2;

    public final int event;
    public final int casterId;
    public final Vec3 center;
    public final float yaw;
    public final int targetId;
    public final Vec3 targetPos;
    public final float radius;
    /** 技名を出すか */
    public final boolean title;

    public S2CUltimatePacket(int event, int casterId, Vec3 center, float yaw, int targetId, Vec3 targetPos, float radius, boolean title) {
        this.event = event;
        this.casterId = casterId;
        this.center = center;
        this.yaw = yaw;
        this.targetId = targetId;
        this.targetPos = targetPos;
        this.radius = radius;
        this.title = title;
    }

    public S2CUltimatePacket(FriendlyByteBuf buf) {
        this.event = buf.readVarInt();
        this.casterId = buf.readVarInt();
        this.center = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        this.yaw = buf.readFloat();
        this.targetId = buf.readVarInt();
        this.targetPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        this.radius = buf.readFloat();
        this.title = buf.readBoolean();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(event);
        buf.writeVarInt(casterId);
        buf.writeDouble(center.x);
        buf.writeDouble(center.y);
        buf.writeDouble(center.z);
        buf.writeFloat(yaw);
        buf.writeVarInt(targetId);
        buf.writeDouble(targetPos.x);
        buf.writeDouble(targetPos.y);
        buf.writeDouble(targetPos.z);
        buf.writeFloat(radius);
        buf.writeBoolean(title);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> UltClient.handle(this));
    }
}
