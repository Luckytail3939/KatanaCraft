package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.ShidenItem;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CChikuraiPacket;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「紫電・雷鏡」（サーバー側）。
 *  ゲージ満タン＋八芒星2つで展開。展開している間（最大10秒・3回まで）、受けた攻撃に反応して自動で反撃する。
 *  - 近くからの攻撃: 攻撃を無効にして、相手を雷の刃で斬り返す
 *  - 飛び道具: 攻撃を無効にして、撃った相手へ跳ね返す
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class RaikyoManager {
    private RaikyoManager() {}

    public static final int MAX_TICKS = 200;
    public static final int MAX_COUNTERS = 3;
    /** 斬り返しが届く距離 */
    public static final double COUNTER_RANGE = 8;
    /** 領域（簡易領域のような円）の半径。敵や飛び道具が入ってきた瞬間に、自動で斬る／跳ね返す */
    public static final double DOMAIN_RADIUS = 4.0;

    private static final DustParticleOptions SILVER = new DustParticleOptions(new Vector3f(0.85F, 0.88F, 1F), 1.0F);
    private static final DustParticleOptions VIOLET = new DustParticleOptions(new Vector3f(0.72F, 0.45F, 1F), 1.0F);

    static final class Active {
        final int level;
        int ticks, counters;
        /** 領域の中にいる（すでに斬った）もの */
        final java.util.Set<Integer> inside = new java.util.HashSet<>();
        Active(int level) { this.level = level; }
    }

    private static final Map<UUID, Active> ACTIVE = new ConcurrentHashMap<>();

    /** 反撃の連撃: 1チックに1回ずつ、FLURRY_HITS 回斬る */
    public static final int FLURRY_HITS = 10;

    private static final class Flurry {
        final int targetId;
        final float perHit;
        int done;
        Flurry(int targetId, float perHit) { this.targetId = targetId; this.perHit = perHit; }
    }

    /** 連撃は雷鏡が閉じた後も最後まで続ける（3回目の反撃でも途中で止まらない） */
    private static final Map<UUID, java.util.List<Flurry>> FLURRIES = new ConcurrentHashMap<>();
    /** 雷鏡どうしで返し合って止まらなくならないように */
    private static boolean countering;

    public static boolean isActive(Entity e) {
        return !e.level().isClientSide && ACTIVE.containsKey(e.getUUID());
    }

    public static boolean canStart(ServerPlayer p) {
        ItemStack st = p.getMainHandItem();
        CombatState s = CombatManager.get(p);
        return p.isAlive() && !p.isSpectator() && !isActive(p) && !UltimateManager.isBusy(p)
                && !JinraiManager.isActive(p) && !ChikuraiManager.isActive(p)
                && st.getItem() instanceof luckytail.katanacraft.item.KatanaItem && KatanaSoul.isActive(st, KatanaTechnique.RAIKYO)
                && KatanaSoul.stars(st) >= KatanaTechnique.RAIKYO.starCost
                && s.ultGauge >= CombatManager.ULT_GAUGE_MAX
                && !p.hasEffect(ModEffects.GUARD_BREAK.get());
    }

    public static void tryStart(ServerPlayer p) {
        if (!canStart(p)) return;
        ItemStack st = p.getMainHandItem();
        KatanaSoul.setStars(st, KatanaSoul.stars(st) - KatanaTechnique.RAIKYO.starCost);
        luckytail.katanacraft.enchant.KatanaEnchants.refundStars(p, st, KatanaTechnique.RAIKYO.starCost);
        CombatState s = CombatManager.get(p);
        s.ultGauge = 0F;
        s.dirty = true;
        ACTIVE.put(p.getUUID(), new Active(KatanaSoul.level(st)));
        shield(p, S2CChikuraiPacket.OPEN);
        ServerLevel sl = p.serverLevel();
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.4F, 1.4F);
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8F, 1.7F);
        sl.sendParticles(SILVER, p.getX(), p.getY(1.0), p.getZ(), 30, 0.7, 0.9, 0.7, 0);
    }

    private static void end(ServerPlayer p) {
        if (ACTIVE.remove(p.getUUID()) == null) return;
        shield(p, S2CChikuraiPacket.CLOSE);
        CombatManager.get(p).dirty = true;
        p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.8F, 1.6F);
    }

    private static void shield(ServerPlayer p, int state) {
        shield(p, state, -1);
    }

    /** target = 斬った相手（反撃の動きをその方へ向ける） */
    private static void shield(ServerPlayer p, int state, int target) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p),
                new S2CChikuraiPacket(p.getId(), state, S2CChikuraiPacket.KIND_RAIKYO, target));
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        tickFlurries(p);
        Active a = ACTIVE.get(p.getUUID());
        if (a == null) return;
        if (!p.isAlive() || !(p.getMainHandItem().getItem() instanceof luckytail.katanacraft.item.KatanaItem) || UltimateManager.isBusy(p)
                || ++a.ticks >= MAX_TICKS || a.counters >= MAX_COUNTERS) {
            end(p);
            return;
        }
        if (p.tickCount % 3 == 0) {
            ServerLevel sl = p.serverLevel();
            sl.sendParticles(p.tickCount % 6 == 0 ? SILVER : VIOLET, p.getX(), p.getY(1.0), p.getZ(), 1, 0.6, 0.7, 0.6, 0);
        }
        domain(p, a);
    }

    /** 領域に入ってきた敵・飛び道具に、攻撃を待たずに反撃する */
    private static void domain(ServerPlayer p, Active a) {
        ServerLevel sl = p.serverLevel();
        double r = DOMAIN_RADIUS;
        net.minecraft.world.phys.AABB box = p.getBoundingBox().inflate(r, 2.0, r);
        java.util.Set<Integer> now = new java.util.HashSet<>();
        for (Entity e : sl.getEntities(p, box, e -> e.isAlive() && !e.isSpectator())) {
            double dx = e.getX() - p.getX(), dz = e.getZ() - p.getZ();
            if (dx * dx + dz * dz > r * r) continue;
            if (e instanceof Projectile pr) {
                if (pr.getOwner() == p || pr.onGround()) continue;
                // こちらへ向かってくる飛び道具だけ
                Vec3 to = p.position().add(0, 1, 0).subtract(pr.position());
                if (pr.getDeltaMovement().dot(to) <= 0) continue;
                now.add(e.getId());
                if (a.inside.contains(e.getId()) || a.counters >= MAX_COUNTERS) continue;
                a.counters++;
                countering = true;
                try {
                    reflect(p, pr, pr.getOwner());
                } finally {
                    countering = false;
                }
                shield(p, S2CChikuraiPacket.COUNTER, pr.getId());
                continue;
            }
            if (!(e instanceof LivingEntity le) || !isFoe(p, le)) continue;
            now.add(e.getId());
            if (a.inside.contains(e.getId()) || a.counters >= MAX_COUNTERS) continue;
            a.counters++;
            countering = true;
            try {
                slash(p, a, le, 6F);
            } finally {
                countering = false;
            }
            shield(p, S2CChikuraiPacket.COUNTER, le.getId());
        }
        // 外へ出たものは、また入ってきたら斬る
        a.inside.retainAll(now);
        a.inside.addAll(now);
        if (a.counters > 0) CombatManager.get(p).dirty = true;
    }

    private static boolean isFoe(ServerPlayer p, LivingEntity e) {
        if (e instanceof net.minecraft.world.entity.player.Player) return false;
        if (e instanceof net.minecraft.world.entity.OwnableEntity o && o.getOwnerUUID() != null) return false;
        if (e.isAlliedTo(p)) return false;
        return e instanceof net.minecraft.world.entity.monster.Enemy || (e instanceof net.minecraft.world.entity.Mob m && m.getTarget() == p);
    }

    // ------------------------------------------------------------------ 反撃

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttacked(LivingAttackEvent event) {
        if (countering || !(event.getEntity() instanceof ServerPlayer p)) return;
        Active a = ACTIVE.get(p.getUUID());
        if (a == null || a.counters >= MAX_COUNTERS) return;
        Entity direct = event.getSource().getDirectEntity();
        Entity attacker = event.getSource().getEntity();
        if (direct == null && attacker == null) return; // 落下・炎などは返せない
        event.setCanceled(true);
        a.counters++;
        countering = true;
        try {
            if (direct instanceof Projectile pr && direct != attacker) reflect(p, pr, attacker);
            else if (attacker instanceof LivingEntity le) slash(p, a, le, event.getAmount());
        } finally {
            countering = false;
        }
        shield(p, S2CChikuraiPacket.COUNTER, attacker != null ? attacker.getId() : direct != null ? direct.getId() : -1);
        CombatManager.get(p).dirty = true;
    }

    /** 飛び道具を、撃った相手へ跳ね返す */
    private static void reflect(ServerPlayer p, Projectile pr, Entity shooter) {
        Vec3 v = pr.getDeltaMovement();
        double speed = Math.max(0.8, v.length()) * 1.3;
        Vec3 dir;
        if (shooter != null && shooter.isAlive() && shooter != p) {
            dir = shooter.getEyePosition().subtract(pr.position());
            dir = dir.lengthSqr() < 1e-4 ? v.scale(-1) : dir.normalize();
        } else {
            dir = v.lengthSqr() < 1e-4 ? p.getLookAngle() : v.scale(-1).normalize();
        }
        pr.setOwner(p);
        pr.setDeltaMovement(dir.scale(speed));
        if (pr instanceof AbstractHurtingProjectile h) {
            h.xPower = dir.x * 0.1;
            h.yPower = dir.y * 0.1;
            h.zPower = dir.z * 0.1;
        }
        pr.hasImpulse = true;
        ServerLevel sl = p.serverLevel();
        sl.playSound(null, pr.getX(), pr.getY(), pr.getZ(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 1.4F, 1.5F);
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1.0F, 1.4F);
        sl.sendParticles(SILVER, pr.getX(), pr.getY(), pr.getZ(), 12, 0.2, 0.2, 0.2, 0);
        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, pr.getX(), pr.getY(), pr.getZ(), 15, 0.2, 0.2, 0.2, 0.4);
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
    }

    /** 雷の刃で斬り返す */
    private static void slash(ServerPlayer p, Active a, LivingEntity target, float amount) {
        ServerLevel sl = p.serverLevel();
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 1.4F, 1.3F);
        if (target == p || !target.isAlive() || target.distanceToSqr(p) > COUNTER_RANGE * COUNTER_RANGE) return;
        // 合計は以前の一撃より少し多め。それを超高速の連撃に分ける
        float total = (Math.max(amount * 1.5F, 6F) + 2F * a.level) * 1.3F;
        FLURRIES.computeIfAbsent(p.getUUID(), k -> new java.util.ArrayList<>()).add(new Flurry(target.getId(), total / FLURRY_HITS));
        arc(sl, p.position().add(0, 1.1, 0), target.position().add(0, target.getBbHeight() * 0.5, 0), p.getRandom());
        tickFlurries(p); // 1撃目はすぐ
    }

    private static void tickFlurries(ServerPlayer p) {
        java.util.List<Flurry> list = FLURRIES.get(p.getUUID());
        if (list == null) return;
        ServerLevel sl = p.serverLevel();
        java.util.Iterator<Flurry> it = list.iterator();
        while (it.hasNext()) {
            Flurry f = it.next();
            Entity e = sl.getEntity(f.targetId);
            if (!(e instanceof LivingEntity t) || !t.isAlive() || !p.isAlive() || t.distanceToSqr(p) > COUNTER_RANGE * COUNTER_RANGE * 2.25) {
                it.remove();
                continue;
            }
            int n = f.done++;
            boolean last = f.done >= FLURRY_HITS;
            // 斬られている間は動けない
            t.setDeltaMovement(0, Math.min(0, t.getDeltaMovement().y), 0);
            t.hurtMarked = true;
            t.invulnerableTime = 0;
            countering = true;
            try {
                t.hurt(p.damageSources().playerAttack(p), last ? f.perHit * 2F : f.perHit);
            } finally {
                countering = false;
            }
            t.invulnerableTime = 0;
            Vec3 mid = t.position().add(0, t.getBbHeight() * 0.5, 0);
            RandomSource r = p.getRandom();
            sl.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7F, 1.4F + n * 0.06F);
            if (n % 2 == 0)
                sl.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.6F, 1.6F + r.nextFloat() * 0.3F);
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, mid.x, mid.y, mid.z, 6, 0.3, 0.4, 0.3, 0.5);
            sl.sendParticles(SILVER, mid.x, mid.y, mid.z, 3, 0.35, 0.45, 0.35, 0);
            if (n % 3 == 0) sl.sendParticles(ParticleTypes.SWEEP_ATTACK, mid.x + (r.nextDouble() - 0.5) * 0.6, mid.y + (r.nextDouble() - 0.5) * 0.6,
                    mid.z + (r.nextDouble() - 0.5) * 0.6, 1, 0, 0, 0, 0);
            if (last) {
                // 締め: 雷鳴と吹き飛ばし
                sl.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 1.0F, 1.5F);
                sl.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 1.2F, 0.9F);
                sl.sendParticles(ParticleTypes.FLASH, mid.x, mid.y, mid.z, 1, 0, 0, 0, 0);
                Vec3 push = t.position().subtract(p.position()).multiply(1, 0, 1);
                if (push.lengthSqr() > 1e-4) t.knockback(1.0, -push.x, -push.z);
                it.remove();
            }
        }
        if (list.isEmpty()) FLURRIES.remove(p.getUUID());
    }

    private static void arc(ServerLevel sl, Vec3 from, Vec3 to, RandomSource r) {
        Vec3 d = to.subtract(from);
        int n = Math.max(4, (int) (d.length() * 3));
        for (int i = 1; i <= n; i++) {
            Vec3 q = from.add(d.scale(i / (double) n));
            double j = i == n ? 0 : 0.3;
            sl.sendParticles(i % 2 == 0 ? ParticleTypes.ELECTRIC_SPARK : SILVER,
                    q.x + (r.nextDouble() - 0.5) * j, q.y + (r.nextDouble() - 0.5) * j, q.z + (r.nextDouble() - 0.5) * j, 1, 0, 0, 0, 0);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
        FLURRIES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        ACTIVE.clear();
    }
}
