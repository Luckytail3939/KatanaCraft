package luckytail.katanacraft.network;

import luckytail.katanacraft.combat.RaieiPlan;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 紫電・雷影乱舞の始まり */
public class S2CRaieiPacket {
    public final int casterId;
    public final RaieiPlan plan;

    public S2CRaieiPacket(int casterId, RaieiPlan plan) {
        this.casterId = casterId;
        this.plan = plan;
    }

    public S2CRaieiPacket(FriendlyByteBuf buf) {
        this.casterId = buf.readVarInt();
        this.plan = RaieiPlan.read(buf);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(casterId);
        plan.write(buf);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.raiei.RaieiClient.handle(this));
    }
}
