package luckytail.katanacraft.meikai;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 月光草: 冥界第一層の地面に生える、ほのかに光る草。冥苔・苔・土の上に生える */
public class MoonlightGrassBlock extends BushBlock {
    private static final VoxelShape SHAPE = BushBlock.box(2, 0, 2, 14, 11, 14);

    public MoonlightGrassBlock(Properties p) {
        super(p);
    }

    @Override
    public VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    protected boolean mayPlaceOn(BlockState s, BlockGetter level, BlockPos pos) {
        return s.is(luckytail.katanacraft.registry.ModBlocks.MEIKAI_MOSS.get()) || s.is(luckytail.katanacraft.registry.ModBlocks.MEIFU_SOIL.get()) || s.is(Blocks.MOSS_BLOCK) || s.is(BlockTags.DIRT);
    }
}
