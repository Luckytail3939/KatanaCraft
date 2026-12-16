package luckytail.katanacraft.meikai;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** 冥蜘蛛の森: 茸の傘の下や地面に、蜘蛛の巣が少しずつかかる */
public class MeikumoWebsFeature extends Feature<NoneFeatureConfiguration> {
    public MeikumoWebsFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        RandomSource r = ctx.random();
        BlockPos o = ctx.origin();
        int n = 0;
        for (int i = 0; i < 6; i++) {
            BlockPos q = o.offset(r.nextInt(7) - 3, r.nextInt(8), r.nextInt(7) - 3);
            if (!level.getBlockState(q).isAir()) continue;
            // 上か横に何かあれば巣を掛ける
            boolean anchor = !level.getBlockState(q.above()).isAir() || !level.getBlockState(q.north()).isAir()
                    || !level.getBlockState(q.east()).isAir() || !level.getBlockState(q.below()).isAir();
            if (anchor) {
                level.setBlock(q, Blocks.COBWEB.defaultBlockState(), 2);
                n++;
            }
        }
        return n > 0;
    }
}
