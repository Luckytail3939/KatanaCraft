package luckytail.katanacraft.worldgen;

import luckytail.katanacraft.Katanacraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;

/** KatanaCraft のバイオーム（中身は data/katanacraft/worldgen/biome/*.json） */
public final class ModBiomes {
    private ModBiomes() {}

    /** 漆椿の森: 漆の木と椿の茂みが多い、しっとりした森 */
    public static final ResourceKey<Biome> URUSHI_GROVE = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "urushi_grove"));
}
