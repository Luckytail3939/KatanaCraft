package luckytail.katanacraft.meikai;

import luckytail.katanacraft.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 冥苔の湿り: 冥苔が水を吸い込んだ跡（じゅうたんほどの薄さ）。
 * 水はこの上へは流れ込めないので、冥苔の上の水は苔から3マスまでしか広がらない（MeikaiMossWater）。
 * まわりに水がなくなると、そのうち乾いて消える。
 */
public class MeikaiMossDampBlock extends Block {
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 1, 16);

    public MeikaiMossDampBlock(Properties p) {
        super(p);
    }

    @Override
    public VoxelShape getShape(BlockState s, BlockGetter lv, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public boolean canSurvive(BlockState s, LevelReader lv, BlockPos pos) {
        return lv.getBlockState(pos.below()).is(ModBlocks.MEIKAI_MOSS.get());
    }

    @Override
    public BlockState updateShape(BlockState s, Direction dir, BlockState other, LevelAccessor lv, BlockPos pos, BlockPos otherPos) {
        return !s.canSurvive(lv, pos) ? Blocks.AIR.defaultBlockState() : super.updateShape(s, dir, other, lv, pos, otherPos);
    }

    @Override
    public void randomTick(BlockState s, ServerLevel lv, BlockPos pos, RandomSource rnd) {
        // となりや上に水がなければ、乾いて消える
        for (Direction d : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP}) {
            if (!lv.getFluidState(pos.relative(d)).isEmpty()) return;
        }
        if (rnd.nextInt(3) == 0) lv.removeBlock(pos, false);
    }
}
