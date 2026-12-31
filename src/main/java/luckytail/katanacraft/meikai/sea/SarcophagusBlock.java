package luckytail.katanacraft.meikai.sea;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 湖底の石棺（2ブロックの長さ。ベッドと同じく HEAD が FACING の向きの端）。
 * ふたは開いている。入る（右クリック）と、ふたが閉まる演出のあと第二層（冥海）へ落ちていく。
 * ふたは入った人の画面にだけ描く（{@code client.meikai.sea.MeikaiCinema}）。
 */
public class SarcophagusBlock extends HorizontalDirectionalBlock {
    public static final EnumProperty<BedPart> PART = BlockStateProperties.BED_PART;

    private static final VoxelShape FLOOR = Block.box(1, 0, 1, 15, 2, 15);

    public SarcophagusBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, BedPart.FOOT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, PART);
    }

    /** 頭の側のブロック */
    public static BlockPos head(BlockPos pos, BlockState st) {
        return st.getValue(PART) == BedPart.HEAD ? pos : pos.relative(st.getValue(FACING));
    }

    @Override
    public InteractionResult use(BlockState st, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer sp) MeikaiSea.enterCoffin(sp, head(pos, st), st.getValue(FACING));
        return InteractionResult.CONSUME;
    }

    @Override
    public VoxelShape getShape(BlockState st, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        Direction f = st.getValue(FACING);
        boolean head = st.getValue(PART) == BedPart.HEAD;
        // 端の壁は、頭なら FACING の側、足なら反対の側
        Direction end = head ? f : f.getOpposite();
        VoxelShape s = Shapes.or(FLOOR, side(f.getClockWise()), side(f.getCounterClockWise()), side(end));
        return s;
    }

    private static VoxelShape side(Direction d) {
        return switch (d) {
            case NORTH -> Block.box(1, 0, 1, 15, 12, 3);
            case SOUTH -> Block.box(1, 0, 13, 15, 12, 15);
            case WEST -> Block.box(1, 0, 1, 3, 12, 15);
            default -> Block.box(13, 0, 1, 15, 12, 15);
        };
    }

    /**
     * 石棺の祠を置く: 深層岩の台（5×7）と四隅の魂のランタン、まん中に石棺（頭は北）。
     * floor = 台の高さ（石棺はその1つ上）。台の上は空け、下は支えを入れる。
     */
    public static void placeShrine(net.minecraft.server.level.ServerLevel sl, int cx, int floor, int cz) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockState dais = net.minecraft.world.level.block.Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        BlockState edge = net.minecraft.world.level.block.Blocks.DEEPSLATE_TILES.defaultBlockState();
        BlockState air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                boolean rim = Math.abs(dx) == 2 || Math.abs(dz) == 3;
                sl.setBlock(m.set(cx + dx, floor, cz + dz), rim ? edge : dais, 3);
                for (int y = floor + 1; y <= floor + 4; y++) {
                    m.set(cx + dx, y, cz + dz);
                    if (!sl.getBlockState(m).isAir()) sl.setBlock(m, air, 3);
                }
                for (int y = floor - 1; y > floor - 6; y--) {
                    m.set(cx + dx, y, cz + dz);
                    if (sl.getBlockState(m).isAir() || !sl.getFluidState(m).isEmpty())
                        sl.setBlock(m, net.minecraft.world.level.block.Blocks.COBBLED_DEEPSLATE.defaultBlockState(), 3);
                }
            }
        }
        for (int dx : new int[]{-2, 2}) {
            for (int dz : new int[]{-3, 3}) {
                sl.setBlock(m.set(cx + dx, floor + 1, cz + dz), net.minecraft.world.level.block.Blocks.DEEPSLATE_BRICK_WALL.defaultBlockState(), 3);
                sl.setBlock(m.set(cx + dx, floor + 2, cz + dz), net.minecraft.world.level.block.Blocks.SOUL_LANTERN.defaultBlockState(), 3);
            }
        }
        BlockState c = luckytail.katanacraft.registry.ModBlocks.SARCOPHAGUS.get().defaultBlockState().setValue(FACING, Direction.NORTH);
        sl.setBlock(new BlockPos(cx, floor + 1, cz - 1), c.setValue(PART, BedPart.HEAD), 3);
        sl.setBlock(new BlockPos(cx, floor + 1, cz), c.setValue(PART, BedPart.FOOT), 3);
    }
}
