package luckytail.katanacraft.registry;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.BlueprintItem;
import luckytail.katanacraft.item.ForgeHammerItem;
import luckytail.katanacraft.item.ForgedPartItem;
import luckytail.katanacraft.item.IronSandItem;
import luckytail.katanacraft.item.MagnetCoreItem;
import luckytail.katanacraft.item.SteelItem;
import luckytail.katanacraft.item.StrongMagnetItem;
import luckytail.katanacraft.item.ShidenItem;
import luckytail.katanacraft.item.TooltipItem;
import luckytail.katanacraft.item.UchigatanaItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemNameBlockItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.Tiers;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, Katanacraft.MODID);

    /** 刀「紫電」: 攻撃力 1 + 3(ダイヤ) + 4 = 8、攻撃速度は表示用（実際の攻撃間隔はモーションで決まる） */
    public static final RegistryObject<Item> SHIDEN = ITEMS.register("shiden",
            () -> new ShidenItem(Tiers.DIAMOND, 4, -2.2F,
                    new Item.Properties().rarity(Rarity.RARE)));

    /** 打刀: 紫電の素材を使わずに鍛えた刀（作業台で組み付けると出来る） */
    public static final RegistryObject<Item> UCHIGATANA = ITEMS.register("uchigatana",
            () -> new UchigatanaItem(Tiers.IRON, 4, -2.2F, new Item.Properties().rarity(Rarity.UNCOMMON)));

    /** 冥糸: 冥蜘蛛の糸を織り込んだ鋼で鍛えた刀。生まれつき「魂縛り」の特性を持つ */
    public static final RegistryObject<Item> MEISHI = ITEMS.register("meishi",
            () -> new luckytail.katanacraft.item.MeishiItem(Tiers.DIAMOND, 4, -2.2F, new Item.Properties().rarity(Rarity.RARE)));
    /** メメント・クリスタル（結晶のかけら）。神格剤の材料 */
    public static final RegistryObject<Item> MEMENTO_CRYSTAL = ITEMS.register("memento_crystal",
            () -> new TooltipItem(new Item.Properties().rarity(Rarity.EPIC), "tooltip.katanacraft.memento_crystal"));
    /** 神格剤: 自分に打つと神格になる（60秒）。神格中だけ、刻断ちの上位の奥義が発現する */
    public static final RegistryObject<Item> DIVINITY_SERUM = ITEMS.register("divinity_serum",
            () -> new luckytail.katanacraft.item.DivinitySerumItem(new Item.Properties().rarity(Rarity.EPIC).stacksTo(4)));

    /** 冥蜘蛛の糸（今は洞窟グモがまれに落とす。のちに蜘蛛の主から） */
    public static final RegistryObject<Item> MEISHI_SILK = ITEMS.register("meishi_silk",
            () -> new TooltipItem(new Item.Properties().rarity(Rarity.RARE), "tooltip.katanacraft.meishi_silk"));
    /** 冥糸の玉鋼 */
    public static final RegistryObject<Item> MEISHI_TAMAHAGANE = ITEMS.register("meishi_tamahagane",
            () -> new SteelItem(new Item.Properties().rarity(Rarity.RARE), "tooltip.katanacraft.meishi_tamahagane", false));

    /** 鎖蛇（蛇腹刀）: ヒュドラの素材で組んだ刀。固有技で、斬りながら 5m の鞭に変形する */
    public static final RegistryObject<Item> KUSARIHEBI = ITEMS.register("kusarihebi",
            () -> new luckytail.katanacraft.item.KusarihebiItem(Tiers.DIAMOND, 4, -2.2F, new Item.Properties().rarity(Rarity.RARE)));
    /** ヒュドラの素材: 鱗・牙・毒袋（倒すと近くに出る宝箱から） */
    public static final RegistryObject<Item> HYDRA_SCALE = ITEMS.register("hydra_scale",
            () -> new TooltipItem(new Item.Properties().rarity(Rarity.RARE), "tooltip.katanacraft.hydra_scale"));
    public static final RegistryObject<Item> HYDRA_FANG = ITEMS.register("hydra_fang",
            () -> new TooltipItem(new Item.Properties().rarity(Rarity.RARE), "tooltip.katanacraft.hydra_fang"));
    public static final RegistryObject<Item> HYDRA_VENOM_SAC = ITEMS.register("hydra_venom_sac",
            () -> new TooltipItem(new Item.Properties().rarity(Rarity.RARE), "tooltip.katanacraft.hydra_venom_sac"));
    /** 蛇牙の玉鋼 */
    public static final RegistryObject<Item> KUSARI_TAMAHAGANE = ITEMS.register("kusari_tamahagane",
            () -> new SteelItem(new Item.Properties().rarity(Rarity.RARE), "tooltip.katanacraft.kusari_tamahagane", false));

    // ---- 鍛冶 ----
    /** 鍛冶槌: 鍛冶場のブロックを右クリックすると鍛冶の画面が開く */
    public static final RegistryObject<Item> FORGE_HAMMER = ITEMS.register("forge_hammer",
            () -> new ForgeHammerItem(new Item.Properties().durability(512)));
    /** 設計図（NBTで種類を持つ。宝箱から見つかる） */
    public static final RegistryObject<Item> BLUEPRINT = ITEMS.register("blueprint",
            () -> new BlueprintItem(new Item.Properties().stacksTo(1)));

    // ---- 鍛冶で作る部品（出来栄えを持つ） ----
    public static final RegistryObject<Item> IRON_ROD = ITEMS.register("iron_rod",
            () -> new ForgedPartItem(new Item.Properties(), "tooltip.katanacraft.iron_rod"));
    public static final RegistryObject<Item> COPPER_WIRE = ITEMS.register("copper_wire",
            () -> new ForgedPartItem(new Item.Properties(), "tooltip.katanacraft.copper_wire"));

    // ---- 磁石と砂鉄 ----
    /** 磁石の芯（未着磁）: 置いて雷を落とす */
    public static final RegistryObject<Item> MAGNET_CORE = ITEMS.register("magnet_core",
            () -> new MagnetCoreItem(ModBlocks.MAGNET_CORE.get(), new Item.Properties().stacksTo(1)));
    /** 強力磁石: 川で使うと砂鉄が取れる */
    public static final RegistryObject<Item> STRONG_MAGNET = ITEMS.register("strong_magnet",
            () -> new StrongMagnetItem(new Item.Properties().durability(96).rarity(Rarity.UNCOMMON)));
    /** 砂鉄（純度つき） */
    public static final RegistryObject<Item> IRON_SAND = ITEMS.register("iron_sand",
            () -> new IronSandItem(new Item.Properties()));

    // ---- 玉鋼 ----
    public static final RegistryObject<Item> TAMAHAGANE = ITEMS.register("tamahagane",
            () -> new SteelItem(new Item.Properties(), "tooltip.katanacraft.tamahagane", false));
    public static final RegistryObject<Item> SHIDEN_TAMAHAGANE = ITEMS.register("shiden_tamahagane",
            () -> new SteelItem(new Item.Properties().rarity(Rarity.RARE), "tooltip.katanacraft.shiden_tamahagane", false));
    // ---- 刀の鍛錬（中身は SteelData。紫電の素材なら名前に「紫電の」が付く） ----
    public static final RegistryObject<Item> KAWAGANE = ITEMS.register("kawagane",
            () -> new SteelItem(new Item.Properties().stacksTo(16), "tooltip.katanacraft.kawagane", true));
    public static final RegistryObject<Item> SHINGANE = ITEMS.register("shingane",
            () -> new SteelItem(new Item.Properties().stacksTo(16), "tooltip.katanacraft.shingane", true));
    public static final RegistryObject<Item> KOBUSE_BILLET = ITEMS.register("kobuse_billet",
            () -> new SteelItem(new Item.Properties().stacksTo(1), "tooltip.katanacraft.kobuse_billet", true));
    public static final RegistryObject<Item> BLADE_HIZUKURI = ITEMS.register("blade_hizukuri",
            () -> new SteelItem(new Item.Properties().stacksTo(1), "tooltip.katanacraft.blade_hizukuri", true));
    public static final RegistryObject<Item> BLADE_TSUCHIOKI = ITEMS.register("blade_tsuchioki",
            () -> new SteelItem(new Item.Properties().stacksTo(1), "tooltip.katanacraft.blade_tsuchioki", true));
    public static final RegistryObject<Item> BLADE_YAKIIRE = ITEMS.register("blade_yakiire",
            () -> new SteelItem(new Item.Properties().stacksTo(1), "tooltip.katanacraft.blade_yakiire", true));
    public static final RegistryObject<Item> BLADE_ARATOGI = ITEMS.register("blade_aratogi",
            () -> new SteelItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON), "tooltip.katanacraft.blade_aratogi", true));
    public static final RegistryObject<Item> BLADE_TOGI = ITEMS.register("blade_togi",
            () -> new SteelItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE), "tooltip.katanacraft.blade_togi", true));
    /** 折れた刀: 耐久が尽きた刀。魂を残しており、鍛冶場で再鍛造できる */
    public static final RegistryObject<Item> BROKEN_KATANA = ITEMS.register("broken_katana",
            () -> new luckytail.katanacraft.item.BrokenKatanaItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));
    // ---- 拵え（刀の外装） ----
    /** 鍔: 鍛冶場で打って焼き入れする。出来栄えを持つ */
    public static final RegistryObject<Item> TSUBA = ITEMS.register("tsuba",
            () -> new ForgedPartItem(new Item.Properties().stacksTo(16), "tooltip.katanacraft.tsuba"));
    /** 柄: 鮫皮・クモの糸・白樺の原木から作業台で作る */
    public static final RegistryObject<Item> TSUKA = ITEMS.register("tsuka",
            () -> new TooltipItem(new Item.Properties().stacksTo(16), "tooltip.katanacraft.tsuka"));
    /** 鞘: 鉄インゴット・白樺の原木・漆入りバケツを縦に積んで作る */
    public static final RegistryObject<Item> SAYA = ITEMS.register("saya",
            () -> new TooltipItem(new Item.Properties().stacksTo(16), "tooltip.katanacraft.saya"));
    /** 鮫皮（エイの皮）。エイが落とす */
    public static final RegistryObject<Item> SAMEGAWA = ITEMS.register("samegawa",
            () -> new TooltipItem(new Item.Properties(), "tooltip.katanacraft.samegawa"));

    /** 荒研ぎの道具 */
    public static final RegistryObject<Item> WHETSTONE = ITEMS.register("whetstone",
            () -> new TooltipItem(new Item.Properties(), "tooltip.katanacraft.whetstone"));
    public static final RegistryObject<Item> SANDPAPER = ITEMS.register("sandpaper",
            () -> new TooltipItem(new Item.Properties(), "tooltip.katanacraft.sandpaper"));

    /** 雷獣のコア（今はクリエイティブのみ。のちに雷獣モブから落とす予定） */
    /** 磁鉄鉱の欠片（雷獣の鎧のかけら） */
    public static final RegistryObject<Item> MAGNETITE_SHARD = ITEMS.register("magnetite_shard",
            () -> new TooltipItem(new Item.Properties(), "tooltip.katanacraft.magnetite_shard"));

    /** 雷獣のスポーンエッグ */
    public static final RegistryObject<Item> STINGRAY_SPAWN_EGG = ITEMS.register("stingray_spawn_egg",
            () -> new net.minecraftforge.common.ForgeSpawnEggItem(ModEntities.STINGRAY, 0x7A6852, 0xE8E2D6, new Item.Properties()));

    public static final RegistryObject<Item> ARACHNE_SPAWN_EGG = ITEMS.register("arachne_spawn_egg",
            () -> new net.minecraftforge.common.ForgeSpawnEggItem(ModEntities.ARACHNE, 0x1E1228, 0x9B5CE0, new Item.Properties()));

    /** 鍵縄（冥蜘蛛の糸の縄と鉄の鉤）。湖へ向かうフレースヴェルグに掛けて、運んでもらう */
    public static final RegistryObject<Item> KAGINAWA = ITEMS.register("kaginawa",
            () -> new luckytail.katanacraft.item.KaginawaItem(new Item.Properties().durability(48)));

    public static final RegistryObject<Item> HYDRA_SPAWN_EGG = ITEMS.register("hydra_spawn_egg",
            () -> new net.minecraftforge.common.ForgeSpawnEggItem(ModEntities.HYDRA, 0x1C2B5E, 0xB46EFF, new Item.Properties()));

    /** 冥界の渡し守 カロン */
    public static final RegistryObject<Item> CHARON_SPAWN_EGG = ITEMS.register("charon_spawn_egg",
            () -> new net.minecraftforge.common.ForgeSpawnEggItem(ModEntities.CHARON, 0x1B2030, 0x6FE0E8, new Item.Properties()));

    public static final RegistryObject<Item> HRAESVELGR_SPAWN_EGG = ITEMS.register("hraesvelgr_spawn_egg",
            () -> new net.minecraftforge.common.ForgeSpawnEggItem(ModEntities.HRAESVELGR, 0x3B2F25, 0xC8A050, new Item.Properties()));

    public static final RegistryObject<Item> RAIJU_SPAWN_EGG = ITEMS.register("raiju_spawn_egg",
            () -> new net.minecraftforge.common.ForgeSpawnEggItem(ModEntities.RAIJU, 0x24143A, 0xB070FF, new Item.Properties()));

    public static final RegistryObject<Item> RAIJU_CORE = ITEMS.register("raiju_core",
            () -> new TooltipItem(new Item.Properties().rarity(Rarity.EPIC), "tooltip.katanacraft.raiju_core") {
                @Override
                public boolean isFoil(net.minecraft.world.item.ItemStack stack) {
                    return true;
                }
            });

    // ---- 素材 ----
    /** 椿の実: 植えると椿になる。臼ですりつぶすと椿油になる */
    public static final RegistryObject<Item> TSUBAKI_SEEDS = ITEMS.register("tsubaki_seeds",
            () -> new ItemNameBlockItem(ModBlocks.TSUBAKI_BUSH.get(), new Item.Properties()));
    /** 椿油（瓶）: みずぶねに注いで焼き入れの油にする */
    /** 育ち切った椿をそのまま置く（クリエイティブ・建築用） */
    public static final RegistryObject<Item> TSUBAKI_BUSH = ITEMS.register("tsubaki_bush",
            () -> new luckytail.katanacraft.item.TsubakiBushItem(ModBlocks.TSUBAKI_BUSH.get(), new Item.Properties()));

    public static final RegistryObject<Item> TSUBAKI_OIL = ITEMS.register("tsubaki_oil",
            () -> new TooltipItem(new Item.Properties().stacksTo(16).craftRemainder(Items.GLASS_BOTTLE),
                    "tooltip.katanacraft.tsubaki_oil"));
    /** 漆入りバケツ: 傷付いた漆の原木から採る */
    public static final RegistryObject<Item> URUSHI_BUCKET = ITEMS.register("urushi_bucket",
            () -> new TooltipItem(new Item.Properties().stacksTo(1).craftRemainder(Items.BUCKET),
                    "tooltip.katanacraft.urushi_bucket"));
}
