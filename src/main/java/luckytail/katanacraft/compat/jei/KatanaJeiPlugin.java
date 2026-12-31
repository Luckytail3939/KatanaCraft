package luckytail.katanacraft.compat.jei;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.forge.Blueprints;
import luckytail.katanacraft.registry.ModBlocks;
import luckytail.katanacraft.registry.ModItems;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.ItemLike;

import java.util.ArrayList;
import java.util.List;

/**
 * JEI との連携（JEI が入っている時だけ JEI が読み込む）。
 *  - 鍛冶場: 設計図ごとの材料の並べ方・温度・作業の種類
 *  - 採取・加工: 砂鉄・落雷・漆・椿油・研ぎ・ドロップなど、作業台以外で手に入る物
 *  - 作業台の特別なレシピ（磁石の芯・刀の組み付け）は、ふつうの作業台の画面に並べる
 */
@JeiPlugin
public class KatanaJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "jei");

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        IGuiHelper gui = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(new ForgeCategory(gui), new ProcessCategory(gui));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        registration.addRecipes(ForgeCategory.TYPE, Blueprints.ALL);
        registration.addRecipes(ProcessCategory.TYPE, processes());
        registration.addRecipes(RecipeTypes.CRAFTING, craftingDisplays());

        info(registration, ModBlocks.FUIGO.get(), "fuigo");
        info(registration, ModBlocks.MIZUBUNE.get(), "mizubune");
        info(registration, ModItems.FORGE_HAMMER.get(), "forge_hammer");
        info(registration, ModItems.BLUEPRINT.get(), "blueprint");
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(new ItemStack(ModItems.FORGE_HAMMER.get()), ForgeCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModBlocks.FUIGO.get()), ForgeCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(Items.BLAST_FURNACE), ForgeCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(Items.ANVIL), ForgeCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(Items.SMITHING_TABLE), ForgeCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModBlocks.MIZUBUNE.get()), ForgeCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModBlocks.TOGISHI_DAI.get()), ProcessCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModBlocks.USU.get()), ProcessCategory.TYPE);
    }

    private static void info(IRecipeRegistration r, ItemLike item, String key) {
        r.addIngredientInfo(new ItemStack(item), VanillaTypes.ITEM_STACK, Component.translatable("jei.katanacraft.info." + key));
    }

    private static ItemStack st(ItemLike i) {
        return new ItemStack(i);
    }

    private static List<ProcessCategory.Process> processes() {
        List<ProcessCategory.Process> l = new ArrayList<>();
        // 磁石と砂鉄
        l.add(new ProcessCategory.Process("strong_magnet", List.of(st(ModItems.MAGNET_CORE.get()), st(Items.LIGHTNING_ROD)), st(ModItems.STRONG_MAGNET.get())));
        l.add(new ProcessCategory.Process("iron_sand", List.of(st(ModItems.STRONG_MAGNET.get()), st(Items.WATER_BUCKET)), st(ModItems.IRON_SAND.get())));
        // 漆
        l.add(new ProcessCategory.Process("scar", List.of(st(ModBlocks.URUSHI_LOG.get()), st(Items.IRON_SWORD)), st(ModBlocks.SCARRED_URUSHI_LOG.get())));
        l.add(new ProcessCategory.Process("urushi", List.of(st(ModBlocks.SCARRED_URUSHI_LOG.get()), st(Items.BUCKET)), st(ModItems.URUSHI_BUCKET.get())));
        // 椿
        l.add(new ProcessCategory.Process("tsubaki_seeds", List.of(st(ModItems.TSUBAKI_BUSH.get())), new ItemStack(ModItems.TSUBAKI_SEEDS.get(), 3)));
        l.add(new ProcessCategory.Process("tsubaki_oil", List.of(st(ModItems.TSUBAKI_SEEDS.get()), st(ModBlocks.USU.get()), st(Items.GLASS_BOTTLE)), st(ModItems.TSUBAKI_OIL.get())));
        l.add(new ProcessCategory.Process("quench_oil", List.of(st(ModItems.TSUBAKI_OIL.get())), st(ModBlocks.MIZUBUNE.get())));
        // 研ぎ
        l.add(new ProcessCategory.Process("togi", List.of(st(ModItems.BLADE_ARATOGI.get()), st(ModBlocks.TOGISHI_DAI.get())), st(ModItems.BLADE_TOGI.get())));
        // 魔物から
        l.add(new ProcessCategory.Process("samegawa", List.of(st(ModItems.STINGRAY_SPAWN_EGG.get())), st(ModItems.SAMEGAWA.get())));
        l.add(new ProcessCategory.Process("raiju_core", List.of(st(ModItems.RAIJU_SPAWN_EGG.get())), st(ModItems.RAIJU_CORE.get())));
        l.add(new ProcessCategory.Process("magnetite_shard", List.of(st(ModItems.RAIJU_SPAWN_EGG.get())), st(ModItems.MAGNETITE_SHARD.get())));
        for (net.minecraft.world.item.Item it : new net.minecraft.world.item.Item[] {ModItems.HYDRA_SCALE.get(), ModItems.HYDRA_FANG.get(), ModItems.HYDRA_VENOM_SAC.get()})
            l.add(new ProcessCategory.Process("hydra_chest", List.of(st(ModItems.HYDRA_SPAWN_EGG.get()), st(Items.CHEST)), st(it)));
        l.add(new ProcessCategory.Process("meishi_silk", List.of(st(Items.CAVE_SPIDER_SPAWN_EGG)), st(ModItems.MEISHI_SILK.get())));
        return l;
    }

    /** 作業台の特別なレシピを、JEI の作業台の画面で見せるための見本 */
    private static List<CraftingRecipe> craftingDisplays() {
        List<CraftingRecipe> l = new ArrayList<>();
        l.add(shapeless("magnet_core", st(ModItems.MAGNET_CORE.get()),
                ModItems.IRON_ROD.get(), ModItems.COPPER_WIRE.get(), ModItems.COPPER_WIRE.get(), ModItems.URUSHI_BUCKET.get()));
        l.add(shapeless("katana_uchigatana", st(ModItems.UCHIGATANA.get()),
                ModItems.BLADE_TOGI.get(), ModItems.TSUBA.get(), ModItems.TSUKA.get(), ModItems.SAYA.get()));
        l.add(shapeless("katana_shiden", st(ModItems.SHIDEN.get()),
                ModItems.BLADE_TOGI.get(), ModItems.TSUBA.get(), ModItems.TSUKA.get(), ModItems.SAYA.get()));
        l.add(shapeless("katana_kusarihebi", st(ModItems.KUSARIHEBI.get()),
                ModItems.BLADE_TOGI.get(), ModItems.TSUBA.get(), ModItems.TSUKA.get(), ModItems.SAYA.get(),
                ModItems.HYDRA_SCALE.get(), ModItems.HYDRA_VENOM_SAC.get(), Items.CHAIN));
        l.add(shapeless("katana_meishi", st(ModItems.MEISHI.get()),
                ModItems.BLADE_TOGI.get(), ModItems.TSUBA.get(), ModItems.TSUKA.get(), ModItems.SAYA.get()));
        return l;
    }

    private static CraftingRecipe shapeless(String id, ItemStack out, ItemLike... in) {
        NonNullList<Ingredient> ing = NonNullList.create();
        for (ItemLike i : in) ing.add(Ingredient.of(i));
        return new ShapelessRecipe(ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "jei/" + id), "", CraftingBookCategory.MISC, out, ing);
    }
}
