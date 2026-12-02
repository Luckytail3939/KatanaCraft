package luckytail.katanacraft.network;

import luckytail.katanacraft.forge.ActionMenu;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 鍛冶の画面・研ぎ師の台の操作（鞴・叩く・焼き入れ・設計図の選択・折り返しの仕上げ・土置き・研ぎ など）。
 * バニラのメニューボタン通信は 1バイトしか送れず、マルチプレイで番号が壊れるため、専用の通信にしている。
 */
public class C2SForgeActionPacket {
    private final int containerId;
    private final int action;
    private final int a;
    private final int b;
    private final int c;

    public C2SForgeActionPacket(int containerId, int action, int a, int b, int c) {
        this.containerId = containerId;
        this.action = action;
        this.a = a;
        this.b = b;
        this.c = c;
    }

    public C2SForgeActionPacket(FriendlyByteBuf buf) {
        this.containerId = buf.readVarInt();
        this.action = buf.readVarInt();
        this.a = buf.readVarInt();
        this.b = buf.readVarInt();
        this.c = buf.readVarInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(containerId);
        buf.writeVarInt(action);
        buf.writeVarInt(a);
        buf.writeVarInt(b);
        buf.writeVarInt(c);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sp = ctx.get().getSender();
        if (sp == null) return;
        AbstractContainerMenu open = sp.containerMenu;
        if (open instanceof ActionMenu menu && open.containerId == containerId && menu.stillValid(sp)) {
            menu.handleAction(sp, action, a, b, c);
        }
    }
}
