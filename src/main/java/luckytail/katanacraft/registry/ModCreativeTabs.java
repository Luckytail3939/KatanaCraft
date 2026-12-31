package luckytail.katanacraft.registry;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.forge.Blueprints;
import luckytail.katanacraft.item.BlueprintItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Katanacraft.MODID);

    public static final RegistryObject<CreativeModeTab> MAIN = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.katanacraft"))
            .withTabsBefore(CreativeModeTabs.COMBAT)
            .icon(() -> ModItems.SHIDEN.get().getDefaultInstance())
            .displayItems((params, output) -> {
                output.accept(ModItems.SHIDEN.get());
                output.accept(ModItems.UCHIGATANA.get());
                output.accept(ModItems.MEISHI.get());
                output.accept(ModItems.KUSARIHEBI.get());
                // 鍛冶
                output.accept(ModItems.FORGE_HAMMER.get());
                output.accept(ModBlocks.FUIGO.get());
                output.accept(ModBlocks.MIZUBUNE.get());
                for (Blueprints.Blueprint bp : Blueprints.ALL) output.accept(BlueprintItem.create(bp));
                output.accept(ModItems.IRON_ROD.get());
                output.accept(ModItems.COPPER_WIRE.get());
                output.accept(ModItems.MAGNET_CORE.get());
                output.accept(ModItems.STRONG_MAGNET.get());
                output.accept(ModItems.IRON_SAND.get());
                output.accept(ModItems.TAMAHAGANE.get());
                output.accept(ModItems.RAIJU_CORE.get());
                output.accept(ModItems.MAGNETITE_SHARD.get());
                output.accept(ModItems.RAIJU_SPAWN_EGG.get());
                output.accept(ModItems.ARACHNE_SPAWN_EGG.get());
                output.accept(ModItems.HRAESVELGR_SPAWN_EGG.get());
                output.accept(ModItems.HYDRA_SPAWN_EGG.get());
                output.accept(ModItems.CHARON_SPAWN_EGG.get());
                output.accept(ModBlocks.ERODED_BEDROCK.get());
                output.accept(ModItems.STINGRAY_SPAWN_EGG.get());
                output.accept(ModBlocks.RAIJU_ALTAR.get());
                output.accept(ModItems.SHIDEN_TAMAHAGANE.get());
                output.accept(ModItems.MEISHI_SILK.get());
                output.accept(ModItems.KAGINAWA.get());
                output.accept(ModItems.MEMENTO_CRYSTAL.get());
                output.accept(ModBlocks.MEMENTO_CRYSTAL_CLUSTER.get());
                output.accept(ModItems.DIVINITY_SERUM.get());
                output.accept(ModItems.MEISHI_TAMAHAGANE.get());
                output.accept(ModItems.HYDRA_SCALE.get());
                output.accept(ModItems.HYDRA_FANG.get());
                output.accept(ModItems.HYDRA_VENOM_SAC.get());
                output.accept(ModItems.KUSARI_TAMAHAGANE.get());
                output.accept(ModItems.KAWAGANE.get());
                output.accept(ModItems.SHINGANE.get());
                output.accept(ModItems.KOBUSE_BILLET.get());
                output.accept(ModItems.BLADE_HIZUKURI.get());
                output.accept(ModItems.BLADE_TSUCHIOKI.get());
                output.accept(ModItems.BLADE_YAKIIRE.get());
                output.accept(ModItems.BLADE_ARATOGI.get());
                output.accept(ModBlocks.TOGISHI_DAI.get());
                output.accept(ModItems.BLADE_TOGI.get());
                output.accept(ModBlocks.WAZA_DAI.get());
                output.accept(ModItems.BROKEN_KATANA.get());
                output.accept(ModItems.TSUBA.get());
                output.accept(ModItems.SAMEGAWA.get());
                output.accept(ModItems.TSUKA.get());
                output.accept(ModItems.SAYA.get());
                output.accept(ModItems.WHETSTONE.get());
                output.accept(ModItems.SANDPAPER.get());
                // 素材
                output.accept(ModBlocks.URUSHI_LOG.get());
                output.accept(ModBlocks.SCARRED_URUSHI_LOG.get());
                output.accept(ModBlocks.URUSHI_LEAVES.get());
                output.accept(ModBlocks.URUSHI_SAPLING.get());
                output.accept(ModBlocks.MEIKAI_MOSS.get());
                output.accept(ModBlocks.MEIFU_SOIL.get());
                output.accept(ModBlocks.MOONLIGHT_GRASS.get());
                output.accept(ModBlocks.TSUKIMI_LEAVES.get());
                output.accept(ModItems.URUSHI_BUCKET.get());
                output.accept(ModItems.TSUBAKI_BUSH.get());
                output.accept(ModItems.TSUBAKI_SEEDS.get());
                output.accept(ModBlocks.USU.get());
                output.accept(ModItems.TSUBAKI_OIL.get());
            })
            .build());
}
