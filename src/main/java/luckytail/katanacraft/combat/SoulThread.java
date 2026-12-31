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
import net.minecraft.util.Mth;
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
 *   - 大きい（重い）敵: 傷は負わせるが、重さに耐えきれず糸が切れる。自分はその場にとどまる
 *  （どちらにするかはコンフィグ soulThread で決められる。距離や体力は関係ない）
 *  敵に当たらずブロックに刺さった時は、グラップルのように自分が刺さった所へ引き寄せられる（糸は約 500 ブロック先まで届く）。
 *  刺さったブロックの上に立てる空き（上 2 マス）があれば、最後に少し跳ね上がって、その上へ着地する
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class SoulThread {
    private SoulThread() {}

    /** 敵を探して曲がる範囲 */
    public static final double RANGE = 20.0;
    /** 糸が届く距離（ブロックに刺さればグラップル） */
    public static final double REACH = 500.0;
    private static final double SPEED = 2.0;
    /** 1 tick ごとに速くなる量と、いちばん速い時（遠くまで一気に伸びる） */
    private static final double ACCEL = 3.0, MAX_SPEED = 40.0;
    private static final int PULL_TICKS = 14;
    /** グラップルで引かれる速さ（いちばん速い時） */
    private static final double GRAPPLE_SPEED = 3.0;

    private static final DustParticleOptions THREAD = new DustParticleOptions(new Vector3f(0.86F, 0.8F, 1F), 0.7F);

    private static final class State {
        final boolean empowered;
        Vec3 head, dir;
        @Nullable
        LivingEntity target;
        int fly, pull;
        boolean attached, heavy;
        /** 糸が伸びた距離 */
        double flown;
        // ---- グラップル（ブロックに刺さった）
        boolean grapple;
        Vec3 anchor, standAt;
        net.minecraft.core.BlockPos block;
        net.minecraft.core.Direction face;
        boolean canMantle;
        int stuck, mantle = -1, limit;
        double lastDist = Double.MAX_VALUE;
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
        // 強化した糸を撃てば（当たらなくても、ブロックに刺さっても）八芒星が1つ灯る（紫電の強化光波と同じ）
        if (empowered) {
            ItemStack stack = p.getMainHandItem();
            if (KatanaSoul.hasUlt(stack) && KatanaSoul.stars(stack) < KatanaSoul.MAX_STARS) {
                KatanaSoul.setStars(stack, KatanaSoul.stars(stack) + 1);
                CombatManager.get(p).dirty = true;
                AttackHelper.sound(p, SoundEvents.BELL_RESONATE, 0.8F, 1.6F + KatanaSoul.stars(stack) * 0.05F);
            }
        }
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
        else if (s.grapple) grapple(p, s);
        else pull(p, s);
    }

    private static void fly(ServerPlayer p, State s) {
        ServerLevel sl = p.serverLevel();
        ++s.fly;
        if (s.flown >= REACH) {
            snap(p, s);
            return;
        }
        LivingEntity t = s.target;
        if (t != null && t.isAlive()) {
            Vec3 to = t.position().add(0, t.getBbHeight() * 0.55, 0).subtract(s.head);
            if (to.lengthSqr() > 1e-4) s.dir = s.dir.scale(0.4).add(to.normalize().scale(0.6)).normalize();
        }
        // はじめは敵を探しながら（曲がる）、その先は一気に速く伸びる
        double speed = Math.min(MAX_SPEED, SPEED + Math.max(0, s.fly - 6) * ACCEL);
        speed = Math.min(speed, REACH - s.flown);
        Vec3 next = s.head.add(s.dir.scale(speed));
        // 読み込まれていない所の先へは伸びない（遠くの土地を読み込んで重くならないように）
        if (!sl.isLoaded(net.minecraft.core.BlockPos.containing(next))) {
            snap(p, s);
            return;
        }
        s.flown += speed;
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
        if (hr instanceof net.minecraft.world.phys.BlockHitResult bh && hr.getType() == HitResult.Type.BLOCK) {
            s.head = hr.getLocation();
            hook(p, s, bh);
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
        s.heavy = !pullable(t);
        sl.sendParticles(ParticleTypes.SOUL, t.getX(), t.getY(0.6), t.getZ(), 10, 0.3, 0.4, 0.3, 0.03);
        sl.sendParticles(THREAD, t.getX(), t.getY(0.6), t.getZ(), 14, 0.4, 0.4, 0.4, 0);
        AttackHelper.sound(p, SoundEvents.SOUL_ESCAPE, 1.2F, 0.7F);
        sl.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.SPIDER_HURT, SoundSource.PLAYERS, 0.8F, 1.3F);
        sl.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1.2F, 0.6F);
        send(p, 1, s.head);
        if (s.empowered) t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 6, false, true));
    }

    // ================================================================== グラップル

    /** ブロックに刺さった: そこへ自分が引き寄せられる */
    private static void hook(ServerPlayer p, State s, net.minecraft.world.phys.BlockHitResult bh) {
        ServerLevel sl = p.serverLevel();
        s.attached = true;
        s.grapple = true;
        s.anchor = bh.getLocation();
        s.block = bh.getBlockPos();
        s.face = bh.getDirection();
        Vec3 n = new Vec3(s.face.getStepX(), s.face.getStepY(), s.face.getStepZ());
        // 引かれて着く所（足もと）: 上の面なら刺さった所、横の面なら面の手前に胸が来るように、下の面なら頭がつかえない所
        if (s.face == net.minecraft.core.Direction.UP) s.standAt = s.anchor.add(0, 0.05, 0);
        else if (s.face == net.minecraft.core.Direction.DOWN) s.standAt = s.anchor.add(0, -2.0, 0);
        else s.standAt = s.anchor.add(n.scale(0.45)).add(0, -1.2, 0);
        // 刺さったブロックの上に立てるか（上 1 マス目と 2 マス目が空いている）
        s.canMantle = s.face.getAxis().isHorizontal() && free(sl, s.block.above()) && free(sl, s.block.above(2));
        double dist = p.position().distanceTo(s.standAt);
        s.limit = (int) Math.min(400, dist / 0.9 + 30);
        sl.sendParticles(THREAD, s.anchor.x, s.anchor.y, s.anchor.z, 12, 0.2, 0.2, 0.2, 0);
        sl.playSound(null, s.anchor.x, s.anchor.y, s.anchor.z, SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1.2F, 0.6F);
        sl.playSound(null, s.anchor.x, s.anchor.y, s.anchor.z, SoundEvents.TRIDENT_HIT_GROUND, SoundSource.PLAYERS, 0.9F, 1.2F);
        AttackHelper.sound(p, SoundEvents.CROSSBOW_LOADING_END, 0.9F, 0.7F);
        send(p, 1, s.anchor);
    }

    /** 人が通れる（ぶつからない）マスか */
    private static boolean free(ServerLevel sl, net.minecraft.core.BlockPos pos) {
        return sl.getBlockState(pos).getCollisionShape(sl, pos).isEmpty();
    }

    /** 刺さった所へ引き寄せられる。横の面で上に立てるなら、最後に跳ね上がって上へ着地する */
    private static void grapple(ServerPlayer p, State s) {
        ServerLevel sl = p.serverLevel();
        if (++s.pull > s.limit || !p.isAlive() || free(sl, s.block)) {
            release(p, s);
            return;
        }
        p.fallDistance = 0;
        // ---- 着いた後: 跳ね上がって、ブロックの上へ
        if (s.mantle >= 0) {
            s.mantle++;
            double top = s.block.getY() + 1.0;
            Vec3 center = new Vec3(s.block.getX() + 0.5, top, s.block.getZ() + 0.5);
            Vec3 h = center.subtract(p.position()).multiply(1, 0, 1);
            double hl = h.length();
            if (p.getY() < top + 0.05) {
                // まだ縁より下: 上へ（壁から少し離れぎみに、少しだけ前へ）
                Vec3 hv = hl > 1e-3 ? h.scale(0.06 / hl) : Vec3.ZERO;
                p.setDeltaMovement(hv.x, Math.max(p.getDeltaMovement().y, 0.42), hv.z);
            } else {
                // 縁を越えた: 前へ押して、上に乗せる
                Vec3 hv = hl > 1e-3 ? h.scale(Math.min(0.3, hl) / hl) : Vec3.ZERO;
                p.setDeltaMovement(hv.x, Math.min(p.getDeltaMovement().y, 0.1), hv.z);
                if (hl < 0.6 || p.onGround()) {
                    release(p, s);
                    return;
                }
            }
            p.hurtMarked = true;
            if (s.mantle > 16) release(p, s);
            return;
        }
        // ---- 引かれて飛ぶ
        Vec3 to = s.standAt.subtract(p.position());
        double dist = to.length();
        if (dist < 0.9 || (s.stuck >= 4)) {
            if (s.canMantle) {
                s.mantle = 0;
                AttackHelper.sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 1.4F);
                AttackHelper.sound(p, SoundEvents.WOOL_BREAK, 0.8F, 1.2F);
                send(p, 2, p.position());
                p.setDeltaMovement(p.getDeltaMovement().scale(0.2).add(0, 0.45, 0));
                p.hurtMarked = true;
                return;
            }
            release(p, s);
            return;
        }
        // 進めていない（何かにつかえている）
        if (dist > s.lastDist - 0.05) s.stuck++;
        else s.stuck = 0;
        s.lastDist = dist;
        double sp = Math.min(GRAPPLE_SPEED, 0.6 + dist * 0.18);
        Vec3 v = to.scale(sp / dist);
        p.setDeltaMovement(v.x, v.y + 0.04, v.z);
        p.hurtMarked = true;
        if (p.tickCount % 2 == 0) {
            Vec3 a = p.getEyePosition().add(0, -0.4, 0);
            Vec3 d = s.anchor.subtract(a);
            int n = (int) Math.min(12, Math.max(4, d.length() / 4));
            for (int i = 1; i <= n; i++) {
                Vec3 q = a.add(d.scale(i / (n + 1.0)));
                sl.sendParticles(THREAD, q.x, q.y, q.z, 1, 0.03, 0.03, 0.03, 0);
            }
        }
        send(p, 1, s.anchor);
    }

    /** グラップルを終える（勢いを弱めて、落下の傷は無し） */
    private static void release(ServerPlayer p, State s) {
        if (s.mantle < 0) p.setDeltaMovement(p.getDeltaMovement().scale(0.3));
        p.hurtMarked = true;
        p.fallDistance = 0;
        p.serverLevel().playSound(null, s.anchor.x, s.anchor.y, s.anchor.z, SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 0.8F, 1.3F);
        end(p);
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

    /** 重い敵に刺さってから、糸が張りつめて切れるまで（tick） */
    private static final int TAUT = 5;

    /** 引き寄せる（重い敵は動かせず、糸が切れる） */
    private static void pull(ServerPlayer p, State s) {
        LivingEntity t = s.target;
        if (t == null || !t.isAlive() || ++s.pull > PULL_TICKS || t.level() != p.level()) {
            end(p);
            return;
        }
        Vec3 tc = t.position().add(0, t.getBbHeight() * 0.55, 0);
        s.head = tc;
        double dist = t.distanceTo(p);
        if (s.heavy) {
            // 重すぎて引けない: 糸が張りつめ、すぐに切れる。自分は動かない
            if (s.pull >= TAUT) {
                breakThread(p, tc);
                return;
            }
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

    /** 張りつめた糸が、途中でぷつりと切れる */
    private static void breakThread(ServerPlayer p, Vec3 at) {
        ServerLevel sl = p.serverLevel();
        Vec3 a = p.getEyePosition().add(0, -0.4, 0), d = at.subtract(a);
        int n = (int) Mth.clamp(d.length() * 2, 6, 40);
        for (int i = 1; i <= n; i++) {
            Vec3 q = a.add(d.scale(i / (n + 1.0)));
            sl.sendParticles(THREAD, q.x, q.y, q.z, 1, 0.12, 0.12, 0.12, 0);
        }
        Vec3 mid = a.add(d.scale(0.5));
        sl.sendParticles(ParticleTypes.SOUL, mid.x, mid.y, mid.z, 4, 0.15, 0.15, 0.15, 0.02);
        AttackHelper.sound(p, SoundEvents.WOOL_BREAK, 1.2F, 1.5F);
        AttackHelper.sound(p, SoundEvents.LEASH_KNOT_BREAK, 1.2F, 0.8F);
        end(p);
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
