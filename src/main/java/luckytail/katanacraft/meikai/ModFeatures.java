package luckytail.katanacraft.meikai;

import luckytail.katanacraft.Katanacraft;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** 冥界まわりの地形の部品 */
public final class ModFeatures {
    private ModFeatures() {}

    public static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(ForgeRegistries.FEATURES, Katanacraft.MODID);

    public static final RegistryObject<Feature<NoneFeatureConfiguration>> MEIKAI_GATE = FEATURES.register("meikai_gate",
            () -> new MeikaiGateFeature(NoneFeatureConfiguration.CODEC));
    public static final RegistryObject<Feature<NoneFeatureConfiguration>> MEIKUMO_WEBS = FEATURES.register("meikumo_webs",
            () -> new MeikumoWebsFeature(NoneFeatureConfiguration.CODEC));
    public static final RegistryObject<Feature<NoneFeatureConfiguration>> ERODED_BEDROCK = FEATURES.register("eroded_bedrock",
            () -> new ErodedBedrockFeature(NoneFeatureConfiguration.CODEC));
    /** 冥界第一層の水（浮かぶ貯水池・浮き岩の滝・縁の滝） */
    public static final RegistryObject<Feature<NoneFeatureConfiguration>> MEIKAI_WATERS = FEATURES.register("meikai_waters",
            () -> new MeikaiWatersFeature(NoneFeatureConfiguration.CODEC));
    /** 冥界第二層（冥海）の小皿の水と滝 */
    public static final RegistryObject<Feature<NoneFeatureConfiguration>> MEIKAI_SEA_WATERS = FEATURES.register("meikai_sea_waters",
            () -> new luckytail.katanacraft.meikai.sea.MeikaiSeaWatersFeature(NoneFeatureConfiguration.CODEC));
    /** 冥界第一層の雲海（雲のブロック） */
    public static final RegistryObject<Feature<NoneFeatureConfiguration>> MEIKAI_CLOUDS = FEATURES.register("meikai_clouds",
            () -> new MeikaiClouds.CloudFeature(NoneFeatureConfiguration.CODEC));
    /** 冥界第二層の上空の雲（雲のブロック） */
    public static final RegistryObject<Feature<NoneFeatureConfiguration>> MEIKAI_SEA_CLOUDS = FEATURES.register("meikai_sea_clouds",
            () -> new MeikaiClouds.SeaSkyFeature(NoneFeatureConfiguration.CODEC));
}
