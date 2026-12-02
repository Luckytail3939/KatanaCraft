package luckytail.katanacraft.item;

import luckytail.katanacraft.forge.Blueprints;
import luckytail.katanacraft.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 設計図（宝箱から見つかる）。NBT "Blueprint" に設計図のIDを持つ。
 * 鍛冶の画面の「設計図」タブにある枠に入れると、その鍛冶場の鍛冶台に収められ、いつでも選べるようになる。
 */
public class BlueprintItem extends Item {
    public static final String TAG = "Blueprint";

    public BlueprintItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(Blueprints.Blueprint bp) {
        ItemStack s = new ItemStack(ModItems.BLUEPRINT.get());
        s.getOrCreateTag().putString(TAG, bp.id());
        return s;
    }

    @Nullable
    public static Blueprints.Blueprint getBlueprint(ItemStack stack) {
        if (!(stack.getItem() instanceof BlueprintItem) || stack.getTag() == null) return null;
        return Blueprints.byId(stack.getTag().getString(TAG));
    }

    @Override
    public Component getName(ItemStack stack) {
        Blueprints.Blueprint bp = getBlueprint(stack);
        return bp == null ? super.getName(stack) : Component.translatable("item.katanacraft.blueprint.named", bp.name());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.katanacraft.blueprint").withStyle(ChatFormatting.GRAY));
    }
}
