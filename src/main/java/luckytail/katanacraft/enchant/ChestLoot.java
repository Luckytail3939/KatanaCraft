package luckytail.katanacraft.enchant;

import luckytail.katanacraft.Katanacraft;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.EnchantRandomlyFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraftforge.event.LootTableLoadEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 宝物のエンチャントの本は、ここで入れる所でしか見つからない（エンチャントテーブル・村人の取引には出ない）。
 *  - 星還り: 宝箱（chests/ の宝箱）1つにつき 5%
 *  - 矢返し: 宝箱1つにつき 4%、釣りのお宝（釣り上げたお宝1回につき 30%）
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class ChestLoot {
    private ChestLoot() {}

    @SubscribeEvent
    public static void onLootLoad(LootTableLoadEvent event) {
        String path = event.getName().getPath();
        if (path.startsWith("chests/")) {
            book(event, "katanacraft_star_return", KatanaEnchants.STAR_RETURN.get(), 0.05F);
            book(event, "katanacraft_deflection", KatanaEnchants.DEFLECTION.get(), 0.04F);
        } else if (path.equals("gameplay/fishing/treasure")) {
            book(event, "katanacraft_deflection", KatanaEnchants.DEFLECTION.get(), 0.30F);
        }
    }

    private static void book(LootTableLoadEvent event, String name, net.minecraft.world.item.enchantment.Enchantment e, float chance) {
        event.getTable().addPool(LootPool.lootPool()
                .name(name)
                .setRolls(ConstantValue.exactly(1))
                .add(LootItem.lootTableItem(Items.BOOK)
                        .when(LootItemRandomChanceCondition.randomChance(chance))
                        .apply(new EnchantRandomlyFunction.Builder().withEnchantment(e)))
                .build());
    }
}
