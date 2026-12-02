package luckytail.katanacraft.block;

import luckytail.katanacraft.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 漆の原木。剣で右クリックすると幹に傷を付け、「傷付いた漆の原木」になる（漆がにじみ出る）。
 * ※刀は右クリックが攻撃なので、刀で傷を付ける場合はスニークしながら右クリック。
 */
public class UrushiLogBlock extends RotatedPillarBlock {

    public UrushiLogBlock(Properties properties) {
        super(properties);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (!(held.getItem() instanceof SwordItem)) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;

        level.setBlock(pos, ModBlocks.SCARRED_URUSHI_LOG.get().defaultBlockState()
                .setValue(AXIS, state.getValue(AXIS))
                .setValue(ScarredUrushiLogBlock.SAP, true), 3);
        level.playSound(null, pos, SoundEvents.AXE_STRIP, SoundSource.BLOCKS, 1.0F, 1.2F);
        held.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
        return InteractionResult.CONSUME;
    }
}
