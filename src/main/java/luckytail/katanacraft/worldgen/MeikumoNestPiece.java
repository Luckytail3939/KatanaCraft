package luckytail.katanacraft.worldgen;

import luckytail.katanacraft.entity.arachne.ArachneEntity;
import luckytail.katanacraft.meikai.MeikaiGateFeature;
import luckytail.katanacraft.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * 冥蜘蛛の巣山の中身（手続きで作る）。
 *  - 山: 半径 R・高さ H の、尾根のある岩山（表面は歪んだナイリウム、その下は黒石）
 *  - 洞窟: 山腹の入口から、曲がりくねって下りる蟻の巣のような道。枝分かれ・行き止まりの小部屋・道どうしのつながりがある
 *  - 大広間: 地面の DOME_DEPTH ブロック下の、ドーム状の部屋。奥に冥界の門、真ん中に門番のアラクネ
 * どのチャンクで呼ばれても同じ形になるように、形は種（seed）から決まる式で作る。
 */
public class MeikumoNestPiece extends StructurePiece {
    public static final int R = 54, H = 48;
    public static final int DOME_DEPTH = 28, DOME_RX = 23, DOME_RY = 18;

    private final int cx, gy, cz;
    private final long seed;

    // 洞窟の形（種から作る）
    private record Seg(Vec3 a, Vec3 b, double r) {}

    private record Room(Vec3 c, double r) {}

    private List<Seg> segs;
    private List<Room> rooms;

    public MeikumoNestPiece(int cx, int gy, int cz, long seed) {
        super(ModStructures.MEIKUMO_NEST_PIECE.get(), 0, box(cx, gy, cz));
        this.cx = cx;
        this.gy = gy;
        this.cz = cz;
        this.seed = seed;
    }

    public MeikumoNestPiece(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super(ModStructures.MEIKUMO_NEST_PIECE.get(), tag);
        this.cx = tag.getInt("CX");
        this.gy = tag.getInt("GY");
        this.cz = tag.getInt("CZ");
        this.seed = tag.getLong("Seed");
    }

    private static BoundingBox box(int cx, int gy, int cz) {
        return new BoundingBox(cx - R - 4, gy - DOME_DEPTH - 6, cz - R - 4, cx + R + 4, gy + H + 8, cz + R + 4);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
        tag.putInt("CX", cx);
        tag.putInt("GY", gy);
        tag.putInt("CZ", cz);
        tag.putLong("Seed", seed);
    }

    // ------------------------------------------------------------------ 形

    /** 山の高さ（地面からの高さ。山の外は負） */
    private double mountain(double dx, double dz) {
        double r = Math.sqrt(dx * dx + dz * dz);
        if (r >= R) return -1;
        double t = 1 - r / R;
        double ang = Math.atan2(dz, dx);
        double ridge = Math.sin(ang * 5 + seed % 7) * 0.5 + Math.sin(ang * 3 - seed % 5) * 0.5;
        double h = H * Math.pow(t, 1.35) * (0.85 + 0.15 * ridge);
        h += 3 * Math.sin(dx * 0.21 + seed % 11) * Math.cos(dz * 0.17) * t;
        // 頂上は少し尖らせる
        h += 6 * Math.pow(Math.max(0, t - 0.75) / 0.25, 2);
        return h;
    }

    private Vec3 domeCenter() {
        return new Vec3(0, -DOME_DEPTH, 0);
    }

