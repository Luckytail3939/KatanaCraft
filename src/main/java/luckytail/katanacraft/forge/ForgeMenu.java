package luckytail.katanacraft.forge;

import luckytail.katanacraft.item.BlueprintItem;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * 鍛冶の画面のメニュー（サーバー⇔クライアントで共有）。
 *
 * スロット: 燃料 / 3×3の材料 / 完成品 / 設計図を収める枠 / プレイヤーのインベントリ
 * 操作    : C2SForgeActionPacket で、鞴・中止・叩く・焼き入れ・設計図の選択・折り返しの仕上げ・土置き・研ぎ を送る
 */
public class ForgeMenu extends AbstractContainerMenu implements ActionMenu {

    // 操作の番号（C2SForgeActionPacket）。a・b は操作ごとの値
    public static final int A_PUMP = 0, A_CANCEL = 1;
    public static final int A_HIT = 2;          // a = 評価(0〜3)
    public static final int A_QUENCH = 3;       // a = 評価(0〜3)
    public static final int A_SELECT = 4;       // a = 設計図の番号
    public static final int A_FINISH_FOLD = 5;
    public static final int A_CLAY = 6;         // a = 土の量(%), b = 刃先の土・いちばん多い所(%), c = 均一さ(0〜100)
    public static final int A_GRIND = 7;        // a = 研ぎの出来, b = 研ぎすぎ(%)
    public static final int A_START_GRIND = 8;  // 荒研ぎを始めた（ここから先、やめると経験値を消費）

    // 同期する値の番号（short で送られるので 32767 以下）
    public static final int D_TEMP = 0, D_AIR = 1, D_BURN = 2, D_FLAGS = 3, D_TANK = 4, D_FLUID = 5,
            D_PHASE = 6, D_BLUEPRINT = 7, D_WORK_HEAT = 8, D_HITS = 9, D_LIBRARY = 10, D_QUALITY = 11,
            D_SMELT = 12, D_PURITY = 13, D_CARBON = 14, D_IMPURITY = 15, D_FOLDS = 16, D_COUNT = 17;
    public static final int FLAG_FORMED = 1, FLAG_WORKBENCH = 2, FLAG_TANK = 4;

    // スロット配置（ForgeScreen と合わせる）
    public static final int GRID_X = 34, GRID_Y = 28;
    public static final int FUEL_X = 34, FUEL_Y = 110;
    public static final int OUT_X = 72, OUT_Y = 110;
    public static final int BLUEPRINT_SLOT_X = 228, BLUEPRINT_SLOT_Y = 116;
    public static final int INV_X = 47, INV_Y = 162;

    private final ContainerData data;
    private final BlockPos pos;
    @Nullable private final ForgeData forge;     // サーバー側のみ
    @Nullable private final ServerLevel level;   // サーバー側のみ

    /** クライアント側で「設計図」タブを開いているか（設計図の枠の表示切り替え用） */
    public boolean clientBlueprintTab;

    /** クライアント側（パケットから生成） */
    public ForgeMenu(int id, Inventory inventory, FriendlyByteBuf buf) {
        this(id, inventory, buf.readBlockPos(), new SimpleContainer(ForgeData.SIZE), new SimpleContainerData(D_COUNT), null, null);
    }

    /** サーバー側 */
    public ForgeMenu(int id, Inventory inventory, ForgeData forge, ServerLevel level, BlockPos pos) {
        this(id, inventory, pos, forge.inv, serverData(forge, level, pos), forge, level);
    }

