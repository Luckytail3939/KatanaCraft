package luckytail.katanacraft.registry;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.KatanaAssemblyRecipe;
import luckytail.katanacraft.item.MagnetCoreRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** 特殊なレシピ（出来栄えを引き継ぐなど、JSONだけでは書けないもの） */
public class ModRecipes {
    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, Katanacraft.MODID);

    public static final RegistryObject<RecipeSerializer<MagnetCoreRecipe>> MAGNET_CORE = SERIALIZERS.register("magnet_core",
            () -> new SimpleCraftingRecipeSerializer<>(MagnetCoreRecipe::new));

    /** 刀の組み付け（研ぎ上げた刀身＋鍔＋柄＋鞘） */
    public static final RegistryObject<RecipeSerializer<KatanaAssemblyRecipe>> KATANA_ASSEMBLY = SERIALIZERS.register("katana_assembly",
            () -> new SimpleCraftingRecipeSerializer<>(KatanaAssemblyRecipe::new));
}
