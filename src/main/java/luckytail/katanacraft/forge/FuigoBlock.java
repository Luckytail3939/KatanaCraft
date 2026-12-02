package luckytail.katanacraft.forge;

import luckytail.katanacraft.item.ForgeHammerItem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 鞴（ふいご）。溶鉱炉の隣に置く。
 * 鍛冶の画面のボタンか、素手などで右クリックすると、炉に風を送って温度を上げる。
 * 送るのをやめると風量が落ち、温度が下がっていく。
 */
public class FuigoBlock extends ForgeMemberBlock {

    public FuigoBlock(Properties properties) {
        super(properties, "tooltip.katanacraft.fuigo");
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.getItemInHand(hand).getItem() instanceof ForgeHammerItem) return InteractionResult.PASS; // 槌は画面を開く
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel sl)) return InteractionResult.SUCCESS;

        BlockPos furnace = ForgeStructure.findFurnaceFor(level, pos);
        if (furnace == null) return InteractionResult.PASS;
        ForgeSavedData.get(sl).getOrCreate(furnace).pump(level, furnace);
        return InteractionResult.CONSUME;
    }
}
