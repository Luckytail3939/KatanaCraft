package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CMizuchiPacket;
import luckytail.katanacraft.registry.ModSounds;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 奥義「鎖蛇・水蛟ノ匣」（サーバー側）。
 *  地に手を突いて集めた水（ムービー）を、宙に浮く半透明の立方体として呼び出す。水がなくなるまで主に付き従う。
 *  - まわりの敵を自動で攻撃する（1 体なら刺突、固まっていれば薙ぎ払い）
 *  - 主がガードすると、全身を覆ってどの向きからの攻撃も防ぐ（弾きが先。弾けた時は水を使わない）
 *  慈雨（MizuchiRainManager）の間は、水の減り方が半分になり、攻撃が強くなる。
 *  水（残り）は少しずつ減り、攻撃が当たった時・防いだ時・主が攻撃を受けた時に、さらに少し減る。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class MizuchiManager {
    private MizuchiManager() {}

    /** 何もしない時に続く長さ（45 秒） */
    public static final int LIFE = 900;
    /** 攻撃が届く距離 */
    public static final double RANGE = 10;
    /** 顕現のムービー（client/mizuchi/MizuchiSpring の MOVIE と同じ）。この間は動けず、傷を負わず、水も減らない */
    public static final int MOVIE = 142;
    /** ムービーの後、攻撃を始めるまで */
    private static final int BIRTH = 6;
    /** 攻撃を出してから当たるまで（MizuchiBody.REACH と同じ） */
    private static final int REACH = 5;

    // 残り 1.0 に対する減り方
    private static final float DRAIN = 1F / LIFE;
    private static final float COST_SPEAR = 0.010F, COST_SWEEP = 0.007F;
    private static final float COST_GUARD = 0.022F, COST_GUARD_PER_DAMAGE = 0.0035F, COST_GUARD_MAX = 0.12F;
    private static final float COST_HURT = 0.014F, COST_HURT_PER_DAMAGE = 0.002F, COST_HURT_MAX = 0.06F;

    private record Pending(int at, int target, float damage, boolean sweep) {}

    private static final class Active {
        final int level;
        final float damage;
        float energy = 1F;
        int ticks, next = BIRTH, guardCool;
        boolean guard, spent;
        /** 慈雨の中か */
        boolean rain;
        /** ムービーの残りと、立っている所・向き */
        int movie = MOVIE;
        final Vec3 pos;
        final float yaw;
        /** 弾いた音の間隔 */
        int parryCool;
        final List<Pending> pending = new ArrayList<>();

        Active(int level, float damage, Vec3 pos, float yaw) {
            this.pos = pos;
            this.yaw = yaw;
            this.level = level;
            this.damage = damage;
        }

        void spend(float v) {
            energy -= rain ? v * MizuchiRainManager.BOX_COST : v;
            spent = true;
        }
    }

    private static final Map<UUID, Active> ACTIVE = new ConcurrentHashMap<>();

    public static boolean isActive(Entity e) {
        return !e.level().isClientSide && ACTIVE.containsKey(e.getUUID());
    }

    /** ムービーの最中か（UltimateManager.isBusy から。動けず、ほかの技も撃てず、傷も負わない） */
    public static boolean casting(Entity e) {
        if (e.level().isClientSide) return false;
        Active a = ACTIVE.get(e.getUUID());
        return a != null && a.movie > 0;
    }

    public static void tryStart(ServerPlayer p) {
        if (isActive(p) || !MeishiTechs.canStart(p, KatanaTechnique.MIZUCHI)) return;
        Active a = new Active(KatanaSoul.level(p.getMainHandItem()), MeishiTechs.baseDamage(p), p.position(), p.getYRot());
        MeishiTechs.consume(p, KatanaTechnique.MIZUCHI);
        ACTIVE.put(p.getUUID(), a);
        send(p, new S2CMizuchiPacket(S2CMizuchiPacket.OPEN, p.getId(), 0, a.pos.x, a.pos.y, a.pos.z, a.yaw));
        CombatState s = CombatManager.get(p);
        s.sheatheTimer = 0;      // 納刀の動きが、ムービーの動きに重ならないように
        s.guardHeld = false;
        s.parryTicks = 0;
        sound(p, ModSounds.MIZUCHI_CAST.get(), 1.6F, 1.0F);
    }

    /** ムービー: その場に留める。音は、水の音（MIZUCHI_CAST）に合わせて足す */
    private static void tickMovie(ServerPlayer p, Active a) {
        int t = MOVIE - a.movie;
        if (p.position().distanceToSqr(a.pos) > 1.0E-3) p.teleportTo(a.pos.x, a.pos.y, a.pos.z);
        p.setYRot(a.yaw);
        p.setYHeadRot(a.yaw);
        p.yBodyRot = a.yaw;
        p.setXRot(0F);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        p.hurtMarked = true;
        if (t == 9 || t == 11 || t == 13 || t == 15) sound(p, SoundEvents.LEASH_KNOT_PLACE, 0.7F, 1.3F + (t - 9) * 0.06F);      // 印を結ぶ
        if (t == 18) sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 0.5F, 0.7F);
        if (t == 22) {      // 手が地に着く
            sound(p, SoundEvents.PLAYER_ATTACK_STRONG, 0.8F, 0.5F);
            sound(p, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.0F, 0.5F);
            p.serverLevel().sendParticles(ParticleTypes.SPLASH, p.getX(), p.getY() + 0.1, p.getZ(), 40, 0.5, 0.05, 0.5, 0.1);
        }
        if (t == 52) sound(p, SoundEvents.CONDUIT_AMBIENT, 1.0F, 0.7F);
        if (t == 102) {      // 匣が完成する
            sound(p, SoundEvents.CONDUIT_ACTIVATE, 0.8F, 1.5F);
            sound(p, SoundEvents.AMETHYST_CLUSTER_PLACE, 1.0F, 0.6F);
        }
        if (t == 113) sound(p, SoundEvents.AMBIENT_UNDERWATER_EXIT, 0.6F, 1.5F);
    }

    private static void end(ServerPlayer p) {
        if (ACTIVE.remove(p.getUUID()) == null) return;
        send(p, new S2CMizuchiPacket(S2CMizuchiPacket.CLOSE, p.getId(), 0, 0, 0, 0, 0F));
        sound(p, SoundEvents.CONDUIT_DEACTIVATE, 0.8F, 1.4F);
        sound(p, SoundEvents.PLAYER_SPLASH, 0.8F, 0.8F);
    }

    // ------------------------------------------------------------------ 毎 tick

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Active a = ACTIVE.get(p.getUUID());
        if (a == null) return;
        if (!p.isAlive() || p.isSpectator()) {
            end(p);
            return;
        }
        if (a.movie > 0) {
            tickMovie(p, a);
            a.movie--;
            return;
        }
        if (UltimateManager.isFrozen(p)) return;    // 止まった時の中
        if (a.parryCool > 0) a.parryCool--;
        a.ticks++;
        a.rain = MizuchiRainManager.raining(p);
        a.energy -= a.rain ? DRAIN * MizuchiRainManager.BOX_COST : DRAIN;
        if (a.guardCool > 0) a.guardCool--;

        boolean guard = CombatManager.guarding(p);
        if (guard != a.guard) {
            a.guard = guard;
            send(p, new S2CMizuchiPacket(S2CMizuchiPacket.GUARD, p.getId(), guard ? 1 : 0, 0, 0, 0, 0F));
            sound(p, guard ? SoundEvents.AMBIENT_UNDERWATER_ENTER : SoundEvents.AMBIENT_UNDERWATER_EXIT, 0.7F, guard ? 1.5F : 1.6F);
            if (guard) a.pending.clear();
            else a.next = Math.max(a.next, 8);
        }
        if (!a.pending.isEmpty()) {
            List<Pending> due = new ArrayList<>();
            a.pending.removeIf(q -> q.at <= a.ticks && due.add(q));
            for (Pending q : due) hit(p, a, q);
        }
        if (!guard && --a.next <= 0) a.next = attack(p, a);

        if (a.energy <= 0) {
            end(p);
            return;
        }
        if (a.spent || a.ticks % 20 == 0) {
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p),
                    new S2CMizuchiPacket(S2CMizuchiPacket.ENERGY, p.getId(), a.spent ? 1 : 0, 0, 0, 0, a.energy));
            a.spent = false;
        }
    }

    // ------------------------------------------------------------------ 攻撃

    private static boolean isTarget(ServerPlayer p, LivingEntity e) {
        if (!MeishiTechs.isFoe(p, e) || e.isInvulnerable()) return false;
        // 怒っていない中立の生き物（エンダーマン・ゾンビピグリンなど）は襲わない
        if (e instanceof NeutralMob n && !n.isAngryAt(p) && !(e instanceof Mob m && m.getTarget() == p)) return false;
        return distance(p, e) <= RANGE && p.hasLineOfSight(e);
    }

    /** 目から、相手の体のいちばん近い所まで */
    private static double distance(ServerPlayer p, LivingEntity e) {
        return p.getEyePosition().distanceTo(near(p.getEyePosition(), e.getBoundingBox()));
    }

    private static Vec3 near(Vec3 v, AABB b) {
        return new Vec3(Mth.clamp(v.x, b.minX, b.maxX), Mth.clamp(v.y, b.minY, b.maxY), Mth.clamp(v.z, b.minZ, b.maxZ));
    }

    /** 狙う所: 体の真ん中（大きな相手なら、近い側の表面より少し中） */
    private static Vec3 aim(ServerPlayer p, LivingEntity e) {
        Vec3 c = e.getBoundingBox().getCenter(), n = near(p.getEyePosition(), e.getBoundingBox());
        Vec3 d = c.subtract(n);
        double l = d.length();
        return l < 0.6 ? c : n.add(d.scale(0.6 / l));
    }

    /** 攻撃を出す。次までの tick 数を返す */
    private static int attack(ServerPlayer p, Active a) {
        ServerLevel sl = p.serverLevel();
        List<LivingEntity> foes = sl.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(RANGE + 1), e -> isTarget(p, e));
        if (foes.isEmpty()) return 4;
        // 主を狙っている敵を先に、近い順
        foes.sort(Comparator.comparingDouble(e -> distance(p, e) - (e instanceof Mob m && m.getTarget() == p ? 4 : 0)));
        LivingEntity first = foes.get(0);
        Vec3 aim = aim(p, first), off = aim.subtract(first.position());
        Vec3 dir = aim.subtract(p.position()).multiply(1, 0, 1);
        double len = dir.length();
        List<LivingEntity> group = new ArrayList<>();
        if (len > 0.5) for (LivingEntity e : foes) {
            Vec3 d = e.position().subtract(p.position()).multiply(1, 0, 1);
            double l = d.length();
            if (Math.abs(e.getY(0.5) - aim.y) < 2.0 && l < len + 2 && (l < 0.5 || d.dot(dir) / (l * len) > 0.42)) group.add(e);
            if (group.size() >= 6) break;
        }
        if (group.size() >= 2 && p.getRandom().nextFloat() < 0.65F) {
            float turn = p.getRandom().nextBoolean() ? 1.05F : -1.05F;
            send(p, new S2CMizuchiPacket(S2CMizuchiPacket.SWEEP, p.getId(), first.getId(), off.x, off.y, off.z, turn));
            for (LivingEntity e : group) a.pending.add(new Pending(a.ticks + REACH + 1, e.getId(), a.damage * 0.5F + a.level * 0.6F, true));
            sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 0.7F);
            sound(p, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 0.45F, 1.5F);
            return 22 - a.level;
        }
        send(p, new S2CMizuchiPacket(S2CMizuchiPacket.SPEAR, p.getId(), first.getId(), off.x, off.y, off.z, p.getRandom().nextFloat() * 2F - 1F));
        a.pending.add(new Pending(a.ticks + REACH, first.getId(), a.damage * 0.65F + a.level, false));
        sound(p, SoundEvents.TRIDENT_THROW, 0.6F, 1.5F);
        sound(p, SoundEvents.BUCKET_EMPTY, 0.6F, 1.6F);
        return 18 - a.level;
    }

    private static void hit(ServerPlayer p, Active a, Pending q) {
        ServerLevel sl = p.serverLevel();
        if (!(sl.getEntity(q.target) instanceof LivingEntity t) || !t.isAlive() || distance(p, t) > RANGE + 3) return;
        t.invulnerableTime = 0;     // 主の斬撃と重なっても、どちらも通る
        boolean ok = t.hurt(p.damageSources().playerAttack(p), a.rain ? q.damage * MizuchiRainManager.BOX_POWER : q.damage);
        t.invulnerableTime = 0;
        if (!ok) return;
        a.spend(q.sweep ? COST_SWEEP : COST_SPEAR);
        Vec3 c = aim(p, t);
        sl.sendParticles(ParticleTypes.SPLASH, c.x, c.y, c.z, 14, 0.2, 0.25, 0.2, 0.15);
        sl.sendParticles(ParticleTypes.CRIT, c.x, c.y, c.z, 5, 0.15, 0.2, 0.15, 0.2);
        sl.playSound(null, c.x, c.y, c.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.6F, q.sweep ? 1.2F : 1.5F);
        sl.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.35F, 1.7F);
    }

    // ------------------------------------------------------------------ 防御

    /** 水で受け止められる攻撃か（落下・窒息・空腹・毒などは防げない） */
    private static boolean blockable(DamageSource s) {
        if (s.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || s.is(DamageTypeTags.IS_FALL)) return false;
        return s.getEntity() != null || s.getDirectEntity() != null || s.getSourcePosition() != null
                || s.is(DamageTypeTags.IS_FIRE) || s.is(DamageTypeTags.IS_FREEZING);
    }

    /** 弾き（CombatEvents・HIGH）の後: ガード中の攻撃は、向きを問わず水の殻が受け止める */
    @SubscribeEvent(priority = EventPriority.NORMAL, receiveCanceled = true)
    public static void onAttacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Active a = ACTIVE.get(p.getUUID());
        if (a == null || a.movie > 0) return;
        if (event.isCanceled()) {
            // 弾いた: 水は減らないが、殻が波打って、軽い水音が鳴る
            if (a.guard && a.parryCool == 0 && CombatManager.guarding(p) && blockable(event.getSource())) {
                a.parryCool = 4;
                struck(p, event, ModSounds.MIZUCHI_PARRY.get());
            }
            return;
        }
        if (a.energy <= 0 || !a.guard || !CombatManager.guarding(p) || !blockable(event.getSource())) return;
        event.setCanceled(true);
        if (a.guardCool > 0) return;        // 溶岩のように毎 tick 来る攻撃は、まとめて 1 回分
        a.guardCool = 8;
        a.spend(Math.min(COST_GUARD_MAX, COST_GUARD + event.getAmount() * COST_GUARD_PER_DAMAGE));
        struck(p, event, ModSounds.MIZUCHI_GUARD.get());
        // 殴ってきた相手は、水の弾みで少し押し返す
        if (event.getSource().getEntity() instanceof LivingEntity le && le == event.getSource().getDirectEntity())
            le.knockback(0.45, p.getX() - le.getX(), p.getZ() - le.getZ());
    }

    /** 殻の、攻撃を受けた所が波打って、しぶきと水音が上がる */
    private static void struck(ServerPlayer p, LivingAttackEvent event, SoundEvent water) {
        Entity from = event.getSource().getDirectEntity() != null ? event.getSource().getDirectEntity() : event.getSource().getEntity();
        Vec3 src = from != null ? new Vec3(from.getX(), from.getY(0.6), from.getZ()) : event.getSource().getSourcePosition();
        Vec3 d = src == null ? new Vec3(0, -1, 0) : src.subtract(p.position().add(0, 1, 0));
        d = d.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : d.normalize();
        Vec3 at = new Vec3(d.x * 0.84, 1.0 + Mth.clamp(d.y, -0.9, 0.9) * 1.1, d.z * 0.84);
        send(p, new S2CMizuchiPacket(S2CMizuchiPacket.HIT, p.getId(), 0, at.x, at.y, at.z, event.getAmount()));
        p.serverLevel().sendParticles(ParticleTypes.SPLASH, p.getX() + at.x * 1.15, p.getY() + at.y, p.getZ() + at.z * 1.15, 16, 0.15, 0.2, 0.15, 0.1);
        sound(p, water, 1.0F, 0.94F + p.getRandom().nextFloat() * 0.14F);
    }

    /** ガードしていない時に攻撃を受けた: 水が少し飛び散る */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0 || !(event.getEntity() instanceof ServerPlayer p) || !blockable(event.getSource())) return;
        Active a = ACTIVE.get(p.getUUID());
        if (a != null) a.spend(Math.min(COST_HURT_MAX, COST_HURT + event.getAmount() * COST_HURT_PER_DAMAGE));
    }

    // ------------------------------------------------------------------ 通信・後始末

    private static void send(ServerPlayer p, S2CMizuchiPacket pk) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), pk);
    }

    private static void sound(ServerPlayer p, SoundEvent s, float v, float pitch) {
        p.serverLevel().playSound(null, p.getX(), p.getY() + 1, p.getZ(), s, SoundSource.PLAYERS, v, pitch);
    }

    private static void show(ServerPlayer p, Active a, ServerPlayer viewer) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer), new S2CMizuchiPacket(S2CMizuchiPacket.OPEN, p.getId(), 1, 0, 0, 0, a.energy));
        if (a.guard) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer), new S2CMizuchiPacket(S2CMizuchiPacket.GUARD, p.getId(), 1, 0, 0, 0, 0F));
    }

    @SubscribeEvent
    public static void onTracking(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof ServerPlayer t) || !(event.getEntity() instanceof ServerPlayer viewer)) return;
        Active a = ACTIVE.get(t.getUUID());
        if (a != null) show(t, a, viewer);
    }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Active a = ACTIVE.get(p.getUUID());
        if (a == null) return;
        a.pending.clear();
        a.movie = 0;        // ムービーの途中なら打ち切る（前の世界の位置へ引き戻さない）
        show(p, a, p);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) ACTIVE.remove(p.getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
    }
}
