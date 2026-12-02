package luckytail.katanacraft.block;

import luckytail.katanacraft.item.ForgedPartItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * 磁石の芯（置いた状態）。
 *  雷雨の時、空が見える高い所に置いてあると、雷を呼び寄せる（ランダムtick）。高いほど落ちやすく、Y70未満には落ちない。
 *  雷が落ちると charged=true（強力磁石）になり、壊すと強力磁石が取れる（出来栄えは引き継ぐ）。
 *  バニラの避雷針を上に立てたり、近くに自然の雷が落ちても着磁する（MagnetEvents）。
 */
public class MagnetCoreBlock extends BaseEntityBlock {
    public static final BooleanProperty CHARGED = BooleanProperty.create("charged");

    public static final int MIN_Y = 70;
    private static final VoxelShape SHAPE = Block.box(5, 0, 5, 11, 16, 11);

    public MagnetCoreBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(CHARGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CHARGED);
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
        return new MagnetCoreBlockEntity(pos, state);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (level.getBlockEntity(pos) instanceof MagnetCoreBlockEntity be) be.setQuality(ForgedPartItem.getQuality(stack));
    }

    /** 雷が落ちやすい度合い（1回のランダムtickで落ちる確率） */
    public static float strikeChance(Level level, BlockPos pos) {
        if (pos.getY() < MIN_Y) return 0F;
        return Math.min(0.6F, 0.05F + (pos.getY() - MIN_Y) / 100F);
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return !state.getValue(CHARGED);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(CHARGED) || !level.isThundering() || !level.canSeeSky(pos.above())) return;
        if (random.nextFloat() < strikeChance(level, pos)) {
            LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
            if (bolt != null) {
                bolt.moveTo(Vec3.atBottomCenterOf(pos.above()));
                level.addFreshEntity(bolt); // 着磁は MagnetEvents で行う
            }
        }
    }

    /** 雷を受けて着磁する */
    public static void charge(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getValue(CHARGED)) return;
        level.setBlock(pos, state.setValue(CHARGED, true), 3);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.5F, 0.6F);
        level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1F, 1.6F);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 30, 0.3, 0.5, 0.3, 0.3);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(CHARGED) && random.nextInt(3) == 0) {
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.3 + random.nextDouble() * 0.4,
                    pos.getY() + random.nextDouble(), pos.getZ() + 0.3 + random.nextDouble() * 0.4, 0, 0, 0);
        }
    }
}