    private void buildCaves() {
        if (segs != null) return;
        segs = new ArrayList<>();
        rooms = new ArrayList<>();
        RandomSource r = RandomSource.create(seed);
        List<List<Vec3>> paths = new ArrayList<>();
        int entrances = 3;
        double a0 = r.nextDouble() * Math.PI * 2;
        for (int i = 0; i < entrances; i++) {
            double a = a0 + i * Math.PI * 2 / entrances + (r.nextDouble() - 0.5) * 0.8;
            double re = R * (0.62 + r.nextDouble() * 0.12);
            Vec3 e = new Vec3(Math.cos(a) * re, mountain(Math.cos(a) * re, Math.sin(a) * re) - 1.5, Math.sin(a) * re);
            double b = a + (r.nextDouble() - 0.5) * 1.6;
            Vec3 w = new Vec3(Math.cos(b) * DOME_RX * 0.9, -DOME_DEPTH + 2.5, Math.sin(b) * DOME_RX * 0.9);
            // 曲がりくねって下りる
            List<Vec3> pts = new ArrayList<>();
            pts.add(e);
            int n = 7 + r.nextInt(3);
            for (int k = 1; k < n; k++) {
                double u = k / (double) n;
                Vec3 base = e.lerp(w, u);
                double side = (r.nextDouble() - 0.5) * 22 * Math.sin(u * Math.PI);
                Vec3 perp = new Vec3(-(w.z - e.z), 0, w.x - e.x).normalize();
                Vec3 p = base.add(perp.scale(side)).add(0, (r.nextDouble() - 0.5) * 8, 0);
                // ドームの中には入らない
                double dd = Math.sqrt(p.x * p.x + p.z * p.z);
                if (dd < DOME_RX + 4 && p.y < -DOME_DEPTH + DOME_RY + 3) p = new Vec3(p.x / dd * (DOME_RX + 5), p.y, p.z / dd * (DOME_RX + 5));
                pts.add(p);
            }
            pts.add(w);
            paths.add(pts);
            for (int k = 0; k + 1 < pts.size(); k++) segs.add(new Seg(pts.get(k), pts.get(k + 1), 2.4 + r.nextDouble() * 0.9));
            // 入口を広く
            rooms.add(new Room(e, 3.5));
            // 枝分かれと、行き止まりの小部屋
            for (int k = 1; k + 1 < pts.size(); k++) {
                if (r.nextFloat() < 0.45F) {
                    Vec3 p = pts.get(k);
                    int len = 1 + r.nextInt(3);
                    for (int j = 0; j < len; j++) {
                        double ang = r.nextDouble() * Math.PI * 2;
                        Vec3 q = p.add(Math.cos(ang) * (7 + r.nextDouble() * 6), (r.nextDouble() - 0.6) * 6, Math.sin(ang) * (7 + r.nextDouble() * 6));
                        double qd = Math.sqrt(q.x * q.x + q.z * q.z);
                        if (qd > R * 0.85) break;
                        segs.add(new Seg(p, q, 2.0 + r.nextDouble() * 0.8));
                        p = q;
                    }
                    rooms.add(new Room(p, 3.5 + r.nextDouble() * 3));
                }
            }
        }
        // 道どうしをつなぐ（入り組ませる）
        for (int i = 0; i < paths.size(); i++) {
            List<Vec3> a = paths.get(i), b = paths.get((i + 1) % paths.size());
            int ka = 2 + r.nextInt(Math.max(1, a.size() - 4)), kb = 2 + r.nextInt(Math.max(1, b.size() - 4));
            segs.add(new Seg(a.get(ka), b.get(kb), 2.2));
        }
    }

    /** 掘る所か（洞窟・小部屋・大広間） */
    private boolean carved(double x, double y, double z, double grow) {
        double dx = x, dz = z, dy = y + DOME_DEPTH;
        if (dy >= -grow && (dx * dx + dz * dz) / ((DOME_RX + grow) * (DOME_RX + grow)) + (dy * dy) / ((DOME_RY + grow) * (DOME_RY + grow)) < 1) return true;
        Vec3 p = new Vec3(x, y, z);
        for (Room rm : rooms) {
            if (p.distanceToSqr(rm.c) < (rm.r + grow) * (rm.r + grow)) return true;
        }
        for (Seg s : segs) {
            double wob = 0.5 * Math.sin(x * 0.4 + z * 0.3 + y * 0.5);
            if (segDist(p, s.a, s.b) < s.r + wob + grow) return true;
        }
        return false;
    }

    private static double segDist(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double l = ab.lengthSqr();
        double t = l < 1e-6 ? 0 : Mth.clamp(p.subtract(a).dot(ab) / l, 0, 1);
        return p.distanceTo(a.add(ab.scale(t)));
    }

    private static long hash(int x, int y, int z) {
        long h = x * 3129871L ^ z * 116129781L ^ y;
        h = h * h * 42317861L + h * 11L;
        return h >>> 16;
    }

