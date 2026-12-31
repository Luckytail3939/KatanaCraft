package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.BrokenKatanaItem;
import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CWatatsumiPacket;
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
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 神格の技「鎖蛇・海神穿ち」（サーバー側）。筋書きは WatatsumiPlan。
 *  - 神格中・継承の座でこの技を選んだ刀（鎖蛇か、鎖蛇を系譜に持つ刀）・魂 SHINKOKU_SOUL 以上で撃てる
 *  - 向いている方へ渦を放つ（狙う敵はいらない）。渦は壁も抜けて進み、触れた敵をすべて巻きこむ
 *  - 巻きこまれた敵は芯へ引きこまれて削り取られる（ボスは最大体力の大きな割合を、何度かに分けて受ける）
 *  - 放った瞬間、足もとから波が広がって、まわりの敵を押し流す。渦は果てで弾け、広い範囲を大波が呑む
 *  - 撃った瞬間に魂をすべて使い、終わると刀は砕ける（再鍛造の素材になる）
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class WatatsumiManager {
    private WatatsumiManager() {}

    /** ボスが受けるダメージの合計: 最大体力のこの割合（と、最低この値）。HITS 回に分ける */
    public static final float BOSS_RATIO = 0.45F, BOSS_MIN = 120F;
    private static final int HITS = 8, HIT_GAP = 3;
    /** ふつうの敵が、巻きこまれてから削り取られるまで */
    private static final int GRIND = 12;
    /** 渦の外側で、敵を吸いこむ幅 */
    private static final double PULL = 4;
    /** 放った時の波のダメージ・果ての大波がボスに与えるダメージ（最大体力の割合と、最低の値。離れるほど弱い） */
    private static final float WAVE_HIT = 60F, BLAST_RATIO = 0.10F, BLAST_MIN = 40F;

    /** 巻きこまれた敵: 時刻と、当たった回数 */
    private static final class Caught {
        final int at;
        int hits;

        Caught(int at) {
            this.at = at;
        }
    }

    private static final class Cast {
        final ServerPlayer p;
        final Vec3 pos;
        /** 向き（度）・狙う上下（ラジアン、上が正） */
        final float yaw;
        final double up, sn, cs;
        final Map<Integer, Caught> caught = new HashMap<>();
        /** 果ての大波に、もう当たった敵 */
        final java.util.Set<Integer> washed = new java.util.HashSet<>();
        int t;
        /** 刀が、もう砕けたか */
        boolean broken;

        Cast(ServerPlayer p, float up) {
            this.p = p;
            this.pos = p.position();
            this.yaw = p.getYRot();
            this.up = Math.toRadians(up);
            sn = Math.sin(Math.toRadians(yaw));
            cs = Math.cos(Math.toRadians(yaw));
        }

        /** 渦の芯の、長さ s の所（世界の座標。左右上下のぶれも含む） */
        Vec3 axis(double s) {
            double[] a = new double[3];
            WatatsumiPlan.axis(s, up, t, a);
            return pos.add(-cs * a[0] - sn * a[2], a[1], -sn * a[0] + cs * a[2]);
        }

        /** 狙う向き */
        Vec3 aim() {
            return new Vec3(-sn * Math.cos(up), Math.sin(up), cs * Math.cos(up));
        }
    }

    private static final Map<UUID, Cast> CASTS = new ConcurrentHashMap<>();

    public static boolean isActive(Entity e) {
        return CASTS.containsKey(e.getUUID());
    }

    public static boolean canStart(ServerPlayer p) {
        ItemStack st = p.getMainHandItem();
        return p.isAlive() && !p.isSpectator() && !CASTS.containsKey(p.getUUID())
                && p.hasEffect(ModEffects.DIVINITY.get())
                && st.getItem() instanceof KatanaItem && KatanaSoul.divineReady(st, KatanaTechnique.WATATSUMI)
                && CombatManager.get(p).ultGauge >= CombatManager.ULT_GAUGE_MAX
                && !UltimateManager.isBusy(p) && !JinraiManager.isActive(p) && !MagatsuManager.isActive(p) && !MizuchiFangManager.busy(p);
    }

    public static void tryStart(ServerPlayer p) {
        if (!canStart(p)) return;
        ServerLevel sl = p.serverLevel();
        Cast c = new Cast(p, Mth.clamp(-p.getXRot(), -WatatsumiPlan.PITCH_DOWN, WatatsumiPlan.PITCH_UP));
        CASTS.put(p.getUUID(), c);
        // 魂をすべて使う（会得した技・特性・系譜は残る）
        ItemStack st = p.getMainHandItem();
        KatanaSoul.getOrCreate(st).putInt("Points", 0);
        int stars = KatanaSoul.stars(st);
        KatanaSoul.setStars(st, 0);
        luckytail.katanacraft.enchant.KatanaEnchants.refundStars(p, st, stars);
        CombatState s = CombatManager.get(p);
        s.ultGauge = 0F;
        s.dirty = true;
        send(p, S2CWatatsumiPacket.start(p.getId(), c.pos, c.yaw, (float) Math.toDegrees(c.up)));
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.CONDUIT_ACTIVATE, SoundSource.PLAYERS, 2.0F, 0.6F);
    }

    // ------------------------------------------------------------------ 毎 tick

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || CASTS.isEmpty()) return;
        for (Cast c : CASTS.values()) tick(c);
    }

    private static void tick(Cast c) {
        ServerPlayer p = c.p;
        if (!p.isAlive() || p.isRemoved() || p.hasDisconnected()) {
            finish(c);
            return;
        }
        int t = ++c.t;
        // 本体はその場に
        p.setDeltaMovement(0, Math.min(0, p.getDeltaMovement().y), 0);
        p.hurtMarked = true;
        double dx = p.getX() - c.pos.x, dz = p.getZ() - c.pos.z;
        if (dx * dx + dz * dz > 0.01) p.teleportTo(c.pos.x, p.getY(), c.pos.z);
        if (t == WatatsumiPlan.FIRE + 2) wave(c);
        if (t >= WatatsumiPlan.FIRE && t < WatatsumiPlan.FADE + 6) carve(c, t);
        // 果ての大波: 広がるのに合わせて、内側から順に当たる
        if (t > WatatsumiPlan.ARRIVE && t <= WatatsumiPlan.ARRIVE + 20) blast(c, t - WatatsumiPlan.ARRIVE);
        if (t == WatatsumiPlan.BREAK) shatter(c);
        if (t >= WatatsumiPlan.END) finish(c);
    }

    /** 渦が通った所の敵を巻きこみ、削る */
    private static void carve(Cast c, int t) {
        ServerPlayer p = c.p;
        ServerLevel sl = p.serverLevel();
        double front = Math.min(WatatsumiPlan.LENGTH + 6, WatatsumiPlan.front(t) + 5);
        Vec3 a = c.axis(0), aim = c.aim();
        if (t < WatatsumiPlan.FADE) {
            AABB box = new AABB(a, c.axis(front)).inflate(WatatsumiPlan.RADIUS + PULL + 18);
            for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, box, e -> foe(p, e) && !c.caught.containsKey(e.getId()))) {
                double s = le.getBoundingBox().getCenter().subtract(a).dot(aim);
                if (s < -1 || s > front) continue;
                Vec3 q = c.axis(Math.max(0, s));
                AABB b = le.getBoundingBox();
                double x = q.x - Mth.clamp(q.x, b.minX, b.maxX), y = q.y - Mth.clamp(q.y, b.minY, b.maxY), z = q.z - Mth.clamp(q.z, b.minZ, b.maxZ), r = WatatsumiPlan.radius(s) + 1.2 + PULL * Math.min(1, s / 20);
                if (x * x + y * y + z * z <= r * r) c.caught.put(le.getId(), new Caught(t));
            }
        }
        for (var it = c.caught.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            Caught k = en.getValue();
            if (!(sl.getEntity(en.getKey()) instanceof LivingEntity le) || !le.isAlive()) {
                it.remove();
                continue;
            }
            int n = t - k.at;
            if (MagatsuManager.isBoss(le)) {
                if (k.hits < HITS && n >= k.hits * HIT_GAP) {
                    k.hits++;
                    le.invulnerableTime = 0;
                    le.hurt(p.damageSources().indirectMagic(p, p), Math.max(BOSS_MIN, le.getMaxHealth() * BOSS_RATIO) / HITS);
                    sl.sendParticles(ParticleTypes.SPLASH, le.getX(), le.getY(0.5), le.getZ(), 30, le.getBbWidth() * 0.4, le.getBbHeight() * 0.3, le.getBbWidth() * 0.4, 0.3);
                }
                continue;
            }
            // 芯へ引きこみながら、前へ流す（渦と一緒に回る）
            double s = Math.max(0, Math.min(WatatsumiPlan.LENGTH, le.getBoundingBox().getCenter().subtract(a).dot(aim) + 3)), w = t * 0.40, orbit = 0.8 + WatatsumiPlan.radius(s) * 0.35;
            Vec3 side = new Vec3(-c.cs, 0, -c.sn), up = aim.cross(side);
            Vec3 to = c.axis(s).add(side.scale(Math.cos(w) * orbit)).add(up.scale(Math.sin(w) * orbit)).subtract(0, le.getBbHeight() * 0.5, 0).subtract(le.position());
            double len = to.length();
            le.setDeltaMovement(len > 3 ? to.scale(3 / len) : to);
            le.hurtMarked = true;
            le.fallDistance = 0;
            if (n < GRIND) continue;
            le.invulnerableTime = 0;
            le.hurt(p.damageSources().indirectMagic(p, p), Float.MAX_VALUE);
            if (le.isAlive()) le.kill();
            sl.sendParticles(ParticleTypes.SPLASH, le.getX(), le.getY(0.5), le.getZ(), 40, 0.5, 0.5, 0.5, 0.4);
            sl.sendParticles(ParticleTypes.BUBBLE_POP, le.getX(), le.getY(0.5), le.getZ(), 20, 0.5, 0.5, 0.5, 0.1);
            it.remove();
        }
    }

    /** 放った瞬間の波: 撃った者のまわりの敵を傷つけて、外へ押し流す */
    private static void wave(Cast c) {
        ServerPlayer p = c.p;
        double r = WatatsumiPlan.WAVE;
        for (LivingEntity le : p.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(c.pos, c.pos).inflate(r, 6, r), e -> foe(p, e) && !c.caught.containsKey(e.getId()))) {
            Vec3 d = le.position().subtract(c.pos).multiply(1, 0, 1);
            double len = d.length();
            if (len > r) continue;
            le.invulnerableTime = 0;
            le.hurt(p.damageSources().indirectMagic(p, p), WAVE_HIT);
            if (MagatsuManager.isBoss(le)) continue;
            le.setDeltaMovement(len < 1e-3 ? new Vec3(0, 0.6, 0) : d.scale(1.5 / len).add(0, 0.6, 0));
            le.hurtMarked = true;
        }
    }

    /** 果ての大波（n = 弾けてからの tick）。広がる速さは WatatsumiWater.burst の大波と同じ */
    private static void blast(Cast c, int n) {
        ServerPlayer p = c.p;
        ServerLevel sl = p.serverLevel();
        Vec3 m = c.axis(WatatsumiPlan.LENGTH);
        double r = 6 + (WatatsumiPlan.BLAST - 6) * Math.min(1, (1 - Math.pow(0.915, n)) / 0.80);
        for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, new AABB(m.x - r, m.y - 28, m.z - r, m.x + r, m.y + WatatsumiPlan.TOWER, m.z + r), e -> foe(p, e) && !c.washed.contains(e.getId()))) {
            Vec3 d = le.position().subtract(m);
            double flat = Math.sqrt(d.x * d.x + d.z * d.z);
            // 下は地面まで、上は水柱の届く所まで
            if (flat > r || d.y < -26 || d.y > WatatsumiPlan.BLAST && flat > 28) continue;
            c.washed.add(le.getId());
            le.invulnerableTime = 0;
            if (MagatsuManager.isBoss(le)) {
                le.hurt(p.damageSources().indirectMagic(p, p), (float) (Math.max(BLAST_MIN, le.getMaxHealth() * BLAST_RATIO) * (1 - 0.5 * flat / WatatsumiPlan.BLAST)));
                continue;
            }
            le.hurt(p.damageSources().indirectMagic(p, p), Float.MAX_VALUE);
            if (le.isAlive()) le.kill();
            le.setDeltaMovement(flat < 1e-3 ? new Vec3(0, 1.2, 0) : new Vec3(d.x / flat * 1.8, 0.9, d.z / flat * 1.8));
            le.hurtMarked = true;
        }
    }

    /** 刀が砕ける（ムービーの終わりの少し前。途中で終わった時は、その時に） */
    private static void shatter(Cast c) {
        if (c.broken) return;
        c.broken = true;
        ServerPlayer p = c.p;
        ItemStack st = p.getMainHandItem();
        if (st.getItem() instanceof KatanaItem && !p.getAbilities().instabuild) {
            st.setDamageValue(st.getMaxDamage());
            ItemStack broken = BrokenKatanaItem.from(st);
            p.broadcastBreakEvent(EquipmentSlot.MAINHAND);
            p.setItemInHand(InteractionHand.MAIN_HAND, broken);
        }
        p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ANVIL_DESTROY, SoundSource.PLAYERS, 1.2F, 0.6F);
        p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 1.5F, 0.6F);
    }

    /** 終わり: 神格が切れる */
    private static void finish(Cast c) {
        CASTS.remove(c.p.getUUID());
        ServerPlayer p = c.p;
        send(p, S2CWatatsumiPacket.end(p.getId()));
        if (!p.isAlive()) return;
        shatter(c);
        p.displayClientMessage(Component.translatable("message.katanacraft.watatsumi.broken").withStyle(ChatFormatting.AQUA), false);
        p.removeEffect(ModEffects.DIVINITY.get()); // 神格が切れる（反動）
    }

    private static boolean foe(ServerPlayer p, LivingEntity e) {
        if (!e.isAlive() || e == p || e instanceof Player || e instanceof net.minecraft.world.entity.decoration.ArmorStand) return false;
        if (e instanceof net.minecraft.world.entity.OwnableEntity o && p.getUUID().equals(o.getOwnerUUID())) return false;
        return !e.isAlliedTo(p);
    }

    private static void send(ServerPlayer p, S2CWatatsumiPacket pk) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), pk);
    }

    /** 撃っている間、本体は傷つかない。渦の中の敵は攻撃できない */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttack(LivingAttackEvent event) {
        if (CASTS.isEmpty() || event.getEntity().level().isClientSide) return;
        if (CASTS.containsKey(event.getEntity().getUUID())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Cast c = CASTS.get(event.getEntity().getUUID());
        if (c != null) finish(c);
    }
}
