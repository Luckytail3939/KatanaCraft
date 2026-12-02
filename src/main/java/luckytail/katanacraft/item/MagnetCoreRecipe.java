package luckytail.katanacraft.item;

import luckytail.katanacraft.registry.ModItems;
import luckytail.katanacraft.registry.ModRecipes;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * 磁石の芯のレシピ（作業台・置く場所は自由）。
 *   鉄の棒 ×1 ＋ 銅線 ×2 ＋ 漆入りバケツ ×1 → 磁石の芯（バケツは返る）
 * 出来栄え = 鉄の棒 と 銅線（平均）の出来栄えを半々。
 */
public class MagnetCoreRecipe extends CustomRecipe {

    public MagnetCoreRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    private record Parts(ItemStack rod, int wireCount, int wireQuality, boolean urushi, boolean other) {}

    private static Parts scan(CraftingContainer inv) {
        ItemStack rod = ItemStack.EMPTY;
        int rods = 0, wires = 0, wireQ = 0, urushi = 0;
        boolean other = false;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            if (s.is(ModItems.IRON_ROD.get())) { rods++; rod = s; }
            else if (s.is(ModItems.COPPER_WIRE.get())) { wires++; wireQ += ForgedPartItem.getQuality(s); }
            else if (s.is(ModItems.URUSHI_BUCKET.get())) urushi++;
            else other = true;
        }
        return new Parts(rods == 1 ? rod : ItemStack.EMPTY, wires, wires > 0 ? wireQ / wires : 0, urushi == 1, other || rods > 1 || urushi > 1);
    }

    @Override
    public boolean matches(CraftingContainer inv, Level level) {
        Parts p = scan(inv);
        return !p.other() && !p.rod().isEmpty() && p.wireCount() == 2 && p.urushi();
    }

    @Override
    public ItemStack assemble(CraftingContainer inv, RegistryAccess access) {
        Parts p = scan(inv);
        ItemStack out = new ItemStack(ModItems.MAGNET_CORE.get());
        int q = Math.round((ForgedPartItem.getQuality(p.rod()) + p.wireQuality()) / 2F);
        ForgedPartItem.setQuality(out, q);
        return out;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 4;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.MAGNET_CORE.get();
    }
}
