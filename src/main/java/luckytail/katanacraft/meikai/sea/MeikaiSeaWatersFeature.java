package luckytail.katanacraft.meikai.sea;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * 冥海の小皿の水と、縁から落ちる滝（1区画に1回）。
 * 滝は「縁の上で横に流れ出る水 → 真下へ落ちる水」の列を、下の水面まで置く。
 */
public class MeikaiSeaWatersFeature extends Feature<NoneFeatureConfiguration> {
    private static final BlockState SOURCE = Blocks.WATER.defaultBlockState();
    private static final BlockState SPILL = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 1);
    private static final BlockState FALLING = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 8);

    public MeikaiSeaWatersFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel lv = ctx.level();
        BlockPos o = ctx.origin();
        int x0 = o.getX() & ~15, z0 = o.getZ() & ~15;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        MeikaiSeaLayout.Column c = new MeikaiSeaLayout.Column();
        boolean any = false;
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = x0 + dx, z = z0 + dz;
                MeikaiSeaLayout.compute(x + 0.5, z + 0.5, c);
                for (int w = 0; w < c.wn; w++) {
                    for (int y = c.wLo[w]; y <= c.wHi[w]; y++) {
                        if (lv.getBlockState(m.set(x, y, z)).isAir()) {
                            lv.setBlock(m, SOURCE, 2);
                            any = true;
                        }
                    }
                }
                for (int f = 0; f < c.fn; f++) {
                    for (int y = c.fHi[f]; y >= c.fLo[f]; y--) {
                        if (!lv.getBlockState(m.set(x, y, z)).isAir()) break;
                        lv.setBlock(m, y == c.fHi[f] ? SPILL : FALLING, 2);
                        any = true;
                    }
                }
            }
        }
        return any;
    }
}
