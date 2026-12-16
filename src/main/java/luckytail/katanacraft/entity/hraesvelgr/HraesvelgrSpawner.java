package luckytail.katanacraft.entity.hraesvelgr;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.meikai.MeikaiLayout;
import luckytail.katanacraft.meikai.MeikaiTravel;
import luckytail.katanacraft.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.List;

/**
 * フレースヴェルグを湧かせる。
 * <ul>
 *   <li>大穴の縁（崖）の近く: 空を飛ぶ群れ（まわりに14羽まで）。3割ほどは毒が尽きていて、中心の湖へ向かう。巣穴や止まり木で休んでいる姿で湧くものもいる。</li>
 *   <li>中心の湖の近く: 岸で水を飲んでいる鳥と、湖へ飛んでくる鳥（まわりに7羽まで）。</li>
 * </ul>
 * 近くのプレイヤーから 48〜110 ブロック離れた、読み込まれている場所に湧く（128 ブロックより遠くへ行くと消える）。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class HraesvelgrSpawner {
    private HraesvelgrSpawner() {}

    private static final int MAX_RIM = 14, MAX_LAKE = 7;

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p) || p.tickCount % 20 != 7) return;
        if (p.level().dimension() != MeikaiTravel.MEIKAI || p.isSpectator()) return;
        ServerLevel lv = p.serverLevel();
        RandomSource rnd = p.getRandom();
        double x = p.getX(), z = p.getZ();
        double r = Math.sqrt(x * x + z * z);
        double ang = Math.atan2(z, x);
        double rh = MeikaiLayout.holeRadius(ang);
        int near = lv.getEntitiesOfClass(HraesvelgrEntity.class, new AABB(p.blockPosition()).inflate(128, 200, 128)).size();
        if (r < 520) {
            if (near < MAX_LAKE) spawnLake(lv, p, rnd);
        } else if (Math.abs(r - rh) < 520 && near < MAX_RIM) {
            if (rnd.nextFloat() < 0.7F) spawnAir(lv, p, rnd, rh);
            else spawnNest(lv, p, rnd);
        }
    }

    private static HraesvelgrEntity make(ServerLevel lv, double x, double y, double z, RandomSource rnd) {
        HraesvelgrEntity b = ModEntities.HRAESVELGR.get().create(lv);
        if (b == null) return null;
        b.moveTo(x, y, z, rnd.nextFloat() * 360F, 0F);
        b.finalizeSpawn(lv, lv.getCurrentDifficultyAt(BlockPos.containing(x, y, z)), MobSpawnType.NATURAL, null, null);
        return b;
    }

    /** 空いている空中か（鳥の大きさ分） */
    private static boolean airy(ServerLevel lv, BlockPos c) {
        if (!lv.isLoaded(c) || !lv.isPositionEntityTicking(c)) return false;
        for (int dx = -3; dx <= 3; dx += 3)
            for (int dy = -1; dy <= 3; dy += 2)
                for (int dz = -3; dz <= 3; dz += 3)
                    if (!lv.getBlockState(c.offset(dx, dy, dz)).isAir()) return false;
        return true;
    }

    /** 崖の近くの空。なるべく大穴の上（縁から穴の側）に */
    private static void spawnAir(ServerLevel lv, ServerPlayer p, RandomSource rnd, double rh) {
        for (int tr = 0; tr < 6; tr++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            double d = 48 + rnd.nextDouble() * 62;
            double x = p.getX() + Math.cos(a) * d, z = p.getZ() + Math.sin(a) * d;
            double rr = Math.sqrt(x * x + z * z);
            double ar = Math.atan2(z, x);
            double hole = MeikaiLayout.holeRadius(ar);
            // 陸の上なら、穴の上へ寄せる（プレイヤーから遠すぎない範囲で）
            if (rr > hole - 8 && rnd.nextFloat() < 0.75F) {
                double want = hole - 10 - rnd.nextDouble() * 50;
                double nx = Math.cos(ar) * want, nz = Math.sin(ar) * want;
                double dd = Math.sqrt((nx - p.getX()) * (nx - p.getX()) + (nz - p.getZ()) * (nz - p.getZ()));
                if (dd > 40 && dd < 112) {
                    x = nx;
                    z = nz;
                }
            }
            double y = Mth.clamp(p.getY() + 10 + rnd.nextDouble() * 50, 80, 300);
            BlockPos c = BlockPos.containing(x, y, z);
            if (!airy(lv, c)) continue;
            HraesvelgrEntity b = make(lv, x, y, z, rnd);
            if (b == null) return;
            b.spawnFlying(rnd.nextFloat() < 0.3F);
            lv.addFreshEntity(b);
            return;
        }
    }

    private static void spawnNest(ServerLevel lv, ServerPlayer p, RandomSource rnd) {
        // 半分は止まり木で休んでいる鳥
        if (rnd.nextBoolean()) {
            List<MeikaiLayout.Perch> ps = MeikaiLayout.perchesNear(p.getX(), p.getZ(), 115);
            if (!ps.isEmpty()) {
                MeikaiLayout.Perch pc = ps.get(rnd.nextInt(ps.size()));
                Vec3 sp = HraesvelgrEntity.perchSpot(lv, pc);
                if (sp != null && sp.distanceToSqr(p.position()) > 32 * 32 && sp.distanceToSqr(p.position()) < 120 * 120
                        && lv.getEntitiesOfClass(HraesvelgrEntity.class, new AABB(BlockPos.containing(sp)).inflate(4)).isEmpty()) {
                    HraesvelgrEntity b = make(lv, sp.x, sp.y, sp.z, rnd);
                    if (b == null) return;
                    b.spawnPerched(sp);
                    lv.addFreshEntity(b);
                    return;
                }
            }
        }
        List<MeikaiLayout.Nest> nests = MeikaiLayout.nestsNear(p.getX(), p.getZ(), 110);
        if (nests.isEmpty()) return;
        for (int tr = 0; tr < 4; tr++) {
            MeikaiLayout.Nest n = nests.get(rnd.nextInt(nests.size()));
            double dx = n.cx() - p.getX(), dy = n.cy() - p.getY(), dz = n.cz() - p.getZ();
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 < 32 * 32 || d2 > 120 * 120) continue;
            if (!lv.isLoaded(BlockPos.containing(n.cx(), n.cy(), n.cz()))) continue;
            BlockPos floor = nestFloor(lv, n);
            if (floor == null) continue;
            if (!lv.getEntitiesOfClass(HraesvelgrEntity.class, new AABB(floor).inflate(10)).isEmpty()) continue;
            HraesvelgrEntity b = make(lv, floor.getX() + 0.5, floor.getY() + 0.1, floor.getZ() + 0.5, rnd);
            if (b == null) return;
            b.setHome(n, floor);
            lv.addFreshEntity(b);
            return;
        }
    }

    /** 湖: 岸で飲んでいる鳥か、外から飛んでくる鳥 */
    private static void spawnLake(ServerLevel lv, ServerPlayer p, RandomSource rnd) {
        if (rnd.nextFloat() < 0.5F) {
            for (int tr = 0; tr < 3; tr++) {
                double a = rnd.nextDouble() * Math.PI * 2 - Math.PI;
                Vec3 s = HraesvelgrEntity.shoreAt(lv, a);
                if (s == null) s = HraesvelgrEntity.islandSpot(lv, a);
                if (s == null) continue;
                if (s.distanceToSqr(p.position()) < 24 * 24) continue;
                if (!lv.getEntitiesOfClass(HraesvelgrEntity.class, new AABB(BlockPos.containing(s)).inflate(5)).isEmpty()) continue;
                HraesvelgrEntity b = make(lv, s.x, s.y, s.z, rnd);
                if (b == null) return;
                b.spawnDrinking(s, (float) (a * Mth.RAD_TO_DEG) - 90F);
                lv.addFreshEntity(b);
                return;
            }
        } else {
            double a = rnd.nextDouble() * Math.PI * 2;
            double d = 70 + rnd.nextDouble() * 40;
            double x = p.getX() + Math.cos(a) * d, z = p.getZ() + Math.sin(a) * d;
            double y = 150 + rnd.nextDouble() * 40;
            BlockPos c = BlockPos.containing(x, y, z);
            if (!airy(lv, c)) return;
            HraesvelgrEntity b = make(lv, x, y, z, rnd);
            if (b == null) return;
            b.spawnFlying(true);
            lv.addFreshEntity(b);
        }
    }

    /** 巣穴の床（中心の少し奥の、上に3ブロック空いた地面の上） */
    @Nullable
    public static BlockPos nestFloor(ServerLevel lv, MeikaiLayout.Nest n) {
        double rr = MeikaiLayout.holeRadius(n.ang()) + MeikaiLayout.NEST_DEPTH + 2;
        int bx = (int) Math.floor(Math.cos(n.ang()) * rr), bz = (int) Math.floor(Math.sin(n.ang()) * rr);
        for (int y = (int) Math.floor(n.cy()) + 2; y > n.cy() - 9; y--) {
            BlockPos q = new BlockPos(bx, y, bz);
            BlockState below = lv.getBlockState(q.below());
            if (lv.isEmptyBlock(q) && lv.isEmptyBlock(q.above()) && lv.isEmptyBlock(q.above(2)) && below.isSolid()) return q;
        }
        return null;
    }
}
