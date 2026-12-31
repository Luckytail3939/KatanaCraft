package luckytail.katanacraft.item;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 鋼・刀身（玉鋼〜荒研ぎした刀身）。出来栄えに加え、SteelData の中身を説明文に出す。
 * 紫電の素材なら名前の頭に「紫電の」が付く。
 */
public class SteelItem extends ForgedPartItem {

    private final boolean shidenPrefix;

    public SteelItem(Properties properties, String tooltipKey, boolean shidenPrefix) {
        super(properties, tooltipKey);
        this.shidenPrefix = shidenPrefix;
    }

    @Override
    public Component getName(ItemStack stack) {
        Component base = super.getName(stack);
        if (shidenPrefix && SteelData.isKusari(stack)) {
            return Component.translatable("item.katanacraft.kusari_prefix", base).withStyle(ChatFormatting.BLUE);
        }
        if (shidenPrefix && SteelData.isMeishi(stack)) {
            return Component.translatable("item.katanacraft.meishi_prefix", base).withStyle(ChatFormatting.DARK_PURPLE);
        }
        if (shidenPrefix && SteelData.isShiden(stack)) {
            return Component.translatable("item.katanacraft.shiden_prefix", base).withStyle(ChatFormatting.LIGHT_PURPLE);
        }
        return base;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        CompoundTag s = SteelData.get(stack);
        if (s.isEmpty()) return;
        if (s.contains("EdgeCarbon")) {
            line(tooltip, Component.translatable("steel.katanacraft.edge_core",
                    SteelData.carbonText(s.getInt("EdgeCarbon")), SteelData.carbonText(s.getInt("CoreCarbon"))));
        } else if (s.contains("Carbon")) {
            line(tooltip, Component.translatable("steel.katanacraft.carbon", SteelData.carbonText(s.getInt("Carbon"))));
        }
        if (s.contains("Impurity")) line(tooltip, Component.translatable("steel.katanacraft.impurity", s.getInt("Impurity")));
        if (s.contains("Folds") && s.getInt("Folds") > 0) {
            int f = s.getInt("Folds");
            line(tooltip, Component.translatable("steel.katanacraft.folds", f, layers(f)));
        }
        if (s.contains("Shape")) line(tooltip, Component.translatable("steel.katanacraft.shape", s.getInt("Shape")));
        if (s.contains("Clay")) line(tooltip, Component.translatable("steel.katanacraft.clay", s.getInt("Clay"), s.getInt("EdgeClay")));
        if (s.contains("ClayEven")) line(tooltip, Component.translatable("steel.katanacraft.clay_even", s.getInt("ClayEven")));
        if (s.contains("Hardness")) line(tooltip, Component.translatable("steel.katanacraft.hardness", s.getInt("Hardness")));
        if (s.getBoolean("Cracked")) tooltip.add(Component.translatable("steel.katanacraft.cracked").withStyle(ChatFormatting.RED));
        if (s.contains("Polish")) line(tooltip, Component.translatable("steel.katanacraft.polish", s.getInt("Polish")));
        if (s.contains("Finish")) {
            line(tooltip, Component.translatable("steel.katanacraft.finish", s.getInt("Finish"), s.getInt("FinishEven")));
            int wear = s.getInt("Wear");
            int loss = luckytail.katanacraft.forge.Smithing.attackLoss(wear);
            tooltip.add(Component.literal(" ").append(Component.translatable("steel.katanacraft.wear", wear))
                    .withStyle(loss > 0 ? ChatFormatting.RED : ChatFormatting.DARK_AQUA));
            if (loss > 0) tooltip.add(Component.literal(" ").append(Component.translatable("steel.katanacraft.attack_loss", loss)).withStyle(ChatFormatting.RED));
        }
        // 再鍛造で宿った魂（組み付けた刀へ受け継がれる）
        if (s.contains(luckytail.katanacraft.soul.KatanaSoul.TAG)) {
            luckytail.katanacraft.soul.KatanaSoul.appendTooltip(s.getCompound(luckytail.katanacraft.soul.KatanaSoul.TAG), stack, tooltip, false);
        }
    }

    private static void line(List<Component> tooltip, MutableComponent c) {
        tooltip.add(Component.literal(" ").append(c).withStyle(ChatFormatting.DARK_AQUA));
    }

    /** 層の数（2^回数）。3桁ごとにカンマ */
    public static String layers(int folds) {
        return String.format("%,d", 1L << Math.min(40, folds));
    }
}
