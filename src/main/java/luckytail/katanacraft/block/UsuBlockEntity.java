package luckytail.katanacraft.block;

import luckytail.katanacraft.registry.ModBlockEntities;
import luckytail.katanacraft.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 臼の中身（椿の実の数・すりつぶし具合・油の量） */
public class UsuBlockEntity extends BlockEntity {

    public static final int MAX_SEEDS = 8;
    public static final int GRINDS_PER_SEED = 4;   // 実1つをつぶすのに必要な回数
    public static final int OIL_PER_BOTTLE = 2;    // 瓶1本に必要な油（実2つ分）
    public static final int MAX_OIL = 8;

    private int seeds;
    private int grind;
    private int oil;

    public UsuBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.USU.get(), pos, state);
    }

    public InteractionResult interact(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        boolean client = level == null || level.isClientSide;
        // クライアントは中身の数を知らないので、見た目の状態（CONTENT）で判断する
        int content = getBlockState().getValue(UsuBlock.CONTENT);

        // 実を入れる
        if (held.is(ModItems.TSUBAKI_SEEDS.get())) {
            if (seeds >= MAX_SEEDS) {
                if (!client) player.displayClientMessage(Component.translatable("message.katanacraft.usu.full").withStyle(ChatFormatting.GOLD), true);
                return InteractionResult.sidedSuccess(client);
            }
            if (!client) {
                int n = player.isShiftKeyDown() ? Math.min(held.getCount(), MAX_SEEDS - seeds) : 1;
                seeds += n;
                if (!player.getAbilities().instabuild) held.shrink(n);
                level.playSound(null, worldPosition, SoundEvents.COMPOSTER_FILL, SoundSource.BLOCKS, 1.0F, 1.2F);
                changed();
            }
            return InteractionResult.sidedSuccess(client);
        }

        // 油を汲む
        if (held.is(Items.GLASS_BOTTLE)) {
            if (client ? content != 2 : oil < OIL_PER_BOTTLE) return InteractionResult.PASS;
            if (!client) {
                oil -= OIL_PER_BOTTLE;
                player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(ModItems.TSUBAKI_OIL.get())));
                level.playSound(null, worldPosition, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0F, 0.9F);
                changed();
            }
            return InteractionResult.sidedSuccess(client);
        }

        // 素手ですりつぶす
        if (held.isEmpty() && hand == InteractionHand.MAIN_HAND && (client ? content >= 1 : seeds > 0)) {
            if (oil >= MAX_OIL) {
                if (!client) player.displayClientMessage(Component.translatable("message.katanacraft.usu.full").withStyle(ChatFormatting.GOLD), true);
                return InteractionResult.sidedSuccess(client);
            }
            if (!client) {
                grind++;
                level.playSound(null, worldPosition, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.5F, 0.8F + level.random.nextFloat() * 0.3F);
                if (level instanceof ServerLevel sl) {
                    sl.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(ModItems.TSUBAKI_SEEDS.get())),
                            worldPosition.getX() + 0.5, worldPosition.getY() + 0.75, worldPosition.getZ() + 0.5, 4, 0.12, 0.05, 0.12, 0.05);
                }
                if (grind >= GRINDS_PER_SEED) {
                    grind = 0;
                    seeds--;
                    oil++;
                    level.playSound(null, worldPosition, SoundEvents.HONEY_BLOCK_STEP, SoundSource.BLOCKS, 0.8F, 1.2F);
                }
                changed();
            }
            return InteractionResult.sidedSuccess(client);
        }
        return InteractionResult.PASS;
    }

    /** 壊された時に落とす実 */
    public ItemStack takeSeedsForDrop() {
        ItemStack s = seeds > 0 ? new ItemStack(ModItems.TSUBAKI_SEEDS.get(), seeds) : ItemStack.EMPTY;
        seeds = 0;
        return s;
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) {
            int content = oil > 0 ? 2 : seeds > 0 ? 1 : 0;
            BlockState state = getBlockState();
            if (state.getValue(UsuBlock.CONTENT) != content) level.setBlock(worldPosition, state.setValue(UsuBlock.CONTENT, content), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("Seeds", seeds);
        tag.putInt("Grind", grind);
        tag.putInt("Oil", oil);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        seeds = tag.getInt("Seeds");
        grind = tag.getInt("Grind");
        oil = tag.getInt("Oil");
    }
}
