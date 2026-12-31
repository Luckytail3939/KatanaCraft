package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.BrokenKatanaItem;
import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CMagatsuPacket;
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
import net.minecraft.world.entity.player.Player;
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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 神格の技「冥糸・禍津大蜘蛛」（サーバー側）。筋書きは MagatsuPlan。
 *  - 神格中・継承の座でこの技を選んだ刀（冥糸か、冥糸を系譜に持つ刀）・魂 SHINKOKU_SOUL 以上で撃てる
 *  - ロックした1体と、そのまわりの敵を糸で簀巻きにして空へ吊り上げ、影の大蜘蛛に呑ませる
 *  - 呑まれた敵は消える（ボスは最大体力の大きな割合のダメージを受けて吐き出される）
 *  - 撃った瞬間に魂をすべて使い、終わると刀は砕ける（再鍛造の素材になる）
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class MagatsuManager {
    private MagatsuManager() {}

    /** ボスが受けるダメージ: 最大体力のこの割合（と、最低この値） */
    public static final float BOSS_RATIO = 0.45F, BOSS_MIN = 120F;

    private static final class Cast {
        final ServerPlayer p;
        final Vec3 caster, sky;
        final float yaw;
        final int[] targets;
        /** 標的: {はじめの位置, 吊るす位置} */
        final Vec3[][] path;
        final MagatsuPlan.Frame frame;
        int t;
        Cast(ServerPlayer p, Vec3 caster, float yaw, Vec3 sky, int[] targets, Vec3[][] path) {
            this.p = p;
            this.caster = caster;
            this.yaw = yaw;
            this.sky = sky;
            this.targets = targets;
            this.path = path;
            this.frame = new MagatsuPlan.Frame(caster, sky, yaw);
        }
    }

    private static final Map<UUID, Cast> CASTS = new ConcurrentHashMap<>();
    /** 糸に巻かれて動けない者（entity id） */
    private static final Set<Integer> BOUND = ConcurrentHashMap.newKeySet();

    public static boolean isActive(Entity e) {
        return CASTS.containsKey(e.getUUID());
    }

    public static boolean canStart(ServerPlayer p) {
        ItemStack st = p.getMainHandItem();
        return p.isAlive() && !p.isSpectator() && !CASTS.containsKey(p.getUUID())
                && p.hasEffect(ModEffects.DIVINITY.get())
                && st.getItem() instanceof KatanaItem && KatanaSoul.divineReady(st, KatanaTechnique.MAGATSU)
                && CombatManager.get(p).ultGauge >= CombatManager.ULT_GAUGE_MAX
                && !UltimateManager.isBusy(p) && !JinraiManager.isActive(p) && !ShinkokuManager.isActive(p);
    }

    public static void tryStart(ServerPlayer p, int targetId) {
        if (!canStart(p)) return;
        ServerLevel sl = p.serverLevel();
        // 標的: ロックした敵（いなければ、前の方で一番近い敵）
        LivingEntity main = null;
        if (targetId >= 0 && sl.getEntity(targetId) instanceof LivingEntity le && foe(p, le) && le.distanceToSqr(p) < 48 * 48) main = le;
        if (main == null) {
            Vec3 look = p.getLookAngle();
            double best = Double.MAX_VALUE;
            for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(32), e -> foe(p, e))) {
                Vec3 d = le.position().subtract(p.position());
                double dist = d.length();
                if (dist < 1e-3 || d.normalize().dot(look) < 0.3 || !p.hasLineOfSight(le)) continue;
                if (dist < best) {
                    best = dist;
                    main = le;
                }
            }
        }
        if (main == null) {
            p.displayClientMessage(Component.translatable("message.katanacraft.magatsu.no_target"), true);
            return;
        }
        // まわりの敵も巻き込む（近い順）
        final LivingEntity center = main;
        List<LivingEntity> list = new ArrayList<>(sl.getEntitiesOfClass(LivingEntity.class, center.getBoundingBox().inflate(MagatsuPlan.GRAB_R),
                e -> e != center && foe(p, e) && e.distanceToSqr(center) <= MagatsuPlan.GRAB_R * MagatsuPlan.GRAB_R));
        list.sort(Comparator.comparingDouble(e -> e.distanceToSqr(center)));
        list.add(0, center);
        if (list.size() > MagatsuPlan.MAX_TARGETS) list = list.subList(0, MagatsuPlan.MAX_TARGETS);
        Vec3 c = center.position();
        // 沼は大蜘蛛の口の斜め上（標的はそこへ吊り上げられる）
        Vec3 sky = MagatsuPlan.feedSky(p.position(), c, p.getYRot(), sl.getMaxBuildHeight() - 4);
        int n = list.size();
        int[] ids = new int[n];
        Vec3[][] path = new Vec3[n][];
        for (int i = 0; i < n; i++) {
            LivingEntity le = list.get(i);
            ids[i] = le.getId();
            Vec3 h = MagatsuPlan.hang(sky, i, n).subtract(0, le.getBbHeight() * 0.5, 0);
            path[i] = new Vec3[] {le.position(), h};
            BOUND.add(le.getId());
            le.setDeltaMovement(Vec3.ZERO);
        }
        Cast cast = new Cast(p, p.position(), p.getYRot(), sky, ids, path);
        CASTS.put(p.getUUID(), cast);
        // 魂をすべて使う（会得した技・特性・系譜は残る）
        ItemStack st = p.getMainHandItem();
        KatanaSoul.getOrCreate(st).putInt("Points", 0);
        int spentStars = KatanaSoul.stars(st);
        KatanaSoul.setStars(st, 0);
        luckytail.katanacraft.enchant.KatanaEnchants.refundStars(p, st, spentStars);
        CombatState s = CombatManager.get(p);
        s.ultGauge = 0F;
        s.dirty = true;
        send(p, S2CMagatsuPacket.start(p.getId(), cast.caster, cast.yaw, sky, ids));
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_EMERGE, SoundSource.PLAYERS, 2.0F, 0.6F);
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 2.0F, 0.5F);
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
            finish(c);
            return;
        }
        int t = ++c.t;
        ServerLevel sl = p.serverLevel();
        // 本体はその場に
        p.setDeltaMovement(0, Math.min(0, p.getDeltaMovement().y), 0);
        p.hurtMarked = true;
        double dx = p.getX() - c.caster.x, dz = p.getZ() - c.caster.z;
        if (dx * dx + dz * dz > 0.01) p.teleportTo(c.caster.x, p.getY(), c.caster.z);
        // 標的: 巻かれる間はその場、それから沼の下へ吊り上げる
        float lift = MagatsuPlan.k(t, MagatsuPlan.LIFT, MagatsuPlan.LIFT_LEN);
        for (int i = 0; i < c.targets.length; i++) {
            if (!BOUND.contains(c.targets[i])) continue;
            Entity e = sl.getEntity(c.targets[i]);
            if (!(e instanceof LivingEntity le) || !le.isAlive()) continue;
            Vec3 a = c.path[i][0], b = c.path[i][1];
            // 吊り上げは、ゆっくり持ち上がってから一気に（糸を巻き取る）
            double u = lift < 0.5F ? lift * 0.6 : 0.3 + (lift - 0.5) * 1.4;
            Vec3 at = a.add(b.subtract(a).scale(Math.min(1, u)));
            if (lift >= 1F) at = b.add(0, Math.sin((t - MagatsuPlan.LIFT - MagatsuPlan.LIFT_LEN) * 0.15 + i) * 0.25, 0);
            if (t >= MagatsuPlan.SUCK) {
                // 大蜘蛛の口へ、ブラックホールのように吸い込まれていく
                float s = MagatsuPlan.k(t, MagatsuPlan.SUCK, MagatsuPlan.TAKE - MagatsuPlan.SUCK);
                Vec3 mouth = c.frame.mouth(t).subtract(0, le.getBbHeight() * 0.5, 0);
                at = at.add(mouth.subtract(at).scale(s * s * 0.95));
            }
            le.setDeltaMovement(Vec3.ZERO);
            le.fallDistance = 0;
            if (le.position().distanceToSqr(at) > 0.0004) le.teleportTo(at.x, at.y, at.z);
        }
        // 音と粒子（ここぞという所だけ）
        Vec3 sky = c.sky;
        if (t == MagatsuPlan.STAIN) {
            sl.playSound(null, sky.x, sky.y, sky.z, SoundEvents.AMBIENT_CAVE.value(), SoundSource.PLAYERS, 4.0F, 0.5F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.PLAYERS, 1.2F, 0.5F);
        }
        if (t == MagatsuPlan.SWAMP) sl.playSound(null, sky.x, sky.y, sky.z, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 4.0F, 0.4F);
        if (t >= MagatsuPlan.SWAMP && t < MagatsuPlan.SWALLOW && t % 30 == 0)
            sl.playSound(null, sky.x, sky.y, sky.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 4.0F, 0.5F);
        if (t == MagatsuPlan.THREAD) sl.playSound(null, sky.x, sky.y, sky.z, SoundEvents.SPIDER_AMBIENT, SoundSource.PLAYERS, 4.0F, 0.4F);
        if (t >= MagatsuPlan.WRAP && t < MagatsuPlan.WRAP + MagatsuPlan.WRAP_LEN && t % 4 == 0) {
            for (int id : c.targets) {
                if (sl.getEntity(id) instanceof LivingEntity le)
                    sl.playSound(null, le.getX(), le.getY(), le.getZ(), SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1.5F, 0.5F + (t % 8) * 0.05F);
            }
        }
        if (t == MagatsuPlan.LIFT) sl.playSound(null, sky.x, sky.y, sky.z, SoundEvents.SCULK_CLICKING, SoundSource.PLAYERS, 4.0F, 0.4F);
        // 影がにじむ
        if (t == MagatsuPlan.BLEED) {
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 2.5F, 0.5F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.PLAYERS, 2.0F, 0.4F);
        }
        if (t == MagatsuPlan.SINK) {
            Vec3 b = c.frame.base;
            sl.playSound(null, b.x, b.y, b.z, SoundEvents.WARDEN_DIG, SoundSource.PLAYERS, 6.0F, 0.3F);
        }
        // 口を開けきって、構える: 無音の間に心音（撃った本人には、本人の画面で鳴らす）
        if (t == MagatsuPlan.PAUSE + 1 || t == MagatsuPlan.PAUSE + 9) {
            for (ServerPlayer other : sl.players()) {
                if (other == p || other.distanceToSqr(sky) > 200 * 200) continue;
                other.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                        net.minecraft.core.Holder.direct(SoundEvents.WARDEN_HEARTBEAT), SoundSource.PLAYERS, sky.x, sky.y, sky.z, 6.0F, 0.3F, sl.random.nextLong()));
            }
        }
        // 八つの眼が一つずつ灯る
        for (int r = 0; r < 8; r++) {
            if (t == MagatsuPlan.EYES + 3 + r * MagatsuPlan.EYE_GAP)
                sl.playSound(null, p.getX(), p.getY() + 2, p.getZ(), SoundEvents.SCULK_CLICKING, SoundSource.PLAYERS, 2.5F, 0.5F + r * 0.07F);
        }
        // 影が刀へ還る
        if (t == MagatsuPlan.RETURN) {
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 2.5F, 0.6F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 2.5F, 0.4F);
        }
        if (t == MagatsuPlan.SPREAD) {
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_DIG, SoundSource.PLAYERS, 3.0F, 0.5F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 3.0F, 0.4F);
        }
        if (t == MagatsuPlan.RISE) {
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_EMERGE, SoundSource.PLAYERS, 5.0F, 0.4F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 3.0F, 0.4F);
        }
        if (t > MagatsuPlan.RISE && t < MagatsuPlan.EYES && t % 9 == 0) {
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SPIDER_STEP, SoundSource.PLAYERS, 5.0F, 0.3F);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.PLAYERS, 4.0F, 0.4F);
        }
        if (t == MagatsuPlan.SHAPE) sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 3.0F, 0.4F);
        if (t == MagatsuPlan.SUCK) sl.playSound(null, sky.x, sky.y, sky.z, SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 5.0F, 0.5F);
        if (t == MagatsuPlan.EYE_LAST) {
            sl.playSound(null, p.getX(), p.getY() + 20, p.getZ(), SoundEvents.WARDEN_ROAR, SoundSource.PLAYERS, 6.0F, 0.5F);
            sl.playSound(null, p.getX(), p.getY() + 20, p.getZ(), SoundEvents.SPIDER_AMBIENT, SoundSource.PLAYERS, 6.0F, 0.3F);
        }
        if (t == MagatsuPlan.LUNGE) sl.playSound(null, sky.x, sky.y, sky.z, SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS, 6.0F, 0.4F);
        if (t == MagatsuPlan.TAKE) swallow(c, sl);
        if (t == MagatsuPlan.BLACK_END) release(c, sl);
        if (t >= MagatsuPlan.END) finish(c);
    }

    /** 呑み込む: ふつうの敵は消え、ボスは大きな傷を負う */
    private static void swallow(Cast c, ServerLevel sl) {
        ServerPlayer p = c.p;
        Vec3 sky = c.sky;
        sl.playSound(null, sky.x, sky.y, sky.z, SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 6.0F, 0.3F);
        sl.playSound(null, sky.x, sky.y, sky.z, SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.PLAYERS, 6.0F, 0.4F);
        sl.playSound(null, sky.x, sky.y, sky.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 3.0F, 0.4F);
        for (int id : c.targets) {
            if (!(sl.getEntity(id) instanceof LivingEntity le) || !le.isAlive()) continue;
            le.invulnerableTime = 0;
            if (isBoss(le)) {
                float dmg = Math.max(BOSS_MIN, le.getMaxHealth() * BOSS_RATIO);
                le.hurt(p.damageSources().indirectMagic(p, p), dmg);
            } else {
                le.hurt(p.damageSources().indirectMagic(p, p), Float.MAX_VALUE);
                if (le.isAlive()) le.kill();
                BOUND.remove(id);
            }
            sl.sendParticles(ParticleTypes.SQUID_INK, le.getX(), le.getY(0.5), le.getZ(), 40, 0.8, 0.8, 0.8, 0.15);
            sl.sendParticles(ParticleTypes.SCULK_SOUL, le.getX(), le.getY(0.5), le.getZ(), 16, 0.6, 0.6, 0.6, 0.05);
        }
    }

    /** 暗転が明ける: 呑みきれなかったボスを吐き出す */
    private static void release(Cast c, ServerLevel sl) {
        for (int id : c.targets) {
            if (!BOUND.remove(id)) continue;
            if (sl.getEntity(id) instanceof LivingEntity le && le.isAlive()) {
                le.setDeltaMovement(0, -0.6, 0);
                le.hurtMarked = true;
                sl.sendParticles(ParticleTypes.SQUID_INK, le.getX(), le.getY(0.5), le.getZ(), 60, 1.2, 1.2, 1.2, 0.2);
            }
        }
    }

    /** ボスか（大きな体力・ボスの印） */
    public static boolean isBoss(LivingEntity le) {
        return le.getMaxHealth() >= 150F || le.getType().is(net.minecraftforge.common.Tags.EntityTypes.BOSSES)
                || le instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon || le instanceof net.minecraft.world.entity.boss.wither.WitherBoss;
    }

    /** 終わり: 刀が砕け、神格が切れる */
    private static void finish(Cast c) {
        CASTS.remove(c.p.getUUID());
        for (int id : c.targets) BOUND.remove(id);
        ServerPlayer p = c.p;
        send(p, S2CMagatsuPacket.end(p.getId()));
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
        p.displayClientMessage(Component.translatable("message.katanacraft.magatsu.broken").withStyle(ChatFormatting.DARK_PURPLE), false);
        p.removeEffect(ModEffects.DIVINITY.get()); // 神格が切れる（反動）
    }

    private static boolean foe(ServerPlayer p, LivingEntity e) {
        if (!e.isAlive() || e == p || e instanceof Player || e instanceof net.minecraft.world.entity.decoration.ArmorStand) return false;
        if (e instanceof net.minecraft.world.entity.OwnableEntity o && p.getUUID().equals(o.getOwnerUUID())) return false;
        return !e.isAlliedTo(p);
    }

    private static void send(ServerPlayer p, S2CMagatsuPacket pk) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), pk);
    }

    // ------------------------------------------------------------------ 巻かれた者・本体

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (!e.level().isClientSide && BOUND.contains(e.getId())) event.setCanceled(true);
    }

    /** 撃っている間、本体は傷つかない。巻かれている者は攻撃できない */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttack(LivingAttackEvent event) {
        if (CASTS.containsKey(event.getEntity().getUUID())) {
            event.setCanceled(true);
            return;
        }
        Entity src = event.getSource().getEntity();
        if (src != null && BOUND.contains(src.getId())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Cast c = CASTS.get(event.getEntity().getUUID());
        if (c != null) finish(c);
    }
}
