package luckytail.katanacraft.registry;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.block.MagnetCoreBlock;
import luckytail.katanacraft.block.ScarredUrushiLogBlock;
import luckytail.katanacraft.block.TsubakiBushBlock;
import luckytail.katanacraft.block.UrushiLogBlock;
import luckytail.katanacraft.block.UrushiTreeGrower;
import luckytail.katanacraft.block.UsuBlock;
import luckytail.katanacraft.forge.FuigoBlock;
import luckytail.katanacraft.forge.MizubuneBlock;
import luckytail.katanacraft.forge.TogiDaiBlock;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Supplier;

/**
 * ブロックの登録。
 *  素材系 : 漆の木（原木・傷付いた原木・葉・苗木）、椿、臼
 *  鍛冶場 : 鞴・みずぶね（溶鉱炉・金床・鍛冶台はバニラのものを使う。一列に並べるとマルチブロックになる）
 */
public class ModBlocks {
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, Katanacraft.MODID);

    // ---- 漆の木 ----
    public static final RegistryObject<Block> URUSHI_LOG = register("urushi_log",
            () -> new UrushiLogBlock(BlockBehaviour.Properties.copy(Blocks.OAK_LOG).mapColor(MapColor.TERRACOTTA_BROWN)));
    public static final RegistryObject<Block> SCARRED_URUSHI_LOG = register("scarred_urushi_log",
            () -> new ScarredUrushiLogBlock(BlockBehaviour.Properties.copy(Blocks.OAK_LOG).mapColor(MapColor.TERRACOTTA_BROWN).randomTicks()));
    public static final RegistryObject<Block> URUSHI_LEAVES = register("urushi_leaves",
            () -> new LeavesBlock(BlockBehaviour.Properties.copy(Blocks.OAK_LEAVES)));
    public static final RegistryObject<Block> URUSHI_SAPLING = register("urushi_sapling",
            () -> new SaplingBlock(new UrushiTreeGrower(), BlockBehaviour.Properties.copy(Blocks.OAK_SAPLING)));

    // ---- 椿（普段は「椿の実」で植える。育ち切った椿を置くアイテム tsubaki_bush は ModItems） ----
    public static final RegistryObject<Block> TSUBAKI_BUSH = BLOCKS.register("tsubaki_bush",
            () -> new TsubakiBushBlock(BlockBehaviour.Properties.copy(Blocks.SWEET_BERRY_BUSH).mapColor(MapColor.PLANT)));

    // ---- 臼 ----
    public static final RegistryObject<Block> USU = register("usu",
            () -> new UsuBlock(BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
                    .instrument(NoteBlockInstrument.BASEDRUM).strength(2.0F, 6.0F)
                    .requiresCorrectToolForDrops().noOcclusion()));

    // ---- 鍛冶場 ----
    public static final RegistryObject<Block> FUIGO = register("fuigo",
            () -> new FuigoBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(2.0F).sound(SoundType.WOOD)));
    public static final RegistryObject<Block> MIZUBUNE = register("mizubune",
            () -> new MizubuneBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(2.0F).sound(SoundType.WOOD).noOcclusion()));

    // ---- 研ぎ師の台 ----
    public static final RegistryObject<Block> TOGISHI_DAI = register("togishi_dai",
            () -> new TogiDaiBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(2.0F).sound(SoundType.WOOD).noOcclusion()));

    // ---- 技の台（仮） ----
    public static final RegistryObject<Block> WAZA_DAI = register("waza_dai",
            () -> new luckytail.katanacraft.soul.WazaDaiBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE)
                    .strength(2.5F).sound(SoundType.WOOD).noOcclusion().lightLevel(s -> 4)));

    // ---- 雷獣の祭壇（構造物に置く。近づくと雷獣を呼ぶ。壊せない） ----
    public static final RegistryObject<Block> RAIJU_ALTAR = register("raiju_altar",
            () -> new luckytail.katanacraft.entity.raiju.RaijuAltarBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE)
                    .strength(-1.0F, 3600000.0F).noLootTable().sound(SoundType.DEEPSLATE)
                    .lightLevel(s -> s.getValue(luckytail.katanacraft.entity.raiju.RaijuAltarBlock.SPENT) ? 0 : 9)));

    // ---- 磁石の芯（アイテムは ModItems.MAGNET_CORE） ----
    public static final RegistryObject<Block> MAGNET_CORE = BLOCKS.register("magnet_core",
            () -> new MagnetCoreBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(1.0F).sound(SoundType.COPPER).noOcclusion()
                    .lightLevel(s -> s.getValue(MagnetCoreBlock.CHARGED) ? 6 : 0)));

    /** メメント・クリスタル: ディープダークの奥、スカルクの上にごくまれに生える結晶 */
    public static final RegistryObject<Block> MEMENTO_CRYSTAL_CLUSTER = register("memento_crystal_cluster",
            () -> new net.minecraft.world.level.block.AmethystClusterBlock(7, 3,
                    net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                            .mapColor(net.minecraft.world.level.material.MapColor.COLOR_LIGHT_BLUE)
                            .noOcclusion().randomTicks().strength(4.0F)
                            .sound(net.minecraft.world.level.block.SoundType.AMETHYST_CLUSTER)
                            .lightLevel(s -> 11).requiresCorrectToolForDrops()
                            .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));

    // ---- 冥界 ----
    /** 冥界の門（くぐると冥界へ・冥界からは来た所へ） */
    public static final RegistryObject<Block> MEIKAI_PORTAL = BLOCKS.register("meikai_portal",
            () -> new luckytail.katanacraft.meikai.MeikaiPortalBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE)
                    .noCollission().strength(-1.0F, 3600000.0F).noLootTable().sound(SoundType.GLASS).lightLevel(s -> 10)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    /** 門の封印（黒い蜘蛛の糸）。門番を倒すと開く */
    public static final RegistryObject<Block> GATE_SEAL = BLOCKS.register("gate_seal",
            () -> new luckytail.katanacraft.meikai.GateSealBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(-1.0F, 3600000.0F).noLootTable().noOcclusion().sound(SoundType.WOOL).lightLevel(s -> 2)));
    /** 侵食された岩盤（古代都市の下）。掘り抜くと冥界へ落ちる */
    public static final RegistryObject<Block> ERODED_BEDROCK = register("eroded_bedrock",
            () -> new luckytail.katanacraft.meikai.ErodedBedrockBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(50.0F, 1200.0F).requiresCorrectToolForDrops().noLootTable().sound(SoundType.DEEPSLATE).lightLevel(s -> 3)));

    /** 湖底の石棺（ヒュドラを倒すと湖の底に現れる。入ると第二層へ） */
    public static final RegistryObject<Block> SARCOPHAGUS = BLOCKS.register("sarcophagus",
            () -> new luckytail.katanacraft.meikai.sea.SarcophagusBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE)
                    .strength(-1.0F, 3600000.0F).noLootTable().noOcclusion().sound(SoundType.DEEPSLATE_TILES)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    /** 石棺のふた（置かれない。演出で描くための形だけ） */
    public static final RegistryObject<Block> SARCOPHAGUS_LID = BLOCKS.register("sarcophagus_lid",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE).strength(-1.0F, 3600000.0F).noLootTable().noOcclusion()));

    /** 冥骨: カロンが地面から突き出す大きな骨のブロック（しばらくすると崩れて消える。落とし物なし） */
    public static final RegistryObject<Block> CHARON_BONE_BLOCK = BLOCKS.register("charon_bone_block",
            () -> new net.minecraft.world.level.block.RotatedPillarBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SAND)
                    .strength(2.0F, 6.0F).noLootTable().sound(SoundType.BONE_BLOCK)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));

    // ---- 冥界第一層 ----
    /** 冥界の雲（薄雲）: 当たり判定のない、少し透ける雲。雲海の上の面 */
    public static final RegistryObject<Block> MEIKAI_CLOUD = register("meikai_cloud",
            () -> new luckytail.katanacraft.meikai.MeikaiCloudBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                    .noCollission().noOcclusion().instabreak().noLootTable().sound(SoundType.WOOL).replaceable()
                    .isViewBlocking((st, lv, pos) -> false).isSuffocating((st, lv, pos) -> false).isRedstoneConductor((st, lv, pos) -> false)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));
    /** 冥界の雲（濃雲）: 薄雲より濃い。雲海の中 */
    public static final RegistryObject<Block> MEIKAI_CLOUD_DENSE = register("meikai_cloud_dense",
            () -> new luckytail.katanacraft.meikai.MeikaiCloudBlock(BlockBehaviour.Properties.of().mapColor(MapColor.QUARTZ)
                    .noCollission().noOcclusion().instabreak().noLootTable().sound(SoundType.WOOL).replaceable()
                    .isViewBlocking((st, lv, pos) -> false).isSuffocating((st, lv, pos) -> false).isRedstoneConductor((st, lv, pos) -> false)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));
    /** 冥苔: 第一層の地面を覆う、青みがかった苔 */
    public static final RegistryObject<Block> MEIKAI_MOSS = register("meikai_moss",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_CYAN).strength(0.6F).sound(SoundType.MOSS)));
    /** 冥府土: 冥苔の下の、紫がかった暗い土 */
    public static final RegistryObject<Block> MEIFU_SOIL = register("meifu_soil",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_PURPLE).strength(0.5F).sound(SoundType.ROOTED_DIRT)));
    /** 冥苔の湿り: 冥苔が水を吸った跡（水はここより先へ流れない）。乾くと消える */
    public static final RegistryObject<Block> MEIKAI_MOSS_DAMP = BLOCKS.register("meikai_moss_damp",
            () -> new luckytail.katanacraft.meikai.MeikaiMossDampBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_CYAN)
                    .strength(0.1F).sound(SoundType.MOSS_CARPET).randomTicks().noLootTable()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));
    /** 月光草: ほのかに光る草 */
    public static final RegistryObject<Block> MOONLIGHT_GRASS = register("moonlight_grass",
            () -> new luckytail.katanacraft.meikai.MoonlightGrassBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_BLUE)
                    .noCollission().instabreak().sound(SoundType.GRASS).lightLevel(s -> 7).offsetType(BlockBehaviour.OffsetType.XZ)
                    .replaceable().pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));
    /** 月見木の葉: 月の光を宿して、淡く光る葉 */
    public static final RegistryObject<Block> TSUKIMI_LEAVES = register("tsukimi_leaves",
            () -> new net.minecraft.world.level.block.LeavesBlock(BlockBehaviour.Properties.copy(net.minecraft.world.level.block.Blocks.CHERRY_LEAVES)
                    .mapColor(MapColor.COLOR_LIGHT_BLUE).lightLevel(s -> 6)));

    private static <T extends Block> RegistryObject<T> register(String name, Supplier<T> block) {
        RegistryObject<T> obj = BLOCKS.register(name, block);
        ModItems.ITEMS.register(name, () -> new BlockItem(obj.get(), new Item.Properties()));
        return obj;
    }
}
