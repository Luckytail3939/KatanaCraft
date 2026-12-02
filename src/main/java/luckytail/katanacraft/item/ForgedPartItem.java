package luckytail.katanacraft.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 鍛冶で作った部品（鉄の棒・銅線など）。NBT "Quality"（0〜100）に出来栄えを持つ。
 * 出来栄えは、のちの工程（磁石・刀）の性能に引き継ぐ。
 */
public class ForgedPartItem extends Item {
    public static final String TAG = "Quality";

    private final String tooltipKey;

    public ForgedPartItem(Properties properties, String tooltipKey) {
        super(properties);
        this.tooltipKey = tooltipKey;
    }

    public static void setQuality(ItemStack stack, int quality) {
        stack.getOrCreateTag().putInt(TAG, Math.max(0, Math.min(100, quality)));
    }

    /** 出来栄え（NBTが無い＝作業台などで作られた場合は 50） */
    public static int getQuality(ItemStack stack) {
        return stack.getTag() != null && stack.getTag().contains(TAG) ? stack.getTag().getInt(TAG) : 50;
    }

    public static ChatFormatting qualityColor(int q) {
        return q >= 90 ? ChatFormatting.GOLD : q >= 70 ? ChatFormatting.GREEN : q >= 45 ? ChatFormatting.WHITE : ChatFormatting.RED;
    }

    public static String qualityRankKey(int q) {
        return q >= 90 ? "quality.katanacraft.excellent" : q >= 70 ? "quality.katanacraft.good"
                : q >= 45 ? "quality.katanacraft.normal" : "quality.katanacraft.poor";
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        int q = getQuality(stack);
        tooltip.add(Component.translatable("tooltip.katanacraft.quality", Component.translatable(qualityRankKey(q)), q)
                .withStyle(qualityColor(q)));
        tooltip.add(Component.translatable(tooltipKey).withStyle(ChatFormatting.GRAY));
    }
}
