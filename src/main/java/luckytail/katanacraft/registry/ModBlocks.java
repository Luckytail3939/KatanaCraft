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

    private static <T extends Block> RegistryObject<T> register(String name, Supplier<T> block) {
        RegistryObject<T> obj = BLOCKS.register(name, block);
        ModItems.ITEMS.register(name, () -> new BlockItem(obj.get(), new Item.Properties()));
        return obj;
    }
}
