package luckytail.katanacraft.meikai;

import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 第一層の雲海（大穴の底）と天井の雲を、雲のブロックで作る（Distant Horizons の遠くの景色にも出るように）。
 * 高さの違うちぎれ雲を何枚も重ねる。雲のブロックは重なるほど白く濃くなる（MeikaiCloudBlock）。
 * 新しい区画は地形づくり（feature）で、すでにある区画は読み込まれた時に、少しずつ置く。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class MeikaiClouds {
    private MeikaiClouds() {}

    /**
     * 雲の層: 高さ, 厚さの最大, 模様の大きさ, しきい値（高いほど歯抜け）, 種, 天井か
     * 雲海は高さの違う4枚のちぎれ雲、天井は月がのぞく切れ間のある4枚。
     */
    private record Layer(int y, int thick, double scale, double thr, int salt, boolean ceiling) {}

    private static final Layer[] LAYERS = {
            new Layer(MeikaiLayout.CLOUD_Y - 15, 5, 120, 0.36, 101, false),
            new Layer(MeikaiLayout.CLOUD_Y - 6, 6, 85, 0.47, 102, false),
            new Layer(MeikaiLayout.CLOUD_Y + 4, 5, 60, 0.57, 103, false),
            new Layer(MeikaiLayout.CLOUD_Y + 13, 4, 42, 0.68, 104, false),
            new Layer(MeikaiLayout.CEIL_LAYERS[0], 4, 110, 0.47, 201, true),
            new Layer(MeikaiLayout.CEIL_LAYERS[1], 5, 85, 0.50, 202, true),
            new Layer(MeikaiLayout.CEIL_LAYERS[2], 5, 70, 0.53, 203, true),
            new Layer(MeikaiLayout.CEIL_LAYERS[3], 4, 100, 0.45, 204, true),
    };
    /** 前の版の雲を消す範囲（雲海・天井） */
    private static final int SEA_LO = 0, SEA_HI = MeikaiLayout.CLOUD_Y + 24, CEIL_LO = MeikaiLayout.CEIL_LAYERS[0] - 8, CEIL_HI = MeikaiLayout.CEIL_LAYERS[3] + 10;

    private static double n(double x, double z, double scale, int salt) {
        return MeikaiLayout.vnoiseClouds(x / scale, z / scale, salt);
    }

    /** 雲海のある列（大穴の中。崖の下にも少し入りこむ） */
    public static boolean inSea(int x, int z) {
        double r = Math.sqrt((double) x * x + (double) z * z);
        return r < MeikaiLayout.holeRadius(Math.atan2(z, x)) + 24;
    }

    /** 天井の雲のある列（天井の開いた所） */
    public static boolean inCeiling(int x, int z) {
        double r = Math.sqrt((double) x * x + (double) z * z);
        return r < MeikaiLayout.holeRadius(Math.atan2(z, x)) + 120;
    }

    /**
     * 1列の雲を置き直す（前の版の雲を消してから、空気の所だけに置く）。
     * 雲のまん中は濃雲、外側は薄雲。
     */
    public static boolean fillColumn(LevelAccessor lv, BlockPos.MutableBlockPos m, int x, int z, int flags) {
        boolean sea = inSea(x, z), ceil = inCeiling(x, z);
        if (!sea && !ceil) return false;
        BlockState thin = ModBlocks.MEIKAI_CLOUD.get().defaultBlockState(), dense = ModBlocks.MEIKAI_CLOUD_DENSE.get().defaultBlockState();
        boolean any = false;
        // 前の版の雲（ぎっしり詰まった雲海）を消す
        if (sea) any |= clear(lv, m, x, z, SEA_LO, SEA_HI, flags);
        if (ceil) any |= clear(lv, m, x, z, CEIL_LO, CEIL_HI, flags);
        // 天井の雲の切れ間は、どの層でもだいたい同じ所に（月がのぞくように）
        double gap = n(x, z, 160, 299);
        for (Layer l : LAYERS) {
            if (l.ceiling ? !ceil : !sea) continue;
            double v = 0.7 * n(x, z, l.scale, l.salt) + 0.3 * n(x, z, l.scale / 4, l.salt + 50);
            if (l.ceiling) v = 0.55 * v + 0.45 * gap;
            any |= puff(lv, m, x, z, l, v, thin, dense, flags);
        }
        return any;
    }

    private static boolean clear(LevelAccessor lv, BlockPos.MutableBlockPos m, int x, int z, int y0, int y1, int flags) {
        boolean any = false;
        for (int y = y0; y <= y1; y++) {
            m.set(x, y, z);
            if (lv.getBlockState(m).getBlock() instanceof MeikaiCloudBlock) {
                lv.setBlock(m, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), flags);
                any = true;
            }
        }
        return any;
    }

    /** 冥海（第二層）の上空の雲: 4枚のちぎれ雲 */
    private static final Layer[] SEA_SKY = {
            new Layer(316, 5, 130, 0.42, 301, false),
            new Layer(330, 6, 95, 0.48, 302, false),
            new Layer(344, 5, 70, 0.55, 303, false),
            new Layer(358, 4, 110, 0.50, 304, false),
    };

    /** 冥海の上空の雲を1列に置く（空気の所だけ） */
    public static boolean fillSeaSky(LevelAccessor lv, BlockPos.MutableBlockPos m, int x, int z, int flags) {
        BlockState thin = ModBlocks.MEIKAI_CLOUD.get().defaultBlockState(), dense = ModBlocks.MEIKAI_CLOUD_DENSE.get().defaultBlockState();
        boolean any = false;
        for (Layer l : SEA_SKY) any |= puff(lv, m, x, z, l, 0.7 * n(x, z, l.scale, l.salt) + 0.3 * n(x, z, l.scale / 4, l.salt + 50), thin, dense, flags);
        return any;
    }

    /** 1枚の層の、この列の雲のかたまり（まん中は濃雲） */
    private static boolean puff(LevelAccessor lv, BlockPos.MutableBlockPos m, int x, int z, Layer l, double v, BlockState thin, BlockState dense, int flags) {
        if (v <= l.thr) return false;
        double k = Math.min(1, (v - l.thr) / (1 - l.thr) * 2.2);
        int th = 1 + (int) Math.round(k * (l.thick - 1) * 1.5);
        int mid = l.y + (int) Math.round((n(x, z, 150, l.salt + 7) - 0.5) * 10);
        int lo = mid - th / 2, hi = lo + th - 1;
        boolean any = false;
        for (int y = lo; y <= hi; y++) {
            m.set(x, y, z);
            if (!lv.getBlockState(m).isAir()) continue;
            lv.setBlock(m, th >= 3 && y > lo && y < hi ? dense : thin, flags);
            any = true;
        }
        return any;
    }

    public static class SeaSkyFeature extends Feature<NoneFeatureConfiguration> {
        public SeaSkyFeature(Codec<NoneFeatureConfiguration> codec) {
            super(codec);
        }

        @Override
        public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
            int x0 = ctx.origin().getX() & ~15, z0 = ctx.origin().getZ() & ~15;
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            boolean any = false;
            for (int dx = 0; dx < 16; dx++) {
                for (int dz = 0; dz < 16; dz++) any |= fillSeaSky(ctx.level(), m, x0 + dx, z0 + dz, 2);
            }
            return any;
        }
    }

    /** 地形づくりの時（1区画に1回） */
    public static class CloudFeature extends Feature<NoneFeatureConfiguration> {
        public CloudFeature(Codec<NoneFeatureConfiguration> codec) {
            super(codec);
        }

        @Override
        public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
            int x0 = ctx.origin().getX() & ~15, z0 = ctx.origin().getZ() & ~15;
            if (!nearHole(x0 + 8, z0 + 8)) return false;
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            boolean any = false;
            for (int dx = 0; dx < 16; dx++) {
                for (int dz = 0; dz < 16; dz++) any |= fillColumn(ctx.level(), m, x0 + dx, z0 + dz, 2);
            }
            return any;
        }
    }

    private static boolean nearHole(double x, double z) {
        return Math.sqrt(x * x + z * z) < MeikaiLayout.R_HOLE + 420;
    }

    // ------------------------------------------------------------------ すでにある区画

    public static final class State extends SavedData {
        final LongOpenHashSet done = new LongOpenHashSet();

        static State load(CompoundTag t) {
            State s = new State();
            for (long l : t.getLongArray("Done")) s.done.add(l);
            return s;
        }

        @Override
        public CompoundTag save(CompoundTag t) {
            t.put("Done", new LongArrayTag(done.toLongArray()));
            return t;
        }
    }

    private static State state(ServerLevel sl) {
        return sl.getDataStorage().computeIfAbsent(State::load, State::new, "katanacraft_meikai_clouds2");
    }

    private static final LongLinkedOpenHashSet QUEUE = new LongLinkedOpenHashSet();

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load e) {
        if (!(e.getLevel() instanceof ServerLevel sl) || sl.dimension() != MeikaiTravel.MEIKAI) return;
        ChunkPos cp = e.getChunk().getPos();
        if (!nearHole(cp.getMiddleBlockX(), cp.getMiddleBlockZ())) return;
        synchronized (QUEUE) {
            QUEUE.add(cp.toLong());
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel sl) || sl.dimension() != MeikaiTravel.MEIKAI) return;
        State s = null;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int n = 0; n < 3; n++) {
            long key;
            synchronized (QUEUE) {
                if (QUEUE.isEmpty()) return;
                key = QUEUE.removeFirstLong();
            }
            if (s == null) s = state(sl);
            if (s.done.contains(key)) continue;
            int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
            if (sl.getChunkSource().getChunkNow(cx, cz) == null) continue;   // もう読み込まれていない: また読み込まれた時に
            for (int dx = 0; dx < 16; dx++) {
                for (int dz = 0; dz < 16; dz++) fillColumn(sl, m, (cx << 4) + dx, (cz << 4) + dz, 2 | 16);
            }
            s.done.add(key);
            s.setDirty();
        }
    }
}
