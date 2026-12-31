package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CMizuchiFangPacket;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.registry.ModSounds;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「鎖蛇・水蛟ノ牙」（サーバー側）。左手を胸の前に構えて、震えながらまわりの水を集め（溜め）、渦巻く水のドリルにして撃ち出す。
 * 牙はまっすぐ飛び、当たった敵をすべて貫く。壁に当たると掘り進んで弾け、まわりの敵にも傷を負わせる。
 * 慈雨（MizuchiRainManager）の中で溜めると、牙が大きくなり、威力も届く距離も増す。
 * 溜めている間はゆっくりしか歩けず、斬る・ガードはできない。向きは変えられる（放つ時に見ている所へ飛ぶ）。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class MizuchiFangManager {
    private MizuchiFangManager() {}

    /** 溜めの長さ・放った後の隙（tick）。体の動き（tools/player_anim/ougi_meishi.py の mizuchi_fang）と合わせる */
    public static final int CHARGE = 32, AFTER = 10;
    /** 速さ（ブロック / tick）・届く距離・当たる太さ */
    public static final double SPEED = 2.4, RANGE = 36, RADIUS = 0.8;
    /** 牙の長さ（尾から先まで。client/mizuchi/MizuchiFang と同じ） */
    public static final double LENGTH = 2.2;
    /** 壁で弾けた時に届く距離 */
    private static final double BLAST = 2.6;

    private static final UUID SLOW_ID = UUID.fromString("6b3f1c2e-9a7d-4e51-8c0b-2f4d7a1e9b41");

    private static final class Cast {
        final int level;
        final float damage;
        /** 慈雨の中で溜め始めた */
        final boolean rain;
        int t;

        Cast(int level, float damage, boolean rain) {
            this.level = level;
            this.rain = rain;
            this.damage = damage;
        }
    }

    private static final class Fang {
        final ServerLevel level;
        final UUID owner;
        final int casterId, seq;
        final float damage;
        /** 大きさ（1 = ふつう）・届く距離 */
        final double size, range;
        final Vec3 dir;
        Vec3 tail;
        double gone;
        final Set<Integer> hit = new HashSet<>();

        Fang(ServerPlayer p, int seq, float damage, boolean rain, Vec3 tail, Vec3 dir) {
            size = size(rain);
            range = range(rain);
            level = p.serverLevel();
            owner = p.getUUID();
            casterId = p.getId();
            this.seq = seq;
            this.damage = damage;
            this.tail = tail;
            this.dir = dir;
        }
    }

    private static final Map<UUID, Cast> CASTS = new ConcurrentHashMap<>();
    private static final List<Fang> FANGS = new ArrayList<>();
    private static int nextSeq;

    /** 溜め・放った直後（斬る・ガードはできない） */
    public static boolean casting(Entity e) {
        return !e.level().isClientSide && CASTS.containsKey(e.getUUID());
    }

    /** 溜める技（牙・息吹・慈雨・揺籃・冥糸の魂喰）で手がふさがっているか（斬る・ガード・ほかの技はできない） */
    public static boolean busy(Entity e) {
        return casting(e) || MizuchiBreathManager.casting(e) || MizuchiRainManager.casting(e) || MizuchiCradleManager.casting(e) || TamaguiManager.casting(e);
    }

    /** 溜めている間の、牙の尾の位置（胸の前。左手のすぐ先）。クライアントの見た目とも合わせる */
    public static Vec3 hold(Vec3 feet, Vec3 look, double size) {
        return feet.add(0, 1.12, 0).add(look.scale(0.62 + 0.45 * (size - 1)));      // 大きい牙は、体に重ならないよう前へ
    }

    /** 牙の大きさ・届く距離（rain = 慈雨の中で溜めた） */
    public static double size(boolean rain) {
        return rain ? MizuchiRainManager.FANG_SIZE : 1;
    }

    public static double range(boolean rain) {
        return rain ? RANGE * MizuchiRainManager.FANG_RANGE : RANGE;
    }

    public static void tryStart(ServerPlayer p) {
        if (busy(p) || !MeishiTechs.canStart(p, KatanaTechnique.MIZUCHI_FANG)) return;
        Cast c = new Cast(KatanaSoul.level(p.getMainHandItem()), MeishiTechs.baseDamage(p), MizuchiRainManager.raining(p));
        MeishiTechs.consume(p, KatanaTechnique.MIZUCHI_FANG);
        CASTS.put(p.getUUID(), c);
        CombatState s = CombatManager.get(p);
        s.sheatheTimer = 0;
        s.guardHeld = false;
        s.parryTicks = 0;
        s.dirty = true;
        slow(p, true);
        send(p, new S2CMizuchiFangPacket(S2CMizuchiFangPacket.CHARGE, p.getId(), 0, c.rain ? 1 : 0, p.position(), p.getLookAngle()));
        sound(p.serverLevel(), p.position(), ModSounds.MIZUCHI_FANG_CHARGE.get(), 1.0F, 1.0F);
    }

    private static void slow(ServerPlayer p, boolean on) {
        AttributeInstance ai = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (ai == null) return;
        if (ai.getModifier(SLOW_ID) != null) ai.removeModifier(SLOW_ID);
        if (on) ai.addTransientModifier(new AttributeModifier(SLOW_ID, "Mizuchi fang charge", -0.7, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    private static void finish(ServerPlayer p) {
        if (CASTS.remove(p.getUUID()) == null) return;
        slow(p, false);
        CombatManager.get(p).dirty = true;
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Cast c = CASTS.get(p.getUUID());
        if (c == null) return;
        if (UltimateManager.isFrozen(p)) return;    // 止まった時の中
        // 刀を持ち替えた・崩された: 水は散る
        if (!p.isAlive() || p.isSpectator() || c.t < CHARGE && (!KatanaItem.isHoldingKatana(p) || p.hasEffect(ModEffects.GUARD_BREAK.get()))) {
            if (c.t < CHARGE) {
                send(p, new S2CMizuchiFangPacket(S2CMizuchiFangPacket.CANCEL, p.getId(), 0, 0, p.position(), p.getLookAngle()));
                sound(p.serverLevel(), p.position(), SoundEvents.PLAYER_SPLASH, 0.6F, 1.0F);
            }
            finish(p);
            return;
        }
        p.setSprinting(false);
        if (++c.t == CHARGE) fire(p, c);
        if (c.t >= CHARGE + AFTER) finish(p);
    }

    /** 見ている所へ撃ち出す */
    private static void fire(ServerPlayer p, Cast c) {
        Vec3 look = p.getLookAngle(), eye = p.getEyePosition(), far = eye.add(look.scale(range(c.rain))), from = hold(p.position(), look, size(c.rain));
        // 狙い: 視線の先のブロックか、敵の体
        HitResult h = p.level().clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 aim = h.getType() == HitResult.Type.MISS ? far : h.getLocation();
        double best = aim.distanceTo(eye);
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(eye, aim).inflate(1), e -> target(p, e))) {
            Vec3 at = e.getBoundingBox().inflate(0.3).clip(eye, aim).orElse(null);
            if (at == null || at.distanceTo(eye) >= best) continue;
            best = at.distanceTo(eye);
            aim = at;
        }
        // 目の前すぎる所を狙うと向きが大きくずれるので、少なくとも 4 ブロック先を狙う
        if (best < 4) aim = eye.add(look.scale(4));
        Vec3 dir = aim.subtract(from).normalize();
        float power = c.damage * 1.6F + c.level * 2;
        Fang f = new Fang(p, ++nextSeq, c.rain ? power * MizuchiRainManager.FANG_POWER : power, c.rain, from, dir);
        FANGS.add(f);
        send(f, S2CMizuchiFangPacket.FIRE, c.rain ? 1 : 0, from);
        sound(f.level, from, ModSounds.MIZUCHI_FANG_FIRE.get(), c.rain ? 1.8F : 1.4F, c.rain ? 0.8F : 1.0F);
        f.level.sendParticles(ParticleTypes.SPLASH, from.x, from.y, from.z, 24, 0.3, 0.3, 0.3, 0.2);
        // 撃った反動で、少し下がる
        p.push(-look.x * 0.28, 0.02, -look.z * 0.28);
        p.hurtMarked = true;
    }

    private static boolean target(ServerPlayer p, LivingEntity e) {
        return MeishiTechs.isFoe(p, e) && !e.isInvulnerable();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || FANGS.isEmpty()) return;
        FANGS.removeIf(f -> {
            ServerPlayer p = event.getServer().getPlayerList().getPlayer(f.owner);
            return p == null || p.serverLevel() != f.level || tick(p, f);
        });
    }

    /** 1 tick 進める。終わったら true */
    private static boolean tick(ServerPlayer p, Fang f) {
        ServerLevel sl = f.level;
        // 牙の先から先へ。放った直後は、尾から（目の前の敵や壁を通り越さないように）
        Vec3 tip = f.tail.add(f.dir.scale(f.gone == 0 ? 0 : LENGTH * f.size)), next = f.tail.add(f.dir.scale(SPEED + LENGTH * f.size));
        BlockHitResult wall = sl.clip(new ClipContext(tip, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        boolean blocked = wall.getType() != HitResult.Type.MISS;
        Vec3 end = blocked ? wall.getLocation() : next;
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(tip, end).inflate(RADIUS * f.size + 0.5), e -> target(p, e))) {
            if (f.hit.contains(e.getId())) continue;
            AABB b = e.getBoundingBox().inflate(RADIUS * f.size);
            Vec3 at = b.contains(tip) ? tip : b.clip(tip, end).orElse(null);
            if (at == null) continue;
            f.hit.add(e.getId());
            if (!hurt(p, e, f.damage)) continue;
            e.knockback(0.5, -f.dir.x, -f.dir.z);
            Vec3 c = near(at, e.getBoundingBox());
            send(f, S2CMizuchiFangPacket.HIT, 0, c);
            sl.sendParticles(ParticleTypes.SPLASH, c.x, c.y, c.z, 22, 0.25, 0.3, 0.25, 0.2);
            sl.sendParticles(ParticleTypes.CRIT, c.x, c.y, c.z, 10, 0.2, 0.25, 0.2, 0.3);
            sound(sl, c, SoundEvents.TRIDENT_HIT, 0.8F, 0.9F);
            sound(sl, c, ModSounds.MIZUCHI_PARRY.get(), 0.9F, 0.8F);
        }
        if (blocked) {
            blast(p, f, wall);
            return true;
        }
        f.tail = f.tail.add(f.dir.scale(SPEED));
        f.gone += SPEED;
        if (f.gone < f.range) return false;
        send(f, S2CMizuchiFangPacket.END, 0, f.tail);
        sound(sl, f.tail, SoundEvents.PLAYER_SPLASH, 0.6F, 1.2F);
        return true;
    }

    /** 壁に当たった: 掘り進んで弾け、まだ貫いていないまわりの敵を巻きこむ */
    private static void blast(ServerPlayer p, Fang f, BlockHitResult wall) {
        ServerLevel sl = f.level;
        Vec3 at = wall.getLocation();
        double blast = BLAST * f.size;
        send(f, S2CMizuchiFangPacket.END, 1, at.subtract(f.dir.scale(LENGTH * f.size)));
        BlockState st = sl.getBlockState(wall.getBlockPos());
        if (!st.isAir()) sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), at.x, at.y, at.z, 40, 0.3, 0.3, 0.3, 0.15);
        sl.sendParticles(ParticleTypes.SPLASH, at.x, at.y, at.z, 50, 0.5, 0.5, 0.5, 0.3);
        sound(sl, at, ModSounds.MIZUCHI_GUARD.get(), 1.4F, 0.8F);
        sound(sl, at, SoundEvents.DEEPSLATE_BREAK, 1.0F, 0.7F);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(at, blast * 2, blast * 2, blast * 2), e -> target(p, e))) {
            if (f.hit.contains(e.getId()) || near(at, e.getBoundingBox()).distanceTo(at) > blast) continue;
            if (hurt(p, e, f.damage * 0.5F)) e.knockback(0.6, at.x - e.getX(), at.z - e.getZ());
        }
    }

    private static boolean hurt(ServerPlayer p, LivingEntity e, float amount) {
        e.invulnerableTime = 0;     // 斬撃の直後でも通る
        boolean ok = e.hurt(p.damageSources().playerAttack(p), amount);
        return ok;
    }

    private static Vec3 near(Vec3 v, AABB b) {
        return new Vec3(Mth.clamp(v.x, b.minX, b.maxX), Mth.clamp(v.y, b.minY, b.maxY), Mth.clamp(v.z, b.minZ, b.maxZ));
    }

    // ------------------------------------------------------------------ 通信・後始末

    private static void send(ServerPlayer p, S2CMizuchiFangPacket pk) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), pk);
    }

    private static void send(Fang f, int kind, int a, Vec3 pos) {
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(pos.x, pos.y, pos.z, 96, f.level.dimension())),
                new S2CMizuchiFangPacket(kind, f.casterId, f.seq, a, pos, f.dir));
    }

    private static void sound(ServerLevel sl, Vec3 at, SoundEvent s, float v, float pitch) {
        sl.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, v, pitch);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) finish(p);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) finish(p);
    }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) finish(p);
    }

    @SubscribeEvent
    public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        CASTS.clear();
        FANGS.clear();
    }
}
