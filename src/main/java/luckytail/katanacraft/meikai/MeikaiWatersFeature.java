package luckytail.katanacraft.meikai;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.material.Fluids;

/**
 * 冥界第一層の水（チャンクごとに1回。書き込むのは自分のチャンクの中だけ）。
 * <ul>
 *   <li>浮かぶ貯水池: お椀のくぼみに水を張る（水面 {@link MeikaiLayout#RES_WATER}）。</li>
 *   <li>浮き岩の滝: 貯水池の上に浮かぶ岩のてっぺんに湧き水を置く。岩の縁からあふれて、貯水池へ落ちる。</li>
 *   <li>縁の滝: 大穴の縁のあちこちで、地面から水があふれ、穴の底（雲海）へ落ちていく。</li>
 *   <li>巣穴: 大穴の壁の巣穴（フレースヴェルグのすみか）の床に、喰い散らかした骨を散らす。</li>
 * </ul>
 */
public class MeikaiWatersFeature extends Feature<NoneFeatureConfiguration> {
    public MeikaiWatersFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel lv = ctx.level();
        BlockPos o = ctx.origin();
        int x0 = o.getX() & ~15, z0 = o.getZ() & ~15;
        double cx = x0 + 8, cz = z0 + 8;
        double rc = Math.sqrt(cx * cx + cz * cz);
        boolean any = false;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

