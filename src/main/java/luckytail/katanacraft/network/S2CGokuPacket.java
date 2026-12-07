package luckytail.katanacraft.network;

import luckytail.katanacraft.combat.GokuPlan;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 紫電・極磁雷葬の始まり（道すじと狙った敵） */
public class S2CGokuPacket {
    public final int casterId;
    public final GokuPlan plan;

    public S2CGokuPacket(int casterId, GokuPlan plan) {
        this.casterId = casterId;
        this.plan = plan;
    }

    public S2CGokuPacket(FriendlyByteBuf buf) {
        this.casterId = buf.readVarInt();
        this.plan = GokuPlan.read(buf);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(casterId);
        plan.write(buf);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.goku.GokuClient.handle(this));
    }
}
