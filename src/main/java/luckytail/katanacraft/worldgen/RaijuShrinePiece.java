package luckytail.katanacraft.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;

/**
 * 雷獣の祠の部品: テンプレートを置いたあと、下が空いている所を岩で埋める（浮かないように）。
 */
public class RaijuShrinePiece extends TemplateStructurePiece {
    /** 埋める深さの上限 */
    public static final int MAX_FILL = 96;
    private static final BlockState[] FILL = {
            Blocks.STONE.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.ANDESITE.defaultBlockState(),
            Blocks.DIORITE.defaultBlockState(), Blocks.COBBLESTONE.defaultBlockState(), Blocks.MOSSY_COBBLESTONE.defaultBlockState()};

    /** 祠のまわりをなじませる幅（ブロック） */
    public static final int SKIRT = 18;
    /** 祠の岩場のだいたいの半径（ここより外を円形になじませる） */
    public static final double FOOT_RADIUS = 47.0;

    public RaijuShrinePiece(StructureTemplateManager mgr, ResourceLocation template, BlockPos pos, Rotation rot) {
        super(ModStructures.RAIJU_SHRINE_PIECE.get(), 0, mgr, template, template.toString(), settings(rot), pos);
        // なじませる輪の分まで、この部品の範囲を広げる（その範囲のチャンクでも postProcess が呼ばれるように）
        this.boundingBox = this.boundingBox.inflatedBy(SKIRT);
    }

    public RaijuShrinePiece(StructureTemplateManager mgr, CompoundTag tag) {
        super(ModStructures.RAIJU_SHRINE_PIECE.get(), tag, mgr, rl -> settings(Rotation.valueOf(tag.getString("Rot"))));
    }

    private static StructurePlaceSettings settings(Rotation rot) {
        return new StructurePlaceSettings()
                .setRotation(rot)
                .setRotationPivot(new BlockPos(RaijuShrineStructure.SIZE / 2, 0, RaijuShrineStructure.SIZE / 2))
                .setIgnoreEntities(true)
                .addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super.addAdditionalSaveData(ctx, tag);
        tag.putString("Rot", this.placeSettings.getRotation().name());
    }

    /**
     * 円形になじませる: 祠の外側 SKIRT ブロックの輪で、地面の高さを
     * 「祠の地面の高さ」から「もとの地形の高さ」へなめらかにつなぐ（低ければ盛り、高ければ削る）。
     * 祠の内側で岩が無い所は、祠の地面の高さにそろえる。
     */
    private void blendRing(WorldGenLevel level, RandomSource random, BoundingBox chunkBox) {
        int ground = this.templatePosition.getY() + RaijuShrineStructure.GROUND_LAYER;
        double cx = this.templatePosition.getX() + RaijuShrineStructure.SIZE / 2.0;
        double cz = this.templatePosition.getZ() + RaijuShrineStructure.SIZE / 2.0;
        double outer = FOOT_RADIUS + SKIRT;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = chunkBox.minX(); x <= chunkBox.maxX(); x++) {
            for (int z = chunkBox.minZ(); z <= chunkBox.maxZ(); z++) {
                double d = Math.sqrt((x + 0.5 - cx) * (x + 0.5 - cx) + (z + 0.5 - cz) * (z + 0.5 - cz));
                if (d > outer) continue;
                // 祠の岩がある列は触らない（下の埋め立てに任せる）
                if (inFootprint(x, z)) continue;
                int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
                p.set(x, top, z);
                BlockState surface = level.getBlockState(p);
                if (!surface.getFluidState().isEmpty()) continue; // 水辺はそのまま
                double t = Math.max(0, (d - FOOT_RADIUS) / SKIRT);
                double k = t * t * (3 - 2 * t);                    // なめらかに
                int target = (int) Math.round(ground + (top - ground) * k);
                if (Math.abs(target - top) > 48) continue;
                BlockState topState = surface.isAir() || surface.is(BlockTags.LEAVES) || surface.is(BlockTags.LOGS)
                        ? Blocks.GRASS_BLOCK.defaultBlockState() : surface;
                BlockState under = topState.is(Blocks.GRASS_BLOCK) || topState.is(Blocks.PODZOL) || topState.is(Blocks.MYCELIUM)
                        ? Blocks.DIRT.defaultBlockState() : topState;
                if (target > top) {
                    // 盛る
                    for (int y = top; y < target; y++) {
                        p.set(x, y, z);
                        level.setBlock(p, target - y > 4 ? Blocks.STONE.defaultBlockState() : under, 2);
                    }
                    p.set(x, target, z);
                    level.setBlock(p, topState, 2);
                } else if (target < top) {
                    // 削る
                    for (int y = top; y > target; y--) {
                        p.set(x, y, z);
                        level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                    }
                    p.set(x, target, z);
                    level.setBlock(p, topState, 2);
                }
            }
        }
    }

    /** ワールドの列 (x, z) が、祠の岩のある所か（回転を戻してテンプレートの中の座標で調べる） */
    private boolean inFootprint(int x, int z) {
        Rotation rot = this.placeSettings.getRotation();
        Rotation inv = switch (rot) {
            case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
            case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
            default -> rot;
        };
        BlockPos rel = new BlockPos(x - this.templatePosition.getX(), 0, z - this.templatePosition.getZ());
        BlockPos t = net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.transform(rel,
                net.minecraft.world.level.block.Mirror.NONE, inv, this.placeSettings.getRotationPivot());
        return RaijuShrineFootprint.has(t.getX(), t.getZ());
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level, RandomSource random, BoundingBox box) {
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random,
                            BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        super.postProcess(level, sm, gen, random, chunkBox, chunkPos, pivot);
        // super がテンプレートの大きさに戻すので、もう一度広げておく
        BoundingBox box = this.boundingBox;
        this.boundingBox = box.inflatedBy(SKIRT);
        blendRing(level, random, chunkBox);
        // 下を埋める: 祠のいちばん下の岩から、地面に当たるまで岩を積む
        int x0 = Math.max(box.minX(), chunkBox.minX()), x1 = Math.min(box.maxX(), chunkBox.maxX());
        int z0 = Math.max(box.minZ(), chunkBox.minZ()), z1 = Math.min(box.maxZ(), chunkBox.maxZ());
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                if (!inFootprint(x, z)) continue;
                // 祠の下の方（下から 4 段まで）で、いちばん下の岩を探す
                int bottom = Integer.MIN_VALUE;
                for (int y = box.minY(); y <= box.minY() + 3; y++) {
                    p.set(x, y, z);
                    BlockState st = level.getBlockState(p);
                    if (!st.isAir() && st.getFluidState().isEmpty() && !st.is(BlockTags.LEAVES)) { bottom = y; break; }
                }
                if (bottom == Integer.MIN_VALUE) continue;
                for (int y = bottom - 1, n = 0; n < MAX_FILL && y > level.getMinBuildHeight(); y--, n++) {
                    p.set(x, y, z);
                    BlockState st = level.getBlockState(p);
                    if (!(st.isAir() || st.canBeReplaced() || !st.getFluidState().isEmpty() || st.is(BlockTags.LEAVES) || st.is(BlockTags.LOGS))) break;
                    level.setBlock(p, FILL[random.nextInt(FILL.length)], 2);
                }
            }
        }
    }
}
