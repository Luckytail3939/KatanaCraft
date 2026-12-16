package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CJorogumoPacket;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 奥義「紫電・絡新婦」（サーバー側。冥糸を元に打った紫電の系譜の技）。
 *  演出: 低く構える → 刀で円を描く → 天へ掲げて門を開く → 地面へ突き立てる（糸が降りる）→ 巣が広がる
 *  刀を掲げると空に紫の門が開き、門から垂れた魂の糸が地面に蜘蛛の魔法陣を刻んで、巣を張り巡らせる。
 *  巣は設置型の罠: 敵が魔法陣か糸に触れると爆ぜ、巣の糸を伝って隣の魔法陣へ次々に連鎖する。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class JorogumoManager {
    private JorogumoManager() {}

    /** 演出の区切り: 円を描く・掲げる・突き立てる */
    public static final int SWEEP = 8, RAISE = 17, STAB = 27;
    /** 門が開く → 糸が降りる → 巣が張られて罠になるまで（この間は動けない） */
    public static final int ARM = 44;
    /** 巣が残る時間（30秒） */
    public static final int LIFE = 600;
    /** 連鎖して隣の魔法陣が爆ぜるまでの間 */
    public static final int CHAIN_DELAY = 3;
    public static final int PORTALS = 4;
    /** 内・中・外の三重の輪の魔法陣の数と半径 */
    public static final int INNER = 6, MID = 10, OUTER = 14;
    public static final double INNER_R = 7.5, MID_R = 14.5, OUTER_R = 22.0;
    public static final double BLAST_R = 5.5;
    /** 爆ぜた後の追い爆発（多段）: 回数・間隔・威力の割合 */
    public static final int AFTERSHOCKS = 2, AFTER_GAP = 4;
    private static final float[] AFTER_MULT = {0.65F, 0.5F};
    /** 魔法陣に触れる距離・糸に触れる距離 */
    private static final double NODE_TOUCH = 1.9, EDGE_TOUCH = 0.8;

    private static final DustParticleOptions VIOLET = new DustParticleOptions(new Vector3f(0.75F, 0.3F, 1F), 1.4F);
    private static final DustParticleOptions THREAD = new DustParticleOptions(new Vector3f(0.92F, 0.85F, 1F), 0.8F);

    /** 冥糸・絡新婦（本家）: 触れた敵に死の刃の傷を与える間（同じ敵に） */
    private static final int MEISHI_TOUCH_COOLDOWN = 20;
    /** 本家: 魔法陣（とそこへ垂れる糸）・巣の糸は、この回数ぶつかられると消える */
    public static final int MEISHI_DURABILITY = 3;
    /** 門から垂れる糸に触れる距離 */
    private static final double HANG_TOUCH = 0.7;

    static final class Web {
        final int level;
        /** 本家（冥糸）: 爆ぜない。触れた敵にダメージと死の刃の傷。時間いっぱい残る */
        boolean meishi;
        final Map<Integer, Integer> touched = new java.util.HashMap<>();
        /** 魔法陣ごとの、糸を垂らしている門 */
        final int[] nodePortal;
        /** 本家: ぶつかられた回数（魔法陣・巣の糸） */
        final int[] nodeHits, edgeHits;
        final boolean[] edgeAlive;
        final Vec3[] nodes;
        final int[][] edges;
        final Vec3[] portals;
        final boolean[] alive;
        final int[] blowAt;
        /** 追い爆発の予定 {tick, x, y, z, 威力, 半径} */
        final List<double[]> after = new ArrayList<>();
        int ticks;
        Web(int level, Vec3[] nodes, int[][] edges, Vec3[] portals) {
            this.level = level;
            this.nodes = nodes;
            this.edges = edges;
            this.portals = portals;
            this.alive = new boolean[nodes.length];
            this.blowAt = new int[nodes.length];
            this.nodePortal = new int[nodes.length];
            for (int i = 0; i < nodes.length; i++) {
                int best = 0;
                for (int k = 1; k < portals.length; k++) {
                    if (horiz(portals[k], nodes[i]) < horiz(portals[best], nodes[i])) best = k;
                }
                nodePortal[i] = best;
            }
            this.nodeHits = new int[nodes.length];
            this.edgeHits = new int[edges.length];
            this.edgeAlive = new boolean[edges.length];
            java.util.Arrays.fill(edgeAlive, true);
            java.util.Arrays.fill(alive, true);
            java.util.Arrays.fill(blowAt, -1);
        }
        private static double horiz(Vec3 a, Vec3 b) {
            double dx = a.x - b.x, dz = a.z - b.z;
            return dx * dx + dz * dz;
        }

        /** 門から魔法陣 i へ垂れる糸の、上と下 */
        Vec3 hangTop(int i) {
            return portals[nodePortal[i]];
        }

        boolean anyAlive() {
            for (boolean b : alive) if (b) return true;
            return false;
        }
    }

    private static final Map<UUID, Web> WEBS = new ConcurrentHashMap<>();

    public static boolean canStart(ServerPlayer p) {
        return canStart(p, KatanaTechnique.JOROGUMO);
    }

    public static boolean canStart(ServerPlayer p, KatanaTechnique tech) {
        ItemStack st = p.getMainHandItem();
        CombatState s = CombatManager.get(p);
        return p.isAlive() && !p.isSpectator() && !UltimateManager.isBusy(p)
                && !JinraiManager.isActive(p) && !ChikuraiManager.isActive(p) && !RaikyoManager.isActive(p)
                && !MeishiTechs.busy(p)
                && st.getItem() instanceof KatanaItem && KatanaSoul.isActive(st, tech)
                && KatanaSoul.stars(st) >= tech.starCost
                && s.ultGauge >= CombatManager.ULT_GAUGE_MAX
                && !p.hasEffect(ModEffects.GUARD_BREAK.get());
    }

    public static void tryStart(ServerPlayer p) {
        start(p, KatanaTechnique.JOROGUMO);
    }

    /** 冥糸・絡新婦（本家） */
    public static void tryStartMeishi(ServerPlayer p) {
        start(p, KatanaTechnique.JOROGUMO_MEISHI);
    }

    private static void start(ServerPlayer p, KatanaTechnique tech) {
        if (!canStart(p, tech)) return;
        boolean meishi = tech == KatanaTechnique.JOROGUMO_MEISHI;
        ItemStack st = p.getMainHandItem();
        KatanaSoul.setStars(st, KatanaSoul.stars(st) - tech.starCost);
        luckytail.katanacraft.enchant.KatanaEnchants.refundStars(p, st, tech.starCost);
        CombatState s = CombatManager.get(p);
        s.ultGauge = 0F;
        s.dirty = true;
        Web old = WEBS.remove(p.getUUID());
        if (old != null) send(p, S2CJorogumoPacket.end(p.getId()));
        Web w = build(p, KatanaSoul.level(st));
        w.meishi = meishi;
        WEBS.put(p.getUUID(), w);
        send(p, S2CJorogumoPacket.create(p.getId(), w.nodes, w.edges, w.portals, meishi));
        ServerLevel sl = p.serverLevel();
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.2F, 0.5F);
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SPIDER_AMBIENT, SoundSource.PLAYERS, 1.4F, 0.6F);
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.4F, 0.5F);
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
    }

    /** 巣の形を決める: 内と外の二重の輪、輪どうしを放射状の糸でつなぐ */
    private static Web build(ServerPlayer p, int level) {
        ServerLevel sl = p.serverLevel();
        var rnd = p.getRandom();
        double base = rnd.nextDouble() * Math.PI * 2;
        List<Vec3> nodes = new ArrayList<>();
        int[] counts = {INNER, MID, OUTER};
        double[] radii = {INNER_R, MID_R, OUTER_R};
        int[] start = new int[3];
        for (int ring = 0; ring < 3; ring++) {
            start[ring] = nodes.size();
            for (int i = 0; i < counts[ring]; i++) {
                double a = base + (i + 0.5 * ring) * Math.PI * 2 / counts[ring] + (rnd.nextDouble() - 0.5) * 0.25;
                double r = radii[ring] + (rnd.nextDouble() - 0.5) * (1.2 + ring * 0.8);
                nodes.add(ground(sl, p, p.getX() + Math.cos(a) * r, p.getZ() + Math.sin(a) * r));
            }
        }
        List<int[]> edges = new ArrayList<>();
        // それぞれの輪を一周つなぐ
        for (int ring = 0; ring < 3; ring++)
            for (int i = 0; i < counts[ring]; i++) edges.add(new int[] {start[ring] + i, start[ring] + (i + 1) % counts[ring]});
        // 外の輪の魔法陣を、ひとつ内側の輪のいちばん近い魔法陣へ（放射の糸）
        for (int ring = 1; ring < 3; ring++) {
            for (int i = 0; i < counts[ring]; i++) {
                Vec3 o = nodes.get(start[ring] + i);
                int best = start[ring - 1];
                for (int k = 0; k < counts[ring - 1]; k++) {
                    int c = start[ring - 1] + k;
                    if (nodes.get(c).distanceToSqr(o) < nodes.get(best).distanceToSqr(o)) best = c;
                }
                edges.add(new int[] {best, start[ring] + i});
            }
        }
        Vec3[] portals = new Vec3[PORTALS];
        for (int i = 0; i < PORTALS; i++) {
            double a = base + Math.PI / 4 + i * Math.PI * 2 / PORTALS;
            portals[i] = new Vec3(p.getX() + Math.cos(a) * 13.0, p.getY() + 13.0 + (i % 2) * 1.8, p.getZ() + Math.sin(a) * 13.0);
        }
        return new Web(level, nodes.toArray(new Vec3[0]), edges.toArray(new int[0][]), portals);
    }

    /** x,z の地面の高さ（上下に少し探す） */
    private static Vec3 ground(ServerLevel sl, ServerPlayer p, double x, double z) {
        int by = Mth.floor(p.getY());
        for (int y = by + 4; y >= by - 8; y--) {
            BlockPos bp = BlockPos.containing(x, y, z);
            if (sl.getBlockState(bp).isFaceSturdy(sl, bp, Direction.UP) && !sl.getBlockState(bp.above()).isSolid()) {
                return new Vec3(x, y + 1, z);
            }
        }
        return new Vec3(x, p.getY(), z);
    }

    // ------------------------------------------------------------------ 毎tick

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Web w = WEBS.get(p.getUUID());
        if (w == null) return;
        w.ticks++;
        if (!p.isAlive() || w.ticks > LIFE || (!w.meishi && !w.anyAlive() && noPending(w))) {
            end(p);
            return;
        }
        ServerLevel sl = p.serverLevel();
        // 連鎖
        for (int i = 0; i < w.nodes.length; i++) {
            if (w.alive[i] && w.blowAt[i] >= 0 && w.ticks >= w.blowAt[i]) blow(p, w, i);
        }
        // 追い爆発（多段）
        for (java.util.Iterator<double[]> it = w.after.iterator(); it.hasNext(); ) {
            double[] f = it.next();
            if (w.ticks < f[0]) continue;
            it.remove();
            burst(p, new Vec3(f[1], f[2], f[3]), (float) f[4], f[5], false);
        }
        if (w.ticks < ARM) {
            // 構えている間は動かない
            p.setDeltaMovement(0, Math.min(0, p.getDeltaMovement().y), 0);
            p.hurtMarked = true;
            cast(p, w, sl);
            if (w.meishi && w.ticks == STAB) sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.PLAYERS, 0.6F, 0.6F);
            if (w.ticks > STAB && w.ticks % 3 == 0)
                sl.playSound(null, p.getX(), p.getY() + 4, p.getZ(), SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 0.8F, 0.6F + w.ticks * 0.015F);
            if (w.ticks == ARM - 1) {
                sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.2F, 0.6F);
                sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SPIDER_STEP, SoundSource.PLAYERS, 1.2F, 0.5F);
            }
            return;
        }
        if (w.meishi) {
            touchMeishi(p, w, sl);
            return;
        }
        // 魔法陣に触れた
        for (int i = 0; i < w.nodes.length; i++) {
            if (!w.alive[i] || w.blowAt[i] >= 0) continue;
            Vec3 n = w.nodes[i];
            AABB box = new AABB(n.x - NODE_TOUCH, n.y - 0.5, n.z - NODE_TOUCH, n.x + NODE_TOUCH, n.y + 2.0, n.z + NODE_TOUCH);
            if (!sl.getEntitiesOfClass(LivingEntity.class, box, e -> isFoe(p, e)).isEmpty()) blow(p, w, i);
        }
        // 糸に触れた: 近い方の魔法陣が爆ぜる
        for (int[] e : w.edges) {
            int a = e[0], b = e[1];
            if (!w.alive[a] || !w.alive[b]) continue;
            Vec3 pa = w.nodes[a].add(0, 0.3, 0), pb = w.nodes[b].add(0, 0.3, 0);
            AABB box = new AABB(pa, pb).inflate(EDGE_TOUCH, 1.0, EDGE_TOUCH);
            for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, box, x -> isFoe(p, x))) {
                Vec3 q = le.position().add(0, Math.min(0.6, le.getBbHeight() * 0.5), 0);
                if (segDist(q, pa, pb) > EDGE_TOUCH + le.getBbWidth() * 0.5) continue;
                blow(p, w, q.distanceToSqr(pa) < q.distanceToSqr(pb) ? a : b);
                break;
            }
        }
        // 門から垂れる糸に触れた: その糸の魔法陣が爆ぜる
        for (int i = 0; i < w.nodes.length; i++) {
            if (!w.alive[i] || w.blowAt[i] >= 0) continue;
            if (touchesHang(p, w, sl, i) != null) blow(p, w, i);
        }
        // 罠の気配
        if (w.ticks % 10 == 0) {
            for (int i = 0; i < w.nodes.length; i++) {
                if (!w.alive[i]) continue;
                Vec3 n = w.nodes[i];
                sl.sendParticles(VIOLET, n.x, n.y + 0.1, n.z, 1, 0.5, 0.02, 0.5, 0);
            }
        }
    }

    /** 門から魔法陣 i へ垂れる糸に触れている敵（いなければ null） */
    @javax.annotation.Nullable
    private static LivingEntity touchesHang(ServerPlayer p, Web w, ServerLevel sl, int i) {
        Vec3 top = w.hangTop(i), bot = w.nodes[i].add(0, 0.08, 0);
        AABB box = new AABB(top, bot).inflate(HANG_TOUCH + 1.0, 0.5, HANG_TOUCH + 1.0);
        for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, box, x -> isFoe(p, x))) {
            // 体の上下どこかが糸に触れていれば
            double best = Double.MAX_VALUE;
            for (int k = 0; k <= 2; k++) {
                Vec3 q = le.position().add(0, le.getBbHeight() * k / 2.0, 0);
                best = Math.min(best, segDist(q, top, bot));
            }
            if (best <= HANG_TOUCH + le.getBbWidth() * 0.5) return le;
        }
        return null;
    }

    /**
     * 本家: 巣（魔法陣・巣の糸・門から垂れる糸）に触れた敵に、魂の糸が絡みついて傷を負わせる。
     * 同じ敵へは MEISHI_TOUCH_COOLDOWN ごと。ぶつかられた所は MEISHI_DURABILITY 回で消える（大きな敵が居座っても、ずっとは続かない）
     */
    private static void touchMeishi(ServerPlayer p, Web w, ServerLevel sl) {
        float dmg = 6F + 1.5F * w.level;
        int amp = w.level >= 5 ? 1 : 0;
        // 敵ごとに、触れている所（魔法陣 = 番号, 巣の糸 = -1-番号）
        Map<LivingEntity, java.util.Set<Integer>> touch = new java.util.HashMap<>();
        for (int i = 0; i < w.nodes.length; i++) {
            if (!w.alive[i]) continue;
            Vec3 n = w.nodes[i];
            AABB box = new AABB(n.x - NODE_TOUCH, n.y - 0.5, n.z - NODE_TOUCH, n.x + NODE_TOUCH, n.y + 2.0, n.z + NODE_TOUCH);
            for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, box, e -> isFoe(p, e))) {
                touch.computeIfAbsent(le, k -> new java.util.HashSet<>()).add(i);
            }
            LivingEntity hang = touchesHang(p, w, sl, i);
            if (hang != null) touch.computeIfAbsent(hang, k -> new java.util.HashSet<>()).add(i);
        }
        for (int ei = 0; ei < w.edges.length; ei++) {
            int[] e = w.edges[ei];
            if (!w.edgeAlive[ei] || !w.alive[e[0]] || !w.alive[e[1]]) continue;
            Vec3 pa = w.nodes[e[0]].add(0, 0.3, 0), pb = w.nodes[e[1]].add(0, 0.3, 0);
            AABB box = new AABB(pa, pb).inflate(EDGE_TOUCH, 1.0, EDGE_TOUCH);
            for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, box, x -> isFoe(p, x))) {
                Vec3 q = le.position().add(0, Math.min(0.6, le.getBbHeight() * 0.5), 0);
                if (segDist(q, pa, pb) <= EDGE_TOUCH + le.getBbWidth() * 0.5) {
                    touch.computeIfAbsent(le, k -> new java.util.HashSet<>()).add(-1 - ei);
                }
            }
        }
        for (Map.Entry<LivingEntity, java.util.Set<Integer>> en : touch.entrySet()) {
            LivingEntity le = en.getKey();
            int until = w.touched.getOrDefault(le.getId(), 0);
            if (until > w.ticks) continue;
            w.touched.put(le.getId(), w.ticks + MEISHI_TOUCH_COOLDOWN);
            le.invulnerableTime = 0;
            le.hurt(p.damageSources().indirectMagic(p, p), dmg);
            luckytail.katanacraft.effect.Deathblight.apply(le, amp);
            // 糸が絡みついて動きが鈍る
            le.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 30, 2, false, true));
            Vec3 c = le.position().add(0, le.getBbHeight() * 0.5, 0);
            sl.sendParticles(ParticleTypes.SOUL, c.x, c.y, c.z, 6, 0.3, 0.4, 0.3, 0.03);
            sl.sendParticles(THREAD, c.x, c.y, c.z, 8, 0.3, 0.4, 0.3, 0);
            sl.playSound(null, le.getX(), le.getY(), le.getZ(), SoundEvents.SPIDER_HURT, SoundSource.PLAYERS, 0.6F, 0.7F);
            sl.playSound(null, le.getX(), le.getY(), le.getZ(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 0.8F, 0.8F);
            // ぶつかられた所がすり減る
            for (int k : en.getValue()) {
                if (k >= 0) {
                    if (w.alive[k] && ++w.nodeHits[k] >= MEISHI_DURABILITY) unravelNode(p, w, sl, k);
                } else {
                    int ei = -1 - k;
                    if (w.edgeAlive[ei] && ++w.edgeHits[ei] >= MEISHI_DURABILITY) {
                        w.edgeAlive[ei] = false;
                        Vec3 m = w.nodes[w.edges[ei][0]].add(w.nodes[w.edges[ei][1]]).scale(0.5);
                        sl.sendParticles(THREAD, m.x, m.y + 0.3, m.z, 12, 1.0, 0.1, 1.0, 0);
                        sl.playSound(null, m.x, m.y, m.z, SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 1.0F, 0.7F);
                        send(p, S2CJorogumoPacket.cut(p.getId(), ei));
                    }
                }
            }
        }
        if (w.ticks % 10 == 0) {
            for (int i = 0; i < w.nodes.length; i++) {
                if (!w.alive[i]) continue;
                Vec3 n = w.nodes[i];
                sl.sendParticles(ParticleTypes.SOUL, n.x, n.y + 0.1, n.z, 1, 0.5, 0.02, 0.5, 0.01);
            }
        }
        // 巣が全部ほどけたら終わり
        if (!w.anyAlive()) w.ticks = LIFE;
    }

    /** 本家: 魔法陣（とそこへ垂れる糸）がほどけて消える */
    private static void unravelNode(ServerPlayer p, Web w, ServerLevel sl, int i) {
        w.alive[i] = false;
        Vec3 n = w.nodes[i];
        sl.sendParticles(ParticleTypes.SOUL, n.x, n.y + 0.3, n.z, 14, 0.8, 0.3, 0.8, 0.04);
        sl.sendParticles(THREAD, n.x, n.y + 0.3, n.z, 16, 0.9, 0.4, 0.9, 0);
        sl.playSound(null, n.x, n.y, n.z, SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 1.2F, 0.5F);
        sl.playSound(null, n.x, n.y, n.z, SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 0.8F, 0.6F);
        send(p, S2CJorogumoPacket.blow(p.getId(), i));
    }

    /** 発動の演出（音と粒子） */
    private static void cast(ServerPlayer p, Web w, ServerLevel sl) {
        int t = w.ticks;
        double x = p.getX(), y = p.getY(), z = p.getZ();
        if (t == SWEEP) {
            sl.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.4F, 0.6F);
            sl.playSound(null, x, y, z, SoundEvents.SPIDER_AMBIENT, SoundSource.PLAYERS, 1.2F, 0.5F);
        }
        if (t > SWEEP && t < RAISE) {
            // 刀で描いた円
            double a = (t - SWEEP) / (double) (RAISE - SWEEP) * Math.PI * 2;
            for (int k = 0; k < 6; k++) {
                double b = a - k * 0.12;
                sl.sendParticles(VIOLET, x + Math.cos(b) * 3.0, y + 0.9, z + Math.sin(b) * 3.0, 1, 0, 0, 0, 0);
                sl.sendParticles(w.meishi ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.ELECTRIC_SPARK, x + Math.cos(b) * 3.0, y + 0.9, z + Math.sin(b) * 3.0, 1, 0.05, 0.05, 0.05, 0.05);
            }
        }
        if (t == RAISE) {
            sl.playSound(null, x, y, z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.4F, 0.5F);
            if (!w.meishi) sl.playSound(null, x, y, z, SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 0.9F, 1.4F);
            for (Vec3 g : w.portals) sl.playSound(null, g.x, g.y, g.z, SoundEvents.ENDER_EYE_DEATH, SoundSource.PLAYERS, 1.0F, 0.6F);
        }
        if (t > RAISE && t < STAB) {
            // 掲げた刀から天へ昇る雷
            sl.sendParticles(w.meishi ? ParticleTypes.SOUL : ParticleTypes.ELECTRIC_SPARK, x, y + 2.6 + (t - RAISE) * 0.5, z, 4, 0.15, 0.4, 0.15, 0.1);
        }
        if (t == STAB) {
            // 地面へ突き立てる
            sl.playSound(null, x, y, z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.0F, 0.5F);
            if (!w.meishi) {
                sl.playSound(null, x, y, z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 1.2F, 0.8F);
                sl.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.7F, 0.7F);
            } else {
                sl.playSound(null, x, y, z, SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.4F, 0.4F);
            }
            sl.playSound(null, x, y, z, SoundEvents.SPIDER_HURT, SoundSource.PLAYERS, 1.2F, 0.4F);
            if (!w.meishi) sl.sendParticles(ParticleTypes.EXPLOSION, x, y + 0.2, z, 3, 0.8, 0.1, 0.8, 0);
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x, y + 0.1, z, 50, 2.5, 0.05, 2.5, 0.05);
            sl.sendParticles(VIOLET, x, y + 0.2, z, 60, 4, 0.1, 4, 0);
        }
    }

    private static boolean noPending(Web w) {
        if (!w.after.isEmpty()) return false;
        for (int i = 0; i < w.nodes.length; i++) if (w.alive[i] && w.blowAt[i] >= 0) return false;
        return true;
    }

    private static double segDist(Vec3 q, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double t = ab.lengthSqr() < 1e-6 ? 0 : Mth.clamp(q.subtract(a).dot(ab) / ab.lengthSqr(), 0, 1);
        return q.distanceTo(a.add(ab.scale(t)));
    }

    /** 魔法陣 i が爆ぜる。巣の糸でつながる魔法陣へ連鎖する */
    private static void blow(ServerPlayer p, Web w, int i) {
        if (!w.alive[i]) return;
        w.alive[i] = false;
        ServerLevel sl = p.serverLevel();
        Vec3 c = w.nodes[i].add(0, 0.6, 0);
        float dmg = 14F + 2.5F * w.level;
        burst(p, c, dmg, BLAST_R, true);
        // 追い爆発: 少しずれた所で、続けて2回爆ぜる
        for (int k = 0; k < AFTERSHOCKS; k++) {
            double ox = (sl.random.nextDouble() - 0.5) * 3.0, oz = (sl.random.nextDouble() - 0.5) * 3.0;
            w.after.add(new double[] {w.ticks + AFTER_GAP * (k + 1), c.x + ox, c.y + 0.3 * k, c.z + oz, dmg * AFTER_MULT[k], BLAST_R + 0.8 * (k + 1)});
        }
        send(p, S2CJorogumoPacket.blow(p.getId(), i));
        // 連鎖
        for (int[] e : w.edges) {
            int o = e[0] == i ? e[1] : e[1] == i ? e[0] : -1;
            if (o >= 0 && w.alive[o] && w.blowAt[o] < 0) w.blowAt[o] = w.ticks + CHAIN_DELAY;
        }
    }

    /** 一度の爆発: 範囲の敵に、防御を無視する魂の爆ぜ。first は最初の爆発（音と粒子を大きく） */
    private static void burst(ServerPlayer p, Vec3 c, float dmg, double radius, boolean first) {
        ServerLevel sl = p.serverLevel();
        for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(radius), e -> isFoe(p, e))) {
            double d = le.position().add(0, le.getBbHeight() * 0.5, 0).distanceTo(c);
            if (d > radius + le.getBbWidth() * 0.5) continue;
            le.invulnerableTime = 0;
            le.hurt(p.damageSources().indirectMagic(p, p), dmg * (float) Mth.clamp(1.15 - d / (radius * 2), 0.5, 1.0));
            Vec3 push = le.position().subtract(c).multiply(1, 0, 1);
            if (push.lengthSqr() > 1e-4) le.knockback(first ? 0.5 : 0.25, -push.x, -push.z);
            le.setDeltaMovement(le.getDeltaMovement().add(0, first ? 0.35 : 0.2, 0));
            le.hurtMarked = true;
        }
        if (first) {
            sl.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.1F, 1.3F + sl.random.nextFloat() * 0.2F);
            sl.playSound(null, c.x, c.y, c.z, SoundEvents.SPIDER_DEATH, SoundSource.PLAYERS, 0.5F, 1.6F);
            sl.playSound(null, c.x, c.y, c.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.0F, 0.7F);
            sl.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 3, 1.0, 0.4, 1.0, 0);
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, c.x, c.y, c.z, 24, 0.9, 0.4, 0.9, 0.08);
            sl.sendParticles(ParticleTypes.REVERSE_PORTAL, c.x, c.y, c.z, 40, 1.0, 0.6, 1.0, 0.15);
            sl.sendParticles(THREAD, c.x, c.y + 0.5, c.z, 12, 1.2, 0.8, 1.2, 0);
        } else {
            sl.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8F, 1.6F + sl.random.nextFloat() * 0.3F);
            sl.playSound(null, c.x, c.y, c.z, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 0.8F, 1.2F);
            sl.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 2, 0.8, 0.4, 0.8, 0);
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, c.x, c.y, c.z, 16, 1.0, 0.5, 1.0, 0.1);
            sl.sendParticles(VIOLET, c.x, c.y, c.z, 20, 1.2, 0.6, 1.2, 0);
        }
    }

    private static boolean isFoe(ServerPlayer p, LivingEntity e) {
        if (!e.isAlive() || e.isSpectator() || e == p) return false;
        if (e instanceof net.minecraft.world.entity.player.Player) return false;
        if (e instanceof net.minecraft.world.entity.OwnableEntity o && o.getOwnerUUID() != null) return false;
        if (e.isAlliedTo(p)) return false;
        return e instanceof net.minecraft.world.entity.monster.Enemy || (e instanceof net.minecraft.world.entity.Mob m && m.getTarget() == p);
    }

    private static void end(ServerPlayer p) {
        if (WEBS.remove(p.getUUID()) == null) return;
        send(p, S2CJorogumoPacket.end(p.getId()));
    }

    private static void send(ServerPlayer p, S2CJorogumoPacket pk) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), pk);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        WEBS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onChangeDim(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) end(p);
    }
}
