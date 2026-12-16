package luckytail.katanacraft;

import com.mojang.logging.LogUtils;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.registry.ModBlockEntities;
import luckytail.katanacraft.registry.ModBlocks;
import luckytail.katanacraft.registry.ModCreativeTabs;
import luckytail.katanacraft.registry.ModMenus;
import luckytail.katanacraft.registry.ModRecipes;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.registry.ModEntities;
import luckytail.katanacraft.registry.ModItems;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * KatanaCraft - 抜刀剣に代わる刀mod。
 *
 * パッケージ構成
 *  registry/  : ブロック・アイテム・エフェクト・エンティティ・メニュー・クリエイティブタブの登録
 *  block/     : 素材系ブロック（漆の木・椿・臼）
 *  forge/     : 鍛冶場のマルチブロック（鞴・かまど・金床・鍛冶台・みずぶね）と鍛冶の画面
 *  item/      : 刀アイテム（KatanaItem が基底。刀ごとの固有技は派生クラスで実装）
 *  combat/    : サーバー側の戦闘ロジック（弾き・ガード・体幹・攻撃モーション・ルーン）
 *  entity/    : 光波斬撃などのエンティティ
 *  network/   : クライアント⇔サーバー通信
 *  client/    : 入力処理・HUD（体幹ゲージ/ルーン）・レンダラー・アニメーションフック
 */
@Mod(Katanacraft.MODID)
public class Katanacraft {

    public static final String MODID = "katanacraft";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Katanacraft(FMLJavaModLoadingContext context) {
        IEventBus modEventBus = context.getModEventBus();

        ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modEventBus);
        ModMenus.MENUS.register(modEventBus);
        ModRecipes.SERIALIZERS.register(modEventBus);
        ModEffects.EFFECTS.register(modEventBus);
        luckytail.katanacraft.enchant.KatanaEnchants.ENCHANTMENTS.register(modEventBus);
        ModEntities.ENTITIES.register(modEventBus);
        ModCreativeTabs.TABS.register(modEventBus);
        luckytail.katanacraft.registry.ModParticles.PARTICLES.register(modEventBus);
        luckytail.katanacraft.registry.ModSounds.SOUNDS.register(modEventBus);
        luckytail.katanacraft.worldgen.ModStructures.register(modEventBus);
        luckytail.katanacraft.meikai.ModFeatures.FEATURES.register(modEventBus);
        luckytail.katanacraft.meikai.MeikaiShape.TYPES.register(modEventBus);

        modEventBus.addListener(this::commonSetup);

        context.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        context.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) {
            luckytail.katanacraft.client.ClientModEvents.registerConfigScreen(context);
        }
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        event.enqueueWork(ModNetwork::register);
        // 漆椿の森を世界に出す（TerraBlender）
        event.enqueueWork(luckytail.katanacraft.worldgen.KatanaRegion::register);
    }
}
