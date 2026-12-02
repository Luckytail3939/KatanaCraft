package luckytail.katanacraft.forge;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** C2SForgeActionPacket で操作を受け取れる画面（鍛冶場・研ぎ師の台） */
public interface ActionMenu {
    void handleAction(ServerPlayer player, int action, int a, int b, int c);

    boolean stillValid(Player player);
}