    private ForgeMenu(int id, Inventory inventory, BlockPos pos, Container inv, ContainerData data,
                      @Nullable ForgeData forge, @Nullable ServerLevel level) {
        super(luckytail.katanacraft.registry.ModMenus.FORGE.get(), id);
        this.data = data;
        this.pos = pos;
        this.forge = forge;
        this.level = level;

        addSlot(new Slot(inv, ForgeData.SLOT_FUEL, FUEL_X, FUEL_Y) {
            @Override public boolean mayPlace(ItemStack stack) { return ForgeData.isFuel(stack); }
        });
        for (int i = 0; i < 9; i++) {
            addSlot(new Slot(inv, ForgeData.SLOT_GRID + i, GRID_X + (i % 3) * 18, GRID_Y + (i / 3) * 18) {
                @Override public boolean mayPlace(ItemStack stack) { return !locked(); }
                @Override public boolean mayPickup(Player player) { return !locked(); }
            });
        }
        addSlot(new Slot(inv, ForgeData.SLOT_OUTPUT, OUT_X, OUT_Y) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
        });
        addSlot(new Slot(inv, ForgeData.SLOT_BLUEPRINT, BLUEPRINT_SLOT_X, BLUEPRINT_SLOT_Y) {
            @Override public boolean mayPlace(ItemStack stack) { return BlueprintItem.getBlueprint(stack) != null && hasWorkbench(); }
            @Override public boolean isActive() { return forge != null || (clientBlueprintTab && hasWorkbench()); }
        });
        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 9; col++)
                addSlot(new Slot(inventory, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18));
        for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, col, INV_X + col * 18, INV_Y + 58));
        addDataSlots(data);
    }

    private static ContainerData serverData(ForgeData f, ServerLevel level, BlockPos pos) {
        return new ContainerData() {
            @Override
            public int get(int index) {
                ForgeStructure.Layout l = f.layout(pos);
                MizubuneBlockEntity tank = ForgeData.tank(level, l);
                return switch (index) {
                    case D_TEMP -> Math.round(f.temperature);
                    case D_AIR -> Math.round(f.air * 10F);
                    case D_BURN -> f.burnTotal <= 0 ? 0 : Math.round(f.burnLeft / f.burnTotal * 1000F);
                    case D_FLAGS -> l == null ? 0 : FLAG_FORMED | (l.hasWorkbench(level) ? FLAG_WORKBENCH : 0) | (l.hasTank(level) ? FLAG_TANK : 0);
                    case D_TANK -> tank != null ? tank.getAmount() : 0;
                    case D_FLUID -> tank != null ? tank.getFluid().ordinal() : 0;
                    case D_PHASE -> f.phase.ordinal();
                    case D_BLUEPRINT -> f.blueprint;
                    case D_WORK_HEAT -> Math.round(f.workHeat);
                    case D_HITS -> f.hits;
                    case D_LIBRARY -> f.libraryMask();
                    case D_QUALITY -> Math.round(f.quality() * 100F);
                    case D_SMELT -> Math.round(f.smeltFraction() * 1000F);
                    case D_PURITY -> f.blueprint() != null ? f.avgPurity(f.blueprint()) : 0;
                    case D_CARBON -> f.blueprint() != null && f.blueprint().fold() ? f.foldCarbon(f.blueprint()) : 0;
                    case D_IMPURITY -> f.blueprint() != null && f.blueprint().fold() ? f.foldImpurity(f.blueprint()) : 0;
                    case D_FOLDS -> f.folds;
                    default -> 0;
                };
            }
            @Override public void set(int index, int value) {}
            @Override public int getCount() { return D_COUNT; }
        };
    }

    // ---- 同期された値 ----
    public BlockPos getPos() { return pos; }
    public int temperature() { return data.get(D_TEMP); }
    public float air() { return data.get(D_AIR) / 10F; }
    public float burnProgress() { return data.get(D_BURN) / 1000F; }
    public boolean formed() { return (data.get(D_FLAGS) & FLAG_FORMED) != 0; }
    public boolean hasWorkbench() { return (data.get(D_FLAGS) & FLAG_WORKBENCH) != 0; }
    public boolean hasTank() { return (data.get(D_FLAGS) & FLAG_TANK) != 0; }
    public int tankAmount() { return data.get(D_TANK); }
    public MizubuneBlockEntity.Fluid tankFluid() {
        int i = data.get(D_FLUID);
        MizubuneBlockEntity.Fluid[] v = MizubuneBlockEntity.Fluid.values();
        return i >= 0 && i < v.length ? v[i] : MizubuneBlockEntity.Fluid.NONE;
    }
    public ForgeData.Phase phase() {
        int i = data.get(D_PHASE);
        ForgeData.Phase[] v = ForgeData.Phase.values();
        return i >= 0 && i < v.length ? v[i] : ForgeData.Phase.NONE;
    }
    public int blueprintIndex() { return (short) data.get(D_BLUEPRINT); }
    @Nullable public Blueprints.Blueprint blueprint() { return Blueprints.get(blueprintIndex()); }
    public int workHeat() { return data.get(D_WORK_HEAT); }
    public int hits() { return data.get(D_HITS); }
    public int library() { return data.get(D_LIBRARY); }
    public boolean knows(int index) { return (library() & (1 << index)) != 0; }
    public int quality() { return data.get(D_QUALITY); }
    public float smeltProgress() { return data.get(D_SMELT) / 1000F; }
    public int purity() { return data.get(D_PURITY); }
    public int carbon() { return data.get(D_CARBON); }
    public int impurity() { return data.get(D_IMPURITY); }
    public int folds() { return data.get(D_FOLDS); }
    public boolean started() { return hits() > 0 || data.get(D_SMELT) > 0; }
    public boolean locked() {
        ForgeData.Phase p = phase();
        return started() || p == ForgeData.Phase.HAMMERING || p == ForgeData.Phase.QUENCH || p == ForgeData.Phase.SMELTING;
    }

    // ---- ボタン ----
    /** クライアントからの操作（サーバー側） */
    @Override
    public void handleAction(ServerPlayer sp, int action, int a, int b, int c) {
        if (forge == null || level == null) return;
        switch (action) {
            case A_PUMP -> forge.pump(level, pos);
            case A_CANCEL -> forge.abort(sp);
            case A_START_GRIND -> forge.startGrind(sp);
            case A_HIT -> forge.hit(a, sp, pos);
            case A_QUENCH -> forge.quench(a, sp, pos);
            case A_SELECT -> forge.select(a, level, pos);
            case A_FINISH_FOLD -> forge.finishFold(sp, pos);
            case A_CLAY -> forge.finishClay(a, b, c, sp, pos);
            case A_GRIND -> forge.finishGrind(a, b, sp, pos);
            default -> {}
        }
    }

    // ---- シフトクリック ----
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int forgeSlots = ForgeData.SIZE, end = slots.size();
        if (index < forgeSlots) {
            if (!slot.mayPickup(player) || !moveItemStackTo(stack, forgeSlots, end, true)) return ItemStack.EMPTY;
        } else if (ForgeData.isFuel(stack)) {
            if (!moveItemStackTo(stack, 0, 1, false)) return ItemStack.EMPTY;
        } else if (BlueprintItem.getBlueprint(stack) != null && hasWorkbench()) {
            if (!moveItemStackTo(stack, ForgeData.SLOT_BLUEPRINT, ForgeData.SLOT_BLUEPRINT + 1, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (forge != null && player instanceof ServerPlayer sp) forge.onClose(sp);
    }

    @Override
    public boolean stillValid(Player player) {
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0) return false;
        return level == null || ForgeStructure.isFurnace(level.getBlockState(pos));
    }
}
