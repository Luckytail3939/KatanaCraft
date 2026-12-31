package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.ShidenItem;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「紫電・蓄雷」（サーバー側）。
 *  ゲージが満ちた時、シフトで溜めてボタンで発動。周囲から電気を刀へ集め、八芒星を1つ灯す。
 *  集めきった瞬間（前後わずかな間）に攻撃を受けると、その攻撃を受け流し、周囲の敵へ雷を放つ。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class ChikuraiManager {
    private ChikuraiManager() {}

    /** 集めきる瞬間（ここで八芒星が灯る） */
    public static final int PEAK = 26;
    /** 「集めた瞬間」として攻撃を返せる間（1.5秒） */
    public static final int WINDOW_START = PEAK - 4, WINDOW_END = WINDOW_START + 30;
    /** 構えが解ける */
    public static final int END = WINDOW_END + 2;
    /** 雷を放つ範囲・数 */
    public static final double DISCHARGE_RANGE = 9;
    public static final int DISCHARGE_MAX = 8;

    private static final int STREAMS = 9;
    private static final UUID SLOW_ID = UUID.fromString("5f1c8e2a-6b3d-4e9f-a7c0-2d8b4f6e1a93");
    private static final DustParticleOptions VIOLET = new DustParticleOptions(new Vector3f(0.72F, 0.45F, 1F), 1.0F);
    private static final DustParticleOptions WHITE = new DustParticleOptions(new Vector3f(0.92F, 0.85F, 1F), 0.7F);

    static final class Active {
        final int level;
        final Vec3[] streams = new Vec3[STREAMS]; // 集める雷の出どころ（体からの相対位置）
        int ticks;
        boolean starGiven, discharged;
        Active(int level, RandomSource r) {
            this.level = level;
            for (int i = 0; i < STREAMS; i++) {
                float a = (i + r.nextFloat() * 0.6F) / STREAMS * Mth.TWO_PI;
                double d = 4.5 + r.nextDouble() * 2.5;
                streams[i] = new Vec3(Mth.cos(a) * d, 0.3 + r.nextDouble() * 2.6, Mth.sin(a) * d);
            }
        }
        boolean inWindow() {
            return ticks >= WINDOW_START && ticks <= WINDOW_END;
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
        return p.isAlive() && !p.isSpectator() && !isActive(p) && !UltimateManager.isBusy(p) && !JinraiManager.isActive(p) && !RaikyoManager.isActive(p)
                && st.getItem() instanceof luckytail.katanacraft.item.KatanaItem && KatanaSoul.isActive(st, KatanaTechnique.CHIKURAI)
                && KatanaSoul.stars(st) < KatanaSoul.MAX_STARS
                && s.ultGauge >= CombatManager.ULT_GAUGE_MAX
                && !p.hasEffect(ModEffects.GUARD_BREAK.get());
    }

    public static void tryStart(ServerPlayer p) {
        if (!canStart(p)) return;
        CombatState s = CombatManager.get(p);
        s.ultGauge = 0F;
        s.dirty = true;
        ACTIVE.put(p.getUUID(), new Active(KatanaSoul.level(p.getMainHandItem()), p.getRandom()));

        AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(SLOW_ID);
            speed.addTransientModifier(new AttributeModifier(SLOW_ID, "katanacraft_chikurai", -0.5, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
        ServerLevel sl = p.serverLevel();
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.9F, 1.6F);
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.7F, 1.3F);
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        shield(p, luckytail.katanacraft.network.S2CChikuraiPacket.START);
    }

    private static void end(ServerPlayer p) {
        Active a = ACTIVE.remove(p.getUUID());
        if (a == null) return;
        if (a.inWindow() && !a.discharged) shield(p, luckytail.katanacraft.network.S2CChikuraiPacket.CLOSE);
        AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(SLOW_ID);
        CombatManager.get(p).dirty = true;
    }

    // ------------------------------------------------------------------ 毎tick

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Active a = ACTIVE.get(p.getUUID());
        if (a == null) return;
        ItemStack st = p.getMainHandItem();
        if (!p.isAlive() || !(st.getItem() instanceof luckytail.katanacraft.item.KatanaItem) || UltimateManager.isBusy(p)) {
            end(p);
            return;
        }
        a.ticks++;
        ServerLevel sl = p.serverLevel();
        Vec3 core = p.position().add(0, 1.1, 0);

        if (a.ticks <= PEAK) {
            // 周りから刀へ、ジグザグに流れ込む雷
            float f = a.ticks / (float) PEAK;
            float e = f * f * (3F - 2F * f);
            for (int i = 0; i < STREAMS; i++) {
                Vec3 from = p.position().add(a.streams[i]);
                for (int k = 0; k < 2; k++) {
                    float g = Math.min(1F, e + k * 0.04F);
                    Vec3 at = from.lerp(core, g);
                    double j = 0.25 * (1F - g);
                    double x = at.x + (p.getRandom().nextDouble() - 0.5) * j;
                    double y = at.y + (p.getRandom().nextDouble() - 0.5) * j;
                    double z = at.z + (p.getRandom().nextDouble() - 0.5) * j;
                    sl.sendParticles(k == 0 ? ParticleTypes.ELECTRIC_SPARK : VIOLET, x, y, z, 1, 0, 0, 0, 0);
                }
            }
            if (a.ticks % 6 == 0) {
                sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIREWORK_ROCKET_TWINKLE_FAR, SoundSource.PLAYERS,
                        0.3F, 1.2F + f * 0.8F);
            }
        }

        if (a.ticks == WINDOW_END + 1 && !a.discharged) shield(p, luckytail.katanacraft.network.S2CChikuraiPacket.CLOSE);
        if (a.ticks == WINDOW_START) {
            shield(p, luckytail.katanacraft.network.S2CChikuraiPacket.OPEN);
            // 「集めた瞬間」が来る合図
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.2F, 1.8F);
        }

        if (a.ticks == PEAK && !a.starGiven) {
            a.starGiven = true;
            KatanaSoul.setStars(st, KatanaSoul.stars(st) + 1);
            CombatManager.get(p).dirty = true;
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.0F, 1.5F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.7F, 2.0F);
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, core.x, core.y, core.z, 40, 0.15, 0.15, 0.15, 0.5);
            sl.sendParticles(WHITE, core.x, core.y, core.z, 16, 0.25, 0.25, 0.25, 0.0);
        }
        if (a.inWindow() && !a.discharged && a.ticks % 2 == 0) {
            // 体の周りに、溜まった雷がまとわりつく
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY(1.0), p.getZ(), 3, 0.45, 0.6, 0.45, 0.05);
        }

        if (a.ticks >= END) end(p);
    }

    // ------------------------------------------------------------------ 集めた瞬間に攻撃を受けると、雷を放つ

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Active a = ACTIVE.get(p.getUUID());
        if (a == null || !a.inWindow() || a.discharged) return;
        Entity attacker = event.getSource().getEntity();
        if (attacker == null && event.getSource().getDirectEntity() == null) return; // 落下・炎などは返せない
        event.setCanceled(true);
        a.discharged = true;
        shield(p, luckytail.katanacraft.network.S2CChikuraiPacket.DISCHARGE);
        discharge(p, a, attacker instanceof LivingEntity le ? le : null);
    }

    private static void discharge(ServerPlayer p, Active a, LivingEntity attacker) {
        ServerLevel sl = p.serverLevel();
        Vec3 core = p.position().add(0, 1.1, 0);
        List<LivingEntity> targets = new ArrayList<>();
        if (attacker != null && attacker != p && attacker.isAlive() && attacker.distanceToSqr(p) < 24 * 24) targets.add(attacker);
        List<LivingEntity> near = sl.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(DISCHARGE_RANGE),
                e -> e != p && e.isAlive() && !targets.contains(e) && isFoe(p, e));
        near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(p)));
        for (LivingEntity e : near) {
            if (targets.size() >= DISCHARGE_MAX) break;
            targets.add(e);
        }

        float damage = 6F + 2F * a.level;
        int bolts = 0;
        for (LivingEntity t : targets) {
            t.invulnerableTime = 0;
            t.hurt(p.damageSources().playerAttack(p), damage);
            Vec3 push = t.position().subtract(p.position()).multiply(1, 0, 1);
            if (push.lengthSqr() > 1.0E-4) t.knockback(0.6, -push.x, -push.z);
            arc(sl, core, t.position().add(0, t.getBbHeight() * 0.5, 0), p.getRandom());
            LightningBolt bolt = bolts++ < 3 ? EntityType.LIGHTNING_BOLT.create(sl) : null; // 落雷の見た目は近い3体だけ（うるさくならないように）
            if (bolt != null) {
                bolt.moveTo(t.getX(), t.getY(), t.getZ());
                bolt.setVisualOnly(true);
                sl.addFreshEntity(bolt);
            }
        }
        // 周囲へ放つ雷（敵がいなくても見える）
        for (int i = 0; i < 10; i++) {
            float ang = i / 10F * Mth.TWO_PI + p.getRandom().nextFloat() * 0.4F;
            Vec3 end = core.add(Mth.cos(ang) * 5, (p.getRandom().nextDouble() - 0.3) * 2, Mth.sin(ang) * 5);
            arc(sl, core, end, p.getRandom());
        }
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 1.5F, 1.2F);
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 1.0F, 1.5F);
        sl.sendParticles(ParticleTypes.FLASH, core.x, core.y, core.z, 1, 0, 0, 0, 0);
    }

    /** 体の周りのシールドの表示（見えている全員へ） */
    private static void shield(ServerPlayer p, int state) {
        luckytail.katanacraft.network.ModNetwork.CHANNEL.send(
                net.minecraftforge.network.PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p),
                new luckytail.katanacraft.network.S2CChikuraiPacket(p.getId(), state));
    }

    /** 敵か（味方・自分の飼っている動物・他のプレイヤーは撃たない） */
    private static boolean isFoe(ServerPlayer p, LivingEntity e) {
        if (e instanceof Player) return false;
        if (e instanceof OwnableEntity o && o.getOwnerUUID() != null) return false;
        if (e.isAlliedTo(p)) return false;
        return e instanceof Enemy || (e instanceof Mob m && m.getTarget() == p);
    }

    /** ジグザグの雷の筋（粒子） */
    private static void arc(ServerLevel sl, Vec3 from, Vec3 to, RandomSource r) {
        Vec3 d = to.subtract(from);
        int n = Math.max(4, (int) (d.length() * 3));
        Vec3 prev = from;
        for (int i = 1; i <= n; i++) {
            float f = i / (float) n;
            double j = i == n ? 0 : 0.35;
            Vec3 at = from.add(d.scale(f)).add((r.nextDouble() - 0.5) * j, (r.nextDouble() - 0.5) * j, (r.nextDouble() - 0.5) * j);
            for (int k = 0; k < 3; k++) {
                Vec3 q = prev.lerp(at, k / 3.0);
                sl.sendParticles(k == 0 ? ParticleTypes.ELECTRIC_SPARK : VIOLET, q.x, q.y, q.z, 1, 0, 0, 0, 0);
            }
            prev = at;
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) end(p);
    }

    @SubscribeEvent
    public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        ACTIVE.clear();
    }
}
