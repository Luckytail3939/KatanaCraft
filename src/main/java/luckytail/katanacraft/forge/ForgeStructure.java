package luckytail.katanacraft.forge;

import luckytail.katanacraft.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * 鍛冶場マルチブロックの判定。
 *
 * 横一列に「鞴・溶鉱炉・金床・鍛冶台・みずぶね」の順で並べる（向きは東西南北どれでも可）。
 * 溶鉱炉・金床・鍛冶台はバニラのブロックをそのまま使う。
 *
 *   [鞴][溶鉱炉][金床][鍛冶台][みずぶね]
 *    -1    0      +1    +2      +3
 *
 *  必須 : 鞴・溶鉱炉・金床（金床は欠けた金床でも可）
 *  任意 : 鍛冶台（無いと設計図が見られない）・みずぶね（無いと焼き入れできない）
 *  鍛冶台が無い場合も、みずぶねは +3 の位置に置く。
 *
 * 溶鉱炉の位置が鍛冶場の「本体」。温度・燃料・作業中の材料などは ForgeSavedData に溶鉱炉の座標で保存する。
 */
public final class ForgeStructure {
    private ForgeStructure() {}

    public static final int SEARCH = 3;

    public record Layout(BlockPos furnace, Direction dir) {
        public BlockPos bellows()   { return furnace.relative(dir.getOpposite()); }
        public BlockPos anvil()     { return furnace.relative(dir); }
        public BlockPos workbench() { return furnace.relative(dir, 2); }
        public BlockPos tank()      { return furnace.relative(dir, 3); }

        public boolean hasWorkbench(Level level) { return isWorkbench(level.getBlockState(workbench())); }
        public boolean hasTank(Level level)      { return level.getBlockState(tank()).is(ModBlocks.MIZUBUNE.get()); }

        /** pos がこの鍛冶場の一部か */
        public boolean contains(Level level, BlockPos pos) {
            return pos.equals(furnace) || pos.equals(bellows()) || pos.equals(anvil())
                    || (pos.equals(workbench()) && hasWorkbench(level))
                    || (pos.equals(tank()) && hasTank(level));
        }
    }

    public static boolean isFurnace(BlockState s)   { return s.is(Blocks.BLAST_FURNACE); }
    public static boolean isAnvil(BlockState s)     { return s.is(BlockTags.ANVIL); }
    public static boolean isWorkbench(BlockState s) { return s.is(Blocks.SMITHING_TABLE); }
    public static boolean isBellows(BlockState s)   { return s.is(ModBlocks.FUIGO.get()); }

    public static boolean isMember(BlockState s) {
        return isFurnace(s) || isAnvil(s) || isWorkbench(s) || isBellows(s) || s.is(ModBlocks.MIZUBUNE.get());
    }

    /** 溶鉱炉の位置から鍛冶場を判定する。組まれていなければ null */
    @Nullable
    public static Layout detect(Level level, BlockPos furnace) {
        if (!isFurnace(level.getBlockState(furnace))) return null;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (isBellows(level.getBlockState(furnace.relative(d.getOpposite())))
                    && isAnvil(level.getBlockState(furnace.relative(d)))) {
                return new Layout(furnace.immutable(), d);
            }
        }
        return null;
    }

    /** 鍛冶場のどれかのブロックから、本体の溶鉱炉を探す */
    @Nullable
    public static BlockPos findFurnaceFor(Level level, BlockPos member) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -SEARCH; dx <= SEARCH; dx++) {
            for (int dz = -SEARCH; dz <= SEARCH; dz++) {
                if (dx != 0 && dz != 0) continue; // 一列なので同じ行・列だけ見ればよい
                p.set(member.getX() + dx, member.getY(), member.getZ() + dz);
                Layout layout = detect(level, p);
                if (layout != null && layout.contains(level, member)) return layout.furnace();
            }
        }
        return null;
    }
}
