package luckytail.katanacraft.forge;

import luckytail.katanacraft.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * みずぶね（焼き入れ槽）の中身。
 * 焼き入れには椿油を使う。水も入れられるが、高温の鋼を水に浸けると爆発する（段階2で実装）。
 */
public class MizubuneBlockEntity extends BlockEntity {

    public enum Fluid { NONE, OIL, WATER }

    public static final int CAPACITY = 4000;
    public static final int BOTTLE = 250;
    public static final int BUCKET = 1000;

    private Fluid fluid = Fluid.NONE;
    private int amount;

    public MizubuneBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.MIZUBUNE.get(), pos, state);
    }

    public Fluid getFluid() { return fluid; }
    public int getAmount() { return amount; }

    /** 注ぐ。種類が違う・入りきらない場合は false */
    public boolean fill(Fluid type, int mb) {
        if (fluid != Fluid.NONE && fluid != type) return false;
        if (amount + mb > CAPACITY) return false;
        fluid = type;
        amount += mb;
        changed();
        return true;
    }

    /** 汲み出す。足りない場合は false */
    public boolean drain(Fluid type, int mb) {
        if (fluid != type || amount < mb) return false;
        amount -= mb;
        if (amount <= 0) {
            amount = 0;
            fluid = Fluid.NONE;
        }
        changed();
        return true;
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            int lv = amount <= 0 ? 0 : Math.max(1, Math.round(amount * 4F / CAPACITY));
            BlockState next = state.setValue(MizubuneBlock.LEVEL, lv).setValue(MizubuneBlock.WATER, fluid == Fluid.WATER);
            if (next != state) level.setBlock(worldPosition, next, 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("Fluid", fluid.name());
        tag.putInt("Amount", amount);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        try {
            fluid = Fluid.valueOf(tag.getString("Fluid"));
        } catch (IllegalArgumentException e) {
            fluid = Fluid.NONE;
        }
        amount = tag.getInt("Amount");
    }
}
