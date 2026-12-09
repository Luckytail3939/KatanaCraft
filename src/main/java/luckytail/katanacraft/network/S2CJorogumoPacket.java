package luckytail.katanacraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 冥糸・絡新婦: 巣を張る（CREATE）・魔法陣が爆ぜる（BLOW）・巣が消える（END） */
public class S2CJorogumoPacket {
    public static final int CREATE = 0, BLOW = 1, END = 2;

    public final int type, casterId, index;
    public final Vec3[] nodes, portals;
    public final int[][] edges;

    private S2CJorogumoPacket(int type, int casterId, int index, Vec3[] nodes, int[][] edges, Vec3[] portals) {
        this.type = type;
        this.casterId = casterId;
        this.index = index;
        this.nodes = nodes;
        this.edges = edges;
        this.portals = portals;
    }

    public static S2CJorogumoPacket create(int casterId, Vec3[] nodes, int[][] edges, Vec3[] portals) {
        return new S2CJorogumoPacket(CREATE, casterId, -1, nodes, edges, portals);
    }

    public static S2CJorogumoPacket blow(int casterId, int index) {
        return new S2CJorogumoPacket(BLOW, casterId, index, new Vec3[0], new int[0][], new Vec3[0]);
    }

    public static S2CJorogumoPacket end(int casterId) {
        return new S2CJorogumoPacket(END, casterId, -1, new Vec3[0], new int[0][], new Vec3[0]);
    }

    public S2CJorogumoPacket(FriendlyByteBuf buf) {
        this.type = buf.readByte();
        this.casterId = buf.readVarInt();
        this.index = buf.readVarInt();
        this.nodes = readVecs(buf);
        int ne = Math.min(buf.readVarInt(), 64);
        this.edges = new int[ne][];
        for (int i = 0; i < ne; i++) edges[i] = new int[] {buf.readVarInt(), buf.readVarInt()};
        this.portals = readVecs(buf);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(type);
        buf.writeVarInt(casterId);
        buf.writeVarInt(index);
        writeVecs(buf, nodes);
        buf.writeVarInt(edges.length);
        for (int[] e : edges) {
            buf.writeVarInt(e[0]);
            buf.writeVarInt(e[1]);
        }
        writeVecs(buf, portals);
    }

    private static Vec3[] readVecs(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), 64);
        Vec3[] v = new Vec3[n];
        for (int i = 0; i < n; i++) v[i] = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        return v;
    }

    private static void writeVecs(FriendlyByteBuf buf, Vec3[] v) {
        buf.writeVarInt(v.length);
        for (Vec3 p : v) {
            buf.writeDouble(p.x);
            buf.writeDouble(p.y);
            buf.writeDouble(p.z);
        }
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> luckytail.katanacraft.client.jorogumo.JorogumoClient.handle(this));
    }
}
