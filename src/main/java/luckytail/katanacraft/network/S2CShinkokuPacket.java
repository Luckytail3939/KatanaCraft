package luckytail.katanacraft.network;

import luckytail.katanacraft.combat.ShinkokuPlan;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/** 神刻断ち: 始まり（筋書きつき）・終わり */
public class S2CShinkokuPacket {
    public final boolean start;
    public final int casterId;
    @Nullable
    public final ShinkokuPlan plan;

    private S2CShinkokuPacket(boolean start, int casterId, @Nullable ShinkokuPlan plan) {
        this.start = start;
        this.casterId = casterId;
        this.plan = plan;
    }

    public static S2CShinkokuPacket start(int casterId, ShinkokuPlan plan) {
        return new S2CShinkokuPacket(true, casterId, plan);
    }

    public static S2CShinkokuPacket end(int casterId) {
        return new S2CShinkokuPacket(false, casterId, null);
    }

    public S2CShinkokuPacket(FriendlyByteBuf buf) {
        this.start = buf.readBoolean();
        this.casterId = buf.readVarInt();
        this.plan = start ? ShinkokuPlan.read(buf) : null;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(start);
        buf.writeVarInt(casterId);
        if (start && plan != null) plan.write(buf);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.shinkoku.ShinkokuClient.handle(this));
    }
}
