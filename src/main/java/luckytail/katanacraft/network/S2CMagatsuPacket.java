package luckytail.katanacraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 冥糸・禍津大蜘蛛: 始まり（撃った位置・向き・空の沼・標的）・終わり */
public class S2CMagatsuPacket {
    public final boolean start;
    public final int casterId;
    public final Vec3 caster, sky;
    public final float yaw;
    public final int[] targets;

    private S2CMagatsuPacket(boolean start, int casterId, Vec3 caster, float yaw, Vec3 sky, int[] targets) {
        this.start = start;
        this.casterId = casterId;
        this.caster = caster;
        this.yaw = yaw;
        this.sky = sky;
        this.targets = targets;
    }

    public static S2CMagatsuPacket start(int casterId, Vec3 caster, float yaw, Vec3 sky, int[] targets) {
        return new S2CMagatsuPacket(true, casterId, caster, yaw, sky, targets);
    }

    public static S2CMagatsuPacket end(int casterId) {
        return new S2CMagatsuPacket(false, casterId, Vec3.ZERO, 0F, Vec3.ZERO, new int[0]);
    }

    public S2CMagatsuPacket(FriendlyByteBuf buf) {
        this.start = buf.readBoolean();
        this.casterId = buf.readVarInt();
        this.caster = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        this.yaw = buf.readFloat();
        this.sky = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        int n = Math.min(buf.readVarInt(), 32);
        this.targets = new int[n];
        for (int i = 0; i < n; i++) targets[i] = buf.readVarInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(start);
        buf.writeVarInt(casterId);
        buf.writeDouble(caster.x);
        buf.writeDouble(caster.y);
        buf.writeDouble(caster.z);
        buf.writeFloat(yaw);
        buf.writeDouble(sky.x);
        buf.writeDouble(sky.y);
        buf.writeDouble(sky.z);
        buf.writeVarInt(targets.length);
        for (int id : targets) buf.writeVarInt(id);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.magatsu.MagatsuClient.handle(this));
    }
}
