package luckytail.katanacraft.forge;

import luckytail.katanacraft.item.ForgeHammerItem;
import luckytail.katanacraft.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;

/**
 * みずぶね（焼き入れ槽）。
 *  椿油（瓶）で右クリック → 油を注ぐ / ガラス瓶で右クリック → 油を汲む
 *  水バケツ / 空バケツ でも同様（水は爆発の危険あり）。油と水は混ぜられない。
 */
public class MizubuneBlock extends BaseEntityBlock {
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, 4);
    public static final BooleanProperty WATER = BooleanProperty.create("water");

    private static final VoxelShape SHAPE = Shapes.join(
            Block.box(0, 0, 0, 16, 10, 16),
            Block.box(2, 2, 2, 14, 10, 14),
            (a, b) -> a && !b);

    public MizubuneBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LEVEL, 0).setValue(WATER, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LEVEL, WATER);
    }

    @Override
    @SuppressWarnings("deprecation")
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MizubuneBlockEntity(pos, state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof ForgeHammerItem) return InteractionResult.PASS; // 槌は画面を開く
        if (!(level.getBlockEntity(pos) instanceof MizubuneBlockEntity tank)) return InteractionResult.PASS;

        MizubuneBlockEntity.Fluid type;
        int mb;
        boolean filling;
        ItemStack result;
        SoundEvent sound;
        if (held.is(ModItems.TSUBAKI_OIL.get())) {
            type = MizubuneBlockEntity.Fluid.OIL; mb = MizubuneBlockEntity.BOTTLE; filling = true;
            result = new ItemStack(Items.GLASS_BOTTLE); sound = SoundEvents.BOTTLE_EMPTY;
        } else if (held.is(Items.GLASS_BOTTLE)) {
            type = MizubuneBlockEntity.Fluid.OIL; mb = MizubuneBlockEntity.BOTTLE; filling = false;
            result = new ItemStack(ModItems.TSUBAKI_OIL.get()); sound = SoundEvents.BOTTLE_FILL;
        } else if (held.is(Items.WATER_BUCKET)) {
            type = MizubuneBlockEntity.Fluid.WATER; mb = MizubuneBlockEntity.BUCKET; filling = true;
            result = new ItemStack(Items.BUCKET); sound = SoundEvents.BUCKET_EMPTY;
        } else if (held.is(Items.BUCKET)) {
            type = MizubuneBlockEntity.Fluid.WATER; mb = MizubuneBlockEntity.BUCKET; filling = false;
            result = new ItemStack(Items.WATER_BUCKET); sound = SoundEvents.BUCKET_FILL;
        } else {
            return InteractionResult.PASS;
        }

        if (level.isClientSide) return InteractionResult.SUCCESS;

        boolean ok = filling ? tank.fill(type, mb) : tank.drain(type, mb);
        if (!ok) {
            if (filling) {
                boolean mixed = tank.getFluid() != MizubuneBlockEntity.Fluid.NONE && tank.getFluid() != type;
                player.displayClientMessage(Component.translatable(mixed
                        ? "message.katanacraft.mizubune.mix" : "message.katanacraft.mizubune.full")
                        .withStyle(ChatFormatting.GOLD), true);
            }
            return InteractionResult.CONSUME;
        }
        player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, result));
        level.playSound(null, pos, sound, SoundSource.BLOCKS, 1.0F, 1.0F);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.katanacraft.mizubune").withStyle(ChatFormatting.GRAY));
    }
}
