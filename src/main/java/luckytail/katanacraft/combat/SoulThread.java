package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.KatanaStats;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CMeishiPacket;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.SoulBind;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 冥糸の固有技「魂縫い」の糸（サーバー側）。
 *  刀を突き出し、切っ先から魂の糸を撃つ。糸は近くの敵へ曲がりながら飛び、当たった敵を縫い止める。
 *   - 小さい敵: 自分のもとへ引き寄せる
 *   - 大きい敵: 自分が敵のもとへ引っ張られ、着いた所で斬る
 *  （どちらにするかはコンフィグ soulThread で決められる。距離や体力は関係ない）
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class SoulThread {
    private SoulThread() {}

    public static final double RANGE = 20.0;
    private static final double SPEED = 2.0;
    private static final int FLY_TICKS = 13;
    private static final int PULL_TICKS = 14;

    private static final DustParticleOptions THREAD = new DustParticleOptions(new Vector3f(0.86F, 0.8F, 1F), 0.7F);

    private static final class State {
        final boolean empowered;
        Vec3 head, dir;
        @Nullable
        LivingEntity target;
        int fly, pull;
        boolean attached, pullSelf;
        State(boolean empowered) { this.empowered = empowered; }
    }

    private static final Map<UUID, State> ACTIVE = new ConcurrentHashMap<>();

    /** 刀を突き出した瞬間に呼ぶ */
    public static void shoot(ServerPlayer p, boolean empowered) {
        State s = new State(empowered);
        Vec3 look = p.getLookAngle();
        s.head = p.getEyePosition().add(look.scale(2.4)).add(0, -0.2, 0); // 突き出した刀の切っ先
        s.dir = look;
        s.target = findTarget(p);
        ACTIVE.put(p.getUUID(), s);
        AttackHelper.sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 1.6F);
        AttackHelper.sound(p, SoundEvents.WOOL_BREAK, 1.2F, 0.6F);
        AttackHelper.sound(p, SoundEvents.SOUL_ESCAPE, 1.0F, 1.4F);
        send(p, 0, s.head);
    }

    /** 前方（約70度以内）で、見えている一番近い敵 */
    @Nullable
    private static LivingEntity findTarget(ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        double cos = Math.cos(Math.toRadians(35));
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(RANGE),
                e -> e != p && e.isAlive() && !e.isSpectator() && !e.isAlliedTo(p)
                        && !(e instanceof net.minecraft.world.entity.OwnableEntity o && p.getUUID().equals(o.getOwnerUUID()))
                        && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand))) {
            Vec3 to = e.position().add(0, e.getBbHeight() * 0.5, 0).subtract(eye);
            double d = to.length();
            if (d > RANGE || d < 0.5) continue;
            double c = to.scale(1 / d).dot(look);
            if (c < cos || !p.hasLineOfSight(e)) continue;
            // 近く・視線の真ん中ほど優先
            double score = d * (2.2 - c);
            if (e instanceof net.minecraft.world.entity.monster.Enemy) score *= 0.8;
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        State s = ACTIVE.get(p.getUUID());
        if (s == null) return;
        if (!p.isAlive()) {
            end(p);
            return;
        }
        if (!s.attached) fly(p, s);
        else pull(p, s);
    }

    private static void fly(ServerPlayer p, State s) {
        ServerLevel sl = p.serverLevel();
        if (++s.fly > FLY_TICKS) {
            snap(p, s);
            return;
        }
        LivingEntity t = s.target;
        if (t != null && t.isAlive()) {
            Vec3 to = t.position().add(0, t.getBbHeight() * 0.55, 0).subtract(s.head);
            if (to.lengthSqr() > 1e-4) s.dir = s.dir.scale(0.4).add(to.normalize().scale(0.6)).normalize();
        }
        Vec3 next = s.head.add(s.dir.scale(SPEED));
        // 壁に当たったら切れる
        HitResult hr = sl.clip(new ClipContext(s.head, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        // 途中の敵
        LivingEntity hit = null;
        AABB sweep = new AABB(s.head, next).inflate(0.8);
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, sweep, e -> e != p && e.isAlive() && !e.isSpectator()
                && !e.isAlliedTo(p) && !(e instanceof net.minecraft.world.entity.OwnableEntity o && p.getUUID().equals(o.getOwnerUUID())))) {
            if (e.getBoundingBox().inflate(0.6).clip(s.head, next).isEmpty() && !e.getBoundingBox().inflate(0.6).contains(s.head)) continue;
            double d = e.distanceToSqr(s.head);
            if (d < bestD) {
                bestD = d;
                hit = e;
            }
        }
        if (hit != null) {
            s.head = hit.position().add(0, hit.getBbHeight() * 0.55, 0);
            attach(p, s, hit);
            return;
        }
        if (hr.getType() != HitResult.Type.MISS) {
            s.head = hr.getLocation();
            snap(p, s);
            return;
        }
        s.head = next;
        sl.sendParticles(THREAD, s.head.x, s.head.y, s.head.z, 2, 0.05, 0.05, 0.05, 0);
        send(p, 0, s.head);
    }

    /** 縫い止めた */
    private static void attach(ServerPlayer p, State s, LivingEntity t) {
        ServerLevel sl = p.serverLevel();
        s.attached = true;
        s.target = t;
        float base = (float) p.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float dmg = base * (s.empowered ? 1.6F : 1.0F) * KatanaStats.sharpnessMultiplier(p.getMainHandItem());
        t.invulnerableTime = 0;
        t.hurt(p.damageSources().playerAttack(p), dmg);
        SoulBind.strike(p, t, s.empowered ? 2F : 1F);
        s.pullSelf = !pullable(t);
        sl.sendParticles(ParticleTypes.SOUL, t.getX(), t.getY(0.6), t.getZ(), 10, 0.3, 0.4, 0.3, 0.03);
        sl.sendParticles(THREAD, t.getX(), t.getY(0.6), t.getZ(), 14, 0.4, 0.4, 0.4, 0);
        AttackHelper.sound(p, SoundEvents.SOUL_ESCAPE, 1.2F, 0.7F);
        sl.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.SPIDER_HURT, SoundSource.PLAYERS, 0.8F, 1.3F);
        sl.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1.2F, 0.6F);
        send(p, 1, s.head);
        if (s.empowered) {
            t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 6, false, true));
            ItemStack stack = p.getMainHandItem();
            if (KatanaSoul.hasUlt(stack) && KatanaSoul.stars(stack) < KatanaSoul.MAX_STARS) {
                KatanaSoul.setStars(stack, KatanaSoul.stars(stack) + 1);
                CombatManager.get(p).dirty = true;
                AttackHelper.sound(p, SoundEvents.BELL_RESONATE, 0.8F, 1.6F + KatanaSoul.stars(stack) * 0.05F);
            }
        }
    }

    /** 自分のもとへ引き寄せられる敵か（コンフィグの一覧 → 体の大きさ） */
    public static boolean pullable(LivingEntity t) {
        if (matches(t, luckytail.katanacraft.Config.SOUL_THREAD_ANCHORS.get())) return false;
        if (matches(t, luckytail.katanacraft.Config.SOUL_THREAD_PULLABLE.get())) return true;
        double vol = t.getBbWidth() * t.getBbWidth() * t.getBbHeight();
        return vol <= luckytail.katanacraft.Config.SOUL_THREAD_SMALL_SIZE.get();
    }

    private static boolean matches(LivingEntity t, java.util.List<? extends String> list) {
        if (list.isEmpty()) return false;
        net.minecraft.resources.ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(t.getType());
        for (String e : list) {
            if (e.startsWith("#")) {
                net.minecraft.resources.ResourceLocation tag = net.minecraft.resources.ResourceLocation.tryParse(e.substring(1));
                if (tag != null && t.getType().is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, tag))) return true;
            } else if (id != null && id.toString().equals(e)) {
                return true;
            }
        }
        return false;
    }

    /** 引き寄せる・引っ張られる */
    private static void pull(ServerPlayer p, State s) {
        LivingEntity t = s.target;
        if (t == null || !t.isAlive() || ++s.pull > PULL_TICKS || t.level() != p.level()) {
            end(p);
            return;
        }
        Vec3 tc = t.position().add(0, t.getBbHeight() * 0.55, 0);
        s.head = tc;
        double dist = t.distanceTo(p);
        if (s.pullSelf) {
            // 自分が糸に引かれて飛ぶ
            Vec3 to = t.position().add(0, Math.min(1.0, t.getBbHeight() * 0.3), 0).subtract(p.position());
            if (dist < 2.2 + t.getBbWidth() * 0.5) {
                p.setDeltaMovement(p.getDeltaMovement().scale(0.2).add(0, 0.25, 0));
                p.hurtMarked = true;
                p.fallDistance = 0;
                // 着いた所で斬る
                AttackHelper.slash(p, 3.8 + t.getBbWidth() * 0.5, 160, s.empowered ? 1.6F : 1.1F, 0.3F);
                AttackHelper.sound(p, SoundEvents.PLAYER_ATTACK_STRONG, 1.0F, 1.1F);
                p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
                end(p);
                return;
            }
            Vec3 v = to.normalize().scale(Math.min(1.9, 0.6 + dist * 0.25));
            p.setDeltaMovement(v.x, v.y + 0.12, v.z);
            p.hurtMarked = true;
            p.fallDistance = 0;
        } else {
            // 敵を手もとへ引き寄せる
            Vec3 want = p.position().add(AttackHelper.flatLook(p).scale(1.6));
            Vec3 to = want.subtract(t.position());
            if (to.length() < 1.2) {
                t.setDeltaMovement(t.getDeltaMovement().scale(0.2));
                t.hurtMarked = true;
                if (s.empowered) t.setDeltaMovement(Vec3.ZERO);
                end(p);
                return;
            }
            Vec3 v = to.normalize().scale(Math.min(1.6, 0.5 + to.length() * 0.3));
            t.setDeltaMovement(v.x, Math.max(v.y, 0) + 0.18, v.z);
            t.hurtMarked = true;
            t.fallDistance = 0;
        }
        if (p.tickCount % 2 == 0) {
            Vec3 a = p.getEyePosition().add(0, -0.4, 0);
            Vec3 d = tc.subtract(a);
            for (int i = 1; i <= 4; i++) {
                Vec3 q = a.add(d.scale(i / 5.0));
                p.serverLevel().sendParticles(THREAD, q.x, q.y, q.z, 1, 0.03, 0.03, 0.03, 0);
            }
        }
        send(p, 1, tc);
    }

    /** 何にも当たらず切れた */
    private static void snap(ServerPlayer p, State s) {
        p.serverLevel().sendParticles(THREAD, s.head.x, s.head.y, s.head.z, 8, 0.2, 0.2, 0.2, 0);
        p.serverLevel().playSound(null, s.head.x, s.head.y, s.head.z, SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 0.8F, 1.4F);
        end(p);
    }

    private static void end(ServerPlayer p) {
        if (ACTIVE.remove(p.getUUID()) != null) send(p, 2, p.position());
    }

    private static void send(ServerPlayer p, int state, Vec3 at) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p),
                new S2CMeishiPacket(S2CMeishiPacket.THREAD, p.getId(), state, at.x, at.y, at.z, 0, 0));
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
    }

    @SuppressWarnings("unused")
    private static boolean unused(Entity e) {
        return e.isAlive();
    }
}
