package luckytail.katanacraft.meikai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** 門の封印（黒い蜘蛛の糸）。門番のアラクネを倒すと、門が開く。壊せない */
public class GateSealBlock extends Block {
    public GateSealBlock(Properties p) {
        super(p);
    }

    @Override
    public void animateTick(BlockState s, Level level, BlockPos pos, RandomSource r) {
        if (r.nextInt(10) == 0) {
            level.addParticle(ParticleTypes.SMOKE, pos.getX() + r.nextDouble(), pos.getY() + r.nextDouble(), pos.getZ() + r.nextDouble(), 0, 0.01, 0);
        }
    }
}
