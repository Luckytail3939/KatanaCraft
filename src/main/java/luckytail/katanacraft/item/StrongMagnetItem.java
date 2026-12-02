package luckytail.katanacraft.item;

import luckytail.katanacraft.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 強力磁石。雷で着磁した磁石の芯から取れる。
 * 川の水に向けて右クリックすると、川底の砂鉄が付く。砂鉄の純度は場所で決まる（IronSandPurity）。
 * 磁石の出来栄えが良いほど、砂鉄が付きやすい。
 */
public class StrongMagnetItem extends ForgedPartItem {

    public static final int COOLDOWN = 25;

    public StrongMagnetItem(Properties properties) {
        super(properties, "tooltip.katanacraft.strong_magnet");
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (hit.getType() != HitResult.Type.BLOCK) return InteractionResultHolder.pass(stack);
        BlockPos pos = hit.getBlockPos();
        if (!level.getFluidState(pos).is(FluidTags.WATER)) return InteractionResultHolder.pass(stack);
        if (!(level instanceof ServerLevel sl)) return InteractionResultHolder.success(stack);

        player.getCooldowns().addCooldown(this, COOLDOWN);
        if (!level.getBiome(pos).is(BiomeTags.IS_RIVER)) {
            player.displayClientMessage(Component.translatable("message.katanacraft.magnet.not_river").withStyle(ChatFormatting.GOLD), true);
            return InteractionResultHolder.consume(stack);
        }

        level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.PLAYERS, 0.6F, 1.3F);
        sl.sendParticles(ParticleTypes.SPLASH, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 12, 0.3, 0.05, 0.3, 0.1);

        int quality = getQuality(stack);
        float chance = 0.45F + quality / 100F * 0.35F;
        if (level.random.nextFloat() < chance) {
            IronSandPurity.Result r = IronSandPurity.compute(sl, pos, level.random);
            int count = quality >= 90 && level.random.nextFloat() < 0.25F ? 2 : 1;
            ItemStack sand = IronSandItem.withPurity(new ItemStack(ModItems.IRON_SAND.get(), count), r.purity());
            if (!player.getInventory().add(sand)) player.drop(sand, false);
            level.playSound(null, player.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.7F, 1.4F);
            player.displayClientMessage(Component.translatable("message.katanacraft.magnet.got",
                    Component.translatable(ForgedPartItem.qualityRankKey(r.purity())), r.purity())
                    .withStyle(ForgedPartItem.qualityColor(r.purity())), true);
        } else {
            player.displayClientMessage(Component.translatable("message.katanacraft.magnet.nothing").withStyle(ChatFormatting.GRAY), true);
        }
        stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }
}
