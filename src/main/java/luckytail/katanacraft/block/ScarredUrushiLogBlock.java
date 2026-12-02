package luckytail.katanacraft.block;

import luckytail.katanacraft.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 傷付いた漆の原木。
 *  sap=true  : 漆がにじんでいる → 空バケツで右クリックすると漆入りバケツが採れる
 *  sap=false : 採取後。しばらくすると（ランダムtick）また漆がにじむ
 */
public class ScarredUrushiLogBlock extends RotatedPillarBlock {
    public static final BooleanProperty SAP = BooleanProperty.create("sap");

    /** ランダムtickで漆が戻る確率（1/n）。標準設定で平均 約4〜5分 */
    private static final int REFILL_CHANCE = 4;

    public ScarredUrushiLogBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(SAP, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SAP);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (!held.is(Items.BUCKET) || !state.getValue(SAP)) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;

        player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(ModItems.URUSHI_BUCKET.get())));
        level.setBlock(pos, state.setValue(SAP, false), 3);
        level.playSound(null, pos, SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.BLOCKS, 1.0F, 0.8F);
        level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 0.6F, 0.7F);
        return InteractionResult.CONSUME;
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return !state.getValue(SAP);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.getValue(SAP) && random.nextInt(REFILL_CHANCE) == 0) {
            level.setBlock(pos, state.setValue(SAP, true), 3);
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(SAP) || random.nextInt(6) != 0) return;
        // 樹液がしたたる
        double x = pos.getX() + 0.15 + random.nextDouble() * 0.7;
        double z = pos.getZ() + 0.15 + random.nextDouble() * 0.7;
        level.addParticle(new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.BROWN_TERRACOTTA.defaultBlockState()),
                x, pos.getY() + 0.3, z, 0, 0, 0);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.katanacraft.scarred_urushi_log").withStyle(ChatFormatting.GRAY));
    }
}
