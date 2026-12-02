package luckytail.katanacraft.registry;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.forge.ForgeMenu;
import luckytail.katanacraft.forge.TogiMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, Katanacraft.MODID);

    /** 鍛冶の画面（槌で鍛冶場を右クリックすると開く） */
    public static final RegistryObject<MenuType<ForgeMenu>> FORGE = MENUS.register("forge",
            () -> IForgeMenuType.create(ForgeMenu::new));

    /** 研ぎ師の台の画面 */
    public static final RegistryObject<MenuType<TogiMenu>> TOGI = MENUS.register("togi",
            () -> IForgeMenuType.create(TogiMenu::new));

    /** 技の台の画面 */
    public static final RegistryObject<MenuType<luckytail.katanacraft.soul.WazaMenu>> WAZA = MENUS.register("waza",
            () -> IForgeMenuType.create(luckytail.katanacraft.soul.WazaMenu::new));
}
