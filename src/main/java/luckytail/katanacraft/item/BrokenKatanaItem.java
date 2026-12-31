package luckytail.katanacraft.item;

import luckytail.katanacraft.registry.ModItems;
import luckytail.katanacraft.soul.KatanaSoul;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 折れた刀。耐久が尽きた刀はこれになる（魂と来歴を残したまま）。
 * 鍛冶場の「再鍛造」の設計図で玉鋼と一緒に折り返すと、魂を宿した皮鉄に生まれ変わる。
 * 引き継げる魂の量は、その折り返しの出来栄えで決まる。
 */
public class BrokenKatanaItem extends SteelItem {

    public BrokenKatanaItem(Properties properties) {
        super(properties, "tooltip.katanacraft.broken_katana", true);
    }

    /** 折れた刀を作る。鋼のデータ（炭素など）は刀に記録してある刀身の来歴から */
    public static ItemStack from(ItemStack katana) {
        ItemStack out = new ItemStack(ModItems.BROKEN_KATANA.get());
        CompoundTag k = KatanaStats.get(katana);
        CompoundTag steel = k.contains("Steel") ? k.getCompound("Steel").copy() : new CompoundTag();
        steel.remove("Soul");
        // 再鍛造で炭素の計算に使う: 刃鉄と心鉄の平均（来歴が無い刀は 0.55%）
        int carbon = steel.contains("EdgeCarbon")
                ? Math.round(0.7F * steel.getInt("EdgeCarbon") + 0.3F * steel.getInt("CoreCarbon")) : 55;
        steel.putInt("Carbon", carbon);
        if (!steel.contains("Impurity")) steel.putInt("Impurity", 30);
        if (katana.getItem() instanceof ShidenItem) steel.putBoolean("Shiden", true);
        if (katana.getItem() instanceof MeishiItem) steel.putBoolean("Meishi", true);
        if (katana.getItem() instanceof KusarihebiItem) {
            steel.putBoolean("Kusari", true);
            steel.putBoolean("KusariFit", true);    // 鱗・毒袋・鎖は残っている
        }
        KatanaSoul.syncLearned(katana); // 会得した技を書き残してから魂を移す
        out.getOrCreateTag().put(SteelData.TAG, steel);
        if (KatanaStats.has(katana)) ForgedPartItem.setQuality(out, k.getInt("Quality"));
        if (KatanaSoul.has(katana)) out.getTag().put(KatanaSoul.TAG, KatanaSoul.get(katana).copy());
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(katana.getItem());
        if (id != null) out.getTag().putString("From", id.toString());
        if (katana.hasCustomHoverName()) out.setHoverName(katana.getHoverName());
        return out;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        if (KatanaSoul.has(stack)) {
            tooltip.add(Component.empty());
            KatanaSoul.appendTooltip(KatanaSoul.get(stack), stack, tooltip, false);
        }
        tooltip.add(Component.translatable("tooltip.katanacraft.broken_katana.reforge").withStyle(ChatFormatting.GRAY));
    }
}
