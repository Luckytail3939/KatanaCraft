package luckytail.katanacraft.item;

import luckytail.katanacraft.entity.hraesvelgr.KaginawaHook;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 鍵縄（かぎなわ）。冥蜘蛛の糸をより合わせた縄の先に、鉄の鉤。
 * 右クリックを押して溜め、離すと投げる（溜めるほど速く遠くへ）。フレースヴェルグに掛かると、足にぶら下がって運ばれる
 * （中央の湖まで運んでくれるのは、墜落して倒れていた鳥だけ）。
 */
public class KaginawaItem extends Item {
    public KaginawaItem(Properties props) {
        super(props);
    }

    /** 溜めきるまでの時間（tick）と、弾の速さ（溜めなし〜溜めきり） */
    public static final int CHARGE_TICKS = 24;
    public static final float SPEED_MIN = 2.2F, SPEED_MAX = 4.8F;

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        ItemStack stack = p.getItemInHand(hand);
        if (p.isPassenger()) return InteractionResultHolder.pass(stack);
        // 右クリックを押している間、振り回して溜める。離すと投げる
        p.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 72000;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.SPEAR;
    }

    /** 溜めの度合い 0..1 */
    public static float charge(int usedTicks) {
        return Math.min(1F, usedTicks / (float) CHARGE_TICKS);
    }

    @Override
    public void onUseTick(Level level, LivingEntity e, ItemStack stack, int remaining) {
        int used = getUseDuration(stack) - remaining;
        // 縄を振り回す音。溜めきったら合図
        if (used % 6 == 0 && used <= CHARGE_TICKS) {
            level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 0.35F, 0.5F + charge(used) * 0.5F);
        }
        if (used == CHARGE_TICKS) {
            level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.CROSSBOW_LOADING_END, SoundSource.PLAYERS, 0.8F, 1.2F);
        }
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity e, int remaining) {
        if (!(e instanceof Player p) || p.isPassenger()) return;
        float c = charge(getUseDuration(stack) - remaining);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 0.8F + c * 0.4F, 0.6F + c * 0.3F);
        if (!level.isClientSide) {
            KaginawaHook hook = new KaginawaHook(level, p);
            // 溜めるほど速く・まっすぐ飛ぶ
            hook.shootFromRotation(p, p.getXRot(), p.getYRot(), 0F, SPEED_MIN + (SPEED_MAX - SPEED_MIN) * c, 0.4F * (1F - 0.75F * c));
            level.addFreshEntity(hook);
            stack.hurtAndBreak(1, p, pl -> pl.broadcastBreakEvent(p.getUsedItemHand()));
        }
        p.getCooldowns().addCooldown(this, 16);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tooltip.katanacraft.kaginawa").withStyle(ChatFormatting.GRAY));
    }
}
