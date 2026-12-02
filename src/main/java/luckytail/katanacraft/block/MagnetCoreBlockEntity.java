package luckytail.katanacraft.block;

import luckytail.katanacraft.item.ForgedPartItem;
import luckytail.katanacraft.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 置いた磁石の芯の出来栄え（壊した時にルートテーブルの copy_nbt でアイテムへ戻す） */
public class MagnetCoreBlockEntity extends BlockEntity {
    private int quality = 50;

    public MagnetCoreBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.MAGNET_CORE.get(), pos, state);
    }

    public void setQuality(int q) {
        quality = q;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt(ForgedPartItem.TAG, quality);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains(ForgedPartItem.TAG)) quality = tag.getInt(ForgedPartItem.TAG);
    }
}
