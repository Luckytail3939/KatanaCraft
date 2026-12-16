package luckytail.katanacraft.meikai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 侵食された岩盤（古代都市の下）。掘り抜くと、底が抜けて冥界の果て（第一層の天井近く）へ落ちる。
 */
public class ErodedBedrockBlock extends Block {
    public ErodedBedrockBlock(Properties p) {
        super(p);
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        super.playerWillDestroy(level, pos, state, player);
        if (!level.isClientSide && player instanceof ServerPlayer sp && !sp.isCreative()) {
            MeikaiTravel.fallThrough(sp, pos);
        }
    }

    @Override
    public void animateTick(BlockState s, Level level, BlockPos pos, RandomSource r) {
        if (r.nextInt(6) == 0) {
            level.addParticle(ParticleTypes.SCULK_SOUL, pos.getX() + r.nextDouble(), pos.getY() + 1.02, pos.getZ() + r.nextDouble(), 0, 0.02, 0);
        }
    }
}
