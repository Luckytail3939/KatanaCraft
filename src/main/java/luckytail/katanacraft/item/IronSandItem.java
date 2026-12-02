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
 * 砂鉄。NBT "Purity"（0〜100、5刻み）に純度を持つ。
 * 純度は取った場所で決まり（山岳・メサ・鉱脈の近くほど高い）、玉鋼の出来栄えに大きく効く。
 * 同じ純度どうしだけ重なる。
 */
public class IronSandItem extends Item {
    public static final String TAG = "Purity";

    public IronSandItem(Properties properties) {
        super(properties);
    }

    public static ItemStack withPurity(ItemStack stack, int purity) {
        stack.getOrCreateTag().putInt(TAG, Math.max(0, Math.min(100, purity)));
        return stack;
    }

    /** 純度（NBTが無い場合は 30） */
    public static int getPurity(ItemStack stack) {
        return stack.getTag() != null && stack.getTag().contains(TAG) ? stack.getTag().getInt(TAG) : 30;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        int p = getPurity(stack);
        tooltip.add(Component.translatable("tooltip.katanacraft.purity", Component.translatable(ForgedPartItem.qualityRankKey(p)), p)
                .withStyle(ForgedPartItem.qualityColor(p)));
        tooltip.add(Component.translatable("tooltip.katanacraft.iron_sand").withStyle(ChatFormatting.GRAY));
    }
}
