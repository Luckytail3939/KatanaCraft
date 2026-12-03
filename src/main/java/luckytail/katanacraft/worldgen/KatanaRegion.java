package luckytail.katanacraft.worldgen;

import com.mojang.datafixers.util.Pair;
import luckytail.katanacraft.Katanacraft;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import terrablender.api.Region;
import terrablender.api.RegionType;
import terrablender.api.Regions;

import java.util.function.Consumer;

/**
 * TerraBlender の領域。バニラの地上と同じ地形のまま、「森」だった場所を「漆椿の森」に置き換える。
 * 重み（WEIGHT）を上げると、この領域が出る割合が増える（バニラの領域は 10）。
 */
public class KatanaRegion extends Region {
    public static final int WEIGHT = 3;

    public KatanaRegion(ResourceLocation name, int weight) {
        super(name, RegionType.OVERWORLD, weight);
    }

    @Override
    public void addBiomes(Registry<Biome> registry, Consumer<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> mapper) {
        this.addModifiedVanillaOverworldBiomes(mapper, builder -> {
            builder.replaceBiome(Biomes.FOREST, ModBiomes.URUSHI_GROVE);
        });
    }

    /** FMLCommonSetupEvent の enqueueWork から呼ぶ */
    public static void register() {
        Regions.register(new KatanaRegion(ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "overworld"), WEIGHT));
    }
}
