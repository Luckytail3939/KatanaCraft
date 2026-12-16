package luckytail.katanacraft.meikai;

import com.mojang.serialization.Codec;
import luckytail.katanacraft.entity.arachne.ArachneEntity;
import luckytail.katanacraft.registry.ModBlocks;
import luckytail.katanacraft.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * 冥蜘蛛の森の「冥界の門」。黒石の鳥居のような門で、中は黒い蜘蛛の糸で封じられている。
 * 門の前に門番のアラクネを置く（倒すと封印がほどけて門が開く）。
 */
public class MeikaiGateFeature extends Feature<NoneFeatureConfiguration> {
    public MeikaiGateFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        RandomSource r = ctx.random();
        BlockPos o = ctx.origin();
        if (o.getY() <= level.getMinBuildHeight() + 8 || !level.getFluidState(o).isEmpty() || !level.getFluidState(o.below()).isEmpty()) return false;
        buildGate((p, st) -> level.setBlock(p, st, 2), o, r, true);
        // 門番
        if (level instanceof net.minecraft.server.level.WorldGenRegion wg) {
            ServerLevel sl = wg.getLevel();
            ArachneEntity a = ModEntities.ARACHNE.get().create(sl);
            if (a != null) {
                a.moveTo(o.getX() + 0.5, o.getY(), o.getZ() + 5.5, 180F, 0F);
                a.setGate(o, Direction.Axis.X);
                a.setPersistenceRequired();
                a.finalizeSpawn(level, level.getCurrentDifficultyAt(o), MobSpawnType.STRUCTURE, null, null);
                level.addFreshEntityWithPassengers(a);
            }
        }
        return true;
    }

    /** 門を組む（put = ブロックを置く処理）。foundation なら台の下を地面まで埋める */
    public static void buildGate(java.util.function.BiConsumer<BlockPos, BlockState> put, BlockPos o, RandomSource r, boolean foundation) {
        BlockState bricks = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
        BlockState cracked = Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
        BlockState pillar = Blocks.POLISHED_BLACKSTONE.defaultBlockState();
        BlockState chis = Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState();
        BlockState cry = Blocks.CRYING_OBSIDIAN.defaultBlockState();
        BlockState seal = ModBlocks.GATE_SEAL.get().defaultBlockState();
        // 地ならしと台
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                boolean edge = Math.abs(dx) == 6 || Math.abs(dz) == 4;
                if (edge && r.nextInt(3) == 0) continue;
                BlockPos f = o.offset(dx, -1, dz);
                put.accept(f, r.nextInt(6) == 0 ? cracked : bricks);
                for (int dy = -2; dy >= -8; dy--) {
                    BlockPos q = o.offset(dx, dy, dz);
                    BlockState s = Blocks.AIR.defaultBlockState();
                    if (!foundation) break;
                    put.accept(q, bricks);
                }
                for (int dy = 0; dy <= 12; dy++) put.accept(o.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
            }
        }
        // 柱
        for (int dy = 0; dy <= 8; dy++) {
            for (int sx : new int[] {-3, 3}) {
                put.accept(o.offset(sx, dy, 0), dy == 0 ? chis : pillar);
                if (dy <= 1) {
                    put.accept(o.offset(sx, dy, 1), bricks);
                    put.accept(o.offset(sx, dy, -1), bricks);
                }
            }
        }
        // 貫（ぬき）と笠木（かさぎ）
        for (int dx = -4; dx <= 4; dx++) put.accept(o.offset(dx, 7, 0), dx == 0 ? chis : bricks);
        for (int dx = -5; dx <= 5; dx++) put.accept(o.offset(dx, 9, 0), Math.abs(dx) <= 1 ? cry : pillar);
        put.accept(o.offset(-5, 10, 0), pillar);
        put.accept(o.offset(5, 10, 0), pillar);
        put.accept(o.offset(0, 8, 0), cry);
        // 封印（門の中）
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = 0; dy <= 6; dy++) put.accept(o.offset(dx, dy, 0), seal);
        }
        // 魂の灯籠と、あたりの蜘蛛の巣
        put.accept(o.offset(-5, 0, 3), Blocks.SOUL_LANTERN.defaultBlockState());
        put.accept(o.offset(5, 0, 3), Blocks.SOUL_LANTERN.defaultBlockState());
        put.accept(o.offset(-4, 6, 0), Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        put.accept(o.offset(4, 6, 0), Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        for (int i = 0; i < 18; i++) {
            BlockPos q = o.offset(r.nextInt(13) - 6, r.nextInt(10), r.nextInt(9) - 4);
            if (Math.abs(q.getX() - o.getX()) > 3 || Math.abs(q.getZ() - o.getZ()) > 1) put.accept(q, Blocks.COBWEB.defaultBlockState());
        }
    }

    /** 門番を倒した: 封印がほどけて門が開く */
    public static void open(ServerLevel level, BlockPos gate, Direction.Axis axis) {
        BlockState portal = ModBlocks.MEIKAI_PORTAL.get().defaultBlockState().setValue(MeikaiPortalBlock.AXIS, axis);
        for (BlockPos q : BlockPos.betweenClosed(gate.offset(-3, -1, -3), gate.offset(3, 8, 3))) {
            if (level.getBlockState(q).is(ModBlocks.GATE_SEAL.get())) {
                level.setBlock(q, portal, 2 | 16);
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL, q.getX() + 0.5, q.getY() + 0.5, q.getZ() + 0.5, 3, 0.3, 0.3, 0.3, 0.02);
            }
        }
        level.playSound(null, gate, net.minecraft.sounds.SoundEvents.END_PORTAL_SPAWN, net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 0.6F);
    }
}
