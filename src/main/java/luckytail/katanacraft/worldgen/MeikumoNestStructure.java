package luckytail.katanacraft.worldgen;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Optional;

/**
 * 冥蜘蛛の巣山: 冥蜘蛛の森に聳える大きな山。中は蟻の巣のように入り組んだ洞窟で、
 * いちばん下のドーム状の大広間に冥界の門と、門番のアラクネがいる。
 */
public class MeikumoNestStructure extends Structure {
    public static final Codec<MeikumoNestStructure> CODEC = simpleCodec(MeikumoNestStructure::new);

    public MeikumoNestStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        ChunkPos cp = ctx.chunkPos();
        int cx = cp.getMiddleBlockX(), cz = cp.getMiddleBlockZ();
        int surface = ctx.chunkGenerator().getFirstOccupiedHeight(cx, cz, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
        int floor = ctx.chunkGenerator().getFirstOccupiedHeight(cx, cz, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState());
        if (surface - floor > 2 || surface < ctx.chunkGenerator().getSeaLevel()) return Optional.empty();
        if (surface - MeikumoNestPiece.DOME_DEPTH - 8 < ctx.heightAccessor().getMinBuildHeight() + 6) return Optional.empty();
        long seed = ctx.random().nextLong();
        return Optional.of(new GenerationStub(new BlockPos(cx, surface, cz),
                builder -> builder.addPiece(new MeikumoNestPiece(cx, surface, cz, seed))));
    }

    @Override
    public StructureType<?> type() {
        return ModStructures.MEIKUMO_NEST.get();
    }
}
