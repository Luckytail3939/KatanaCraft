package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.ShidenItem;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CRaieiPacket;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 奥義「紫電・雷影乱舞」（サーバー側）。
 *  ロックオンした敵1体へ。本体は空へ舞い上がり、雷の杭を3本投げて敵を縛り、
 *  体から分身を5体呼び出して順に斬り込ませ（分身は敵を通り抜けて止まる）、最後に本体と分身で一斉に斬りかかる。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class RaieiManager {
    private RaieiManager() {}

    static final class Active {
        final RaieiPlan plan;
        final int level;
        final LivingEntity target;
        final java.util.Set<Long> erupted = new java.util.HashSet<>();
        int tick;
        Active(RaieiPlan plan, int level, LivingEntity target) {
            this.plan = plan;
            this.level = level;
            this.target = target;
        }
    }

    private static final Map<UUID, Active> ACTIVE = new ConcurrentHashMap<>();

    public static boolean isActive(Entity e) {
        return !e.level().isClientSide && ACTIVE.containsKey(e.getUUID());
    }

    public static boolean canStart(ServerPlayer p) {
        ItemStack st = p.getMainHandItem();
        CombatState s = CombatManager.get(p);
        return p.isAlive() && !p.isSpectator() && !UltimateManager.isBusy(p)
                && !JinraiManager.isActive(p) && !ChikuraiManager.isActive(p) && !RaikyoManager.isActive(p)
                && st.getItem() instanceof luckytail.katanacraft.item.KatanaItem && KatanaSoul.isActive(st, KatanaTechnique.RAIEI)
                && KatanaSoul.stars(st) >= KatanaTechnique.RAIEI.starCost
                && s.ultGauge >= CombatManager.ULT_GAUGE_MAX
                && !p.hasEffect(ModEffects.GUARD_BREAK.get());
    }

    public static void tryStart(ServerPlayer p, int[] lockIds) {
        if (!canStart(p)) return;
        ServerLevel sl = p.serverLevel();
        LivingEntity target = null;
        for (int id : lockIds) {
            if (sl.getEntity(id) instanceof LivingEntity e && e != p && e.isAlive() && !(e instanceof Player)
                    && e.distanceToSqr(p) < UltimateManager.LOCK_RANGE * UltimateManager.LOCK_RANGE) {
                target = e;
                break;
            }
        }
        if (target == null) {
            p.displayClientMessage(Component.translatable("message.katanacraft.raiei.no_lock"), true);
            return;
        }
        Vec3 enemy = target.position();
        Vec3 h = new Vec3(p.getX() - enemy.x, 0, p.getZ() - enemy.z);
        h = h.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : h.normalize();
        // 一斉攻撃の後、敵の向こう側へ降り立つ
        Vec3 land = ground(sl, enemy.subtract(h.scale(target.getBbWidth() * 0.5 + 2.5)).add(0, 2, 0), 8);
        RaieiPlan plan = new RaieiPlan(target.getId(), p.position(), enemy, target.getBbHeight(), land);

        ItemStack st = p.getMainHandItem();
        KatanaSoul.setStars(st, KatanaSoul.stars(st) - KatanaTechnique.RAIEI.starCost);
        luckytail.katanacraft.enchant.KatanaEnchants.refundStars(p, st, KatanaTechnique.RAIEI.starCost);
        CombatState s = CombatManager.get(p);
        s.ultGauge = 0F;
        s.dirty = true;
        ACTIVE.put(p.getUUID(), new Active(plan, KatanaSoul.level(st), target));
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), new S2CRaieiPacket(p.getId(), plan));

        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.8F, 1.4F);
    }

    private static Vec3 ground(ServerLevel sl, Vec3 from, int depth) {
        BlockPos.MutableBlockPos b = BlockPos.containing(from).mutable();
        for (int i = 0; i < depth; i++) {
            if (!sl.getBlockState(b.below()).getCollisionShape(sl, b.below()).isEmpty()) return new Vec3(from.x, b.getY(), from.z);
            b.move(0, -1, 0);
        }
        return from.subtract(0, 2, 0);
    }

    @SubscribeEvent
    public static void onPlayerTickJump(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Active a = ACTIVE.get(p.getUUID());
        if (a == null || a.tick != RaieiPlan.JUMP_PREP) return;
        // 溜めから跳び上がる
        ServerLevel sl = p.serverLevel();
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.5F, 1.8F);
        sl.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 0.1, p.getZ(), 14, 0.6, 0.05, 0.6, 0.15);
        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY() + 0.2, p.getZ(), 30, 0.6, 0.1, 0.6, 0.5);
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Active a = ACTIVE.get(p.getUUID());
        if (a == null) return;
        if (!p.isAlive()) {
            finish(p);
            return;
        }
        RaieiPlan plan = a.plan;
        int t = ++a.tick;
        ServerLevel sl = p.serverLevel();
        LivingEntity e = a.target;

        if (t <= plan.landEnd) {
            Vec3 pos = plan.playerPos(t);
            Vec3 f = plan.facing(t);
            p.moveTo(pos.x, pos.y, pos.z, (float) (Math.atan2(-f.x, f.z) * 180 / Math.PI), 0F);
            p.setDeltaMovement(Vec3.ZERO);
            p.fallDistance = 0F;
            // 位置を確定させないと、技の後に発動した場所へ戻されてしまう（GokuManager と同じ）
            p.connection.resetPosition();
            sl.getChunkSource().move(p);
        }
        if (t == plan.landEnd + 1) {
            // 降り立った場所を、演出のカメラのうちにクライアントとも合わせておく
            Vec3 at = plan.playerPos(plan.landEnd);
            p.connection.teleport(at.x, at.y, at.z, p.getYRot(), 0F);
            p.connection.resetPosition();
        }
        // 敵はロックオンした場所に縛られる
        if (e.isAlive() && t <= plan.burst) {
            e.moveTo(plan.enemy.x, plan.enemy.y, plan.enemy.z, e.getYRot(), e.getXRot());
            e.setDeltaMovement(Vec3.ZERO);
            if (e instanceof Mob m) m.getNavigation().stop();
        }
        Vec3 c = plan.center();
        // 雷の杭
        for (int i = 0; i < RaieiPlan.STAKES; i++) {
            if (t == RaieiPlan.STAKE_FIRST - RaieiPlan.PORTAL_LEAD && i == 0) {
                // 刀を掲げると、空に門が開く
                sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.2F, 0.6F);
                sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENDER_EYE_DEATH, SoundSource.PLAYERS, 1.0F, 0.7F);
            }
            if (t == RaieiPlan.stakeThrow(i)) {
                Vec3 o = plan.portal[i];
                sl.playSound(null, o.x, o.y, o.z, SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 1.4F, 0.7F);
                sl.playSound(null, o.x, o.y, o.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 0.8F, 1.4F);
            }
            if (t == RaieiPlan.stakeHit(i)) {
                Vec3 at = plan.stakeEnd[i];
                if (e.isAlive()) hit(p, e, 4F + a.level);
                sl.playSound(null, at.x, at.y, at.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1.3F, 0.7F);
                sl.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.9F, 1.5F);
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 30, 0.3, 0.3, 0.3, 0.5);
            }
        }
        // 分身
        for (int k = 0; k < RaieiPlan.CLONES; k++) {
            int s = RaieiPlan.cloneStart(k);
            if (t == s) {
                Vec3 at = plan.spawn[k];
                sl.playSound(null, at.x, at.y, at.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.0F, 1.3F + k * 0.08F);
            }
            if (t == s + RaieiPlan.CLONE_APPEAR) {
                Vec3 at = plan.spawn[k];
                sl.playSound(null, at.x, at.y, at.z, SoundEvents.TRIDENT_RIPTIDE_1, SoundSource.PLAYERS, 1.0F, 1.5F);
            }
            if (t == RaieiPlan.cloneHit(k)) {
                if (e.isAlive()) hit(p, e, 5F + a.level);
                sl.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.2F, 0.9F + k * 0.06F);
                sl.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 1.2F);
                sl.sendParticles(ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 1, 0, 0, 0, 0);
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 25, 0.4, 0.5, 0.4, 0.6);
            }
        }
        // 一斉攻撃
        if (t == plan.finalStart) {
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.2F, 2.0F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.TRIDENT_RIPTIDE_3, SoundSource.PLAYERS, 1.2F, 1.4F);
        }
        // 分身が滑った跡の地面が、手前から順に爆ぜる（地面爆破）
        for (int k = 0; k < RaieiPlan.CLONES; k++) {
            java.util.List<Vec3> pts = plan.eruptPoints(k);
            for (int j = 0; j < pts.size(); j++) {
                if (t != RaieiPlan.eruptTick(k, j)) continue;
                Vec3 q = pts.get(j);
                sl.sendParticles(ParticleTypes.EXPLOSION, q.x, q.y + 0.3, q.z, 1, 0.1, 0.1, 0.1, 0);
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, q.x, q.y + 0.4, q.z, 14, 0.3, 0.5, 0.3, 0.4);
                if (j % 2 == 0) sl.playSound(null, q.x, q.y, q.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.45F, 1.5F + j * 0.05F);
                for (LivingEntity o : sl.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(q, q).inflate(1.4, 1.2, 1.4),
                        o -> o != p && o.isAlive() && !(o instanceof Player) && (o == e || o instanceof net.minecraft.world.entity.monster.Enemy))) {
                    if (a.erupted.add(o.getId() * 31L + k)) hit(p, o, 3F + a.level * 0.5F);
                }
            }
        }
        if (t == plan.finalHit) {
            if (e.isAlive()) hit(p, e, 8F + a.level);
            for (LivingEntity o : sl.getEntitiesOfClass(LivingEntity.class, e.getBoundingBox().inflate(3.5),
                    o -> o != p && o != e && o.isAlive() && !(o instanceof Player) && o instanceof net.minecraft.world.entity.monster.Enemy)) {
                hit(p, o, 6F + a.level);
            }
            sl.playSound(null, c.x, c.y, c.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 2.0F, 1.0F);
            sl.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.2F, 1.2F);
            sl.sendParticles(ParticleTypes.FLASH, c.x, c.y, c.z, 2, 0.3, 0.3, 0.3, 0);
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 150, 1.5, 1.5, 1.5, 0.9);
            sl.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 2, 0.4, 0.4, 0.4, 0);
        }
        // 斬撃の線が一気に爆ぜる（後から斬れる）
        if (t == plan.burst) {
            if (e.isAlive()) hit(p, e, 12F + 3F * a.level);
            for (LivingEntity o : sl.getEntitiesOfClass(LivingEntity.class, e.getBoundingBox().inflate(8.0),
                    o -> o != p && o != e && o.isAlive() && !(o instanceof Player) && o instanceof net.minecraft.world.entity.monster.Enemy)) {
                hit(p, o, 6F + a.level);
            }
            sl.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 2.0F, 0.8F);
            sl.playSound(null, c.x, c.y, c.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 2.0F, 0.8F);
            sl.playSound(null, c.x, c.y, c.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 2.0F, 0.6F);
            sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 1, 0, 0, 0, 0);
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 200, 3.0, 1.5, 3.0, 1.0);
            if (e.isAlive()) {
                Vec3 push = e.position().subtract(plan.sky).multiply(1, 0, 1);
                if (push.lengthSqr() > 1e-4) e.knockback(0.8, -push.x, -push.z);
            }
        }
        if (t == plan.landEnd) {
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE, SoundSource.PLAYERS, 1.0F, 1.3F);
        }
        if (t >= plan.total) finish(p);
    }

    /** 縛られた敵は動けない */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (ACTIVE.isEmpty() || e.level().isClientSide || !e.isAlive() || e instanceof Player) return;
        for (Active a : ACTIVE.values()) {
            if (a.target == e && a.tick < a.plan.burst) {
                event.setCanceled(true);
                return;
            }
        }
    }

    private static void hit(ServerPlayer p, LivingEntity e, float dmg) {
        e.invulnerableTime = 0;
        e.hurt(p.damageSources().playerAttack(p), dmg);
    }

    private static void finish(ServerPlayer p) {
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
