package luckytail.katanacraft.forge;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.BlueprintItem;
import luckytail.katanacraft.item.ForgeHammerItem;
import luckytail.katanacraft.registry.ModItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.SetNbtFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraftforge.event.LootTableLoadEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;

/** 鍛冶場まわりのイベント（Forgeバス） */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ForgeEvents {
    private ForgeEvents() {}

    /** 鍛冶場の温度・作業を毎tick進める */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) {
            ForgeSavedData.get(level).tickAll(level);
        }
    }

    /**
     * 槌を持って鍛冶場のブロックを右クリックした時は、バニラの金床・鍛冶台・溶鉱炉の画面を開かせない。
     * （ブロック側の処理を止めて、ForgeHammerItem.useOn に回す）
     * 素手や他のアイテムなら、いつもどおりバニラの画面が開く。
     */
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getItemStack().getItem() instanceof ForgeHammerItem)) return;
        if (ForgeStructure.isMember(event.getLevel().getBlockState(event.getPos()))) {
            event.setUseBlock(Event.Result.DENY);
            event.setUseItem(Event.Result.ALLOW);
        }
    }

    /** 宝箱に「設計図」を混ぜる（基本の設計図以外） */
    private static final Map<String, Float> BLUEPRINT_CHESTS = Map.of(
            "chests/simple_dungeon", 0.30F,
            "chests/abandoned_mineshaft", 0.30F,
            "chests/village/village_toolsmith", 0.40F,
            "chests/village/village_weaponsmith", 0.40F,
            "chests/village/village_armorer", 0.30F,
            "chests/shipwreck_supply", 0.20F,
            "chests/ruined_portal", 0.20F,
            "chests/desert_pyramid", 0.25F,
            "chests/jungle_temple", 0.25F);

    @SubscribeEvent
    public static void onLootTableLoad(LootTableLoadEvent event) {
        ResourceLocation id = event.getName();
        if (!"minecraft".equals(id.getNamespace())) return;
        Float chance = BLUEPRINT_CHESTS.get(id.getPath());
        if (chance == null) return;

        LootPool.Builder pool = LootPool.lootPool().name("katanacraft_blueprints").setRolls(ConstantValue.exactly(1))
                .when(LootItemRandomChanceCondition.randomChance(chance));
        boolean any = false;
        for (Blueprints.Blueprint bp : Blueprints.ALL) {
            if (bp.basic()) continue;
            pool.add(LootItem.lootTableItem(ModItems.BLUEPRINT.get())
                    .apply(SetNbtFunction.setTag(BlueprintItem.create(bp).getOrCreateTag())));
            any = true;
        }
        if (any) event.getTable().addPool(pool.build());
    }
}
