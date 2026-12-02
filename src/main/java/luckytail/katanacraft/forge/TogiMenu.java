package luckytail.katanacraft.forge;

import luckytail.katanacraft.registry.ModBlocks;
import luckytail.katanacraft.registry.ModItems;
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
 * 研ぎ師の台の画面のメニュー。
 * 刀身の枠に「荒研ぎした刀身」を入れて研ぎ、完了すると枠の中身が「研ぎ上げた刀身」に変わる。
 * 研ぎの様子（どこまで研げたか）は画面側で計算し、完了の時に結果だけを送る。
 */
public class TogiMenu extends AbstractContainerMenu implements ActionMenu {

    public static final int A_FINISH = 10;  // a = 仕上がり(0〜100), b = 刃の減り(%), c = 均一さ(0〜100)
    public static final int A_START = 11;   // 研ぎ始めた（ここから先、やめると経験値を消費）
    public static final int A_CANCEL = 12;  // やり直す

    /** 研ぎの途中か（サーバー側）。途中でやめると経験値を消費する */
    private boolean working;

    public static final int BLADE_X = 10, BLADE_Y = 22;
    public static final int INV_X = 47, INV_Y = 142;

    private final Container blade;
    private final ContainerLevelAccess access;
    private final BlockPos pos;

    /** クライアント側 */
    public TogiMenu(int id, Inventory inventory, FriendlyByteBuf buf) {
        this(id, inventory, new SimpleContainer(1), ContainerLevelAccess.NULL, buf.readBlockPos());
    }

    /** サーバー側 */
    public TogiMenu(int id, Inventory inventory, Container blade, ContainerLevelAccess access, BlockPos pos) {
        super(ModMenus.TOGI.get(), id);
        this.blade = blade;
        this.access = access;
        this.pos = pos;

        addSlot(new Slot(blade, 0, BLADE_X, BLADE_Y) {
            @Override public boolean mayPlace(ItemStack stack) { return stack.is(ModItems.BLADE_ARATOGI.get()); }
            @Override public int getMaxStackSize() { return 1; }
            @Override public void onTake(Player player, ItemStack stack) {
                super.onTake(player, stack);
                abortIfWorking(player); // 研ぎの途中で刀身を抜いた
            }
        });
        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 9; col++)
                addSlot(new Slot(inventory, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18));
        for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, col, INV_X + col * 18, INV_Y + 58));
    }

    public ItemStack blade() {
        return blade.getItem(0);
    }

    public BlockPos getPos() {
        return pos;
    }

    private void abortIfWorking(Player player) {
        if (working && player instanceof ServerPlayer sp) Smithing.chargeAbort(sp);
        working = false;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        abortIfWorking(player); // 研ぎの途中で画面を閉じた
    }

    @Override
    public void handleAction(ServerPlayer player, int action, int a, int b, int c) {
        if (action == A_START) {
            if (blade.getItem(0).is(ModItems.BLADE_ARATOGI.get())) working = true;
            return;
        }
        if (action == A_CANCEL) {
            abortIfWorking(player);
            return;
        }
        if (action != A_FINISH) return;
        ItemStack in = blade.getItem(0);
        if (!in.is(ModItems.BLADE_ARATOGI.get())) return;
        working = false;
        ItemStack out = new ItemStack(ModItems.BLADE_TOGI.get());
        Smithing.togi(out, in, a, b, c);
        blade.setItem(0, out);
        player.level().playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1F, 1.4F);
        player.level().playSound(null, pos, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.6F, 1.6F);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index == 0) {
            if (!moveItemStackTo(stack, 1, slots.size(), true)) return ItemStack.EMPTY;
        } else if (stack.is(ModItems.BLADE_ARATOGI.get())) {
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
        return stillValid(access, player, ModBlocks.TOGISHI_DAI.get());
    }
}
