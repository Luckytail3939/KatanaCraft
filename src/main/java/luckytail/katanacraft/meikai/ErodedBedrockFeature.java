package luckytail.katanacraft.meikai;

import com.mojang.serialization.Codec;
import luckytail.katanacraft.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** ディープダーク（古代都市のある所）の底の岩盤を、ところどころ「侵食された岩盤」にする */
public class ErodedBedrockFeature extends Feature<NoneFeatureConfiguration> {
    public ErodedBedrockFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        RandomSource r = ctx.random();
        int x0 = ctx.origin().getX() & ~15, z0 = ctx.origin().getZ() & ~15;
        int y0 = level.getMinBuildHeight();
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        int n = 0;
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                for (int dy = 1; dy <= 4; dy++) {
                    q.set(x0 + dx, y0 + dy, z0 + dz);
                    if (level.getBlockState(q).is(Blocks.BEDROCK) && r.nextInt(3) == 0) {
                        level.setBlock(q, ModBlocks.ERODED_BEDROCK.get().defaultBlockState(), 2);
                        n++;
                    }
                }
            }
        }
        return n > 0;
    }
}
