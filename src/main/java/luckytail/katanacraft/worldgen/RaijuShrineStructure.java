package luckytail.katanacraft.worldgen;

import com.mojang.serialization.Codec;
import luckytail.katanacraft.Katanacraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Arrays;
import java.util.Optional;

/**
 * 雷獣の祠（100×53×100 の岩場の闘技場。data/katanacraft/structures/raiju_shrine.nbt）。
 * ・山岳・丘陵（と漆椿の森）に建つ。足元の高さの差が FLAT_TOLERANCE を超える険しすぎる場所には建たない
 *   （山の斜面では、高い側は削り、低い側は岩で埋める）
 * ・テンプレートの下から 2 段目（元の y=249）が地面の高さに来るように置く
 * ・下が空いていたら岩で埋める（RaijuShrinePiece）。周りの地形は beard_box でなじませる
 * ・中央の「雷獣の祭壇」に近づくと、雷獣が必ず現れる
 */
public class RaijuShrineStructure extends Structure {
    public static final Codec<RaijuShrineStructure> CODEC = simpleCodec(RaijuShrineStructure::new);
    public static final ResourceLocation TEMPLATE = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "raiju_shrine");
    public static final int SIZE = 100;
    /** テンプレートの何段目を地面に合わせるか（0 始まり） */
    public static final int GROUND_LAYER = 1;
    public static final int FLAT_TOLERANCE = 30;

    public RaijuShrineStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        ChunkPos cp = ctx.chunkPos();
        int x0 = cp.getMinBlockX(), z0 = cp.getMinBlockZ();
        int cx = x0 + SIZE / 2, cz = z0 + SIZE / 2;
        // 円形の足場の上を 13 か所調べる
        int[][] pts = {{0, 0}, {30, 0}, {-30, 0}, {0, 30}, {0, -30}, {21, 21}, {-21, 21}, {21, -21}, {-21, -21},
                {44, 0}, {-44, 0}, {0, 44}, {0, -44}};
        int[] h = new int[pts.length];
        for (int i = 0; i < pts.length; i++) {
            int x = cx + pts[i][0], z = cz + pts[i][1];
            int surface = ctx.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
            int floor = ctx.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState());
            if (i == 0 && surface - floor > 2) return Optional.empty(); // 真ん中が水の上なら建てない
            h[i] = surface;
        }
        int[] sorted = h.clone();
        Arrays.sort(sorted);
        if (sorted[sorted.length - 1] - sorted[0] > FLAT_TOLERANCE) return Optional.empty();
        int ground = sorted[sorted.length / 2];
        if (ground < ctx.chunkGenerator().getSeaLevel()) return Optional.empty();
        BlockPos origin = new BlockPos(x0, ground - GROUND_LAYER, z0);
        Rotation rot = Rotation.getRandom(ctx.random());
        return Optional.of(new GenerationStub(new BlockPos(cx, ground, cz),
                builder -> builder.addPiece(new RaijuShrinePiece(ctx.structureTemplateManager(), TEMPLATE, origin, rot))));
    }

    @Override
    public StructureType<?> type() {
        return ModStructures.RAIJU_SHRINE.get();
    }
}
