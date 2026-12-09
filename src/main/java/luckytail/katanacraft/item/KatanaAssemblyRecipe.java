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
 * 刀の組み付け（作業台・置く場所は自由）。
 *   研ぎ上げた刀身 ＋ 鍔 ＋ 柄 ＋ 鞘 → 刀
 * 紫電の刀身なら「紫電」、それ以外は「打刀」になる。性能は KatanaStats で刀身の来歴から決まる。
 */
public class KatanaAssemblyRecipe extends CustomRecipe {

    public KatanaAssemblyRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    private record Parts(ItemStack blade, ItemStack tsuba, boolean tsuka, boolean saya, boolean valid) {}

    private static Parts scan(CraftingContainer inv) {
        ItemStack blade = ItemStack.EMPTY, tsuba = ItemStack.EMPTY;
        int blades = 0, tsubas = 0, tsukas = 0, sayas = 0;
        boolean other = false;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            if (s.is(ModItems.BLADE_TOGI.get())) { blades++; blade = s; }
            else if (s.is(ModItems.TSUBA.get())) { tsubas++; tsuba = s; }
            else if (s.is(ModItems.TSUKA.get())) tsukas++;
            else if (s.is(ModItems.SAYA.get())) sayas++;
            else other = true;
        }
        boolean valid = !other && blades == 1 && tsubas == 1 && tsukas == 1 && sayas == 1;
        return new Parts(blade, tsuba, tsukas == 1, sayas == 1, valid);
    }

    @Override
    public boolean matches(CraftingContainer inv, Level level) {
        return scan(inv).valid();
    }

    @Override
    public ItemStack assemble(CraftingContainer inv, RegistryAccess access) {
        Parts p = scan(inv);
        if (!p.valid()) return ItemStack.EMPTY;
        boolean meishi = SteelData.isMeishi(p.blade());
        boolean shiden = !meishi && SteelData.isShiden(p.blade());
        ItemStack out = new ItemStack(meishi ? ModItems.MEISHI.get() : shiden ? ModItems.SHIDEN.get() : ModItems.UCHIGATANA.get());
        KatanaStats.compute(out, p.blade(), p.tsuba(), meishi ? KatanaStats.MEISHI : shiden ? KatanaStats.SHIDEN : KatanaStats.UCHIGATANA);
        return out;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 4;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.KATANA_ASSEMBLY.get();
    }
}
