package luckytail.katanacraft.item;

import luckytail.katanacraft.combat.CombatManager;
import luckytail.katanacraft.combat.CombatState;
import luckytail.katanacraft.registry.ModEffects;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 神格剤: 自分に打つ（長押し）と「神格」になる（60秒）。
 *  - 打った瞬間に奥義ゲージが満タンになり、神格の間は満タンのまま
 *  - 神格の間は、刻断ちの上位の奥義「神刻断ち」しか撃てない（刻断ちを会得した刀・魂5000以上）
 *  - 命を燃やす: 神格の間は体力が少しずつ削れていく
 *  - 切れると反動（動き・攻撃が鈍る）
 */
public class DivinitySerumItem extends Item {
    public static final int DURATION = 20 * 60;

    public DivinitySerumItem(Properties props) {
        super(props);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 24;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        if (player.hasEffect(ModEffects.DIVINITY.get())) return InteractionResultHolder.fail(st);
        player.startUsingItem(hand);
        if (!level.isClientSide) level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 0.6F);
        return InteractionResultHolder.consume(st);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (entity instanceof ServerPlayer p) {
            p.addEffect(new MobEffectInstance(ModEffects.DIVINITY.get(), DURATION, 0, false, false, true));
            CombatState s = CombatManager.get(p);
            s.ultGauge = CombatManager.ULT_GAUGE_MAX;
            s.dirty = true;
            ServerLevel sl = p.serverLevel();
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 0.8F, 0.6F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.4F, 0.7F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.7F, 1.4F);
            sl.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY(1.0), p.getZ(), 60, 0.6, 1.0, 0.6, 0.12);
            sl.sendParticles(ParticleTypes.FLASH, p.getX(), p.getY(1.0), p.getZ(), 1, 0, 0, 0, 0);
            p.displayClientMessage(Component.translatable("message.katanacraft.divinity.start").withStyle(ChatFormatting.GOLD), true);
            if (!p.getAbilities().instabuild) stack.shrink(1);
        }
        return stack;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.katanacraft.divinity_serum").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tooltip.katanacraft.divinity_serum.2").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.katanacraft.divinity_serum.3").withStyle(ChatFormatting.DARK_RED));
    }
}
