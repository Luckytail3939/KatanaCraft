package luckytail.katanacraft.item;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;

/**
 * 砂鉄の純度を、取った場所のまわりから決める。
 *
 *  基本            25
 *  山岳バイオーム   周囲（半径約70ブロック）に多いほど 最大 +30
 *  メサ（荒野）     周囲に多いほど 最大 +30
 *  鉱脈            足元の地中（半径8・深さ16）にある鉄鉱石・鉄の原石ブロックの数で 最大 +20
 *  ばらつき        ±6
 *
 * 結果は 5 刻みに丸める（同じ純度の砂鉄が重なるように）。
 * バイオームを追加した時は、ここに「砂鉄の質が良いバイオーム」を足していく。
 */
public final class IronSandPurity {
    private IronSandPurity() {}

    public static final int BASE = 25;
    public static final int SAMPLE_STEP = 24, SAMPLE_RADIUS = 3; // 7×7 点を 24 ブロックおきに調べる
    public static final int ORE_RADIUS = 8, ORE_DEPTH = 16;

    public record Result(int purity, int mountain, int badlands, int ore) {}

    public static Result compute(ServerLevel level, BlockPos pos, RandomSource random) {
        int mountains = 0, badlands = 0, samples = 0;
        for (int dx = -SAMPLE_RADIUS; dx <= SAMPLE_RADIUS; dx++) {
            for (int dz = -SAMPLE_RADIUS; dz <= SAMPLE_RADIUS; dz++) {
                BlockPos p = pos.offset(dx * SAMPLE_STEP, 0, dz * SAMPLE_STEP);
                // 山岳は高さで変わるので、少し上でも調べる
                Holder<Biome> low = level.getBiome(p);
                Holder<Biome> high = level.getBiome(p.atY(Math.min(level.getMaxBuildHeight() - 1, 120)));
                if (low.is(BiomeTags.IS_MOUNTAIN) || high.is(BiomeTags.IS_MOUNTAIN)) mountains++;
                if (low.is(BiomeTags.IS_BADLANDS) || high.is(BiomeTags.IS_BADLANDS)) badlands++;
                samples++;
            }
        }
        int mountainBonus = Math.round(30F * Math.min(1F, mountains / (samples * 0.4F)));
        int badlandsBonus = Math.round(30F * Math.min(1F, badlands / (samples * 0.4F)));

        int ores = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -ORE_RADIUS; dx <= ORE_RADIUS; dx++) {
            for (int dz = -ORE_RADIUS; dz <= ORE_RADIUS; dz++) {
                for (int dy = 0; dy <= ORE_DEPTH; dy++) {
                    m.set(pos.getX() + dx, pos.getY() - dy, pos.getZ() + dz);
                    if (!level.isLoaded(m)) continue;
                    BlockState s = level.getBlockState(m);
                    if (s.is(Tags.Blocks.ORES_IRON) || s.is(Blocks.RAW_IRON_BLOCK)) ores++;
                }
            }
        }
        int oreBonus = Math.min(20, ores * 2);

        int purity = BASE + mountainBonus + badlandsBonus + oreBonus + random.nextInt(13) - 6;
        purity = Math.max(5, Math.min(100, Math.round(purity / 5F) * 5));
        return new Result(purity, mountainBonus, badlandsBonus, oreBonus);
    }
}
