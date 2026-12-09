package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.BrokenKatanaItem;
import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CShinkokuPacket;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 奥義「神刻断ち」（サーバー側）。筋書きは ShinkokuPlan。
 *  - 神格中・刻断ちを会得した刀・魂 SHINKOKU_SOUL 以上で撃てる
 *  - 撃った瞬間に魂をすべて使い、終わると刀の耐久も尽きて折れる（折れた刀は再鍛造の素材になる）
 *  - 時が止まっている間の斬撃は、時が動き出した瞬間にまとめて届く
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class ShinkokuManager {
    private ShinkokuManager() {}

    /** 分身の一太刀・亀裂に触れた時・大爆発（中心）の威力 */
    public static final float CLONE_HIT = 12F, RIFT_TOUCH = 4F, BLAST = 100F;

    private static final class Cast {
        final ServerPlayer p;
        final ShinkokuPlan plan;
        final Map<Integer, Vec3> frozen = new HashMap<>();
        final Map<Integer, Float> pending = new HashMap<>();
        int t;
        Cast(ServerPlayer p, ShinkokuPlan plan) { this.p = p; this.plan = plan; }
    }

    private static final Map<UUID, Cast> CASTS = new ConcurrentHashMap<>();
    /** 止まっている者（entity id） */
    private static final Set<Integer> FROZEN = ConcurrentHashMap.newKeySet();

    public static boolean isActive(Entity e) {
        return CASTS.containsKey(e.getUUID());
    }

    public static boolean canStart(ServerPlayer p) {
        ItemStack st = p.getMainHandItem();
        return p.isAlive() && !p.isSpectator() && !CASTS.containsKey(p.getUUID())
                && p.hasEffect(ModEffects.DIVINITY.get())
                && st.getItem() instanceof KatanaItem && KatanaSoul.learned(st, KatanaTechnique.SHINKOKU)
                && KatanaSoul.points(st) >= KatanaTechnique.SHINKOKU_SOUL
                && CombatManager.get(p).ultGauge >= CombatManager.ULT_GAUGE_MAX
                && !UltimateManager.isBusy(p) && !JinraiManager.isActive(p);
    }

    public static void tryStart(ServerPlayer p, int targetId) {
        if (!canStart(p)) return;
        ServerLevel sl = p.serverLevel();
        Vec3 fwd = Vec3.directionFromRotation(0, p.getYRot());
        Vec3 center = p.position().add(fwd.scale(16));
        Entity t = targetId >= 0 ? sl.getEntity(targetId) : null;
        if (t instanceof LivingEntity && t.isAlive() && t.distanceToSqr(p) < 64 * 64) center = t.position();
        ShinkokuPlan plan = new ShinkokuPlan(p.position(), p.getYRot(), center, p.getRandom().nextLong());
        Cast c = new Cast(p, plan);
        CASTS.put(p.getUUID(), c);
        // 魂をすべて使う（会得した技・特性・系譜は残る）
        ItemStack st = p.getMainHandItem();
        KatanaSoul.getOrCreate(st).putInt("Points", 0);
        KatanaSoul.setStars(st, 0);
        CombatState s = CombatManager.get(p);
        s.ultGauge = 0F;
        s.dirty = true;
        // 時を止める
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(ShinkokuPlan.RADIUS),
                e -> e != p && e.isAlive() && !(e instanceof Player))) {
            c.frozen.put(e.getId(), e.position());
            FROZEN.add(e.getId());
            e.setDeltaMovement(Vec3.ZERO);
        }
        send(p, S2CShinkokuPacket.start(p.getId(), plan));
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 2.0F, 0.5F);
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 2.0F, 0.4F);
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 0.4F, 1.8F);
    }

    // ------------------------------------------------------------------ 毎tick

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || CASTS.isEmpty()) return;
        for (Cast c : CASTS.values()) tick(c);
    }

    private static void tick(Cast c) {
        ServerPlayer p = c.p;
        if (!p.isAlive() || p.isRemoved() || p.hasDisconnected()) {
            finish(c, false);
            return;
        }
        c.t++;
        int t = c.t;
        ShinkokuPlan plan = c.plan;
        ServerLevel sl = p.serverLevel();
        // 本体はその場に
        p.setDeltaMovement(0, Math.min(0, p.getDeltaMovement().y), 0);
        p.hurtMarked = true;
        // 止まっている者は動かない
        if (t < ShinkokuPlan.RESUME) {
            for (Map.Entry<Integer, Vec3> e : c.frozen.entrySet()) {
                Entity en = sl.getEntity(e.getKey());
                if (en == null) continue;
                en.setDeltaMovement(Vec3.ZERO);
                if (en.position().distanceToSqr(e.getValue()) > 0.01) en.teleportTo(e.getValue().x, e.getValue().y, e.getValue().z);
            }
            // 範囲の飛び道具も止める
            for (Projectile pr : sl.getEntitiesOfClass(Projectile.class, new AABB(plan.center, plan.center).inflate(ShinkokuPlan.RADIUS))) {
                pr.setDeltaMovement(Vec3.ZERO);
                pr.setNoGravity(true);
            }
        }
        // 分身の斬撃（止まった時の中なので、ダメージは時が動き出すまで貯まる）
        for (int i = 0; i < ShinkokuPlan.count(); i++) {
            if (t != plan.startT[i] + ShinkokuPlan.DASH / 2) continue;
            Vec3 a = plan.from[i], b = plan.to[i];
            for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, new AABB(a, b).inflate(4.5), e -> foe(p, e))) {
                if (segDist(le.position().add(0, le.getBbHeight() * 0.5, 0), a, b) > 4.5 + le.getBbWidth() * 0.5) continue;
                c.pending.merge(le.getId(), CLONE_HIT, Float::sum);
                if (!c.frozen.containsKey(le.getId())) {   // 範囲の外から来た者も止める
                    c.frozen.put(le.getId(), le.position());
                    FROZEN.add(le.getId());
                }
            }
            // 斬撃の音（遠くのカメラにも届くように大きく）・雷鳴
            Vec3 mid = a.add(b).scale(0.5);
            sl.playSound(null, mid.x, mid.y, mid.z, luckytail.katanacraft.registry.ModSounds.CLONE_SLASH.get(), SoundSource.PLAYERS, 4.0F, 0.85F + (i % 5) * 0.08F);
            sl.playSound(null, mid.x, mid.y, mid.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 3.0F, 1.1F + (i % 4) * 0.1F);
            if (i % 2 == 0) sl.playSound(null, a.x, a.y, a.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 3.0F, 1.3F + (i % 4) * 0.1F);
            if (i % 6 == 0) sl.playSound(null, a.x, a.y, a.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 2.0F, 1.4F);
        }
        if (t == ShinkokuPlan.RISE) {
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 3.0F, 0.5F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 3.0F, 0.6F);
        }
        if (t == ShinkokuPlan.SLASH + 2) {
            Vec3 m = plan.riftMid();
            sl.playSound(null, m.x, m.y, m.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 6.0F, 0.5F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 4.0F, 0.5F);
        }
        if (t == ShinkokuPlan.RIFT) {
            Vec3 m = plan.riftMid();
            sl.playSound(null, m.x, m.y, m.z, SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 4.0F, 0.6F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), luckytail.katanacraft.registry.ModSounds.RIFT_SHATTER.get(), SoundSource.PLAYERS, 3.0F, 0.8F);
        }
        if (t == ShinkokuPlan.RESUME) resume(c, sl);
        if (t > ShinkokuPlan.RESUME && t < ShinkokuPlan.BOOM) swallow(c, sl, t);
        if (t == ShinkokuPlan.BOOM) boom(c, sl);
        if (t >= ShinkokuPlan.END) finish(c, true);
    }

    /** 時が動き出す: 貯まった斬撃がまとめて届く */
    private static void resume(Cast c, ServerLevel sl) {
        ServerPlayer p = c.p;
        for (int id : c.frozen.keySet()) FROZEN.remove(id);
        for (Map.Entry<Integer, Float> e : c.pending.entrySet()) {
            if (!(sl.getEntity(e.getKey()) instanceof LivingEntity le) || !le.isAlive()) continue;
            le.invulnerableTime = 0;
            le.hurt(p.damageSources().indirectMagic(p, p), e.getValue());
            sl.sendParticles(ParticleTypes.SWEEP_ATTACK, le.getX(), le.getY(0.5), le.getZ(), 6, 0.6, 0.6, 0.6, 0);
            sl.sendParticles(ParticleTypes.END_ROD, le.getX(), le.getY(0.5), le.getZ(), 20, 0.5, 0.7, 0.5, 0.25);
        }
        for (Projectile pr : sl.getEntitiesOfClass(Projectile.class, new AABB(c.plan.center, c.plan.center).inflate(ShinkokuPlan.RADIUS))) {
            pr.setNoGravity(false);
        }
        Vec3 m = c.plan.center;
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), luckytail.katanacraft.registry.ModSounds.TIME_RESUME_EXPLOSION.get(), SoundSource.PLAYERS, 3.0F, 1.0F);
        sl.playSound(null, m.x, m.y, m.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 4.0F, 0.5F);
        sl.playSound(null, m.x, m.y, m.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 4.0F, 0.5F);
        sl.playSound(null, m.x, m.y, m.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 4.0F, 0.6F);
    }

    /** 亀裂がすべてを吸い込む */
    private static void swallow(Cast c, ServerLevel sl, int t) {
        ServerPlayer p = c.p;
        ShinkokuPlan plan = c.plan;
        float w = ShinkokuPlan.riftWidth(t);
        double reach = 140;
        AABB box = new AABB(plan.riftMid(), plan.riftMid()).inflate(ShinkokuPlan.RIFT_HALF + 10, 100, ShinkokuPlan.RIFT_HALF + 10);
        for (Entity e : sl.getEntities((Entity) null, box, x -> x != p && x.isAlive()
                && ((x instanceof LivingEntity le && !(x instanceof Player)) || x instanceof ItemEntity || x instanceof Projectile))) {
            Vec3 q = e.position().add(0, e.getBbHeight() * 0.5, 0);
            Vec3 n = plan.riftMid(); // 亀裂の真ん中へ
            Vec3 d = n.subtract(q);
            double dist = d.length();
            if (dist > reach || dist < 1e-3) continue;
            double pull = 0.3 + 0.7 * (1 - dist / reach);
            Vec3 v = e.getDeltaMovement().scale(0.6).add(d.normalize().scale(pull));
            e.setDeltaMovement(v);
            e.hurtMarked = true;
            e.fallDistance = 0;
            if (e instanceof LivingEntity le && dist < w + 3 && t % 5 == 0) {
                le.invulnerableTime = 0;
                le.hurt(p.damageSources().indirectMagic(p, p), RIFT_TOUCH);
            }
        }
        if (t % 6 == 0) {
            Vec3 m = plan.riftMid();
            sl.playSound(null, m.x, m.y, m.z, SoundEvents.PORTAL_AMBIENT, SoundSource.PLAYERS, 3.0F, 0.5F);
        }
        if (t == ShinkokuPlan.COLLAPSE) {
            Vec3 m = plan.riftMid();
            sl.playSound(null, m.x, m.y, m.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 4.0F, 0.4F);
        }
    }

    /** 一点が爆ぜる */
    private static void boom(Cast c, ServerLevel sl) {
        ServerPlayer p = c.p;
        Vec3 m = c.plan.riftMid();
        Vec3 ground = new Vec3(m.x, c.plan.center.y + 1, m.z);
        for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, new AABB(ground, ground).inflate(ShinkokuPlan.BLAST_R + 30),
                e -> foe(p, e))) {
            double d = Math.min(le.position().distanceTo(ground), le.position().distanceTo(m));
            if (d > ShinkokuPlan.BLAST_R) continue;
            float dmg = (float) (BLAST * (1.0 - 0.6 * d / ShinkokuPlan.BLAST_R));
            le.invulnerableTime = 0;
            le.hurt(p.damageSources().indirectMagic(p, p), dmg);
            Vec3 push = le.position().subtract(ground);
            if (push.lengthSqr() < 1e-4) push = new Vec3(0, 1, 0);
            le.setDeltaMovement(push.normalize().scale(3.2).add(0, 1.3, 0));
            le.hurtMarked = true;
            le.setSecondsOnFire(6);
        }
        for (int i = 0; i < 16; i++) {
            double a = i / 16.0 * Math.PI * 2, r = i % 2 == 0 ? 8 : 18;
            sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, ground.x + Math.cos(a) * r, ground.y + 1, ground.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, ground.x, ground.y + 1, ground.z, 3, 2, 2, 2, 0);
        sl.sendParticles(ParticleTypes.FLASH, m.x, m.y, m.z, 3, 2, 2, 2, 0);
        sl.sendParticles(ParticleTypes.END_ROD, ground.x, ground.y + 2, ground.z, 300, 6, 4, 6, 0.9);
        for (float pitch : new float[] {0.4F, 0.5F, 0.7F}) {
            sl.playSound(null, ground.x, ground.y, ground.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 8.0F, pitch);
        }
        sl.playSound(null, ground.x, ground.y, ground.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 8.0F, 0.4F);
        sl.playSound(null, ground.x, ground.y, ground.z, SoundEvents.WITHER_DEATH, SoundSource.PLAYERS, 1.2F, 0.5F);
    }

    /** 終わり: 刀が折れ、神格が切れる */
    private static void finish(Cast c, boolean complete) {
        CASTS.remove(c.p.getUUID());
        for (int id : c.frozen.keySet()) FROZEN.remove(id);
        ServerPlayer p = c.p;
        send(p, S2CShinkokuPacket.end(p.getId()));
        if (!p.isAlive()) return;
        ItemStack st = p.getMainHandItem();
        if (st.getItem() instanceof KatanaItem && !p.getAbilities().instabuild) {
            st.setDamageValue(st.getMaxDamage());
            ItemStack broken = BrokenKatanaItem.from(st);
            p.broadcastBreakEvent(EquipmentSlot.MAINHAND);
            p.setItemInHand(InteractionHand.MAIN_HAND, broken);
        }
        p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ANVIL_DESTROY, SoundSource.PLAYERS, 1.2F, 0.6F);
        p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.5F, 0.4F);
        p.displayClientMessage(Component.translatable("message.katanacraft.shinkoku.broken").withStyle(ChatFormatting.GOLD), false);
        p.removeEffect(ModEffects.DIVINITY.get()); // 神格が切れる（反動）
    }

    private static boolean foe(ServerPlayer p, LivingEntity e) {
        if (!e.isAlive() || e == p || e instanceof Player) return false;
        if (e instanceof net.minecraft.world.entity.OwnableEntity o && p.getUUID().equals(o.getOwnerUUID())) return false;
        return !e.isAlliedTo(p);
    }

    private static double segDist(Vec3 q, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double u = ab.lengthSqr() < 1e-6 ? 0 : Math.max(0, Math.min(1, q.subtract(a).dot(ab) / ab.lengthSqr()));
        return q.distanceTo(a.add(ab.scale(u)));
    }

    private static void send(ServerPlayer p, S2CShinkokuPacket pk) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), pk);
    }

    // ------------------------------------------------------------------ 止まった者・本体

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (!e.level().isClientSide && FROZEN.contains(e.getId())) event.setCanceled(true);
    }

    /** 撃っている間、本体は傷つかない。止まっている者は攻撃できない */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttack(LivingAttackEvent event) {
        if (CASTS.containsKey(event.getEntity().getUUID())) {
            event.setCanceled(true);
            return;
        }
        Entity src = event.getSource().getEntity();
        if (src != null && FROZEN.contains(src.getId())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Cast c = CASTS.get(event.getEntity().getUUID());
        if (c != null) finish(c, false);
    }
}
