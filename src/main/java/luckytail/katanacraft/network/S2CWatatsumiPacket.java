package luckytail.katanacraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 神格「鎖蛇・海神穿ち」: 始まり（撃った位置・向き・狙う上下）・終わり */
public class S2CWatatsumiPacket {
    public final boolean start;
    public final int casterId;
    public final Vec3 caster;
    /** 向き（度）と、狙う上下（度、上が正） */
    public final float yaw, up;

    private S2CWatatsumiPacket(boolean start, int casterId, Vec3 caster, float yaw, float up) {
        this.start = start;
        this.casterId = casterId;
        this.caster = caster;
        this.yaw = yaw;
        this.up = up;
    }

    public static S2CWatatsumiPacket start(int casterId, Vec3 caster, float yaw, float up) {
        return new S2CWatatsumiPacket(true, casterId, caster, yaw, up);
    }

    public static S2CWatatsumiPacket end(int casterId) {
        return new S2CWatatsumiPacket(false, casterId, Vec3.ZERO, 0F, 0F);
    }

    public S2CWatatsumiPacket(FriendlyByteBuf buf) {
        this.start = buf.readBoolean();
        this.casterId = buf.readVarInt();
        this.caster = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        this.yaw = buf.readFloat();
        this.up = buf.readFloat();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(start);
        buf.writeVarInt(casterId);
        buf.writeDouble(caster.x);
        buf.writeDouble(caster.y);
        buf.writeDouble(caster.z);
        buf.writeFloat(yaw);
        buf.writeFloat(up);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.mizuchi.WatatsumiClient.handle(this));
    }
}
