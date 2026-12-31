package luckytail.katanacraft.meikai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 冥界の雲（雲海のブロック）。当たり判定がなく、すり抜けられる。
 * 1つだけなら向こうが少し透けて見え、重なるほど見えなくなる（薄雲と濃雲の2種類）。
 * ブロックなので、Distant Horizons の遠くの景色にもそのまま描かれる。
 */
public class MeikaiCloudBlock extends Block {
    public MeikaiCloudBlock(Properties p) {
        super(p);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState st, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public VoxelShape getVisualShape(BlockState st, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    /**
     * 雲どうしの境目の面は、2枚重ならないように片側だけ描く（下・北・西の面を省く）。
     * 面を省きすぎないので、雲を重ねるほど面が重なって白く濃くなり、向こうが見えなくなる。
     */
    @Override
    public boolean skipRendering(BlockState st, BlockState other, Direction dir) {
        if (other.getBlock() instanceof MeikaiCloudBlock) return dir == Direction.DOWN || dir == Direction.NORTH || dir == Direction.WEST;
        return super.skipRendering(st, other, dir);
    }

    @Override
    public float getShadeBrightness(BlockState st, BlockGetter level, BlockPos pos) {
        return 1.0F;
    }

    /**
     * 空の光は「通さない」ことにする（光は弱めない: getLightBlock = 0）。
     * Distant Horizons は「空の光を通して、光をさえぎらない」ブロックを透明（空気と同じ）として描かないため。
     */
    @Override
    public boolean propagatesSkylightDown(BlockState st, BlockGetter level, BlockPos pos) {
        return false;
    }

    @Override
    public int getLightBlock(BlockState st, BlockGetter level, BlockPos pos) {
        return 0;
    }
}
