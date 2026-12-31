package luckytail.katanacraft.combat;

import luckytail.katanacraft.Config;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.ShidenItem;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CGokuPacket;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 奥義「紫電・極磁雷葬」（サーバー側）。
 *  周りの敵を近い順につなぎ、超高速の突進で次々に串刺しにして運び、最後の敵ごと空へ打ち上げ、
 *  地面へ叩きつける。刀を残して跳び退き、刀から雷を流し込み、磁力で刀を引き戻す。
 *  巨大な敵（タグ katanacraft:gokujiraisou_uncarriable と設定の一覧）は斬るだけで、運べない。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class GokuManager {
    private GokuManager() {}

    public static final double RANGE = 20;
    /** ロックオンできる距離 */
    public static final double LOCK_RANGE = 100;
    public static final int MAX_TARGETS = 6;
    public static final TagKey<EntityType<?>> UNCARRIABLE =
            TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "gokujiraisou_uncarriable"));

    private static final DustParticleOptions VIOLET = new DustParticleOptions(new Vector3f(0.72F, 0.45F, 1F), 1.2F);

    static final class Active {
        final GokuPlan plan;
        final int level;
        final LivingEntity[] targets;
        final java.util.Set<Long> cracked = new java.util.HashSet<>();
        int tick;
        Active(GokuPlan plan, int level, LivingEntity[] targets) {
            this.plan = plan;
            this.level = level;
            this.targets = targets;
        }
    }

    private static final Map<UUID, Active> ACTIVE = new ConcurrentHashMap<>();

    public static boolean isActive(Entity e) {
        return !e.level().isClientSide && ACTIVE.containsKey(e.getUUID());
    }

    // ------------------------------------------------------------------ 発動

    public static boolean canStart(ServerPlayer p) {
        ItemStack st = p.getMainHandItem();
        CombatState s = CombatManager.get(p);
        return p.isAlive() && !p.isSpectator() && !UltimateManager.isBusy(p)
                && !JinraiManager.isActive(p) && !ChikuraiManager.isActive(p) && !RaikyoManager.isActive(p)
                && st.getItem() instanceof luckytail.katanacraft.item.KatanaItem && KatanaSoul.isActive(st, KatanaTechnique.GOKUJIRAISOU)
                && KatanaSoul.stars(st) >= KatanaTechnique.GOKUJIRAISOU.starCost
                && s.ultGauge >= CombatManager.ULT_GAUGE_MAX
                && !p.hasEffect(ModEffects.GUARD_BREAK.get());
    }

    public static void tryStart(ServerPlayer p, int[] lockIds) {
        if (!canStart(p)) return;
        ServerLevel sl = p.serverLevel();
        List<LivingEntity> order = orderLocks(p, lockIds);
        if (order.isEmpty()) {
            p.displayClientMessage(Component.translatable("message.katanacraft.gokujiraisou.no_lock"), true);
            return;
        }
        int n = order.size();
        int[] ids = new int[n];
        boolean[] carry = new boolean[n];
        for (int i = 0; i < n; i++) {
            ids[i] = order.get(i).getId();
            carry[i] = carriable(order.get(i));
        }
        List<Vec3> stops = new ArrayList<>();
        List<Integer> stopTarget = new ArrayList<>();
        net.minecraft.util.RandomSource rnd = p.getRandom();
        // 1. ロックオンした敵へ、近い順に踏み込む
        Vec3 from = p.position();
        for (int i = 0; i < n; i++) {
            LivingEntity e = order.get(i);
            Vec3 to = e.position();
            Vec3 d = new Vec3(to.x - from.x, 0, to.z - from.z);
            double len = d.length();
            double stand = e.getBbWidth() * 0.5 + 0.9;
            Vec3 stop = len > stand ? to.subtract(d.scale(stand / len)) : from;
            stop = new Vec3(stop.x, e.getY(), stop.z);
            stops.add(stop);
            stopTarget.add(i);
            from = stop;
        }
        // 2. 残りの回数
        int big = -1;
        for (int i = 0; i < n; i++) if (!carry[i]) big = i;
        Vec3 fwd = new Vec3(from.x - (stops.size() > 1 ? stops.get(stops.size() - 2).x : p.getX()), 0,
                from.z - (stops.size() > 1 ? stops.get(stops.size() - 2).z : p.getZ()));
        fwd = fwd.lengthSqr() < 1e-4 ? p.getLookAngle().multiply(1, 0, 1).normalize() : fwd.normalize();
        boolean left = rnd.nextBoolean();
        while (stops.size() < GokuPlan.STRIKES) {
            if (big >= 0) {
                // 大きな敵: 体を突き抜けて反対側へ。何度も戻って斬る
                LivingEntity e = order.get(big);
                Vec3 c = e.position();
                Vec3 rel = new Vec3(from.x - c.x, 0, from.z - c.z);
                double ang = Math.atan2(rel.z, rel.x) + Math.PI + (rnd.nextDouble() - 0.5) * 1.6;
                double r = e.getBbWidth() * 0.5 + 1.2;
                Vec3 stop = new Vec3(c.x + Math.cos(ang) * r, c.y, c.z + Math.sin(ang) * r);
                stop = ground(sl, stop.add(0, 2, 0), 6);
                stops.add(stop);
                stopTarget.add(big);
                from = stop;
            } else {
                // 少ない時: 前の方へ、左右に稲妻のようなジグザグで斬り込む（刺した敵を運んだまま）
                Vec3 side = new Vec3(-fwd.z, 0, fwd.x).scale(left ? 1 : -1);
                left = !left;
                Vec3 want = from.add(fwd.scale(2.5 + rnd.nextDouble() * 2.0)).add(side.scale(2.5 + rnd.nextDouble() * 2.0));
                var hit = sl.clip(new ClipContext(from.add(0, 1, 0), want.add(0, 1, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
                if (hit.getType() != HitResult.Type.MISS) want = from.add(hit.getLocation().subtract(from.add(0, 1, 0)).scale(0.8));
                Vec3 stop = ground(sl, want.add(0, 2, 0), 8);
                stops.add(stop);
                stopTarget.add(-1);
                from = stop;
            }
        }
        Vec3 last = from;
        Vec3 slam = ground(sl, last.add(0, 1, 0), 24);
        Vec3 f = new Vec3(last.x - stops.get(stops.size() - 2 >= 0 ? stops.size() - 2 : 0).x, 0, last.z - stops.get(stops.size() - 2 >= 0 ? stops.size() - 2 : 0).z);
        f = f.lengthSqr() < 1e-4 ? fwd : f.normalize();
        Vec3 back = backPos(sl, slam, f);
        GokuPlan plan = new GokuPlan(p.position(), stops.toArray(new Vec3[0]), stopTarget.stream().mapToInt(Integer::intValue).toArray(),
                ids, carry, slam, back);

        ItemStack st = p.getMainHandItem();
        KatanaSoul.setStars(st, KatanaSoul.stars(st) - KatanaTechnique.GOKUJIRAISOU.starCost);
        luckytail.katanacraft.enchant.KatanaEnchants.refundStars(p, st, KatanaTechnique.GOKUJIRAISOU.starCost);
        CombatState s = CombatManager.get(p);
        s.ultGauge = 0F;
        s.dirty = true;
        ACTIVE.put(p.getUUID(), new Active(plan, KatanaSoul.level(st), order.toArray(new LivingEntity[0])));
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), new S2CGokuPacket(p.getId(), plan));

        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.0F, 0.7F);
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 0.6F, 1.6F);
    }

    /** 手動でロックオンした敵を、近い順につなぐ（次は直前の敵から一番近い敵） */
    private static List<LivingEntity> orderLocks(ServerPlayer p, int[] ids) {
        ServerLevel sl = p.serverLevel();
        List<LivingEntity> cand = new ArrayList<>();
        for (int id : ids) {
            if (sl.getEntity(id) instanceof LivingEntity e && e != p && e.isAlive() && !(e instanceof Player)
                    && e.distanceToSqr(p) < LOCK_RANGE * LOCK_RANGE && !cand.contains(e)) cand.add(e);
        }
        List<LivingEntity> out = new ArrayList<>();
        Vec3 at = p.position();
        while (!cand.isEmpty() && out.size() < MAX_TARGETS) {
            LivingEntity best = null;
            double bd = Double.MAX_VALUE;
            for (LivingEntity e : cand) {
                double d = e.position().distanceToSqr(at);
                if (d < bd) { bd = d; best = e; }
            }
            if (best == null) break;
            out.add(best);
            cand.remove(best);
            at = best.position();
        }
        return out;
    }

    private static boolean isFoe(ServerPlayer p, LivingEntity e) {
        if (e instanceof Player) return false;
        if (e instanceof OwnableEntity o && o.getOwnerUUID() != null) return false;
        if (e.isAlliedTo(p)) return false;
        return e instanceof Enemy || (e instanceof Mob m && m.getTarget() == p);
    }

    /** 串刺しにして運べるか（ブラックリスト: タグと設定の一覧） */
    public static boolean carriable(LivingEntity e) {
        if (e.getType().is(UNCARRIABLE)) return false;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return id == null || !Config.GOKU_BLACKLIST.get().contains(id.toString());
    }

    /** クライアント側の判定（タグだけ。設定の一覧はサーバーのもの） */
    public static boolean carriableClient(LivingEntity e) {
        return !e.getType().is(UNCARRIABLE);
    }

    /** 真下の地面（見つからなければそのまま） */
    private static Vec3 ground(ServerLevel sl, Vec3 from, int depth) {
        BlockPos.MutableBlockPos b = BlockPos.containing(from).mutable();
        for (int i = 0; i < depth; i++) {
            if (!sl.getBlockState(b.below()).getCollisionShape(sl, b.below()).isEmpty()) return new Vec3(from.x, b.getY(), from.z);
            b.move(0, -1, 0);
        }
        return from.subtract(0, 1, 0);
    }

    /** 跳び退く先（壁があれば手前で止める） */
    private static Vec3 backPos(ServerLevel sl, Vec3 slam, Vec3 f) {
        Vec3 eye = slam.add(0, 1.2, 0);
        Vec3 want = eye.subtract(f.scale(GokuPlan.BACK_DIST));
        var hit = sl.clip(new ClipContext(eye, want, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
        Vec3 at = hit.getType() == HitResult.Type.MISS ? want : eye.add(hit.getLocation().subtract(eye).scale(0.8));
        return ground(sl, at.add(0, 0.5, 0), 8);
    }

    // ------------------------------------------------------------------ 毎tick

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Active a = ACTIVE.get(p.getUUID());
        if (a == null) return;
        if (!p.isAlive()) {
            finish(p, a);
            return;
        }
        GokuPlan plan = a.plan;
        int t = ++a.tick;
        ServerLevel sl = p.serverLevel();

        // 使用者を道すじどおりに動かす（クライアントも同じ道すじで動く）
        if (t <= plan.recallEnd) {
            Vec3 pos = plan.playerPos(t);
            Vec3 f = plan.facing(t);
            float yaw = (float) (Math.atan2(-f.x, f.z) * 180 / Math.PI);
            p.moveTo(pos.x, pos.y, pos.z, yaw, 0F);
            p.setDeltaMovement(Vec3.ZERO);
            p.fallDistance = 0F;
            // サーバーは毎 tick、最後に「クライアントが知らせてきた位置」へプレイヤーを戻す。
            // 演出のカメラの間はクライアントが位置を送らないので、ここで位置を確定させないと、技の後に発動した場所へ戻されてしまう
            p.connection.resetPosition();
            sl.getChunkSource().move(p);        // 遠くの敵まで行っても、まわりの地形が読み込まれるように
        }
        if (t == plan.recallEnd + 1) {
            // 降り立った場所を、演出のカメラのうちにクライアントとも合わせておく
            Vec3 at = plan.playerPos(plan.recallEnd);
            p.connection.teleport(at.x, at.y, at.z, p.getYRot(), 0F);
            p.connection.resetPosition();
        }

        // 串刺しの敵を刀に付ける
        for (int i = 0; i < a.targets.length; i++) {
            LivingEntity e = a.targets[i];
            if (e == null || !e.isAlive()) continue;
            Vec3 c = plan.carriedPos(i, t);
            if (c != null && t <= plan.recallEnd) {
                e.moveTo(c.x, c.y, c.z, e.getYRot(), e.getXRot());
                e.setDeltaMovement(Vec3.ZERO);
                e.fallDistance = 0F;
                if (e instanceof Mob m) m.getNavigation().stop();
            }
        }

        // 突進して刺す
        for (int si = 0; si < plan.stopCount(); si++) {
            if (t == plan.segStart(si) && si == 0) {
                // ドンと踏み込む
                Vec3 st0 = plan.start;
                sl.playSound(null, st0.x, st0.y, st0.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.7F, 1.6F);
                sl.playSound(null, st0.x, st0.y, st0.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.8F, 1.8F);
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, st0.x, st0.y + 0.2, st0.z, 40, 0.8, 0.1, 0.8, 0.6);
                sl.sendParticles(ParticleTypes.CLOUD, st0.x, st0.y + 0.1, st0.z, 12, 0.6, 0.05, 0.6, 0.15);
            }
            if (t != plan.segEnd[si]) continue;
            int ti = plan.stopTarget[si];
            if (ti < 0) {
                // ジグザグの斬り込み: 刺したまま運んでいる敵をもう一度斬る
                for (int k = 0; k < a.targets.length; k++) {
                    LivingEntity e = a.targets[k];
                    if (e != null && e.isAlive() && plan.carriable[k] && t >= plan.firstHit[k]) hit(p, e, 4F + a.level);
                }
                sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 1.3F);
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY(0.5), p.getZ(), 20, 0.4, 0.4, 0.4, 0.5);
                continue;
            }
            {
                LivingEntity e = a.targets[ti];
                if (e != null && e.isAlive()) {
                    hit(p, e, 8F + 2F * a.level);
                    sl.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.2F, 0.7F);
                    sl.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1.0F, 0.8F);
                    sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, e.getX(), e.getY(0.5), e.getZ(), 30, 0.3, 0.4, 0.3, 0.5);
                    sl.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY(0.5), e.getZ(), 12, 0.3, 0.3, 0.3, 0.4);
                }
            }
        }
        // 突進中の雷の尾
        if (t >= GokuPlan.PREP && t < plan.dashEnd) {
            Vec3 a0 = plan.playerPos(t - 1), a1 = plan.playerPos(t);
            for (int k = 0; k < 6; k++) {
                Vec3 q = a0.lerp(a1, k / 6.0).add(0, 1, 0);
                sl.sendParticles(k % 2 == 0 ? ParticleTypes.ELECTRIC_SPARK : VIOLET, q.x, q.y, q.z, 1, 0.1, 0.2, 0.1, 0);
            }
        }
        if (t == plan.dashEnd + 2) {
            // 刀を振り上げて打ち上げる
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.2F, 0.6F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1.0F, 0.6F);
            for (int i = 0; i < a.targets.length; i++) {
                LivingEntity e = a.targets[i];
                if (e != null && e.isAlive() && plan.carriable[i]) hit(p, e, 3F + a.level);
            }
        }
        if (t == plan.crouchEnd) {
            // 屈んでから跳ぶ
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.5F, 1.8F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.TRIDENT_RIPTIDE_3, SoundSource.PLAYERS, 0.9F, 1.2F);
            sl.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 0.1, p.getZ(), 14, 0.6, 0.05, 0.6, 0.12);
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY() + 0.2, p.getZ(), 30, 0.6, 0.1, 0.6, 0.5);
        }
        if (t == plan.hangEnd) {
            // 刀を振り下ろす
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.3F, 0.6F);
        }
        // 叩きつけ
        if (t == plan.slamEnd) {
            Vec3 at = plan.slamPos;
            float dmg = 12F + 3F * a.level;
            for (int i = 0; i < a.targets.length; i++) {
                LivingEntity e = a.targets[i];
                if (e != null && e.isAlive() && (plan.carriable[i] || e.distanceToSqr(at) < 5 * 5)) hit(p, e, dmg);
            }
            for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(4.5),
                    e -> e != p && e.isAlive() && isFoe(p, e) && !contains(a.targets, e))) hit(p, e, dmg * 0.5F);
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.2F, 0.7F);
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 1.5F, 0.8F);
            sl.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.5, at.z, 3, 0.8, 0.2, 0.8, 0);
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 0.3, at.z, 120, 2.5, 0.2, 2.5, 0.6);
            BlockPos below = BlockPos.containing(at).below();
            var state = sl.getBlockState(below);
            if (!state.isAir()) sl.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, state),
                    at.x, at.y + 0.2, at.z, 80, 2.0, 0.3, 2.0, 0.3);
        }
        // 刀から雷を流し込む（一瞬で迸る）
        if (t > plan.backEnd && t <= plan.dischargeEnd) {
            Vec3 b = plan.bladePos();
            if (t == plan.flashTick()) {
                for (int i = 0; i < a.targets.length; i++) {
                    LivingEntity e = a.targets[i];
                    if (e != null && e.isAlive() && (plan.carriable[i] || e.distanceToSqr(b) < GokuPlan.DISCHARGE_RADIUS * GokuPlan.DISCHARGE_RADIUS)) hit(p, e, 3F * (4F + a.level));
                }
                // 狙っていなかった敵も、雷の届く範囲なら巻き込む
                for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(b, b).inflate(GokuPlan.DISCHARGE_RADIUS),
                        e -> e != p && e.isAlive() && isFoe(p, e) && !contains(a.targets, e))) hit(p, e, 2F * (2F + a.level * 0.5F));
                sl.playSound(null, b.x, b.y, b.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 2.0F, 0.9F);
                sl.playSound(null, b.x, b.y, b.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 2.0F, 1.1F);
                sl.sendParticles(ParticleTypes.FLASH, b.x, b.y, b.z, 2, 0.5, 0.5, 0.5, 0);
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, b.x, b.y, b.z, 160, 4.0, 1.5, 4.0, 0.9);
            }
            if (t > plan.flashTick()) sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, b.x, b.y, b.z, 3, 0.8, 0.6, 0.8, 0.2);
        }
        if (t == plan.dischargeEnd) {
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.0F, 2.0F);
        }
        // 磁力で刀を引き戻す（引き抜く一撃）
        if (t == plan.recallEnd - 3) {
            Vec3 b = plan.bladePos();
            for (int i = 0; i < a.targets.length; i++) {
                LivingEntity e = a.targets[i];
                if (e != null && e.isAlive() && (plan.carriable[i] || e.distanceToSqr(b) < GokuPlan.DISCHARGE_RADIUS * GokuPlan.DISCHARGE_RADIUS)) {
                    hit(p, e, 6F + 2F * a.level);
                    e.setDeltaMovement(0, 0.45, 0);
                }
            }
            sl.playSound(null, b.x, b.y, b.z, SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 1.5F, 0.7F);
            sl.sendParticles(ParticleTypes.FLASH, b.x, b.y, b.z, 1, 0, 0, 0, 0);
        }
        if (t == plan.recallEnd) {
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE, SoundSource.PLAYERS, 1.2F, 1.2F);
        }
        // 地割れが中心から外へ順に爆ぜる（地面爆破）
        if (t > plan.slamEnd && t <= plan.slamEnd + GokuPlan.CRACK_DELAY + 12) {
            for (int k = 0; k < GokuPlan.CRACKS; k++) {
                java.util.List<Vec3> pts = plan.crackPoints(k);
                for (int j = 0; j < pts.size(); j++) {
                    if (t != plan.crackTick(k, j)) continue;
                    Vec3 q = pts.get(j);
                    sl.sendParticles(ParticleTypes.EXPLOSION, q.x, q.y + 0.3, q.z, 1, 0.1, 0.1, 0.1, 0);
                    sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, q.x, q.y + 0.4, q.z, 12, 0.3, 0.5, 0.3, 0.4);
                    if (j % 2 == 0 && k % 2 == 0) sl.playSound(null, q.x, q.y, q.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.5F, 1.4F + j * 0.05F);
                    for (LivingEntity o : sl.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(q, q).inflate(1.4, 1.2, 1.4),
                            o -> o != p && o.isAlive() && !(o instanceof Player) && (contains(a.targets, o) || isFoe(p, o)))) {
                        if (a.cracked.add(o.getId() * 31L + k)) hit(p, o, 3F + a.level * 0.5F);
                    }
                }
            }
        }
        // 納刀: 「カチン」と鳴った瞬間、残った敵が一斉に爆ぜる
        if (t == plan.sheatheClick) {
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE, SoundSource.PLAYERS, 1.4F, 1.8F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.3F, 2.0F);
            Vec3 b = plan.bladePos();
            java.util.Set<LivingEntity> boom = new java.util.HashSet<>();
            for (LivingEntity e : a.targets) if (e != null && e.isAlive()) boom.add(e);
            boom.addAll(sl.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(b, b).inflate(8),
                    e -> e != p && e.isAlive() && isFoe(p, e)));
            for (LivingEntity e : boom) {
                hit(p, e, 10F + 2F * a.level);
                sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, e.getX(), e.getY(0.5), e.getZ(), 1, 0, 0, 0, 0);
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, e.getX(), e.getY(0.5), e.getZ(), 40, 0.6, 0.8, 0.6, 0.8);
            }
            sl.playSound(null, b.x, b.y, b.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 2.0F, 0.9F);
            sl.playSound(null, b.x, b.y, b.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 1.6F, 1.2F);
        }
        if (t >= plan.total) finish(p, a);
    }

    /** 狙われた敵は、技が終わるまで動けない（死にかけの敵は倒れる動きを続ける） */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.HIGH)
    public static void onLivingTick(net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (ACTIVE.isEmpty() || e.level().isClientSide || !e.isAlive() || e instanceof Player) return;
        for (Active a : ACTIVE.values()) {
            if (a.tick < a.plan.sheatheClick && contains(a.targets, e)) {
                event.setCanceled(true);
                return;
            }
        }
    }

    private static boolean contains(LivingEntity[] arr, LivingEntity e) {
        for (LivingEntity x : arr) if (x == e) return true;
        return false;
    }

    private static void hit(ServerPlayer p, LivingEntity e, float dmg) {
        e.invulnerableTime = 0;
        e.hurt(p.damageSources().playerAttack(p), dmg);
    }

    private static void finish(ServerPlayer p, Active a) {
        ACTIVE.remove(p.getUUID());
        CombatManager.get(p).dirty = true;
        p.fallDistance = 0F;
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        ACTIVE.clear();
    }
}
