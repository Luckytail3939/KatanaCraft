package luckytail.katanacraft.network;

import luckytail.katanacraft.client.ult.UltClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 自分が止まった時の中に入った／出た（入っている間は動けない・視点も動かせない） */
public class S2CFreezePacket {
    public final boolean frozen;
    public final float yaw;
    public final float pitch;

    public S2CFreezePacket(boolean frozen, float yaw, float pitch) {
        this.frozen = frozen;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public S2CFreezePacket(FriendlyByteBuf buf) {
        this.frozen = buf.readBoolean();
        this.yaw = buf.readFloat();
        this.pitch = buf.readFloat();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(frozen);
        buf.writeFloat(yaw);
        buf.writeFloat(pitch);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> UltClient.handleFreeze(this));
    }
}
