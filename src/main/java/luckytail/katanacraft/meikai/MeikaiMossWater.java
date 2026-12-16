package luckytail.katanacraft.meikai;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 冥苔は水を吸い込みやすい: 冥苔の上を流れる水は、苔の上で3マスまでしか進まない。
 * 4マス目（流れの強さが4以下）になろうとした所では、苔が水を吸って「冥苔の湿り」になり、その先へは流れない。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class MeikaiMossWater {
    private MeikaiMossWater() {}

    /** 冥苔の上で水が進めるマス数 */
    public static final int REACH = 3;

    @SubscribeEvent
    public static void onNotify(BlockEvent.NeighborNotifyEvent e) {
        LevelAccessor lv = e.getLevel();
        if (lv.isClientSide()) return;
        BlockState st = e.getState();
        if (!st.is(Blocks.WATER)) return;
        FluidState f = st.getFluidState();
        if (f.isSource() || f.getValue(FlowingFluid.FALLING)) return;
        // 水源は 8、1マス進むごとに 1 減る: 3マス目が 5
        if (f.getAmount() > 8 - REACH - 1) return;
        BlockPos pos = e.getPos();
        if (!lv.getBlockState(pos.below()).is(ModBlocks.MEIKAI_MOSS.get())) return;
        lv.setBlock(pos, ModBlocks.MEIKAI_MOSS_DAMP.get().defaultBlockState(), 3);
        // 吸い込まれる水しぶき（音は立てない）
        if (lv instanceof net.minecraft.server.level.ServerLevel sl) {
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH, pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, 4, 0.3, 0, 0.3, 0);
        }
    }
}
