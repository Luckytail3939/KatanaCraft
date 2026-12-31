package luckytail.katanacraft.soul;

import luckytail.katanacraft.forge.ActionMenu;
import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.registry.ModBlocks;
import luckytail.katanacraft.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * 技の台の画面。刀の枠に刀を置くと、その刀が会得した技が並ぶ。
 * 技を押すと装備／取り外し（最大 KatanaSoul.SLOTS 個）。
 */
public class WazaMenu extends AbstractContainerMenu implements ActionMenu {

    public static final int A_TOGGLE = 20; // a = KatanaTechnique の番号
    public static final int A_BIND = 21;   // a = KatanaTechnique の番号（奥義を放つボタンを入れ替える）
    public static final int A_DIVINE = 22; // a = 神格の技の番号（KatanaTechnique.divineValues()）。選ぶ／外す

    public static final int KATANA_X = 22, KATANA_Y = 44;
    public static final int INV_X = 47, INV_Y = 142;

    private final Container katana;
    private final ContainerLevelAccess access;

    /** クライアント側 */
    public WazaMenu(int id, Inventory inventory, FriendlyByteBuf buf) {
        this(id, inventory, new SimpleContainer(1), ContainerLevelAccess.NULL, buf.readBlockPos());
    }

    /** サーバー側 */
    public WazaMenu(int id, Inventory inventory, Container katana, ContainerLevelAccess access, BlockPos pos) {
        super(ModMenus.WAZA.get(), id);
        this.katana = katana;
        this.access = access;

        addSlot(new Slot(katana, 0, KATANA_X, KATANA_Y) {
            @Override public boolean mayPlace(ItemStack stack) { return stack.getItem() instanceof KatanaItem; }
            @Override public int getMaxStackSize() { return 1; }
        });
        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 9; col++)
                addSlot(new Slot(inventory, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18));
        for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, col, INV_X + col * 18, INV_Y + 58));
    }

    public ItemStack katana() {
        return katana.getItem(0);
    }

    @Override
    public void handleAction(ServerPlayer player, int action, int a, int b, int c) {
        if (action == A_DIVINE) {
            ItemStack k = katana.getItem(0);
            KatanaTechnique[] dv = KatanaTechnique.divineValues();
            if (!(k.getItem() instanceof KatanaItem) || a < 0 || a >= dv.length) return;
            boolean was = KatanaSoul.selectedDivine(k) == dv[a];
            if (KatanaSoul.toggleDivine(k, dv[a])) {
                katana.setChanged();
                player.level().playSound(null, player.blockPosition(),
                        was ? SoundEvents.ARMOR_EQUIP_IRON : SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.8F, was ? 1.4F : 0.7F);
            } else {
                player.level().playSound(null, player.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.5F, 1F);
            }
            return;
        }
        if (action != A_TOGGLE && action != A_BIND) return;
        ItemStack k = katana.getItem(0);
        KatanaTechnique[] all = KatanaTechnique.listedValues();
        if (!(k.getItem() instanceof KatanaItem) || a < 0 || a >= all.length) return;
        if (action == A_BIND) {
            KatanaTechnique t = all[a];
            if (!t.isUltimate() || !KatanaSoul.learned(k, t)) return;
            KatanaSoul.setBind(k, t, 1 - KatanaSoul.bind(k, t));
            katana.setChanged();
            player.level().playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.5F, 1.2F);
            return;
        }
        boolean wasOn = KatanaSoul.equipped(k).contains(all[a]);
        if (KatanaSoul.toggle(k, all[a])) {
            if (!wasOn) KatanaSoul.fixBind(k, all[a]);
            katana.setChanged();
            player.level().playSound(null, player.blockPosition(),
                    wasOn ? SoundEvents.ARMOR_EQUIP_IRON : SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 0.8F, wasOn ? 1.4F : 1.0F);
        } else {
            player.level().playSound(null, player.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.5F, 1F);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index == 0) {
            if (!moveItemStackTo(stack, 1, slots.size(), true)) return ItemStack.EMPTY;
        } else if (stack.getItem() instanceof KatanaItem) {
            if (!moveItemStackTo(stack, 0, 1, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModBlocks.WAZA_DAI.get());
    }
}
