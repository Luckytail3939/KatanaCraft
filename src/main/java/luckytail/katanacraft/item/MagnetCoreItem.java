package luckytail.katanacraft.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import javax.annotation.Nullable;
import java.util.List;

/** 磁石の芯（未着磁）。置いて雷を落とすと強力磁石になる。出来栄えを持つ */
public class MagnetCoreItem extends BlockItem {

    public MagnetCoreItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        int q = ForgedPartItem.getQuality(stack);
        tooltip.add(Component.translatable("tooltip.katanacraft.quality", Component.translatable(ForgedPartItem.qualityRankKey(q)), q)
                .withStyle(ForgedPartItem.qualityColor(q)));
        tooltip.add(Component.translatable("tooltip.katanacraft.magnet_core").withStyle(ChatFormatting.GRAY));
    }
}