        // 貯水池と浮き岩
        if (rc < MeikaiLayout.RES_OUTER + 30) {
            for (int dx = 0; dx < 16; dx++) {
                for (int dz = 0; dz < 16; dz++) {
                    int x = x0 + dx, z = z0 + dz;
                    double r = Math.sqrt((double) x * x + (double) z * z);
                    // 縁の壁の内側まで満たす（壁の上のほうは y=64 で岩なので、下の探索で何もしない）
                    if (r < MeikaiLayout.RES_OUTER && !MeikaiLake.drainedForWorldgen) {
                        int floor = -1;
                        for (int y = MeikaiLayout.RES_WATER; y > 30; y--) {
                            BlockState st = lv.getBlockState(m.set(x, y, z));
                            if (!st.isAir() && st.getFluidState().isEmpty()) {
                                floor = y;
                                break;
                            }
                        }
                        if (floor < 0) continue;
                        for (int y = floor + 1; y <= MeikaiLayout.RES_WATER; y++) {
                            m.set(x, y, z);
                            if (lv.getBlockState(m).isAir()) {
                                lv.setBlock(m, Blocks.WATER.defaultBlockState(), 2);
                                any = true;
                            }
                        }
                    }
                }
            }
            // 中央の島: 1段の段差には深層岩のハーフブロックを置いて、すぐ登れるように
            if (rc < MeikaiLayout.RES_ISLAND + 40) any |= smoothIsland(lv, m, x0, z0);
            // 湖の底の大岩（深層岩・凝灰岩）。区画の中に収まる大きさで
            RandomSource br = RandomSource.create((long) x0 * 341873128712L ^ (long) z0 * 132897987541L ^ 0x5EEDL);
            int nb = br.nextInt(3);
            for (int i = 0; i < nb; i++) {
                double rad = 1.6 + br.nextDouble() * 1.9;
                int bx = x0 + 4 + br.nextInt(8), bz = z0 + 4 + br.nextInt(8);
                double r = Math.sqrt((double) bx * bx + (double) bz * bz);
                if (r < MeikaiLayout.RES_ISLAND + 6 || r > MeikaiLayout.RES_BASIN - 6) continue;
                int floor = -1;
                for (int y = MeikaiLayout.RES_WATER; y > 30; y--) {
                    BlockState st = lv.getBlockState(m.set(bx, y, bz));
                    if (!st.isAir() && st.getFluidState().isEmpty()) {
                        floor = y;
                        break;
                    }
                }
                if (floor < 0) continue;
                any |= boulder(lv, br, bx + 0.5, floor + rad * 0.45, bz + 0.5, rad, x0, z0);
            }
            // 浮き岩のてっぺんの湧き水（MeikaiLayout.floatingRocks と同じ位置）
            for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3 + 0.4;
                double rr = 150 + (i % 2) * 40;
                int rx = (int) Math.floor(Math.cos(a) * rr), rz = (int) Math.floor(Math.sin(a) * rr);
                if (rx < x0 || rx >= x0 + 16 || rz < z0 || rz >= z0 + 16) continue;
                int top = topSolid(lv, m, rx, rz, 150, 80);
                if (top > 0) {
                    any |= spring(lv, m.set(rx, top, rz));
                }
            }
        }

        // 縁の滝
        double ang = Math.atan2(cz, cx);
        double rh = MeikaiLayout.holeRadius(ang);
        if (Math.abs(rc - rh) < 40) {
            RandomSource rnd = RandomSource.create(((long) x0 * 341873128712L) ^ ((long) z0 * 132897987541L));
            int n = rnd.nextFloat() < 0.4F ? 1 + rnd.nextInt(2) : 0;
            for (int k = 0; k < n; k++) {
                // 縁のすぐ内側（陸の端）を探す
                for (int tries = 0; tries < 24; tries++) {
                    int x = x0 + rnd.nextInt(16), z = z0 + rnd.nextInt(16);
                    double r = Math.sqrt((double) x * x + (double) z * z);
                    double edge = r - MeikaiLayout.holeRadius(Math.atan2(z, x));
                    if (edge < 1.0 || edge > 3.5) continue;
                    int top = topSolid(lv, m, x, z, MeikaiLayout.TOP - 2, 60);
                    if (top > 0) {
                        any |= spring(lv, m.set(x, top, z));
                        break;
                    }
                }
            }
        }
        // 巣穴の床: 喰い散らかした骨
        if (Math.abs(rc - rh) < 60) {
            for (MeikaiLayout.Nest n : MeikaiLayout.nestsNear(cx, cz, 40)) {
                RandomSource rnd = RandomSource.create(n.i() * 7919L + n.j() * 104729L);
                double rr = MeikaiLayout.holeRadius(n.ang()) + MeikaiLayout.NEST_DEPTH + 1;
                double nx = Math.cos(n.ang()) * rr, nz = Math.sin(n.ang()) * rr;
                for (int dx = 0; dx < 16; dx++) {
                    for (int dz = 0; dz < 16; dz++) {
                        int x = x0 + dx, z = z0 + dz;
                        double ex = x + 0.5 - nx, ez = z + 0.5 - nz;
                        double dd = ex * ex + ez * ez;
                        if (dd > 6.5 * 6.5) continue;
                        long hsh = (x * 3129871L) ^ (z * 116129781L) ^ (n.i() * 31L + n.j());
                        double h = ((hsh * 0x5DEECE66DL + 0xBL) >>> 17 & 0xFFFF) / 65536.0;
                        for (int y = (int) Math.floor(n.cy()) + 1; y > n.cy() - 8; y--) {
                            m.set(x, y, z);
                            BlockState st = lv.getBlockState(m);
                            if (st.isAir() || !st.getFluidState().isEmpty()) continue;
                            if (!lv.getBlockState(m.above()).isAir()) break;
                            double k = 1 - Math.sqrt(dd) / 6.5;
                            if (h < 0.15 + 0.5 * k) {
                                lv.setBlock(m, Blocks.BONE_BLOCK.defaultBlockState(), 2);
                                if (h < 0.08 * k) lv.setBlock(m.above(), Blocks.BONE_BLOCK.defaultBlockState(), 2);
                                else if (h > 0.55 && h < 0.57 + 0.05 * k) lv.setBlock(m.above(), Blocks.SKELETON_SKULL.defaultBlockState()
                                        .setValue(net.minecraft.world.level.block.SkullBlock.ROTATION, rnd.nextInt(16)), 2);
                            } else if (h > 0.9) {
                                lv.setBlock(m, Blocks.COARSE_DIRT.defaultBlockState(), 2);
                            }
                            any = true;
                            break;
                        }
                    }
                }
            }
        }
        // 大穴の壁の止まり木（骨で組んだ）
        if (Math.abs(rc - rh) < 40) {
            for (MeikaiLayout.Perch pc : MeikaiLayout.perchesNear(cx, cz, 40)) {
                any |= placePerch(lv, pc, x0, z0);
            }
        }
        return any;
    }

    /** 止まり木の、この区画（x0,z0 からの16×16）に入る部分を置く */
    private static boolean placePerch(WorldGenLevel lv, MeikaiLayout.Perch pc, int x0, int z0) {
        double rr = pc.rootR();
        int rx = (int) Math.floor(Math.cos(pc.ang()) * rr), rz = (int) Math.floor(Math.sin(pc.ang()) * rr);
        // 根もとの区画が隣でないと読めない
        if (Math.abs((rx >> 4) - (x0 >> 4)) > 1 || Math.abs((rz >> 4) - (z0 >> 4)) > 1) return false;
        int top = wallTop(lv, rx, rz);
        if (top < MeikaiLayout.PERCH_MIN_Y + pc.drop()) return false;
        int y = top - pc.drop();
        java.util.Map<BlockPos, BlockState> m = perchBlocks(pc, y);
        boolean any = false;
        for (java.util.Map.Entry<BlockPos, BlockState> e : m.entrySet()) {
            BlockPos p = e.getKey();
            if (p.getX() < x0 || p.getX() > x0 + 15 || p.getZ() < z0 || p.getZ() > z0 + 15) continue;
            BlockState cur = lv.getBlockState(p);
            boolean wall = !cur.isAir() && cur.getFluidState().isEmpty();
            // 縄・柵・頭蓋骨は空いている所だけ。骨の梁は壁にも埋めこむ
            if (wall && !e.getValue().is(Blocks.BONE_BLOCK)) continue;
            lv.setBlock(p, e.getValue(), 2);
            any = true;
        }
        return any;
    }

    /** 壁の上の面（固い地面）の高さ */
    private static int wallTop(WorldGenLevel lv, int x, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = lv.getMaxBuildHeight() - 1; y > lv.getMinBuildHeight(); y--) {
            BlockState s = lv.getBlockState(m.set(x, y, z));
            if (s.isAir() || !s.getFluidState().isEmpty() || s.is(net.minecraft.tags.BlockTags.LEAVES) || s.canBeReplaced()) continue;
            return y;
        }
        return -1;
    }

    /**
     * 止まり木の形: 壁から穴の側へ突き出す骨の梁、下の斜めの支え、先に3×3の骨の台。
     * 壁ぎわには枝（黒樫の柵）を立て、獲物の頭蓋骨を飾る。鳥が止まるのは台の真ん中の上。
     */
    public static java.util.Map<BlockPos, BlockState> perchBlocks(MeikaiLayout.Perch pc, int y) {
        java.util.Map<BlockPos, BlockState> m = new java.util.LinkedHashMap<>();
        double c = Math.cos(pc.ang()), s = Math.sin(pc.ang());
        net.minecraft.core.Direction.Axis ax = Math.abs(c) > Math.abs(s) ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z;
        BlockState bone = Blocks.BONE_BLOCK.defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, ax);
        BlockState boneY = Blocks.BONE_BLOCK.defaultBlockState();
        double rr = pc.rootR();
        int n = pc.len() + 3;
        for (int d = 0; d <= n; d++) {
            double r = rr - d;
            m.put(BlockPos.containing(c * r, y, s * r), bone);
        }
        // 斜めの支え
        for (int d = 0; d < 4; d++) {
            double r = rr - 1 - d;
            m.put(BlockPos.containing(c * r, y - 4 + d, s * r), boneY);
        }
        // 先の台
        BlockPos tip = BlockPos.containing(pc.tipX(), y, pc.tipZ());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                m.put(tip.offset(dx, 0, dz), Math.abs(dx) + Math.abs(dz) == 2 ? boneY : bone);
            }
        }
        m.put(tip.below(), boneY);
        // 枝と頭蓋骨は、壁ぎわの梁の上に（台の上は鳥が降りられるように空けておく）
        int k = pc.i();
        BlockState fence = Blocks.DARK_OAK_FENCE.defaultBlockState();
        BlockPos f1 = BlockPos.containing(c * (rr - 1), y + 1, s * (rr - 1));
        m.put(f1, fence);
        m.put(f1.above(), fence);
        if ((k & 1) == 0) m.put(BlockPos.containing(c * (rr - 2), y + 1, s * (rr - 2)), fence);
        m.put(BlockPos.containing(c * (rr - 3), y + 1, s * (rr - 3)),
                Blocks.SKELETON_SKULL.defaultBlockState().setValue(net.minecraft.world.level.block.SkullBlock.ROTATION, (k * 5) & 15));
        m.put(tip.below(2), Blocks.COBWEB.defaultBlockState());
        return m;
    }

    /** 大岩（つぶれた楕円の塊）。区画 (x0,z0) の中だけ置く。ヒュドラの大波が運んでくる岩にも使う */
    public static boolean boulder(net.minecraft.world.level.LevelAccessor lv, RandomSource rnd, double cx, double cy, double cz, double rad, int x0, int z0) {
        BlockState[] mats = {Blocks.DEEPSLATE.defaultBlockState(), Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Blocks.TUFF.defaultBlockState(),
                Blocks.DEEPSLATE.defaultBlockState(), Blocks.POLISHED_DEEPSLATE.defaultBlockState()};
        BlockState main = mats[rnd.nextInt(3)];
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int R = (int) Math.ceil(rad) + 1;
        boolean any = false;
        double sy = 0.75 + rnd.nextDouble() * 0.3, sx = 0.85 + rnd.nextDouble() * 0.4, sz = 0.85 + rnd.nextDouble() * 0.4;
        for (int dx = -R; dx <= R; dx++) {
            for (int dy = -R; dy <= R; dy++) {
                for (int dz = -R; dz <= R; dz++) {
                    int x = (int) Math.floor(cx) + dx, y = (int) Math.floor(cy) + dy, z = (int) Math.floor(cz) + dz;
                    if (x0 != Integer.MIN_VALUE && (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15)) continue;
                    double ex = (x + 0.5 - cx) / (rad * sx), ey = (y + 0.5 - cy) / (rad * sy), ez = (z + 0.5 - cz) / (rad * sz);
                    double d = ex * ex + ey * ey + ez * ez + (rnd.nextDouble() - 0.5) * 0.25;
                    if (d > 1) continue;
                    lv.setBlock(m.set(x, y, z), rnd.nextFloat() < 0.2F ? mats[rnd.nextInt(mats.length)] : main, 2);
                    any = true;
                }
            }
        }
        return any;
    }

    /** 中央の陸地の見えない明かりの強さ（月明かりくらい） */
    public static final int ISLAND_LIGHT = 8;

    private static final BlockState[] ISLAND_SLABS = {
            Blocks.COBBLED_DEEPSLATE_SLAB.defaultBlockState(), Blocks.COBBLED_DEEPSLATE_SLAB.defaultBlockState(),
            Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState(), Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState()};

    /** 島の (x,z) の地面のいちばん上（水・草は飛ばす）。水なら -1 */
    private static int islandTop(WorldGenLevel lv, BlockPos.MutableBlockPos m, int x, int z) {
        for (int y = MeikaiLayout.RES_WATER + 24; y >= MeikaiLayout.RES_WATER - 2; y--) {
            BlockState st = lv.getBlockState(m.set(x, y, z));
            if (!st.getFluidState().isEmpty()) return -1;
            if (!st.isAir() && !st.canBeReplaced()) return y;
        }
        return -1;
    }

    /** 中央の島の段差をならす: となりが1段高い所の上にハーフブロック */
    private static boolean smoothIsland(WorldGenLevel lv, BlockPos.MutableBlockPos m, int x0, int z0) {
        int[][] top = new int[18][18];
        for (int dx = -1; dx <= 16; dx++) {
            for (int dz = -1; dz <= 16; dz++) {
                int x = x0 + dx, z = z0 + dz;
                double r = Math.sqrt((double) x * x + (double) z * z);
                top[dx + 1][dz + 1] = r < MeikaiLayout.RES_ISLAND + 16 ? islandTop(lv, m, x, z) : -1;
            }
        }
        boolean any = false;
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int t = top[dx + 1][dz + 1];
                if (t < MeikaiLayout.RES_WATER) continue;          // 水ぎわより下・水の中は触らない
                int up = Math.max(Math.max(top[dx][dz + 1], top[dx + 2][dz + 1]), Math.max(top[dx + 1][dz], top[dx + 1][dz + 2]));
                if (up != t + 1) continue;
                int x = x0 + dx, z = z0 + dz;
                BlockState above = lv.getBlockState(m.set(x, t + 1, z));
                if (!above.isAir() && !above.canBeReplaced()) continue;
                if (!above.getFluidState().isEmpty()) continue;
                long h = (x * 73856093L) ^ (z * 19349663L);
                lv.setBlock(m, ISLAND_SLABS[(int) Math.floorMod(h, ISLAND_SLABS.length)], 2);
                any = true;
            }
        }
        // 中央の陸地を明るく: 7マスおきに、地面の少し上へ見えない光（光のブロック）を置く
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = x0 + dx, z = z0 + dz;
                if (Math.floorMod(x, 7) != 3 || Math.floorMod(z, 7) != 3) continue;
                if (Math.sqrt((double) x * x + (double) z * z) > MeikaiLayout.RES_ISLAND + 10) continue;
                int t = top[dx + 1][dz + 1];
                if (t < MeikaiLayout.RES_WATER) continue;
                BlockPos lp = new BlockPos(x, t + 3, z);
                if (!lv.getBlockState(lp).isAir()) continue;
                lv.setBlock(lp, Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, ISLAND_LIGHT), 2);
                any = true;
            }
        }
        return any;
    }

    /** 大岩の材料（ヒュドラの着地で吹き飛ぶのもこれ） */
    public static boolean boulderBlock(BlockState s) {
        return s.is(Blocks.DEEPSLATE) || s.is(Blocks.COBBLED_DEEPSLATE) || s.is(Blocks.TUFF) || s.is(Blocks.POLISHED_DEEPSLATE);
    }

    /**
     * 背の高い大岩（大波が陸に運んでくる。隠れてビームをやり過ごせる）。
     * 地面 (cx, groundY, cz) から高さ height、下ほど太い、ごつごつした柱状の塊。
     */
    public static void boulderTall(net.minecraft.world.level.LevelAccessor lv, RandomSource rnd, double cx, int groundY, double cz, double rad, double height) {
        BlockState[] mats = {Blocks.DEEPSLATE.defaultBlockState(), Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Blocks.TUFF.defaultBlockState(),
                Blocks.DEEPSLATE.defaultBlockState(), Blocks.POLISHED_DEEPSLATE.defaultBlockState()};
        BlockState main = mats[rnd.nextInt(3)];
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int R = (int) Math.ceil(rad * 1.3) + 1;
        double sx = 0.85 + rnd.nextDouble() * 0.35, sz = 0.85 + rnd.nextDouble() * 0.35;
        double lean = (rnd.nextDouble() - 0.5) * 0.25, leanZ = (rnd.nextDouble() - 0.5) * 0.25;
        int y0 = groundY - 2, y1 = groundY + (int) Math.ceil(height);
        for (int y = y0; y <= y1; y++) {
            double h = (y - groundY) / height;                 // 0（根もと）..1（てっぺん）
            double rr = rad * (h < 0 ? 1.05 : Math.sqrt(Math.max(0, 1 - Math.pow(Math.max(0, h), 2.2))) * (1 - 0.25 * h));
            if (rr <= 0.2) continue;
            double ox = lean * (y - groundY), oz = leanZ * (y - groundY);
            for (int dx = -R; dx <= R; dx++) {
                for (int dz = -R; dz <= R; dz++) {
                    int x = (int) Math.floor(cx) + dx, z = (int) Math.floor(cz) + dz;
                    double ex = (x + 0.5 - cx - ox) / (rr * sx), ez = (z + 0.5 - cz - oz) / (rr * sz);
                    if (ex * ex + ez * ez + (rnd.nextDouble() - 0.5) * 0.3 > 1) continue;
                    BlockState old = lv.getBlockState(m.set(x, y, z));
                    if (y < groundY && !old.isAir() && old.getFluidState().isEmpty()) continue;   // 地面は掘らない
                    lv.setBlock(m, rnd.nextFloat() < 0.2F ? mats[rnd.nextInt(mats.length)] : main, 3);
                }
            }
        }
    }

    /** (x,z) の、上から見て最初の地面の高さ（from から下へ、to まで）。なければ -1 */
    private static int topSolid(WorldGenLevel lv, BlockPos.MutableBlockPos m, int x, int z, int from, int to) {
        boolean air = false;
        for (int y = from; y >= to; y--) {
            BlockState s = lv.getBlockState(m.set(x, y, z));
            if (s.isAir()) {
                air = true;
            } else if (air && s.getFluidState().isEmpty()) {
                return y;
            } else {
                air = false;
            }
        }
        return -1;
    }

    /** 地面の一番上のブロックを湧き水に変える（まわりの地面がせき止め、空いている側へあふれる） */
    private static boolean spring(WorldGenLevel lv, BlockPos p) {
        lv.setBlock(p, Blocks.WATER.defaultBlockState(), 2);
        lv.scheduleTick(p, Fluids.WATER, 0);
        return true;
    }
}