    // ------------------------------------------------------------------ 置く

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        buildCaves();
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        BlockState nylium = Blocks.WARPED_NYLIUM.defaultBlockState();
        BlockState blackstone = Blocks.BLACKSTONE.defaultBlockState();
        BlockState deep = Blocks.DEEPSLATE.defaultBlockState();
        BlockState tuff = Blocks.TUFF.defaultBlockState();
        int yMin = Math.max(chunkBox.minY(), boundingBox.minY()), yMax = Math.min(chunkBox.maxY(), boundingBox.maxY());
        for (int x = chunkBox.minX(); x <= chunkBox.maxX(); x++) {
            for (int z = chunkBox.minZ(); z <= chunkBox.maxZ(); z++) {
                double dx = x - cx, dz = z - cz;
                if (dx * dx + dz * dz > (R + 3) * (R + 3)) continue;
                int terrain = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
                double m = mountain(dx, dz);
                int top = m > 0 ? gy + (int) Math.round(m) : Integer.MIN_VALUE;
                for (int y = yMin; y <= yMax; y++) {
                    double dy = y - gy;
                    q.set(x, y, z);
                    boolean cut = carved(dx, dy, dz, 0);
                    if (cut) {
                        if (y > level.getMinBuildHeight() + 2) {
                            level.setBlock(q, decor(level, q, dx, dy, dz, x, y, z), 2);
                        }
                        continue;
                    }
                    if (y > terrain && y <= top) {
                        // 山を盛る
                        int depth = top - y;
                        BlockState s = depth == 0 ? nylium : depth < 3 ? blackstone : (hash(x, y, z) % 5 == 0 ? tuff : (y % 7 < 3 ? blackstone : deep));
                        if (depth > 3 && hash(x, y, z) % 97 == 0) s = Blocks.CRYING_OBSIDIAN.defaultBlockState();
                        level.setBlock(q, s, 2);
                    } else if (y <= terrain && carved(dx, dy, dz, 1.5)) {
                        // 洞窟の壁: 水や溶岩が流れ込まないよう岩で固める・大広間の殻は黒石
                        BlockState cur = level.getBlockState(q);
                        if (!cur.getFluidState().isEmpty() || cur.isAir()) level.setBlock(q, blackstone, 2);
                        else if (dy < -DOME_DEPTH + DOME_RY + 3 && dx * dx + dz * dz < (DOME_RX + 3) * (DOME_RX + 3)) level.setBlock(q, Blocks.POLISHED_BLACKSTONE.defaultBlockState(), 2);
                    }
                }
            }
        }
        // 大広間の床・門・門番
        int fy = gy - DOME_DEPTH;
        for (int x = chunkBox.minX(); x <= chunkBox.maxX(); x++) {
            for (int z = chunkBox.minZ(); z <= chunkBox.maxZ(); z++) {
                double dx = x - cx, dz = z - cz;
                double rr = Math.sqrt(dx * dx + dz * dz);
                if (rr > DOME_RX + 0.5) continue;
                q.set(x, fy - 1, z);
                if (!chunkBox.isInside(q)) continue;
                boolean ring = Math.abs(rr - 8) < 0.6 || Math.abs(rr - 16) < 0.6;
                boolean spoke = Math.abs(((Math.atan2(dz, dx) + Math.PI) % (Math.PI / 4)) - Math.PI / 8) * rr < 0.6;
                level.setBlock(q, ring || spoke ? Blocks.CRYING_OBSIDIAN.defaultBlockState()
                        : (hash(x, 0, z) % 6 == 0 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS : Blocks.POLISHED_BLACKSTONE_BRICKS).defaultBlockState(), 2);
            }
        }
        BlockPos gate = new BlockPos(cx, fy, cz - 14);
        RandomSource gr = RandomSource.create(seed ^ 0x51L);
        MeikaiGateFeature.buildGate((p, s) -> {
            if (chunkBox.isInside(p)) level.setBlock(p, s, 2);
        }, gate, gr, false);
        // 大広間の柱の灯籠
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4 + Math.PI / 8;
            BlockPos lp = new BlockPos(cx + (int) Math.round(Math.cos(a) * (DOME_RX - 2)), fy, cz + (int) Math.round(Math.sin(a) * (DOME_RX - 2)));
            if (chunkBox.isInside(lp)) level.setBlock(lp, Blocks.SOUL_LANTERN.defaultBlockState(), 2);
        }
        BlockPos center = new BlockPos(cx, fy, cz);
        if (chunkBox.isInside(center) && level instanceof net.minecraft.server.level.WorldGenRegion wg) {
            ArachneEntity a = ModEntities.ARACHNE.get().create(wg.getLevel());
            if (a != null) {
                a.moveTo(cx + 0.5, fy, cz + 4.5, 180F, 0F);
                a.setGate(gate, Direction.Axis.X);
                a.setArena(center);
                a.setPersistenceRequired();
                a.finalizeSpawn(level, level.getCurrentDifficultyAt(center), MobSpawnType.STRUCTURE, null, null);
                level.addFreshEntityWithPassengers(a);
            }
        }
    }

    /** 掘った所の飾り（床に蜘蛛の巣・魂の灯籠） */
    private BlockState decor(WorldGenLevel level, BlockPos q, double dx, double dy, double dz, int x, int y, int z) {
        boolean inDome = dy >= -DOME_DEPTH - 1 && dx * dx + dz * dz < DOME_RX * DOME_RX && dy < -DOME_DEPTH + DOME_RY;
        if (inDome) return Blocks.AIR.defaultBlockState();
        if (!carved(dx, dy - 1, dz, 0)) {
            // 床
            long h = hash(x, y, z) % 1000;
            if (h < 10) return Blocks.COBWEB.defaultBlockState();
            if (h < 13) return Blocks.SOUL_LANTERN.defaultBlockState();
        } else if (!carved(dx, dy + 1, dz, 0)) {
            // 天井
            long h = hash(x, y, z) % 1000;
            if (h < 14) return Blocks.COBWEB.defaultBlockState();
            if (h < 17) return Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
        }
        return Blocks.CAVE_AIR.defaultBlockState();
    }
}
